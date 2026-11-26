package zone.vao.nexoAddon.items.mechanics;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import com.nexomc.nexo.api.NexoItems;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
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
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;
import zone.vao.nexoAddon.utils.TargetEffectAccess;

/** Paper: exclusive health observations; heal only after dispatch, never from predicted event damage. */
public class LifeStealListener implements Listener, AutoCloseable {
    static final NamespacedKey COOLDOWN = PersistentCooldowns.key("lifesteal", "healing");
    @FunctionalInterface interface Heal { double apply(Player owner, double requested, double budget, BooleanSupplier allowed); }
    private static final class Source {
        final Player owner; final String id; final LifeSteal config; final BooleanSupplier binding; final Object session;
        boolean valid = true;
        Source(Player owner, String id, LifeSteal config, BooleanSupplier binding, Object session) {
            this.owner = owner; this.id = id; this.config = config; this.binding = binding; this.session = session;
        }
        boolean bound() { return valid && (valid = binding.getAsBoolean()); }
    }
    private static final class Receipt {
        final EntityDamageEvent event; final LivingEntity target; final Source source;
        double loss; long order;
        Receipt(EntityDamageEvent event, LivingEntity target, Source source) { this.event = event; this.target = target; this.source = source; }
    }
    private static final class Ledger {
        final LivingEntity target; final Map<EntityDamageEvent, Receipt> entries = new IdentityHashMap<>();
        double health; Receipt owner;
        Ledger(LivingEntity target) { this.target = target; health = target.getHealth(); }
        void sample() {
            double current = target.getHealth();
            if (owner != null && Double.isFinite(health) && Double.isFinite(current) && health > current)
                owner.loss += health - Math.max(0, current);
            health = current;
        }
    }
    private record Shot(Projectile projectile, Source source, Cancellable launch, long until) {}
    private final Map<UUID, Ledger> ledgers = new HashMap<>();
    private final Map<UUID, Shot> shots = new HashMap<>();
    private final Map<UUID, Object> sessions = new HashMap<>();
    private final Set<EntityDamageEvent> begun = Collections.newSetFromMap(new WeakHashMap<>());
    private final Set<EntityDamageEvent> ended = Collections.newSetFromMap(new WeakHashMap<>());
    private final Function<ItemStack, String> ids;
    private final Function<String, LifeSteal> configs;
    private final Function<String, Set<String>> memberships;
    private final Function<ItemStack, Object> identity;
    private final BiPredicate<Player, LivingEntity> access;
    private final Heal heal;
    private final LongSupplier clock;
    private final DoubleSupplier random;
    private final Consumer<EntityDamageEvent> settleGuard;
    private final Consumer<Throwable> failure;
    private long order;
    private boolean closed, flushing;
    private Runnable stop = () -> {};

    public LifeStealListener() { this(null); }
    public LifeStealListener(DamageGuardListener guard) {
        this(NexoItems::idFromItem, id -> {
            var m = NexoAddon.getInstance().getMechanics().get(id); return m == null ? null : m.getLifeSteal();
        }, ItemMechanics::memberships, CraftItemStack::unwrap, TargetEffectAccess::mayAffect, RecoveryHealing::apply, System::currentTimeMillis,
            () -> java.util.concurrent.ThreadLocalRandom.current().nextDouble(), guard == null ? event -> {} : guard::beforeReactions,
            error -> NexoAddon.getInstance().getLogger().warning("lifesteal: " + error));
        if (NexoAddon.getInstance().getFoliaLib().isFolia()) {
            closed = true; NexoAddon.getInstance().getLogger().warning("lifesteal health confirmation requires Paper; disabled on Folia"); return;
        }
        var task = Bukkit.getScheduler().runTaskTimer(NexoAddon.getInstance(), this::flush, 1L, 1L); stop = task::cancel;
    }
    LifeStealListener(Function<ItemStack, String> ids, Function<String, LifeSteal> configs, Function<String, Set<String>> memberships,
                      Function<ItemStack, Object> identity, BiPredicate<Player, LivingEntity> access, Heal heal,
                      LongSupplier clock, DoubleSupplier random, Consumer<EntityDamageEvent> settleGuard, Consumer<Throwable> failure) {
        this.ids = ids; this.configs = configs; this.memberships = memberships; this.identity = identity; this.access = access;
        this.heal = heal; this.clock = clock; this.random = random; this.settleGuard = settleGuard; this.failure = failure;
    }
    private static boolean alive(Player p) { return p.isOnline() && p.isValid() && !p.isDead() && p.getHealth() > 0; }
    private boolean earned(Source s) {
        return !closed && alive(s.owner) && sessions.get(s.owner.getUniqueId()) == s.session && configs.apply(s.id) == s.config;
    }
    private boolean active(Source s) { return earned(s) && s.bound(); }

    private Source source(Player player, boolean projectile, EquipmentSlot hand, ItemStack launching) {
        if (!alive(player)) return null;
        var equipment = EquipmentSetEvaluator.snapshot(player, ids);
        for (EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            if (projectile && (slot != hand || launching == null || identity.apply(launching) != identity.apply(player.getInventory().getItem(slot)))) continue;
            String id = equipment.get(slot); LifeSteal m = id == null ? null : configs.apply(id);
            if (m == null) continue;
            var o = m.options();
            if (!(projectile ? o.projectiles() : o.melee()) || !EquipmentConditions.matches(player, o.slot(), slot, o.limits(), o.sets(), equipment, memberships)) continue;
            var binding = EquipmentBinding.capture(player, slot, id, o.slot(), o.limits(), o.sets(), ids, identity, memberships, () -> configs.apply(id) == m);
            return new Source(player, id, m, binding, sessions.computeIfAbsent(player.getUniqueId(), ignored -> new Object()));
        }
        return null;
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBow(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player p && event.getProjectile() instanceof Projectile projectile)
            launch(p, projectile, event.getBow(), event.getHand(), event);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onThrow(PlayerLaunchProjectileEvent event) {
        for (EquipmentSlot slot : List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND))
            if (identity.apply(event.getItemStack()) == identity.apply(event.getPlayer().getInventory().getItem(slot))) {
                launch(event.getPlayer(), event.getProjectile(), event.getItemStack(), slot, event); break;
            }
    }
    private void launch(Player p, Projectile projectile, ItemStack item, EquipmentSlot hand, Cancellable event) {
        if (closed || event.isCancelled() || TriggerEvents.reacting() || ProjectileReflectListener.marked(projectile)) return;
        Source source = source(p, true, hand, item);
        if (source != null) shots.put(projectile.getUniqueId(), new Shot(projectile, source, event, clock.getAsLong() + 60_000));
    }
    private Source candidate(EntityDamageEvent event, LivingEntity target) {
        if (TriggerEvents.secondary(event) || target.getHealth() <= 0 || !(event instanceof EntityDamageByEntityEvent hit)) return null;
        Source source = null;
        if (hit.getDamager() instanceof Player p && (event.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK
            || event.getCause() == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK)) source = source(p, false, null, null);
        else if (event.getCause() == EntityDamageEvent.DamageCause.PROJECTILE && hit.getDamager() instanceof Projectile projectile) {
            Shot shot = shots.get(projectile.getUniqueId());
            if (shot != null && !shot.launch.isCancelled() && clock.getAsLong() < shot.until && projectile.getShooter() == shot.source.owner
                && (!(shot.launch instanceof EntityShootBowEvent bow) || bow.getProjectile() == projectile)) source = shot.source;
        }
        return source != null && active(source) && !PersistentCooldowns.active(source.owner, COOLDOWN, clock.getAsLong())
            && source.config.accepts(source.owner, target) && access.test(source.owner, target) ? source : null;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void begin(EntityDamageEvent event) {
        if (closed || !(event.getEntity() instanceof LivingEntity target) || !begun.add(event)) return;
        Ledger ledger = ledgers.get(target.getUniqueId());
        if (ledger != null) { ledger.sample(); ledger.owner = null; }
        Source source = candidate(event, target);
        if (ledger == null && source == null) return;
        if (ledger == null) { ledger = new Ledger(target); ledgers.put(target.getUniqueId(), ledger); }
        ledger.entries.put(event, new Receipt(event, target, source));
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void finish(EntityDamageEvent event) {
        if (closed || !ended.add(event)) return;
        Ledger ledger = ledgers.get(event.getEntity().getUniqueId());
        if (ledger == null) return;
        ledger.sample();
        Receipt receipt = ledger.entries.get(event);
        if (receipt != null) receipt.order = ++order;
        ledger.owner = receipt;
    }
    @EventHandler(priority = EventPriority.LOWEST) public void beforeHeal(EntityRegainHealthEvent event) { healBoundary(event); }
    @EventHandler(priority = EventPriority.MONITOR) public void afterHeal(EntityRegainHealthEvent event) { healBoundary(event); }
    private void healBoundary(EntityRegainHealthEvent event) {
        Ledger ledger = ledgers.get(event.getEntity().getUniqueId());
        if (ledger != null) { ledger.sample(); ledger.owner = null; }
    }
    @EventHandler(priority = EventPriority.MONITOR) public void onDeath(EntityDeathEvent event) {
        Ledger ledger = ledgers.get(event.getEntity().getUniqueId()); if (ledger != null) ledger.sample();
        if (event.getEntity() instanceof Player p) invalidate(p);
    }
    @EventHandler public void onRemove(com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent event) {
        Ledger ledger = ledgers.get(event.getEntity().getUniqueId()); if (ledger != null) ledger.sample();
    }
    void flush() {
        if (closed || flushing) return;
        flushing = true;
        try {
            List<Receipt> ready = new ArrayList<>();
            for (Ledger ledger : ledgers.values()) { ledger.sample(); ready.addAll(ledger.entries.values()); }
            ledgers.clear();
            ready.sort(Comparator.comparingLong(r -> r.order));
            for (Receipt receipt : ready) {
                Source s = receipt.source;
                if (s == null || receipt.order == 0) continue;
                try {
                    settleGuard.accept(receipt.event);
                    double loss = TriggerEvents.confirmedLoss(receipt.event, receipt.loss);
                    double amount = s.config.healing(loss);
                    if (amount <= 0 || !earned(s) || PersistentCooldowns.active(s.owner, COOLDOWN, clock.getAsLong())
                        || s.owner.getHealth() >= RecoveryHealing.maximum(s.owner) || s.config.options().chance() <= 0) continue;
                    // Dead victims remain valid evidence of a lethal hit; do not apply an alive-target filter.
                    BooleanSupplier allowed = () -> earned(s) && !PersistentCooldowns.active(s.owner, COOLDOWN, clock.getAsLong())
                        && (receipt.target.getHealth() <= 0 || access.test(s.owner, receipt.target));
                    if (!allowed.getAsBoolean() || (s.config.options().chance() < 1 && random.getAsDouble() >= s.config.options().chance())) continue;
                    double[] granted = {0};
                    TriggerEvents.reaction(() -> {
                        granted[0] = heal.apply(s.owner, amount, s.config.maxHeal() > 0 ? s.config.maxHeal() : Double.MAX_VALUE, allowed);
                        return granted[0] > 0;
                    });
                    if (Double.isFinite(granted[0]) && granted[0] > 0 && s.config.options().cooldownSeconds() > 0)
                        PersistentCooldowns.start(s.owner, COOLDOWN, clock.getAsLong() + s.config.options().cooldownSeconds() * 1000L);
                } catch (RuntimeException | LinkageError error) { failure.accept(error); }
            }
            shots.values().removeIf(shot -> clock.getAsLong() >= shot.until || shot.launch.isCancelled()
                || !shot.projectile.isValid() || !active(shot.source));
        } finally { flushing = false; }
    }
    private void invalidate(Player p) { sessions.remove(p.getUniqueId()); shots.values().removeIf(s -> s.source.owner == p); }
    @EventHandler public void onQuit(PlayerQuitEvent event) { invalidate(event.getPlayer()); }
    public void reload() { ledgers.clear(); shots.clear(); sessions.clear(); }
    @Override public void close() { closed = true; stop.run(); reload(); }
}
