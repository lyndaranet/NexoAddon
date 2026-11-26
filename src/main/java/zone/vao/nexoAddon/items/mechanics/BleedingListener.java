package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;
import zone.vao.nexoAddon.utils.TargetEffectAccess;

/**
 * Ein Blutungszustand je (Ziel, Fähigkeit-ID): erneute Anwendung frischt nur die Laufzeit auf;
 * Budget, Takt und erster Verursacher bleiben erhalten. Jeder Takt läuft als echter Schaden innerhalb der Reaktionssperre,
 * mit erneuter Ziel-, Schutz- und Besitzerprüfung. Takte zählen Server-Ticks, es gibt nie nachgeholte Salven.
 * Zustände werden nicht persistiert und enden bei Tod, Entladen, Logout, Weltwechsel, Reload und Disable.
 */
public final class BleedingListener implements Listener, ConfirmedMeleeHits.Interest, AutoCloseable {
    /** Harte Grenzen gegen Mobfarmen: Zustände je Ziel (verschiedene Fähigkeiten) und beobachtete Ziele insgesamt. */
    static final int MAX_PER_TARGET = 4, MAX_TARGETS = 512;

    @FunctionalInterface interface Damage { double apply(Player owner, LivingEntity target, double amount); }
    private record Source(BleedingMechanic mechanic, BooleanSupplier bound) {}
    private static final class Bleed {
        final Player owner; final Object session; final BleedingMechanic mechanic;
        int remaining, sinceDamage; double budget;
        Bleed(Player owner, Object session, BleedingMechanic mechanic) {
            this.owner = owner; this.session = session; this.mechanic = mechanic;
            budget = mechanic.ability().budget(); refresh();
        }
        /** Refresh time only: repeated hits, including another attacker's, cannot replenish the damage budget. */
        void refresh() { remaining = mechanic.ability().durationSeconds() * 20; }
    }
    private static final class Pool {
        final LivingEntity target; final Map<String, Bleed> bleeds = new LinkedHashMap<>(); Runnable cancel;
        Pool(LivingEntity target) { this.target = target; }
    }

    private final Map<UUID, Pool> pools = new ConcurrentHashMap<>();
    private final Map<UUID, Object> sessions = new ConcurrentHashMap<>();
    private final Function<ItemStack, String> ids;
    private final Function<String, BleedingMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final Function<ItemStack, Object> identity;
    private final BiFunction<LivingEntity, Runnable, Runnable> watch;
    private final Predicate<LivingEntity> owned;
    private final BiPredicate<Player, LivingEntity> access;
    private final Damage damage;
    private final LongSupplier clock;
    private final DoubleSupplier random;
    private final Consumer<Throwable> failure;
    private volatile boolean closed;

    public BleedingListener(ConfirmedMeleeHits hits) {
        this(NexoItems::idFromItem, id -> {
            var m = NexoAddon.getInstance().getMechanics().get(id); return m == null ? null : m.getBleedingMechanic();
        }, ItemMechanics::memberships, CraftItemStack::unwrap, (entity, action) -> {
            var task = NexoAddon.getInstance().getFoliaLib().getScheduler().runAtEntityTimer(entity, action, 1L, 1L);
            return task::cancel;
        }, Bukkit::isOwnedByCurrentRegion, TargetEffectAccess::mayAffect, BleedingListener::hurt, System::currentTimeMillis,
            () -> java.util.concurrent.ThreadLocalRandom.current().nextDouble(),
            error -> NexoAddon.getInstance().getLogger().warning("bleeding: " + error));
        hits.register(this);
    }

    BleedingListener(Function<ItemStack, String> ids, Function<String, BleedingMechanic> mechanics,
                     Function<String, Set<String>> memberships, Function<ItemStack, Object> identity,
                     BiFunction<LivingEntity, Runnable, Runnable> watch, Predicate<LivingEntity> owned,
                     BiPredicate<Player, LivingEntity> access, Damage damage, LongSupplier clock, DoubleSupplier random,
                     Consumer<Throwable> failure) {
        this.ids = ids; this.mechanics = mechanics; this.memberships = memberships; this.identity = identity;
        this.watch = watch; this.owned = owned; this.access = access; this.damage = damage; this.clock = clock;
        this.random = random; this.failure = failure;
    }

    /** Regular damage flow, attributed to the owner; MAGIC carries no melee attack cause. */
    static double hurt(Player owner, LivingEntity target, double amount) {
        double before = target.getHealth();
        target.damage(amount, DamageSource.builder(DamageType.MAGIC).withDirectEntity(owner).withCausingEntity(owner).build());
        double after = target.getHealth();
        return Math.max(0, before - Math.max(0, after));
    }

    // ------------------------------------------------------------ Erfassung

    @Override public Object capture(Player player, LivingEntity target, org.bukkit.event.entity.EntityDamageEvent event) {
        if (closed) return null;
        var equipment = EquipmentSetEvaluator.snapshot(player, ids);
        Map<String, List<Source>> result = new LinkedHashMap<>();
        for (EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            String id = equipment.get(slot);
            var m = id == null ? null : mechanics.apply(id);
            if (m == null || PersistentCooldowns.active(player, PersistentCooldowns.key("bleeding", m.ability().id()), clock.getAsLong())
                || !EquipmentConditions.matches(player, m.slot(), slot, m.limits(), m.sets(), equipment, memberships)) continue;
            var bound = EquipmentBinding.capture(player, slot, id, m.slot(), m.limits(), m.sets(), ids, identity, memberships, () -> mechanics.apply(id) == m);
            result.computeIfAbsent(m.ability().id(), ignored -> new ArrayList<>()).add(new Source(m, bound));
        }
        return result.isEmpty() ? null : result;
    }

    @SuppressWarnings("unchecked")
    @Override public void confirmed(Object captured, ConfirmedMeleeHits.Hit hit) {
        Player owner = hit.attacker(); LivingEntity target = hit.target();
        if (closed || !owned.test(owner) || !owned.test(target)) return;
        for (List<Source> list : ((Map<String, List<Source>>) captured).values()) {
            var ability = list.getFirst().mechanic().ability();
            var key = PersistentCooldowns.key("bleeding", ability.id());
            if (ability.chance() <= 0 || PersistentCooldowns.active(owner, key, clock.getAsLong())
                || !ConfirmedMeleeHits.alive(owner) || list.stream().noneMatch(s -> s.bound().getAsBoolean())
                || !ability.targets().accepts(owner, target) || !access.test(owner, target)) continue;
            if (ability.chance() < 1 && random.getAsDouble() >= ability.chance()) continue;
            if (!apply(owner, target, list.getFirst().mechanic())) continue;
            if (ability.cooldownSeconds() > 0) PersistentCooldowns.start(owner, key, clock.getAsLong() + ability.cooldownSeconds() * 1000L);
        }
    }

    /** Refresh the runtime of an existing state (owner, budget and attribution stay); otherwise start a new one. */
    private boolean apply(Player owner, LivingEntity target, BleedingMechanic mechanic) {
        if (closed) return false;
        Pool pool = pools.get(target.getUniqueId());
        String id = mechanic.ability().id();
        Bleed existing = pool == null ? null : pool.bleeds.get(id);
        if (existing != null) { existing.refresh(); return true; }
        if (pool == null) {
            if (pools.size() >= MAX_TARGETS) return false;
            pool = new Pool(target); pools.put(target.getUniqueId(), pool);
            Pool captured = pool;
            try { pool.cancel = watch.apply(target, () -> tick(captured)); }
            catch (RuntimeException | LinkageError error) { pools.remove(target.getUniqueId(), pool); failure.accept(error); return false; }
        }
        if (pool.bleeds.size() >= MAX_PER_TARGET) return false;
        pool.bleeds.put(id, new Bleed(owner, sessions.computeIfAbsent(owner.getUniqueId(), ignored -> new Object()), mechanic));
        return true;
    }

    // ---------------------------------------------------------------- Takt

    private void tick(Pool pool) {
        LivingEntity target = pool.target;
        if (closed || pools.get(target.getUniqueId()) != pool) return;
        if (!owned.test(target)) return; // region handover: wait, never read foreign state
        if (!target.isValid() || target.isDead() || target.getHealth() <= 0) { end(pool); return; }
        for (var entry : new ArrayList<>(pool.bleeds.entrySet())) {
            Bleed bleed = entry.getValue(); var ability = bleed.mechanic.ability(); Player owner = bleed.owner;
            if (pool.bleeds.get(entry.getKey()) != bleed) continue;
            if (!owned.test(owner) || !ConfirmedMeleeHits.alive(owner) || sessions.get(owner.getUniqueId()) != bleed.session
                || owner.getWorld() != target.getWorld() || !bleed.mechanic.limits().isAllowed(target.getWorld())
                || !ability.targets().accepts(owner, target)) { pool.bleeds.remove(entry.getKey(), bleed); continue; }
            bleed.remaining--;
            if (++bleed.sinceDamage >= ability.intervalTicks()) {
                bleed.sinceDamage = 0;
                if (!access.test(owner, target)) { pool.bleeds.remove(entry.getKey(), bleed); continue; } // protection change ends it
                double amount = Math.min(ability.damage(), bleed.budget);
                double[] lost = {0};
                try { TriggerEvents.reaction(() -> { lost[0] = damage.apply(owner, target, amount); return true; }); }
                catch (RuntimeException | LinkageError error) { failure.accept(error); pool.bleeds.remove(entry.getKey(), bleed); continue; }
                if (Double.isFinite(lost[0]) && lost[0] > 0) bleed.budget -= lost[0];
                if (!target.isValid() || target.isDead() || target.getHealth() <= 0) { end(pool); return; }
            }
            if (bleed.remaining <= 0 || bleed.budget <= 1e-9) pool.bleeds.remove(entry.getKey(), bleed);
        }
        if (pool.bleeds.isEmpty()) end(pool);
    }

    private void end(Pool pool) {
        if (pools.remove(pool.target.getUniqueId(), pool) && pool.cancel != null) pool.cancel.run();
        if (owned.test(pool.target)) pool.bleeds.clear();
    }

    // ------------------------------------------------------------ Lebenszyklus

    private void forgetOwner(Player owner) {
        sessions.remove(owner.getUniqueId());
        for (Pool pool : new ArrayList<>(pools.values())) {
            if (!owned.test(pool.target)) continue; // foreign target drops the invalid session on its own next tick
            pool.bleeds.values().removeIf(b -> b.owner == owner || b.owner.getUniqueId().equals(owner.getUniqueId()));
            if (pool.bleeds.isEmpty()) end(pool);
        }
    }
    private void forgetTarget(LivingEntity target) {
        Pool pool = pools.get(target.getUniqueId()); if (pool != null) end(pool);
    }
    @EventHandler public void onQuit(PlayerQuitEvent event) { forgetOwner(event.getPlayer()); forgetTarget(event.getPlayer()); }
    @EventHandler public void onWorld(PlayerChangedWorldEvent event) { forgetOwner(event.getPlayer()); forgetTarget(event.getPlayer()); }
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        forgetTarget(event.getEntity());
        if (event.getEntity() instanceof Player player) forgetOwner(player);
    }
    @EventHandler public void onRemove(com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent event) {
        if (event.getEntity() instanceof LivingEntity living) forgetTarget(living);
    }

    /** Reload discards all states: ability definitions may have changed. */
    public void reload() {
        new ArrayList<>(pools.values()).forEach(this::end);
        sessions.clear();
    }
    @Override public void close() { closed = true; reload(); }
}
