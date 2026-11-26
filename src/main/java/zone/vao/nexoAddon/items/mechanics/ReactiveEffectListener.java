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
import java.util.function.DoubleSupplier;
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
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;
import zone.vao.nexoAddon.utils.TargetEffectAccess;

/** Deferred native-health confirmation, one roll per hit and ability, original equipment binding. */
public final class ReactiveEffectListener implements Listener, AutoCloseable {
    private record Source(ReactiveEffectMechanic mechanic, BooleanSupplier bound) {}
    private static final class Receipt {
        final EntityDamageEvent event;
        final double before;
        final LivingEntity attacker;
        final Map<String, List<Source>> sources;
        Double after;
        Receipt(EntityDamageEvent event, double before, LivingEntity attacker, Map<String, List<Source>> sources) {
            this.event = event; this.before = before; this.attacker = attacker; this.sources = sources;
        }
    }
    private static final class State {
        final Player player;
        final List<Receipt> pending = new ArrayList<>();
        Runnable cancel;
        State(Player player) { this.player = player; }
    }
    private final Map<UUID, State> states = new ConcurrentHashMap<>();
    private final Set<EntityDamageEvent> handled = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private final Function<ItemStack, String> ids;
    private final Function<String, ReactiveEffectMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final Function<ItemStack, Object> identity;
    private final BiFunction<Player, Runnable, Runnable> watch;
    private final BiPredicate<LivingEntity, PotionEffect> apply;
    private final BiPredicate<Player, LivingEntity> access;
    private final Predicate<LivingEntity> owned;
    private final LongSupplier clock;
    private final DoubleSupplier random;
    private final Consumer<EntityDamageEvent> settleGuard;
    private final Consumer<Throwable> failure;
    private boolean closed;

    public ReactiveEffectListener(DamageGuardListener guard) {
        this(NexoItems::idFromItem, id -> {
            var m = NexoAddon.getInstance().getMechanics().get(id);
            return m == null ? null : m.getReactiveEffectMechanic();
        }, ItemMechanics::memberships, CraftItemStack::unwrap, (player, action) -> {
            var task = NexoAddon.getInstance().getFoliaLib().getScheduler().runAtEntityTimer(player, action, 1L, 1L);
            return task::cancel;
        }, (target, effect) -> PotionApplications.apply(target, effect, EntityPotionEffectEvent.Cause.PLUGIN),
            TargetEffectAccess::mayAffect, Bukkit::isOwnedByCurrentRegion, System::currentTimeMillis,
            () -> java.util.concurrent.ThreadLocalRandom.current().nextDouble(), guard::beforeReactions,
            error -> NexoAddon.getInstance().getLogger().warning("reactive_effect: action refused/failed: " + error));
    }

    ReactiveEffectListener(Function<ItemStack, String> ids, Function<String, ReactiveEffectMechanic> mechanics,
                           Function<String, Set<String>> memberships, Function<ItemStack, Object> identity,
                           BiFunction<Player, Runnable, Runnable> watch, BiPredicate<LivingEntity, PotionEffect> apply,
                           BiPredicate<Player, LivingEntity> access, Predicate<LivingEntity> owned,
                           LongSupplier clock, DoubleSupplier random, Consumer<EntityDamageEvent> settleGuard, Consumer<Throwable> failure) {
        this.ids = ids; this.mechanics = mechanics; this.memberships = memberships; this.identity = identity;
        this.watch = watch; this.apply = apply; this.access = access; this.owned = owned;
        this.clock = clock; this.random = random; this.settleGuard = settleGuard; this.failure = failure;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!handled.add(event)) return;
        State state = states.get(player.getUniqueId());
        if (state != null) boundary(state);
        if (closed || TriggerEvents.secondary(event) || !alive(player)) return;
        LivingEntity attacker = attacker(event);
        // Check region ownership before reading a remote shooter's mutable state on Folia.
        if (attacker == null || !owned.test(attacker) || attacker.getUniqueId().equals(player.getUniqueId())) return;
        var sources = sources(player);
        if (sources.isEmpty()) return;
        if (state == null) {
            state = new State(player); states.put(player.getUniqueId(), state);
            State captured = state;
            state.cancel = watch.apply(player, () -> complete(captured));
        }
        state.pending.add(new Receipt(event, player.getHealth(), attacker, sources));
    }

    static LivingEntity attacker(EntityDamageEvent event) {
        return TriggerEvents.attacker(event);
    }

    private static void boundary(State state) {
        for (var receipt : state.pending) if (receipt.after == null) receipt.after = state.player.getHealth();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHeal(EntityRegainHealthEvent event) {
        State state = states.get(event.getEntity().getUniqueId());
        if (state != null) boundary(state);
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

    private void complete(State state) {
        if (closed || states.get(state.player.getUniqueId()) != state) return;
        boundary(state);
        var pending = new ArrayList<>(state.pending); state.pending.clear();
        Player player = state.player;
        try {
            for (var receipt : pending) {
                settleGuard.accept(receipt.event);
                if (!TriggerEvents.confirmedHealthLoss(receipt.event, receipt.before, receipt.after)) continue;
                for (var list : receipt.sources.values()) {
                    var ability = list.getFirst().mechanic.ability();
                    var key = PersistentCooldowns.key("reactive_effect", ability.id());
                    if (PersistentCooldowns.active(player, key, clock.getAsLong()) || ability.chance() <= 0) continue;
                    BooleanSupplier allowed = () -> !closed && states.get(player.getUniqueId()) == state && alive(player)
                        && owned.test(receipt.attacker) && player.getWorld().equals(receipt.attacker.getWorld())
                        && ability.targets().accepts(player, receipt.attacker) && list.stream().anyMatch(s -> s.bound.getAsBoolean());
                    if (!allowed.getAsBoolean() || !access.test(player, receipt.attacker) || !allowed.getAsBoolean()) continue;
                    if (ability.chance() < 1 && random.getAsDouble() >= ability.chance()) continue;
                    var effect = ability.effect();
                    if (allowed.getAsBoolean() && TriggerEvents.reaction(() -> apply.test(receipt.attacker,
                        new PotionEffect(effect.type(), effect.durationSeconds() * 20, effect.amplifier()))) && ability.cooldownSeconds() > 0) {
                        // Success is authoritative even if a synchronous callback unequips the source.
                        PersistentCooldowns.start(player, key, clock.getAsLong() + ability.cooldownSeconds() * 1000L);
                    }
                }
            }
        } catch (RuntimeException | LinkageError error) { failure.accept(error); }
        finally {
            if (states.remove(player.getUniqueId(), state) && state.cancel != null) state.cancel.run();
        }
    }

    private static boolean alive(Player player) { return player.isOnline() && player.isValid() && !player.isDead() && player.getHealth() > 0; }
    private void reset(Player player) {
        State state = states.remove(player.getUniqueId());
        if (state != null && state.cancel != null) state.cancel.run();
    }
    public void reload() { new ArrayList<>(states.values()).forEach(s -> reset(s.player)); }
    @Override public void close() { closed = true; reload(); }
    @EventHandler public void onQuit(PlayerQuitEvent event) { reset(event.getPlayer()); }
    @EventHandler public void onDeath(PlayerDeathEvent event) { reset(event.getEntity()); }
}
