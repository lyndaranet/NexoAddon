package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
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
import java.util.function.ToDoubleBiFunction;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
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

/** Deferred native-health confirmation, one wave roll per hit and ability, original equipment binding. */
public final class RetaliationPulseListener implements Listener, AutoCloseable {
    /** Nearest candidates examined per wave; bounds protection queries in crowded areas. */
    static final int MAX_SCANNED = 64;

    private record Source(RetaliationPulseMechanic mechanic, BooleanSupplier bound) {}
    private record Candidate(LivingEntity entity, double distance) {}
    private static final class Receipt {
        final EntityDamageEvent event;
        final double before;
        final Map<String, List<Source>> sources;
        Double after;
        Receipt(EntityDamageEvent event, double before, Map<String, List<Source>> sources) {
            this.event = event; this.before = before; this.sources = sources;
        }
    }
    private static final class State {
        final Player player;
        final List<Receipt> pending = new ArrayList<>();
        Runnable cancel;
        boolean running;
        State(Player player) { this.player = player; }
    }
    private final Map<UUID, State> states = new ConcurrentHashMap<>();
    private final Set<EntityDamageEvent> handled = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private final Function<ItemStack, String> ids;
    private final Function<String, RetaliationPulseMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final Function<ItemStack, Object> identity;
    private final BiFunction<Player, Runnable, Runnable> watch;
    private final BiPredicate<LivingEntity, PotionEffect> apply;
    private final BiPredicate<Player, LivingEntity> access;
    private final Predicate<LivingEntity> owned;
    private final BiFunction<Player, Double, Collection<LivingEntity>> nearby;
    private final ToDoubleBiFunction<Player, LivingEntity> distance;
    private final BiPredicate<Player, LivingEntity> sight;
    private final LongSupplier clock;
    private final DoubleSupplier random;
    private final Consumer<EntityDamageEvent> settleGuard;
    private final Consumer<Throwable> failure;
    private boolean closed;

    public RetaliationPulseListener(DamageGuardListener guard) {
        this(NexoItems::idFromItem, id -> {
            var m = NexoAddon.getInstance().getMechanics().get(id);
            return m == null ? null : m.getRetaliationPulseMechanic();
        }, ItemMechanics::memberships, CraftItemStack::unwrap, (player, action) -> {
            var task = NexoAddon.getInstance().getFoliaLib().getScheduler().runAtEntityTimer(player, action, 1L, 1L);
            return task::cancel;
        }, (target, effect) -> PotionApplications.apply(target, effect, EntityPotionEffectEvent.Cause.PLUGIN),
            TargetEffectAccess::mayAffect, Bukkit::isOwnedByCurrentRegion, RetaliationPulseListener::loadedNeighbours,
            (player, target) -> player.getLocation().distanceSquared(target.getLocation()), Player::hasLineOfSight,
            System::currentTimeMillis, () -> java.util.concurrent.ThreadLocalRandom.current().nextDouble(), guard::beforeReactions,
            error -> NexoAddon.getInstance().getLogger().warning("retaliation_pulse: action refused/failed: " + error));
    }

    RetaliationPulseListener(Function<ItemStack, String> ids, Function<String, RetaliationPulseMechanic> mechanics,
                             Function<String, Set<String>> memberships, Function<ItemStack, Object> identity,
                             BiFunction<Player, Runnable, Runnable> watch, BiPredicate<LivingEntity, PotionEffect> apply,
                             BiPredicate<Player, LivingEntity> access, Predicate<LivingEntity> owned,
                             BiFunction<Player, Double, Collection<LivingEntity>> nearby, ToDoubleBiFunction<Player, LivingEntity> distance,
                             BiPredicate<Player, LivingEntity> sight, LongSupplier clock, DoubleSupplier random,
                             Consumer<EntityDamageEvent> settleGuard, Consumer<Throwable> failure) {
        this.ids = ids; this.mechanics = mechanics; this.memberships = memberships; this.identity = identity;
        this.watch = watch; this.apply = apply; this.access = access; this.owned = owned;
        this.nearby = nearby; this.distance = distance; this.sight = sight;
        this.clock = clock; this.random = random; this.settleGuard = settleGuard; this.failure = failure;
    }

    /** Entities already present in loaded chunks inside the sphere; never loads a chunk. */
    static Collection<LivingEntity> loadedNeighbours(Player player, double radius) {
        var center = player.getLocation();
        double limit = radius * radius;
        List<LivingEntity> result = new ArrayList<>();
        for (LivingEntity entity : center.getWorld().getNearbyLivingEntities(center, radius)) {
            var at = entity.getLocation();
            if (at.isChunkLoaded() && at.distanceSquared(center) <= limit) result.add(entity);
        }
        return result;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!handled.add(event)) return;
        State state = states.get(player.getUniqueId());
        if (state != null) boundary(state);
        if (closed || TriggerEvents.secondary(event) || !alive(player)) return;
        var sources = sources(player, event.getCause());
        if (sources.isEmpty()) return;
        if (state == null) {
            state = new State(player); states.put(player.getUniqueId(), state);
            State captured = state;
            state.cancel = watch.apply(player, () -> complete(captured));
        }
        state.pending.add(new Receipt(event, player.getHealth(), sources));
    }

    private static void boundary(State state) {
        for (var receipt : state.pending) if (receipt.after == null) receipt.after = state.player.getHealth();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHeal(EntityRegainHealthEvent event) {
        State state = states.get(event.getEntity().getUniqueId());
        if (state != null) boundary(state);
    }

    private Map<String, List<Source>> sources(Player player, EntityDamageEvent.DamageCause cause) {
        var equipment = EquipmentSetEvaluator.snapshot(player, ids);
        Map<String, List<Source>> result = new LinkedHashMap<>();
        for (EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            String id = equipment.get(slot);
            var m = id == null ? null : mechanics.apply(id);
            if (m == null || !m.ability().causes().contains(cause)
                || !EquipmentConditions.matches(player, m.slot(), slot, m.limits(), m.sets(), equipment, memberships)) continue;
            var bound = EquipmentBinding.capture(player, slot, id, m.slot(), m.limits(), m.sets(), ids, identity, memberships, () -> mechanics.apply(id) == m);
            result.computeIfAbsent(m.ability().id(), ignored -> new ArrayList<>()).add(new Source(m, bound));
        }
        return result;
    }

    private void complete(State state) {
        if (closed || state.running || states.get(state.player.getUniqueId()) != state) return;
        state.running = true;
        boundary(state);
        var pending = new ArrayList<>(state.pending); state.pending.clear();
        Player player = state.player;
        try {
            for (var receipt : pending) {
                settleGuard.accept(receipt.event);
                if (!TriggerEvents.confirmedHealthLoss(receipt.event, receipt.before, receipt.after)) continue;
                for (var list : receipt.sources.values()) {
                    var ability = list.getFirst().mechanic.ability();
                    var key = PersistentCooldowns.key("retaliation_pulse", ability.id());
                    if (PersistentCooldowns.active(player, key, clock.getAsLong()) || ability.chance() <= 0) continue;
                    BooleanSupplier allowed = () -> !closed && states.get(player.getUniqueId()) == state && alive(player)
                        && list.stream().anyMatch(s -> s.bound.getAsBoolean());
                    if (!allowed.getAsBoolean()) continue;
                    if (ability.chance() < 1 && random.getAsDouble() >= ability.chance()) continue;
                    TriggerEvents.reaction(() -> { pulse(player, ability, key, allowed); return true; });
                }
            }
        } catch (RuntimeException | LinkageError error) { failure.accept(error); }
        finally {
            state.running = false;
            if (states.remove(player.getUniqueId(), state) && state.cancel != null) state.cancel.run();
        }
    }

    /** One wave: nearest eligible targets first, each target checked individually right before its effects. */
    private void pulse(Player player, RetaliationPulseMechanic.Ability ability, NamespacedKey key, BooleanSupplier allowed) {
        List<Candidate> candidates = new ArrayList<>();
        for (LivingEntity target : nearby.apply(player, ability.radius())) {
            // Check region ownership before reading a remote entity's mutable state on Folia.
            if (target == null || !owned.test(target) || !player.getWorld().equals(target.getWorld())) continue;
            if (target.getUniqueId().equals(player.getUniqueId()) || !ability.accepts(player, target)) continue;
            double d = distance.applyAsDouble(player, target);
            if (Double.isFinite(d) && d <= ability.radius() * ability.radius()) candidates.add(new Candidate(target, d));
        }
        candidates.sort(Comparator.comparingDouble(Candidate::distance).thenComparing(c -> c.entity().getUniqueId()));
        int attempted = 0, scanned = 0;
        boolean started = false;
        for (var candidate : candidates) {
            if (attempted >= ability.maxTargets() || ++scanned > MAX_SCANNED || !allowed.getAsBoolean()) break;
            LivingEntity target = candidate.entity();
            // Re-validate the live target: earlier effects/callbacks may have killed or moved it.
            if (!owned.test(target) || !ability.accepts(player, target) || !player.getWorld().equals(target.getWorld())) continue;
            if (ability.lineOfSight() && !sight.test(player, target)) continue;
            if (!access.test(player, target) || !allowed.getAsBoolean()) continue;
            attempted++;
            boolean applied = false;
            for (var effect : ability.effects()) {
                if (!allowed.getAsBoolean()) break;
                try { applied |= apply.test(target, new PotionEffect(effect.type(), effect.durationSeconds() * 20, effect.amplifier())); }
                catch (RuntimeException | LinkageError error) { failure.accept(error); }
            }
            // Success is authoritative even if a synchronous callback unequips the source; start it once, immediately.
            if (applied && !started) {
                started = true;
                if (ability.cooldownSeconds() > 0) PersistentCooldowns.start(player, key, clock.getAsLong() + ability.cooldownSeconds() * 1000L);
            }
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
