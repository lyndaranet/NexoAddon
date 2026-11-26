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
import java.util.function.ToDoubleBiFunction;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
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
 * Plant nach einem bestätigten Nahkampftreffer höchstens einen Zusatztreffer je Spieler und Fähigkeit. Der Treffer
 * läuft nach {@code delay_ticks} als gewöhnlicher Schaden (Rüstung/Schutz/Resistenz gelten erneut), nie vor dem Ende
 * der halben Unverwundbarkeit des Ziels (kein Zurücksetzen der Frames) und nur, solange Spieler, Ziel, Reichweite,
 * Ausrüstung und Schutz noch passen. Der Erfolgscooldown startet erst bei messbarem Gesundheitsverlust.
 */
public final class DoubleStrikeListener implements Listener, ConfirmedMeleeHits.Interest, AutoCloseable {
    /** Ist das Ziel nach der Fälligkeit noch in der Unverwundbarkeit, wird höchstens so viele Ticks gewartet. */
    static final int GRACE_TICKS = 20;

    @FunctionalInterface interface Strike { double apply(Player owner, LivingEntity target, double amount); }
    private record Source(DoubleStrikeMechanic mechanic, BooleanSupplier bound) {}
    private static final class Pending {
        final Player owner; final LivingEntity target; final List<Source> sources; final String key; final double base;
        int age; Runnable cancel;
        Pending(Player owner, LivingEntity target, List<Source> sources, String key, double base) {
            this.owner = owner; this.target = target; this.sources = sources; this.key = key; this.base = base;
        }
        DoubleStrikeMechanic.Ability ability() { return sources.getFirst().mechanic().ability(); }
    }

    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    private final Function<ItemStack, String> ids;
    private final Function<String, DoubleStrikeMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final Function<ItemStack, Object> identity;
    private final BiFunction<Player, Runnable, Runnable> watch;
    private final Predicate<LivingEntity> owned;
    private final BiPredicate<Player, LivingEntity> access;
    private final ToDoubleBiFunction<Player, LivingEntity> distance;
    private final Predicate<LivingEntity> vulnerable;
    private final Strike strike;
    private final LongSupplier clock;
    private final DoubleSupplier random;
    private final Consumer<Throwable> failure;
    private volatile boolean closed;

    public DoubleStrikeListener(ConfirmedMeleeHits hits) {
        this(NexoItems::idFromItem, id -> {
            var m = NexoAddon.getInstance().getMechanics().get(id); return m == null ? null : m.getDoubleStrikeMechanic();
        }, ItemMechanics::memberships, CraftItemStack::unwrap, (player, action) -> {
            var task = NexoAddon.getInstance().getFoliaLib().getScheduler().runAtEntityTimer(player, action, 1L, 1L);
            return task::cancel;
        }, Bukkit::isOwnedByCurrentRegion, TargetEffectAccess::mayAffect,
            (player, target) -> player.getLocation().distanceSquared(target.getLocation()),
            target -> target.getNoDamageTicks() <= target.getMaximumNoDamageTicks() / 2f, DoubleStrikeListener::hit,
            System::currentTimeMillis, () -> java.util.concurrent.ThreadLocalRandom.current().nextDouble(),
            error -> NexoAddon.getInstance().getLogger().warning("double_strike: " + error));
        hits.register(this);
    }

    DoubleStrikeListener(Function<ItemStack, String> ids, Function<String, DoubleStrikeMechanic> mechanics,
                         Function<String, Set<String>> memberships, Function<ItemStack, Object> identity,
                         BiFunction<Player, Runnable, Runnable> watch, Predicate<LivingEntity> owned,
                         BiPredicate<Player, LivingEntity> access, ToDoubleBiFunction<Player, LivingEntity> distance,
                         Predicate<LivingEntity> vulnerable, Strike strike, LongSupplier clock, DoubleSupplier random,
                         Consumer<Throwable> failure) {
        this.ids = ids; this.mechanics = mechanics; this.memberships = memberships; this.identity = identity;
        this.watch = watch; this.owned = owned; this.access = access; this.distance = distance;
        this.vulnerable = vulnerable; this.strike = strike; this.clock = clock; this.random = random; this.failure = failure;
    }

    /** A regular player attack event with the extra amount; the observed health loss is the confirmation. */
    static double hit(Player owner, LivingEntity target, double amount) {
        double before = target.getHealth();
        target.damage(amount, owner);
        double after = target.getHealth();
        return Math.max(0, before - Math.max(0, after));
    }

    private static String key(Player owner, String id) { return owner.getUniqueId() + ":" + id; }

    @Override public Object capture(Player player, LivingEntity target, EntityDamageEvent event) {
        if (closed || event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return null; // sweeps are no full strike
        var equipment = EquipmentSetEvaluator.snapshot(player, ids);
        Map<String, List<Source>> result = new LinkedHashMap<>();
        for (EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            String id = equipment.get(slot);
            var m = id == null ? null : mechanics.apply(id);
            if (m == null || pending.containsKey(key(player, m.ability().id()))
                || PersistentCooldowns.active(player, PersistentCooldowns.key("double_strike", m.ability().id()), clock.getAsLong())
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
            String key = key(owner, ability.id());
            if (closed || ability.chance() <= 0 || pending.containsKey(key) // one pending strike blocks further planning
                || PersistentCooldowns.active(owner, PersistentCooldowns.key("double_strike", ability.id()), clock.getAsLong())
                || ability.amount(hit.event().getDamage()) <= 0 || !ConfirmedMeleeHits.alive(owner)
                || list.stream().noneMatch(s -> s.bound().getAsBoolean())
                || !ability.targets().accepts(owner, target)) continue;
            if (ability.chance() < 1 && random.getAsDouble() >= ability.chance()) continue;
            Pending strike = new Pending(owner, target, list, key, hit.event().getDamage());
            if (pending.putIfAbsent(key, strike) != null) continue;
            try { strike.cancel = watch.apply(owner, () -> run(strike)); }
            catch (RuntimeException | LinkageError error) { pending.remove(key, strike); failure.accept(error); }
        }
    }

    private void run(Pending p) {
        if (closed || pending.get(p.key) != p) return;
        var ability = p.ability();
        if (++p.age < ability.delayTicks()) return;
        if (p.age < ability.delayTicks() + GRACE_TICKS && owned.test(p.target) && p.target.isValid() && !vulnerable.test(p.target)) return;
        finish(p);
        try {
            if (!valid(p)) return;
            double amount = ability.amount(p.base);
            double[] lost = {0};
            TriggerEvents.reaction(() -> { lost[0] = strike.apply(p.owner, p.target, amount); return true; });
            if (Double.isFinite(lost[0]) && lost[0] > 0 && ability.cooldownSeconds() > 0)
                PersistentCooldowns.start(p.owner, PersistentCooldowns.key("double_strike", ability.id()), clock.getAsLong() + ability.cooldownSeconds() * 1000L);
        } catch (RuntimeException | LinkageError error) { failure.accept(error); }
    }

    /** Everything is re-checked right before the single execution; a lost target or right is a silent skip. */
    private boolean valid(Pending p) {
        var ability = p.ability(); Player owner = p.owner; LivingEntity target = p.target;
        if (!ConfirmedMeleeHits.alive(owner) || p.sources.stream().noneMatch(s -> s.bound().getAsBoolean())
            || !target.isValid() || !owned.test(target) || target.isDead() || target.getHealth() <= 0
            || owner.getWorld() != target.getWorld() || !p.sources.getFirst().mechanic().limits().isAllowed(target.getWorld())
            || !ability.targets().accepts(owner, target) || !vulnerable.test(target)) return false;
        double reach = distance.applyAsDouble(owner, target);
        return Double.isFinite(reach) && reach <= ability.range() * ability.range() && access.test(owner, target);
    }

    private void finish(Pending p) {
        if (pending.remove(p.key, p) && p.cancel != null) p.cancel.run();
    }

    private void discard(Predicate<Pending> filter) {
        for (Pending p : new ArrayList<>(pending.values())) if (filter.test(p)) finish(p);
    }
    private void forget(UUID entity) { discard(p -> p.owner.getUniqueId().equals(entity) || p.target.getUniqueId().equals(entity)); }
    @EventHandler public void onQuit(PlayerQuitEvent event) { forget(event.getPlayer().getUniqueId()); }
    @EventHandler public void onWorld(PlayerChangedWorldEvent event) { forget(event.getPlayer().getUniqueId()); }
    @EventHandler public void onRemove(com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent event) { forget(event.getEntity().getUniqueId()); }
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        discard(p -> p.owner.getUniqueId().equals(event.getEntity().getUniqueId()) || p.target.getUniqueId().equals(event.getEntity().getUniqueId()));
    }

    public void reload() { discard(p -> true); }
    @Override public void close() { closed = true; reload(); }
}
