package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

import static zone.vao.nexoAddon.items.mechanics.LowHealthTriggerMechanic.Ability;

/** Observe before damage, confirm after the complete native damage/totem path, then attempt once. */
public final class LowHealthTriggerListener implements Listener, AutoCloseable {
    private record Source(LowHealthTriggerMechanic mechanic, BooleanSupplier bound) {}
    private static final class Receipt {
        final EntityDamageEvent event;
        final double before;
        final double beforeMaximum;
        final Map<String, List<Source>> sources;
        Double after;
        double maximum;
        Receipt(EntityDamageEvent event, double before, double beforeMaximum, Map<String, List<Source>> sources) {
            this.event = event; this.before = before; this.beforeMaximum = beforeMaximum; this.sources = sources;
        }
    }
    private static final class State {
        final Player player;
        final List<Receipt> pending = new ArrayList<>();
        Runnable cancel;
        State(Player player) { this.player = player; }
    }
    private static final ThreadLocal<Boolean> EXECUTING = new ThreadLocal<>();
    private static final String RECOVERY_PREFIX = "low_health_trigger_recovery/";
    private final Map<UUID, State> states = new ConcurrentHashMap<>();
    private final Set<EntityDamageEvent> handled = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private final Set<String> warned = ConcurrentHashMap.newKeySet();
    private final Function<ItemStack, String> ids;
    private final Function<String, LowHealthTriggerMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final Function<ItemStack, Object> identity;
    private final BiFunction<Player, Runnable, Runnable> watch;
    private final BiPredicate<Player, PotionEffect> apply;
    private final LongSupplier clock;
    private final Consumer<String> warning;
    private final Consumer<EntityDamageEvent> settleGuard;
    private final AbsorptionShieldManager shields;
    private boolean closed;

    public LowHealthTriggerListener(DamageGuardListener guard, AbsorptionShieldManager shields) {
        this(NexoItems::idFromItem, id -> {
            Mechanics m = NexoAddon.getInstance().getMechanics().get(id);
            return m == null ? null : m.getLowHealthTriggerMechanic();
        }, ItemMechanics::memberships, CraftItemStack::unwrap, (player, action) -> {
            var task = NexoAddon.getInstance().getFoliaLib().getScheduler().runAtEntityTimer(player, action, 1L, 1L);
            return task::cancel;
        }, (player, effect) -> PotionApplications.apply(player, effect, EntityPotionEffectEvent.Cause.PLUGIN),
            System::currentTimeMillis, message -> NexoAddon.getInstance().getLogger().warning(message), guard::beforeReactions, shields);
    }

    LowHealthTriggerListener(Function<ItemStack, String> ids, Function<String, LowHealthTriggerMechanic> mechanics,
                             Function<String, Set<String>> memberships, Function<ItemStack, Object> identity,
                             BiFunction<Player, Runnable, Runnable> watch, BiPredicate<Player, PotionEffect> apply,
                             LongSupplier clock, Consumer<String> warning, Consumer<EntityDamageEvent> settleGuard,
                             AbsorptionShieldManager shields) {
        this.ids = ids; this.mechanics = mechanics; this.memberships = memberships; this.identity = identity;
        this.watch = watch; this.apply = apply; this.clock = clock; this.warning = warning;
        this.settleGuard = settleGuard; this.shields = shields;
    }

    public void recover(Player player) {
        if (closed || states.containsKey(player.getUniqueId())) return;
        State state = new State(player);
        states.put(player.getUniqueId(), state);
        state.cancel = watch.apply(player, () -> tick(state));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (closed || TriggerEvents.secondary(event) || Boolean.TRUE.equals(EXECUTING.get()) || !(event.getEntity() instanceof Player player)
            || !alive(player) || !handled.add(event)) return;
        recover(player);
        State state = states.get(player.getUniqueId());
        boundary(state);
        rearm(player);
        var sources = sources(player);
        // Seeing low health (including first equip/reload) never grants an action or a free rearm.
        for (var list : sources.values()) {
            Ability ability = list.getFirst().mechanic.ability();
            boolean observed = state.pending.stream().anyMatch(receipt -> receipt.sources.containsKey(ability.id()));
            if (!observed && player.getHealth() <= ability.threshold().points(maximum(player))) lock(player, ability);
        }
        if (!sources.isEmpty()) state.pending.add(new Receipt(event, player.getHealth(), maximum(player), sources));
    }

    /** A later event gives an earlier receipt a health endpoint before another mutation begins. */
    private void boundary(State state) {
        for (Receipt receipt : state.pending) if (receipt.after == null) {
            receipt.after = state.player.getHealth(); receipt.maximum = maximum(state.player);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHeal(EntityRegainHealthEvent event) {
        if (event.getEntity() instanceof Player player) {
            State state = states.get(player.getUniqueId());
            if (state != null) boundary(state); // never infer an accepted heal from an event's requested amount
        }
    }

    private Map<String, List<Source>> sources(Player player) {
        var equipment = EquipmentSetEvaluator.snapshot(player, ids);
        Map<String, List<Source>> result = new LinkedHashMap<>();
        for (EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            String id = equipment.get(slot);
            var m = id == null ? null : mechanics.apply(id);
            if (m == null || !EquipmentConditions.matches(player, m.slot(), slot, m.limits(), m.sets(), equipment, memberships)) continue;
            var bound = EquipmentBinding.capture(player, slot, id, m.slot(), m.limits(), m.sets(), ids, identity, memberships, () -> mechanics.apply(id) == m);
            result.computeIfAbsent(m.ability().id(), ignored -> new ArrayList<>()).add(new Source(m, bound));
        }
        return result;
    }

    private void tick(State state) { complete(state, true); }

    private void complete(State state, boolean actions) {
        Player player = state.player;
        if (states.get(player.getUniqueId()) != state) return;
        boundary(state);
        var pending = new ArrayList<>(state.pending); state.pending.clear();
        for (Receipt receipt : pending) {
            settleGuard.accept(receipt.event);
            for (var list : receipt.sources.values()) {
                Ability ability = list.getFirst().mechanic.ability();
                // Historical samples apply only to abilities equipped at that moment. Otherwise an
                // earlier healthy sample could clear a later, newly equipped ability's low-health lock.
                rearm(player, recoveryKey(ability.id()), receipt.before, receipt.beforeMaximum);
                if (!TriggerEvents.confirmedHealthLoss(receipt.event, receipt.before, receipt.after)) continue;
                double threshold = ability.threshold().points(receipt.maximum);
                if (receipt.before <= threshold || receipt.after > threshold) continue;
                // Persist consumption before checking cooldown, prerequisites or calling any external listener.
                boolean locked = locked(player, ability);
                lock(player, ability);
                if (locked || !actions || closed || !alive(player) || cooling(player, ability)
                    || player.getHealth() > ability.threshold().points(maximum(player))) continue;
                EXECUTING.set(true);
                try {
                    BooleanSupplier allowed = () -> !closed && states.get(player.getUniqueId()) == state && alive(player)
                        && list.stream().anyMatch(source -> source.bound.getAsBoolean());
                    // A shield remains tied to one actual source, rather than transferring to a replacement.
                    var source = list.stream().filter(s -> s.bound.getAsBoolean()).findFirst().orElse(null);
                    if (source == null) continue;
                    BooleanSupplier actionAllowed = ability.shield() == null ? allowed : () -> allowed.getAsBoolean() && source.bound.getAsBoolean();
                    boolean success = EquippedActions.execute(player, ability.effects(), ability.shield(), shields,
                        "low_health:" + ability.id(), actionAllowed, apply, error -> {
                            if (warned.add(ability.id())) warning.accept("low_health_trigger '" + ability.id() + "': action failed: " + error);
                        });
                    if (success && ability.cooldownSeconds() > 0) PersistentCooldowns.start(player,
                        PersistentCooldowns.key("low_health_trigger", ability.id()), clock.getAsLong() + ability.cooldownSeconds() * 1000L);
                } finally { EXECUTING.remove(); }
            }
        }
        if (alive(player)) {
            rearm(player);
            for (var list : sources(player).values()) {
                var ability = list.getFirst().mechanic.ability();
                if (player.getHealth() <= ability.threshold().points(maximum(player))) lock(player, ability);
            }
        }
    }

    private static NamespacedKey recoveryKey(String id) {
        return new NamespacedKey("nexoaddon", RECOVERY_PREFIX + PersistentCooldowns.key("low_health_trigger", id).getKey().split("/")[1]);
    }
    private static boolean locked(Player player, Ability ability) {
        return player.getPersistentDataContainer().has(recoveryKey(ability.id()));
    }
    private static void lock(Player player, Ability ability) {
        var key = recoveryKey(ability.id());
        var pdc = player.getPersistentDataContainer();
        // Preserve the recovery obligation from the consumed crossing, even across a definition reload.
        if (!pdc.has(key)) pdc.set(key, PersistentDataType.LONG_ARRAY,
            new long[]{ability.recovery().percent() ? 1 : 0, Double.doubleToLongBits(ability.recovery().value())});
    }
    private static void rearm(Player player) {
        var pdc = player.getPersistentDataContainer();
        for (var key : pdc.getKeys()) {
            if (!key.getNamespace().equals("nexoaddon") || !key.getKey().startsWith(RECOVERY_PREFIX)) continue;
            rearm(player, key, player.getHealth(), maximum(player));
        }
    }
    private static void rearm(Player player, NamespacedKey key, double health, double maximum) {
        if (health <= 0 || !Double.isFinite(maximum) || maximum <= 0) return;
        var pdc = player.getPersistentDataContainer();
        long[] recovery = pdc.get(key, PersistentDataType.LONG_ARRAY);
        if (recovery != null && recovery.length == 2 && health >= (recovery[0] == 1
            ? maximum * Double.longBitsToDouble(recovery[1]) / 100 : Double.longBitsToDouble(recovery[1]))) pdc.remove(key);
    }
    private boolean cooling(Player player, Ability ability) {
        return PersistentCooldowns.active(player, PersistentCooldowns.key("low_health_trigger", ability.id()), clock.getAsLong());
    }
    private static double maximum(Player player) { return player.getAttribute(Attribute.MAX_HEALTH).getValue(); }
    private static boolean alive(Player player) { return player.isOnline() && player.isValid() && !player.isDead() && player.getHealth() > 0; }

    private void reset(Player player) {
        State state = states.get(player.getUniqueId());
        if (state == null) return;
        complete(state, false); // settle and preserve recovery, but never rescue during a lifecycle transition
        states.remove(player.getUniqueId(), state);
        if (state.cancel != null) state.cancel.run();
    }
    public void reload() {
        new ArrayList<>(states.values()).forEach(state -> reset(state.player));
        warned.clear(); // PDC locks/deadlines and handled event identities deliberately survive
    }
    @Override public void close() { closed = true; reload(); }
    @EventHandler public void onJoin(PlayerJoinEvent event) { recover(event.getPlayer()); }
    @EventHandler public void onRespawn(PlayerRespawnEvent event) { recover(event.getPlayer()); }
    @EventHandler public void onQuit(PlayerQuitEvent event) { reset(event.getPlayer()); }
    @EventHandler public void onDeath(PlayerDeathEvent event) { reset(event.getEntity()); }
}
