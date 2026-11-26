package zone.vao.nexoAddon.items.mechanics;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import com.nexomc.nexo.api.NexoItems;
import io.papermc.paper.event.entity.EntityEquipmentChangedEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;
import zone.vao.nexoAddon.utils.TargetEffectAccess;

/** Paper combat receipts and launch-time provenance. Never infer a weapon from the inventory at impact. */
public final class HitComboListener implements Listener, AutoCloseable {
    private static final long PROJECTILE_LIFETIME = 60_000;
    private static final class Source {
        final HitComboMechanic mechanic;
        final EquipmentSlot slot;
        final BooleanSupplier binding;
        boolean valid = true;
        Source(HitComboMechanic mechanic, EquipmentSlot slot, BooleanSupplier binding) {
            this.mechanic = mechanic; this.slot = slot; this.binding = binding;
        }
        boolean bound() { return valid && (valid = binding.getAsBoolean()); }
    }
    private static final class Combo {
        final LivingEntity target;
        final List<Source> sources;
        int hits;
        long last;
        Combo(LivingEntity target, List<Source> sources) { this.target = target; this.sources = sources; }
        HitComboMechanic.Ability ability() { return sources.getFirst().mechanic.ability(); }
    }
    private static final class State {
        final Player player;
        final Map<String, Map<UUID, Combo>> combos = new LinkedHashMap<>();
        int pending;
        Runnable cancel;
        State(Player player) { this.player = player; }
    }
    private record Shot(Projectile projectile, State owner, List<Source> sources, long expires, Cancellable launch) {}
    private static final class Receipt {
        final EntityDamageEvent event;
        final State owner;
        final Map<String, List<Source>> sources;
        final double before;
        final long time;
        final long order;
        Double after;
        Receipt(EntityDamageEvent event, State owner, Map<String, List<Source>> sources, double before, long time, long order) {
            this.event = event; this.owner = owner; this.sources = sources; this.before = before; this.time = time; this.order = order;
        }
    }
    private static final class Window {
        final LivingEntity target;
        final List<Receipt> receipts = new ArrayList<>();
        Runnable cancel;
        Window(LivingEntity target) { this.target = target; }
    }
    private final Map<UUID, State> states = new ConcurrentHashMap<>();
    private final Map<UUID, Shot> shots = new ConcurrentHashMap<>();
    private final Map<UUID, Window> windows = new ConcurrentHashMap<>();
    private record Bonus(HitComboMechanic.NextHit hit, CombatTargets targets, long expires) {}
    private final Map<UUID, Bonus> bonuses = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();
    private final Set<EntityDamageEvent> handled = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private final Function<ItemStack, String> ids;
    private final Function<String, HitComboMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final Function<ItemStack, Object> identity;
    private final BiFunction<LivingEntity, Runnable, Runnable> watch;
    private final Predicate<LivingEntity> owned;
    private final BiPredicate<Player, LivingEntity> access;
    private final BiPredicate<LivingEntity, PotionEffect> apply;
    private final LongSupplier clock;
    private final Consumer<EntityDamageEvent> settleGuard;
    private final Consumer<Throwable> failure;
    private volatile boolean closed;

    public HitComboListener(DamageGuardListener guard) {
        this(NexoItems::idFromItem, id -> {
            var m = NexoAddon.getInstance().getMechanics().get(id);
            return m == null ? null : m.getHitComboMechanic();
        }, ItemMechanics::memberships, CraftItemStack::unwrap, (entity, action) -> {
            var task = NexoAddon.getInstance().getFoliaLib().getScheduler().runAtEntityTimer(entity, action, 1L, 1L);
            return task::cancel;
        }, Bukkit::isOwnedByCurrentRegion, TargetEffectAccess::mayAffect,
            (target, effect) -> PotionApplications.apply(target, effect, EntityPotionEffectEvent.Cause.PLUGIN),
            System::currentTimeMillis, guard::beforeReactions,
            error -> NexoAddon.getInstance().getLogger().warning("hit_combo: " + error));
    }
    HitComboListener(Function<ItemStack, String> ids, Function<String, HitComboMechanic> mechanics,
                     Function<String, Set<String>> memberships, Function<ItemStack, Object> identity,
                     BiFunction<LivingEntity, Runnable, Runnable> watch, Predicate<LivingEntity> owned,
                     BiPredicate<Player, LivingEntity> access, BiPredicate<LivingEntity, PotionEffect> apply,
                     LongSupplier clock, Consumer<EntityDamageEvent> settleGuard, Consumer<Throwable> failure) {
        this.ids = ids; this.mechanics = mechanics; this.memberships = memberships; this.identity = identity;
        this.watch = watch; this.owned = owned; this.access = access; this.apply = apply;
        this.clock = clock; this.settleGuard = settleGuard; this.failure = failure;
    }
    private State state(Player player) {
        State state = states.get(player.getUniqueId());
        if (state != null) return state;
        state = new State(player); states.put(player.getUniqueId(), state);
        State captured = state;
        try { state.cancel = watch.apply(player, () -> tick(captured)); }
        catch (RuntimeException | LinkageError error) { reset(state); throw error; }
        return state;
    }
    private boolean active(State state) { return !closed && states.get(state.player.getUniqueId()) == state && alive(state.player); }
    private static boolean alive(Player player) { return player.isOnline() && player.isValid() && !player.isDead() && player.getHealth() > 0; }

    private Map<String, List<Source>> sources(Player player, boolean projectile, EquipmentSlot physical, ItemStack launching) {
        var equipment = EquipmentSetEvaluator.snapshot(player, ids);
        Map<String, List<Source>> result = new LinkedHashMap<>();
        for (EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            if (projectile && (slot != physical || launching == null || !Objects.equals(ids.apply(launching), equipment.get(slot))
                || identity.apply(launching) != identity.apply(player.getInventory().getItem(slot)))) continue;
            String id = equipment.get(slot); var m = id == null ? null : mechanics.apply(id);
            if (m == null || (projectile ? !m.ability().projectiles() : !m.ability().melee())
                || PersistentCooldowns.active(player, PersistentCooldowns.key("hit_combo", m.ability().id()), clock.getAsLong())
                || !EquipmentConditions.matches(player, m.slot(), slot, m.limits(), m.sets(), equipment, memberships)) continue;
            var binding = EquipmentBinding.capture(player, slot, id, m.slot(), m.limits(), m.sets(), ids, identity, memberships, () -> mechanics.apply(id) == m);
            result.computeIfAbsent(m.ability().id(), ignored -> new ArrayList<>()).add(new Source(m, slot, binding));
        }
        return result;
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBow(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player player && event.getProjectile() instanceof Projectile projectile)
            launch(player, projectile, event.getBow(), event.getHand(), event);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onThrow(PlayerLaunchProjectileEvent event) {
        // This event supplies the actual used stack, unlike a generic ProjectileLaunchEvent.
        ItemStack item = event.getItemStack();
        EquipmentSlot hand = null;
        for (EquipmentSlot slot : List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND)) {
            ItemStack held = event.getPlayer().getInventory().getItem(slot);
            if (held != null && item != null && identity.apply(held) == identity.apply(item)) { hand = slot; break; }
        }
        if (hand != null) launch(event.getPlayer(), event.getProjectile(), item, hand, event);
    }
    private void launch(Player player, Projectile projectile, ItemStack item, EquipmentSlot hand, Cancellable event) {
        if (closed || TriggerEvents.reacting() || !owned.test(player) || !alive(player)) return;
        var sources = sources(player, true, hand, item);
        if (sources.isEmpty()) return;
        State state = state(player);
        shots.put(projectile.getUniqueId(), new Shot(projectile, state, sources.values().iterator().next(), clock.getAsLong() + PROJECTILE_LIFETIME, event));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof LivingEntity target) || !handled.add(event)) return;
        Window window = windows.get(target.getUniqueId());
        if (window != null) boundary(window);
        if (closed || TriggerEvents.secondary(event) || !(TriggerEvents.attacker(event) instanceof Player player)
            || !owned.test(player) || !alive(player) || player.getUniqueId().equals(target.getUniqueId())) return;
        Map<String, List<Source>> sources;
        if (event.getCause() == EntityDamageEvent.DamageCause.PROJECTILE && event instanceof EntityDamageByEntityEvent hit) {
            Shot shot = shots.get(hit.getDamager().getUniqueId());
            if (shot == null || shot.launch.isCancelled() || shot.expires < clock.getAsLong()
                || shot.owner.player != player || !active(shot.owner) || !bound(shot.sources)) return;
            var ability = shot.sources.getFirst().mechanic.ability();
            if (PersistentCooldowns.active(player, PersistentCooldowns.key("hit_combo", ability.id()), clock.getAsLong())) return;
            sources = Map.of(ability.id(), shot.sources);
        } else sources = sources(player, false, null, null);
        if (sources.isEmpty()) return;
        State state = state(player);
        if (window == null) { window = new Window(target); windows.put(target.getUniqueId(), window); }
        window.receipts.add(new Receipt(event, state, sources, target.getHealth(), clock.getAsLong(), sequence.getAndIncrement())); state.pending++;
        if (window.cancel == null) {
            Window captured = window;
            try { window.cancel = watch.apply(target, () -> complete(captured)); }
            catch (RuntimeException | LinkageError error) { discard(window); failure.accept(error); }
        }
    }
    private static void boundary(Window window) {
        for (var receipt : window.receipts) if (receipt.after == null) receipt.after = window.target.getHealth();
    }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onHeal(EntityRegainHealthEvent event) {
        Window window = windows.get(event.getEntity().getUniqueId()); if (window != null) boundary(window);
    }
    private void complete(Window window) {
        if (windows.get(window.target.getUniqueId()) != window) return;
        record Ready(LivingEntity target, Receipt receipt) {}
        List<Ready> ready = new ArrayList<>();
        // Snapshot all local health boundaries before actions. Map iteration/scheduler order must not
        // reorder A,A,B,A into a three-hit combo on A when all four hits occur within one tick.
        for (var local : new ArrayList<>(windows.values())) {
            if (!owned.test(local.target) || !windows.remove(local.target.getUniqueId(), local)) continue;
            boundary(local);
            local.receipts.forEach(receipt -> ready.add(new Ready(local.target, receipt)));
            if (local.cancel != null) local.cancel.run();
        }
        ready.sort(Comparator.comparingLong(entry -> entry.receipt.order));
        for (var entry : ready) {
            Receipt receipt = entry.receipt;
            try {
                settleGuard.accept(receipt.event);
                if (active(receipt.owner) && TriggerEvents.confirmedHealthLoss(receipt.event, receipt.before, receipt.after))
                    for (var list : receipt.sources.values()) count(receipt.owner, entry.target, list, receipt.time);
            } catch (RuntimeException | LinkageError error) { failure.accept(error); }
            finally { receipt.owner.pending--; }
        }
    }
    private static boolean bound(List<Source> sources) {
        boolean any = false;
        for (Source source : sources) any |= source.bound(); // latch every lost alternative, even if another still matches
        return any;
    }
    private boolean eligible(State state, LivingEntity target, List<Source> sources) {
        return active(state) && owned.test(target) && state.player.getWorld().equals(target.getWorld())
            && sources.getFirst().mechanic.ability().targets().accepts(state.player, target) && bound(sources);
    }
    private void count(State state, LivingEntity target, List<Source> sources, long time) {
        var ability = sources.getFirst().mechanic.ability();
        var key = PersistentCooldowns.key("hit_combo", ability.id());
        if (PersistentCooldowns.active(state.player, key, clock.getAsLong())) { state.combos.remove(ability.id()); return; }
        if (!eligible(state, target, sources) || !access.test(state.player, target) || !eligible(state, target, sources)) return;
        var targets = state.combos.computeIfAbsent(ability.id(), ignored -> new LinkedHashMap<>());
        if (ability.resetOnTargetChange() && !targets.containsKey(target.getUniqueId())) targets.clear();
        Combo combo = targets.get(target.getUniqueId());
        if (combo == null || time - combo.last > ability.maxIntervalSeconds() * 1000L || !bound(combo.sources)) {
            combo = new Combo(target, sources); targets.put(target.getUniqueId(), combo);
        }
        combo.last = time;
        if (++combo.hits < ability.hits()) return;
        // Reset before calling plugins, even if the action fails or invalidates this session.
        targets.remove(target.getUniqueId());
        BooleanSupplier allowed = () -> eligible(state, target, sources) && access.test(state.player, target) && eligible(state, target, sources);
        boolean success;
        if (ability.action().effects().isEmpty()) success = allowed.getAsBoolean();
        else if (ability.action().self()) {
            success = EquippedActions.execute(state.player, ability.action().effects(), null, null, "hit_combo:" + ability.id(),
                allowed, (p, e) -> apply.test(p, e), failure);
        } else success = TriggerEvents.reaction(() -> {
            boolean applied = false;
            for (var effect : ability.action().effects()) {
                if (!allowed.getAsBoolean()) break;
                try { applied |= apply.test(target, new PotionEffect(effect.type(), effect.durationSeconds() * 20, effect.amplifier())); }
                catch (RuntimeException | LinkageError error) { failure.accept(error); }
            }
            return applied;
        });
        if (success && ability.action().nextHit() != null) arm(state.player, ability);
        if (success && ability.cooldownSeconds() > 0) {
            PersistentCooldowns.start(state.player, key, clock.getAsLong() + ability.cooldownSeconds() * 1000L);
            state.combos.remove(ability.id()); // also discard independent targets during the shared cooldown
        }
    }
    /** One bonus per player; the stronger factor wins, equal factors refresh the window. */
    private void arm(Player player, HitComboMechanic.Ability ability) {
        var hit = ability.action().nextHit();
        long now = clock.getAsLong();
        var fresh = new Bonus(hit, ability.targets(), now + hit.windowSeconds() * 1000L);
        bonuses.merge(player.getUniqueId(), fresh, (old, add) ->
            old.expires < now || add.hit.factor() >= old.hit.factor() ? add : old);
    }
    /** Runs after protection plugins (HIGH): the multiplier scales the raw base, like event_trigger.damage_modifier. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBonusDamage(EntityDamageEvent event) {
        if (closed || bonuses.isEmpty() || TriggerEvents.secondary(event) || !(event.getEntity() instanceof LivingEntity target)
            || !(TriggerEvents.attacker(event) instanceof Player player)) return;
        UUID id = player.getUniqueId();
        Bonus bonus = bonuses.get(id);
        if (bonus == null) return;
        if (clock.getAsLong() > bonus.expires) { bonuses.remove(id, bonus); return; }
        boolean projectile = event.getCause() == EntityDamageEvent.DamageCause.PROJECTILE;
        if (projectile ? !bonus.hit.projectiles() : !bonus.hit.melee()) return;
        if (!owned.test(player) || !alive(player) || id.equals(target.getUniqueId()) || !bonus.targets.accepts(player, target)) return;
        if (bonuses.remove(id, bonus)) event.setDamage(event.getDamage() * bonus.hit.factor());
    }
    private void tick(State state) {
        if (!active(state)) { reset(state); return; }
        try {
            // Paper owns both entities; resolve receipts before pruning timeout/idle state.
            for (var window : new ArrayList<>(windows.values()))
                if (owned.test(window.target) && window.receipts.stream().anyMatch(r -> r.owner == state)) complete(window);
            long now = clock.getAsLong();
            prune(state, now);
            shots.values().removeIf(shot -> shot.owner == state && (shot.launch.isCancelled() || now > shot.expires
                || !shot.projectile.isValid() || !bound(shot.sources)));
            if (state.pending == 0 && state.combos.isEmpty() && shots.values().stream().noneMatch(shot -> shot.owner == state)) reset(state);
        } catch (RuntimeException | LinkageError error) { reset(state); failure.accept(error); }
    }
    private void prune(State state, long now) {
        state.combos.values().forEach(targets -> targets.values().removeIf(combo -> now - combo.last > combo.ability().maxIntervalSeconds() * 1000L
            || !eligible(state, combo.target, combo.sources)));
        state.combos.values().removeIf(Map::isEmpty);
    }
    private void discard(Window window) {
        if (!windows.remove(window.target.getUniqueId(), window)) return;
        window.receipts.forEach(r -> r.owner.pending--);
        if (window.cancel != null) window.cancel.run();
    }
    private void reset(State state) {
        if (!states.remove(state.player.getUniqueId(), state)) return;
        state.combos.clear(); shots.values().removeIf(shot -> shot.owner == state);
        for (var window : new ArrayList<>(windows.values())) {
            window.receipts.removeIf(r -> r.owner == state);
            if (window.receipts.isEmpty()) discard(window);
        }
        if (state.cancel != null) state.cancel.run();
    }
    public void reload() {
        new ArrayList<>(windows.values()).forEach(this::discard);
        new ArrayList<>(states.values()).forEach(this::reset);
        shots.clear(); bonuses.clear();
    }
    @Override public void close() { closed = true; reload(); }
    @EventHandler public void onQuit(PlayerQuitEvent event) { bonuses.remove(event.getPlayer().getUniqueId()); State state = states.get(event.getPlayer().getUniqueId()); if (state != null) reset(state); }
    @EventHandler(priority = EventPriority.MONITOR) public void onDeath(EntityDeathEvent event) { remove(event.getEntity().getUniqueId()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onProjectileHit(ProjectileHitEvent event) {
        // Entity hits may still deal damage after this event, and piercing arrows may continue.
        if (event.getHitBlock() != null) shots.remove(event.getEntity().getUniqueId());
    }
    @EventHandler public void onRemove(com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent event) { remove(event.getEntity().getUniqueId()); }
    private void remove(UUID id) {
        shots.remove(id); bonuses.remove(id);
        Window window = windows.get(id); if (window != null) discard(window);
        State owner = states.get(id); if (owner != null) reset(owner);
        states.values().forEach(state -> state.combos.values().forEach(targets -> targets.remove(id)));
    }
    @EventHandler public void onEquipment(EntityEquipmentChangedEvent event) {
        State state = states.get(event.getEntity().getUniqueId());
        if (state == null || !active(state)) return;
        prune(state, clock.getAsLong());
        shots.values().stream().filter(shot -> shot.owner == state).forEach(shot -> shot.sources.forEach(Source::bound));
        windows.values().forEach(window -> window.receipts.stream().filter(r -> r.owner == state)
            .forEach(r -> r.sources.values().forEach(list -> list.forEach(Source::bound))));
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onHeld(PlayerItemHeldEvent event) {
        invalidateHands(event.getPlayer(), Set.of(EquipmentSlot.HAND));
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onSwap(PlayerSwapHandItemsEvent event) {
        invalidateHands(event.getPlayer(), Set.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND));
    }
    private void invalidateHands(Player player, Set<EquipmentSlot> slots) {
        State state = states.get(player.getUniqueId()); if (state == null) return;
        Consumer<Source> invalidate = source -> { if (slots.contains(source.slot)) source.valid = false; };
        state.combos.values().forEach(targets -> targets.values().forEach(combo -> combo.sources.forEach(invalidate)));
        shots.values().stream().filter(shot -> shot.owner == state).forEach(shot -> shot.sources.forEach(invalidate));
        windows.values().forEach(window -> window.receipts.stream().filter(r -> r.owner == state).forEach(r -> r.sources.values().forEach(list -> list.forEach(invalidate))));
        prune(state, clock.getAsLong());
    }
}
