package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import io.papermc.paper.event.entity.EntityEquipmentChangedEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

/** Combat receipts are confirmed on the victim thread, phases and healing belong to the owner's session. */
public final class CombatRecoveryListener implements Listener, AutoCloseable {
    @FunctionalInterface interface Heal { double apply(Player player, double requested, double budget, BooleanSupplier allowed); }
    private record Source(CombatRecoveryMechanic mechanic, BooleanSupplier bound) {}
    private record Notice(long time, Map<String, List<Source>> sources) {}
    private record Participant(State state, Map<String, List<Source>> sources) {}
    private static final class Phase {
        final CombatRecoveryMechanic.Ability ability;
        final List<Source> sources;
        final long starts, expires;
        long next;
        double remaining;
        Phase(CombatRecoveryMechanic.Ability ability, List<Source> sources, long combat) {
            this.ability = ability; this.sources = sources; remaining = ability.budget();
            starts = combat + ability.waitSeconds() * 1000L; next = starts;
            expires = starts + ability.maxDurationSeconds() * 1000L;
        }
        boolean bound() { return sources.stream().anyMatch(s -> s.bound.getAsBoolean()); }
    }
    private static final class State {
        final Player player;
        final Map<String, Phase> phases = new LinkedHashMap<>();
        final Queue<Notice> notices = new ConcurrentLinkedQueue<>();
        final AtomicInteger pending = new AtomicInteger();
        volatile Map<String, List<Source>> snapshot = Map.of();
        long lastCombat = Long.MIN_VALUE;
        Runnable cancel;
        boolean healing;
        State(Player player) { this.player = player; }
    }
    private static final class Receipt {
        final EntityDamageEvent event;
        final double before;
        final long time;
        final List<Participant> participants;
        Double after;
        Receipt(EntityDamageEvent event, double before, long time, List<Participant> participants) {
            this.event = event; this.before = before; this.time = time; this.participants = participants;
        }
    }
    private static final class Window {
        final LivingEntity victim;
        final List<Receipt> receipts = new ArrayList<>();
        Runnable cancel;
        Window(LivingEntity victim) { this.victim = victim; }
    }

    private final Map<UUID, State> states = new ConcurrentHashMap<>();
    private final Map<UUID, Window> windows = new ConcurrentHashMap<>();
    private final Set<EntityDamageEvent> handled = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private final Function<ItemStack, String> ids;
    private final Function<String, CombatRecoveryMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final Function<ItemStack, Object> identity;
    private final BiFunction<LivingEntity, Runnable, Runnable> watch;
    private final Predicate<LivingEntity> owned;
    private final Heal heal;
    private final LongSupplier clock;
    private final Consumer<EntityDamageEvent> settleGuard;
    private final Consumer<Throwable> failure;
    private volatile boolean closed;

    public CombatRecoveryListener(DamageGuardListener guard) {
        this(NexoItems::idFromItem, id -> {
            var m = NexoAddon.getInstance().getMechanics().get(id);
            return m == null ? null : m.getCombatRecoveryMechanic();
        }, ItemMechanics::memberships, CraftItemStack::unwrap, (entity, action) -> {
            var task = NexoAddon.getInstance().getFoliaLib().getScheduler().runAtEntityTimer(entity, action, 1L, 1L);
            return task::cancel;
        }, Bukkit::isOwnedByCurrentRegion, RecoveryHealing::apply, System::currentTimeMillis,
            guard::beforeReactions, error -> NexoAddon.getInstance().getLogger().warning("combat_recovery: " + error));
    }

    CombatRecoveryListener(Function<ItemStack, String> ids, Function<String, CombatRecoveryMechanic> mechanics,
                           Function<String, Set<String>> memberships, Function<ItemStack, Object> identity,
                           BiFunction<LivingEntity, Runnable, Runnable> watch, Predicate<LivingEntity> owned,
                           Heal heal, LongSupplier clock, Consumer<EntityDamageEvent> settleGuard, Consumer<Throwable> failure) {
        this.ids = ids; this.mechanics = mechanics; this.memberships = memberships; this.identity = identity;
        this.watch = watch; this.owned = owned; this.heal = heal; this.clock = clock;
        this.settleGuard = settleGuard; this.failure = failure;
    }

    public void recover(Player player) {
        if (closed || states.containsKey(player.getUniqueId())) return;
        State state = new State(player);
        if (states.putIfAbsent(player.getUniqueId(), state) != null) return;
        if (owned.test(player) && alive(player)) refresh(state);
        try { state.cancel = watch.apply(player, () -> tick(state)); }
        catch (RuntimeException | LinkageError error) { reset(player); failure.accept(error); }
    }

    /** Publish immutable bindings only from their owner thread. Remote shooters never expose inventory cross-region. */
    private void refresh(State state) {
        var equipment = EquipmentSetEvaluator.snapshot(state.player, ids);
        Map<String, List<Source>> result = new LinkedHashMap<>();
        for (EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            String id = equipment.get(slot); var m = id == null ? null : mechanics.apply(id);
            if (m == null || !EquipmentConditions.matches(state.player, m.slot(), slot, m.limits(), m.sets(), equipment, memberships)) continue;
            var bound = EquipmentBinding.capture(state.player, slot, id, m.slot(), m.limits(), m.sets(), ids, identity, memberships, () -> mechanics.apply(id) == m);
            result.computeIfAbsent(m.ability().id(), ignored -> new ArrayList<>()).add(new Source(m, bound));
        }
        result.replaceAll((id, list) -> List.copyOf(list));
        state.snapshot = Map.copyOf(result);
        state.phases.values().removeIf(phase -> !phase.bound());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (closed || !(event.getEntity() instanceof LivingEntity victim) || !handled.add(event)) return;
        Window window = windows.get(victim.getUniqueId());
        if (window != null) boundary(window);
        List<Participant> participants = new ArrayList<>();
        if (victim instanceof Player player) capture(player, participants);
        LivingEntity attacker = TriggerEvents.responsibleAttacker(event);
        if (attacker instanceof Player player && !player.getUniqueId().equals(victim.getUniqueId())) capture(player, participants);
        if (participants.isEmpty()) return;
        boolean created = window == null;
        if (created) {
            window = new Window(victim); windows.put(victim.getUniqueId(), window);
        }
        window.receipts.add(new Receipt(event, victim.getHealth(), clock.getAsLong(), List.copyOf(participants)));
        if (created) {
            Window captured = window;
            try { window.cancel = watch.apply(victim, () -> complete(captured, true)); }
            catch (RuntimeException | LinkageError error) { complete(window, false); failure.accept(error); }
        }
    }

    private void capture(Player player, List<Participant> participants) {
        State state = states.get(player.getUniqueId());
        if (state == null && owned.test(player) && alive(player)) { recover(player); state = states.get(player.getUniqueId()); }
        if (state == null) return;
        if (owned.test(player)) {
            if (!alive(player)) return;
            refresh(state);
        }
        var snapshot = state.snapshot;
        if (snapshot.isEmpty()) return;
        state.pending.incrementAndGet();
        participants.add(new Participant(state, snapshot));
    }

    private static void boundary(Window window) {
        for (Receipt receipt : window.receipts) if (receipt.after == null) receipt.after = window.victim.getHealth();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHeal(EntityRegainHealthEvent event) {
        Window window = windows.get(event.getEntity().getUniqueId());
        if (window != null) boundary(window);
    }

    private void complete(Window window, boolean confirm) {
        if (!windows.remove(window.victim.getUniqueId(), window)) return;
        try {
            if (confirm) boundary(window);
            for (Receipt receipt : window.receipts) {
                boolean success = false;
                try {
                    if (confirm && !closed) {
                        settleGuard.accept(receipt.event);
                        success = TriggerEvents.confirmedHealthLoss(receipt.event, receipt.before, receipt.after);
                    }
                } catch (RuntimeException | LinkageError error) { failure.accept(error); }
                finally {
                    for (Participant participant : receipt.participants) {
                        State state = participant.state;
                        if (success && states.get(state.player.getUniqueId()) == state)
                            state.notices.add(new Notice(receipt.time, participant.sources));
                        state.pending.decrementAndGet();
                    }
                }
            }
        } finally { if (window.cancel != null) window.cancel.run(); }
    }

    private void tick(State state) {
        if (closed || states.get(state.player.getUniqueId()) != state || state.healing) return;
        if (!alive(state.player)) { reset(state.player); return; }
        try {
            refresh(state);
            // Resolve locally owned observations before healing, irrespective of scheduler ordering.
            Window own = windows.get(state.player.getUniqueId());
            if (own != null) complete(own, true);
            Notice notice;
            while ((notice = state.notices.poll()) != null) {
                if (notice.time < state.lastCombat) continue;
                state.lastCombat = notice.time;
                for (var entry : notice.sources.entrySet()) {
                    if (entry.getValue().stream().noneMatch(source -> source.bound.getAsBoolean())) continue;
                    var ability = entry.getValue().getFirst().mechanic.ability();
                    state.phases.put(entry.getKey(), new Phase(ability, entry.getValue(), notice.time));
                }
            }
            if (state.pending.get() > 0) return; // unresolved outgoing hits cannot race a heal on the shooter's region
            long now = clock.getAsLong();
            for (var entry : new ArrayList<>(state.phases.entrySet())) {
                Phase phase = entry.getValue(); String id = entry.getKey();
                if (!phase.bound() || phase.remaining <= 0 || now >= phase.expires || full(state.player)) {
                    state.phases.remove(id, phase); continue;
                }
                if (now < phase.next) continue;
                phase.next = now + phase.ability.intervalSeconds() * 1000L; // no catch-up bursts after lag
                state.healing = true;
                try {
                    BooleanSupplier allowed = () -> !closed && states.get(state.player.getUniqueId()) == state
                        && state.phases.get(id) == phase && state.pending.get() == 0 && clock.getAsLong() < phase.expires
                        && alive(state.player) && phase.bound();
                    double actual = heal.apply(state.player, phase.ability.amount(), phase.remaining, allowed);
                    if (Double.isFinite(actual) && actual > 0) phase.remaining = Math.max(0, phase.remaining - actual);
                } finally { state.healing = false; }
                if (phase.remaining <= 0 || full(state.player)) state.phases.remove(id, phase);
                if (closed || states.get(state.player.getUniqueId()) != state || state.pending.get() > 0) break;
            }
        } catch (RuntimeException | LinkageError error) { reset(state.player); failure.accept(error); }
    }

    private static boolean full(Player player) { return player.getHealth() >= RecoveryHealing.maximum(player); }
    private static boolean alive(Player player) { return player.isOnline() && player.isValid() && !player.isDead() && player.getHealth() > 0; }
    private void reset(Player player) {
        State state = states.remove(player.getUniqueId());
        if (state == null) return;
        state.snapshot = Map.of(); state.notices.clear(); state.phases.clear();
        if (state.cancel != null) state.cancel.run();
    }
    public void reload() {
        new ArrayList<>(windows.values()).forEach(window -> complete(window, false));
        new ArrayList<>(states.values()).forEach(state -> reset(state.player));
    }
    @Override public void close() { closed = true; reload(); }
    @EventHandler public void onJoin(PlayerJoinEvent event) { recover(event.getPlayer()); }
    @EventHandler public void onRespawn(PlayerRespawnEvent event) { recover(event.getPlayer()); }
    @EventHandler public void onQuit(PlayerQuitEvent event) {
        reset(event.getPlayer()); Window window = windows.get(event.getPlayer().getUniqueId());
        if (window != null) complete(window, true);
    }
    @EventHandler(priority = EventPriority.MONITOR) public void onDeath(EntityDeathEvent event) {
        if (event.getEntity() instanceof Player player) reset(player);
        Window window = windows.get(event.getEntity().getUniqueId());
        if (window != null) complete(window, true); // lethal hits still count for a surviving attacker
    }
    @EventHandler public void onEquipment(EntityEquipmentChangedEvent event) {
        State state = states.get(event.getEntity().getUniqueId());
        if (state != null && alive(state.player)) refresh(state);
    }
    @EventHandler public void onRemove(com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent event) {
        Window window = windows.get(event.getEntity().getUniqueId());
        if (window != null) complete(window, true);
    }
}
