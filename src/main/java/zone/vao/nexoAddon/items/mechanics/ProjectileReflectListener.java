package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.craftbukkit.entity.CraftAbstractArrow;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.SpectralArrow;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;
import zone.vao.nexoAddon.utils.TargetEffectAccess;

/** Paper main-thread implementation. Collision cancellation precedes vanilla damage and arrow effects. */
public final class ProjectileReflectListener implements Listener, AutoCloseable {
    static final NamespacedKey REFLECTOR = new NamespacedKey("nexoaddon", "projectile_reflector");
    static final NamespacedKey ORIGINAL = new NamespacedKey("nexoaddon", "projectile_original_shooter");
    static final NamespacedKey PARENT = new NamespacedKey("nexoaddon", "projectile_original_uuid");
    static final NamespacedKey RETIRED = new NamespacedKey("nexoaddon", "projectile_reflect_retired");
    static final NamespacedKey COOLDOWN = PersistentCooldowns.key("projectile_reflect", "parry");
    private static final long FLIGHT_MILLIS = 30_000;
    private record Window(ProjectileReflectMechanic mechanic, EquipmentSlot slot, BooleanSupplier bound, long until) {}
    private static final class State { boolean blocking; boolean busy; Window window; }
    private record Flight(AbstractArrow arrow, UUID owner, CombatTargets targets, long until) {}
    private record Shot(EntityShootBowEvent event, UUID shooter, long until) {}
    private final Map<UUID, State> states = new HashMap<>();
    private final Map<UUID, Flight> flights = new HashMap<>();
    private final Map<UUID, Shot> shots = new HashMap<>();
    private final Set<ProjectileHitEvent> handled = Collections.newSetFromMap(new WeakHashMap<>());
    private final Function<ItemStack, String> ids;
    private final Function<String, ProjectileReflectMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final Function<ItemStack, Object> identity;
    private final BiPredicate<Player, LivingEntity> access;
    private final Function<UUID, Player> players;
    private final Predicate<AbstractArrow> vanilla;
    private final LongSupplier clock;
    private Runnable stop = () -> {};
    private boolean closed;

    public ProjectileReflectListener() {
        this(NexoItems::idFromItem, id -> {
            var m = NexoAddon.getInstance().getMechanics().get(id);
            return m == null ? null : m.getProjectileReflectMechanic();
        }, ItemMechanics::memberships, CraftItemStack::unwrap, TargetEffectAccess::mayAffect, Bukkit::getPlayer,
            ProjectileReflectListener::vanillaArrow, System::currentTimeMillis);
        if (NexoAddon.getInstance().getFoliaLib().isFolia()) {
            closed = true;
            NexoAddon.getInstance().getLogger().warning("projectile_reflect requires Paper; disabled on Folia");
            return;
        }
        // Do not grant a fresh window to shields already held across listener replacement.
        for (Player player : Bukkit.getOnlinePlayers()) suppress(player);
        var task = Bukkit.getScheduler().runTaskTimer(NexoAddon.getInstance(), () -> {
            for (Player player : Bukkit.getOnlinePlayers()) tick(player);
            cleanup();
        }, 1L, 1L);
        stop = task::cancel;
    }

    ProjectileReflectListener(Function<ItemStack, String> ids, Function<String, ProjectileReflectMechanic> mechanics,
                              Function<String, Set<String>> memberships, Function<ItemStack, Object> identity,
                              BiPredicate<Player, LivingEntity> access, Function<UUID, Player> players,
                              Predicate<AbstractArrow> vanilla, LongSupplier clock) {
        this.ids = ids; this.mechanics = mechanics; this.memberships = memberships; this.identity = identity;
        this.access = access; this.players = players; this.vanilla = vanilla; this.clock = clock;
    }

    /** Observe the native blocking edge, not a right click or an incoming damage event. */
    void tick(Player player) {
        if (closed) return;
        State state = states.computeIfAbsent(player.getUniqueId(), ignored -> new State());
        boolean blocking = alive(player) && player.isBlocking();
        boolean started = blocking && !state.blocking;
        state.blocking = blocking;
        if (!blocking || (state.window != null && (clock.getAsLong() >= state.window.until || !state.window.bound.getAsBoolean())))
            state.window = null;
        if (!started || PersistentCooldowns.active(player, COOLDOWN, clock.getAsLong())) return;
        EquipmentSlot hand = player.getHandRaised();
        if (hand != EquipmentSlot.HAND && hand != EquipmentSlot.OFF_HAND) return;
        ItemStack shield = player.getInventory().getItem(hand);
        if (shield == null || shield.getType() != Material.SHIELD) return;
        Object shieldInstance = identity.apply(shield);
        var equipment = EquipmentSetEvaluator.snapshot(player, ids);
        for (EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            String id = equipment.get(slot);
            var m = id == null ? null : mechanics.apply(id);
            if (m == null || !EquipmentConditions.matches(player, m.slot(), slot, m.limits(), m.sets(), equipment, memberships)) continue;
            ItemStack source = player.getInventory().getItem(slot);
            if (m.limits().hasUses() && m.limits().getUses(source) <= 0) continue;
            BooleanSupplier sourceBound = EquipmentBinding.capture(player, slot, id, m.slot(), m.limits(), m.sets(),
                ids, identity, memberships, () -> mechanics.apply(id) == m);
            BooleanSupplier bound = () -> alive(player) && player.isBlocking() && player.getHandRaised() == hand
                && identity.apply(player.getInventory().getItem(hand)) == shieldInstance && sourceBound.getAsBoolean();
            state.window = new Window(m, slot, bound, clock.getAsLong() + m.windowMillis());
            break; // Fixed physical slot order; no stacking, fallback or double debit.
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHit(ProjectileHitEvent event) {
        if (closed || event.isCancelled() || !handled.add(event)) return;
        Projectile projectile = event.getEntity();
        if (marked(projectile)) {
            if (projectile.getPersistentDataContainer().has(RETIRED) || !allowed(projectile, event.getHitEntity())) {
                event.setCancelled(true); projectile.remove(); flights.remove(projectile.getUniqueId());
            }
            return; // Reflected arrows can never be parried again.
        }
        if (!(projectile instanceof AbstractArrow arrow) || !(event.getHitEntity() instanceof Player player)) return;
        tick(player); // Catch a native start occurring since the last observer tick.
        State state = states.get(player.getUniqueId());
        Window window = state == null ? null : state.window;
        if (window == null || state.busy || clock.getAsLong() >= window.until || !window.bound.getAsBoolean()) return;
        var m = window.mechanic;
        Shot shot = shots.get(arrow.getUniqueId());
        if (shot == null || shot.event.isCancelled() || shot.event.getProjectile() != arrow || clock.getAsLong() >= shot.until
            || !(arrow.getShooter() instanceof LivingEntity origin) || !shot.shooter.equals(origin.getUniqueId())) return;
        if (!m.projectiles().contains(arrow.getType()) || !vanilla.test(arrow) || arrow.isInBlock()
            || !(arrow.getShooter() instanceof LivingEntity shooter) || !m.targets().accepts(player, shooter)
            || !access.test(player, shooter) || !window.bound.getAsBoolean()
            || PersistentCooldowns.active(player, COOLDOWN, clock.getAsLong())) return;
        Vector velocity = returnVelocity(player.getEyeLocation().getDirection(), arrow.getVelocity(),
            arrow.getLocation().toVector().subtract(player.getEyeLocation().toVector()), m);
        if (velocity == null) return;
        ItemStack source = player.getInventory().getItem(window.slot);
        ItemStack prepared = source.clone();
        var result = m.limits().tryUse(prepared);
        if (result == MechanicLimits.UseResult.EMPTY
            || !IncomingDamageListener.debitPrepared(m.limits(), source, prepared, result)) return;
        // Cancelled collision dispatch can retain cached movement/piercing state. Replace the native arrow
        // once, rather than mutate it while that dispatch is on the stack. No launchItem or ammo refund.
        AbstractArrow returned = null;
        state.busy = true;
        try {
            returned = spawn(arrow, player, velocity, m);
            if (!returned.isValid() || returned.isDead()) { flights.remove(returned.getUniqueId()); returned.remove(); return; }
            if (closed || state.window != window || !window.bound.getAsBoolean() || !access.test(player, shooter)) {
                flights.remove(returned.getUniqueId()); returned.remove(); return;
            }
            if (m.limits().hasUses() && !source.setItemMeta(prepared.getItemMeta())) { flights.remove(returned.getUniqueId()); returned.remove(); return; }
            if (m.limits().hasUses()) source.setAmount(prepared.getAmount());
            event.setCancelled(true);
            arrow.getPersistentDataContainer().set(RETIRED, PersistentDataType.BYTE, (byte) 1);
            arrow.remove();
            shots.remove(arrow.getUniqueId());
            state.window = null;
            if (m.cooldownSeconds() > 0) PersistentCooldowns.start(player, COOLDOWN, clock.getAsLong() + m.cooldownSeconds() * 1000L);
        } catch (RuntimeException | LinkageError error) {
            if (returned != null) { flights.remove(returned.getUniqueId()); returned.remove(); }
            throw error;
        } finally { state.busy = false; }
    }

    private AbstractArrow spawn(AbstractArrow source, Player owner, Vector velocity, ProjectileReflectMechanic mechanic) {
        // Source position is still on the incoming trajectory, outside the defender. Reverse that trajectory
        // exactly; never aim at the shooter or at the current crosshair.
        Consumer<AbstractArrow> setup = arrow -> {
            var pdc = arrow.getPersistentDataContainer();
            pdc.set(REFLECTOR, PersistentDataType.STRING, owner.getUniqueId().toString());
            pdc.set(ORIGINAL, PersistentDataType.STRING, ((LivingEntity) source.getShooter()).getUniqueId().toString());
            pdc.set(PARENT, PersistentDataType.STRING, source.getUniqueId().toString());
            arrow.setShooter(owner, false);
            arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
            arrow.setDamage(source.getDamage()); arrow.setCritical(source.isCritical());
            arrow.setPierceLevel(source.getPierceLevel());
            // Paper 26's legacy knockback/crossbow setters are no-ops. A sanitized vanilla weapon
            // carries Punch and crossbow identity without inheriting custom weapon callbacks.
            ItemStack weapon = source.getWeapon();
            if (weapon != null && !weapon.getType().isAir()) {
                ItemStack clean = new ItemStack(source.isShotFromCrossbow() ? Material.CROSSBOW : Material.BOW);
                weapon.getEnchantments().forEach((enchantment, level) -> {
                    if (enchantment.getKey().equals(NamespacedKey.minecraft("punch"))) clean.addUnsafeEnchantment(enchantment, level);
                });
                arrow.setWeapon(clean);
            }
            arrow.setFireTicks(source.getFireTicks());
            arrow.setGravity(source.hasGravity()); arrow.setSilent(source.isSilent());
            if (arrow instanceof SpectralArrow spectral && source instanceof SpectralArrow original)
                spectral.setGlowingTicks(original.getGlowingTicks());
            arrow.setVelocity(velocity);
            flights.put(arrow.getUniqueId(), new Flight(arrow, owner.getUniqueId(), mechanic.targets(), clock.getAsLong() + FLIGHT_MILLIS));
        };
        // Provenance is visible even to synchronous spawn callbacks and subsequent trigger listeners.
        final AbstractArrow[] spawned = {null};
        try {
            TriggerEvents.reaction(() -> {
                spawned[0] = source instanceof SpectralArrow
                    ? source.getWorld().spawn(source.getLocation(), SpectralArrow.class, arrow -> { spawned[0] = arrow; setup.accept(arrow); })
                    : source.getWorld().spawn(source.getLocation(), Arrow.class, arrow -> { spawned[0] = arrow; setup.accept(arrow); });
                return true;
            });
            return spawned[0];
        } catch (RuntimeException | LinkageError error) {
            if (spawned[0] != null) { flights.remove(spawned[0].getUniqueId()); spawned[0].remove(); }
            throw error;
        }
    }

    static Vector returnVelocity(Vector look, Vector incoming, Vector position, ProjectileReflectMechanic m) {
        double speed = incoming.length();
        if (!Double.isFinite(speed) || speed < 0.01 || !Double.isFinite(position.lengthSquared())
            || !Double.isFinite(look.lengthSquared()) || look.lengthSquared() < 0.01) return null;
        Vector front = look.clone().normalize();
        double cosine = Math.cos(Math.toRadians(m.angle()));
        if (front.dot(incoming.clone().normalize().multiply(-1)) + 1e-9 < cosine
            || position.lengthSquared() < 1e-8 || front.dot(position.clone().normalize()) + 1e-9 < cosine) return null;
        return incoming.clone().multiply(-Math.min(speed * m.speedMultiplier(), m.maxSpeed()) / speed);
    }

    /** Strict vanilla allowlist: no trident, tipped arrow, custom entity subclass, item, tags or PDC. */
    static boolean vanillaArrow(AbstractArrow arrow) {
        if (!(arrow instanceof CraftAbstractArrow craft)) return false;
        Class<?> type = craft.getHandle().getClass();
        if (type != net.minecraft.world.entity.projectile.arrow.Arrow.class
            && type != net.minecraft.world.entity.projectile.arrow.SpectralArrow.class) return false;
        if (!arrow.getPersistentDataContainer().getKeys().isEmpty() || !arrow.getScoreboardTags().isEmpty()) return false;
        ItemStack item = arrow.getItemStack(), weapon = arrow.getWeapon();
        if (item == null || item.hasItemMeta() || (item.getType() != Material.ARROW && item.getType() != Material.SPECTRAL_ARROW)
            || (weapon != null && !weapon.getType().isAir() && ((weapon.getType() != Material.BOW && weapon.getType() != Material.CROSSBOW)
                || !weapon.getPersistentDataContainer().getKeys().isEmpty()
                || weapon.getEnchantments().keySet().stream().anyMatch(e -> !e.getKey().getNamespace().equals("minecraft"))))) return false;
        return !(arrow instanceof Arrow normal) || (normal.getBasePotionType() == null && !normal.hasCustomEffects() && normal.getColor() == null);
    }

    static boolean marked(Entity projectile) {
        var pdc = projectile.getPersistentDataContainer();
        return pdc != null && (pdc.has(REFLECTOR) || pdc.has(RETIRED));
    }
    static boolean reflectedDamage(EntityDamageEvent event) {
        return event instanceof EntityDamageByEntityEvent hit && hit.getDamager() instanceof Projectile && marked(hit.getDamager());
    }

    private boolean allowed(Projectile arrow, Entity target) {
        Flight flight = flights.get(arrow.getUniqueId());
        if (flight == null || clock.getAsLong() >= flight.until) return false;
        Player owner = players.apply(flight.owner);
        if (owner == null || !alive(owner) || !owner.getWorld().equals(arrow.getWorld())
            || arrow.getShooter() != owner) return false;
        return target == null || (target instanceof LivingEntity living && flight.targets.accepts(owner, living) && access.test(owner, living));
    }

    @EventHandler(priority = EventPriority.LOWEST) public void earlyDamage(EntityDamageByEntityEvent event) { guard(event); }
    @EventHandler(priority = EventPriority.HIGHEST) public void lateDamage(EntityDamageByEntityEvent event) { guard(event); }
    private void guard(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Projectile arrow && marked(arrow)
            && (arrow.getPersistentDataContainer().has(RETIRED) || !allowed(arrow, event.getEntity()))) {
            event.setCancelled(true); arrow.remove(); flights.remove(arrow.getUniqueId());
        }
    }

    void cleanup() {
        shots.entrySet().removeIf(e -> clock.getAsLong() >= e.getValue().until || !e.getValue().event.getProjectile().isValid());
        flights.values().removeIf(flight -> {
            boolean end = !flight.arrow.isValid() || flight.arrow.isDead() || flight.arrow.isInBlock() || clock.getAsLong() >= flight.until;
            if (end && flight.arrow.isValid()) flight.arrow.remove();
            return end;
        });
    }
    private static boolean alive(Player player) { return player.isOnline() && player.isValid() && !player.isDead() && player.getHealth() > 0; }
    private void suppress(Player player) {
        State state = states.computeIfAbsent(player.getUniqueId(), ignored -> new State());
        state.blocking = player.isBlocking(); state.window = null;
    }
    public void reload() {
        states.values().forEach(s -> s.window = null);
        for (UUID uuid : new ArrayList<>(states.keySet())) { Player player = players.apply(uuid); if (player != null) suppress(player); }
    }
    @Override public void close() {
        closed = true; stop.run(); states.clear(); shots.clear();
        new ArrayList<>(flights.values()).forEach(f -> f.arrow.remove()); flights.clear();
    }
    @EventHandler public void onStop(PlayerStopUsingItemEvent event) { suppress(event.getPlayer()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBow(EntityShootBowEvent event) {
        ItemStack bow = event.getBow();
        if (closed || !(event.getProjectile() instanceof AbstractArrow arrow) || marked(arrow) || !vanilla.test(arrow)
            || bow == null || (bow.getType() != Material.BOW && bow.getType() != Material.CROSSBOW)
            || !bow.getPersistentDataContainer().getKeys().isEmpty()) return;
        shots.put(arrow.getUniqueId(), new Shot(event, event.getEntity().getUniqueId(), clock.getAsLong() + FLIGHT_MILLIS));
    }
    private void end(Player player) { State state = states.get(player.getUniqueId()); if (state != null) state.window = null; }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onHeld(PlayerItemHeldEvent event) { end(event.getPlayer()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onSwap(PlayerSwapHandItemsEvent event) { end(event.getPlayer()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onDrop(PlayerDropItemEvent event) { end(event.getPlayer()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onClick(InventoryClickEvent event) { if (event.getWhoClicked() instanceof Player player) end(player); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onDrag(InventoryDragEvent event) { if (event.getWhoClicked() instanceof Player player) end(player); }
    @EventHandler public void onDeath(PlayerDeathEvent event) { suppress(event.getEntity()); removeOwned(event.getEntity()); }
    @EventHandler public void onQuit(PlayerQuitEvent event) { states.remove(event.getPlayer().getUniqueId()); removeOwned(event.getPlayer()); }
    private void removeOwned(Player player) {
        flights.values().removeIf(f -> { if (!f.owner.equals(player.getUniqueId())) return false; f.arrow.remove(); return true; });
    }
    @EventHandler public void onUnload(ChunkUnloadEvent event) {
        for (Entity entity : event.getChunk().getEntities()) if (entity instanceof AbstractArrow && marked(entity)) {
            flights.remove(entity.getUniqueId()); entity.remove();
        }
    }
}
