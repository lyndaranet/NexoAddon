package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Snowball;
import org.bukkit.entity.SpectralArrow;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.entity.Trident;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@SuppressWarnings("removal")
class ProjectileReflectTest {
    @BeforeAll static void registries() { assertNotNull(IncomingDamageListenerTest.EFFECT); }
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, ProjectileReflectMechanic> configs = new HashMap<>();
    private final List<AbstractArrow> spawned = new ArrayList<>();
    private Player player;
    private Zombie shooter;
    private World world;
    private ProjectileReflectListener listener;
    private long now = 1000;
    private boolean blocking, permitted = true, vanilla = true, spawnValid = true;
    private Runnable duringSpawn = () -> {};

    static PersistentDataContainer pdc() {
        Map<NamespacedKey, Object> data = new HashMap<>();
        return mock(PersistentDataContainer.class, call -> switch (call.getMethod().getName()) {
            case "get" -> data.get(call.getArgument(0));
            case "set" -> { data.put(call.getArgument(0), call.getArgument(2)); yield null; }
            case "remove" -> { data.remove(call.getArgument(0)); yield null; }
            case "has" -> data.containsKey(call.getArgument(0));
            case "getKeys" -> data.keySet();
            default -> RETURNS_DEFAULTS.answer(call);
        });
    }
    @BeforeEach @SuppressWarnings("unchecked") void setup() {
        world = mock(World.class); when(world.getName()).thenReturn("world");
        player = living(Player.class, EntityType.PLAYER); when(player.isOnline()).thenReturn(true);
        when(player.isBlocking()).thenAnswer(c -> blocking); when(player.getHandRaised()).thenReturn(EquipmentSlot.OFF_HAND);
        when(player.getEyeLocation()).thenReturn(new Location(world, 0, 1.62, 0));
        var inventory = mock(PlayerInventory.class); when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(c -> equipment.get(c.getArgument(0)));
        shooter = living(Zombie.class, EntityType.ZOMBIE);
        listener = new ProjectileReflectListener(ids::get, configs::get, id -> Set.of(), item -> item,
            (p, target) -> permitted, uuid -> uuid.equals(player.getUniqueId()) ? player : null, arrow -> vanilla, () -> now);
        configs.put("mirror", config()); equip("mirror", EquipmentSlot.OFF_HAND);
        doAnswer(c -> {
            Class<? extends AbstractArrow> type = c.getArgument(1);
            AbstractArrow arrow = arrow(type, false);
            when(arrow.isValid()).thenAnswer(ignore -> spawnValid);
            ((Consumer<AbstractArrow>) c.getArgument(2)).accept(arrow); spawned.add(arrow); duringSpawn.run(); return arrow;
        }).when(world).spawn(any(Location.class), any(Class.class), any(Consumer.class));
    }
    private <T extends LivingEntity> T living(Class<T> type, EntityType entityType) {
        T entity = mock(type); when(entity.getUniqueId()).thenReturn(UUID.randomUUID());
        when(entity.getType()).thenReturn(entityType); when(entity.getWorld()).thenReturn(world);
        when(entity.getHealth()).thenReturn(20.0); when(entity.isValid()).thenReturn(true);
        when(entity.getPersistentDataContainer()).thenReturn(pdc()); return entity;
    }
    private ItemStack equip(String id, EquipmentSlot slot) {
        ItemStack item = mock(ItemStack.class); when(item.getType()).thenReturn(Material.SHIELD); when(item.getAmount()).thenReturn(1);
        when(item.clone()).thenReturn(item); when(item.getPersistentDataContainer()).thenReturn(pdc()); equipment.put(slot, item); ids.put(item, id); return item;
    }
    private YamlConfiguration yaml() { return new YamlConfiguration(); }
    private ProjectileReflectMechanic config() { return ProjectileReflectMechanic.fromSection(yaml()); }
    private <T extends AbstractArrow> T arrow(Class<T> type, boolean trusted) {
        T arrow = mock(type); when(arrow.getUniqueId()).thenReturn(UUID.randomUUID()); when(arrow.isValid()).thenReturn(true);
        when(arrow.getType()).thenReturn(type == SpectralArrow.class ? EntityType.SPECTRAL_ARROW : EntityType.ARROW);
        when(arrow.getWorld()).thenReturn(world); when(arrow.getPersistentDataContainer()).thenReturn(pdc());
        when(arrow.getLocation()).thenReturn(new Location(world, 0, 1.62, 2));
        when(arrow.getVelocity()).thenReturn(new Vector(0, 0, -2)); when(arrow.getShooter()).thenReturn(shooter);
        doAnswer(c -> { when(arrow.getShooter()).thenReturn(c.getArgument(0)); return null; }).when(arrow).setShooter(any(), eq(false));
        when(arrow.getDamage()).thenReturn(4.25); when(arrow.isCritical()).thenReturn(true); when(arrow.getPierceLevel()).thenReturn(2);
        when(arrow.getFireTicks()).thenReturn(80); when(arrow.hasGravity()).thenReturn(true);
        if (trusted) {
            ItemStack bow = mock(ItemStack.class); when(bow.getType()).thenReturn(Material.BOW); when(bow.getPersistentDataContainer()).thenReturn(pdc());
            listener.onBow(new EntityShootBowEvent(shooter, bow, null, arrow, EquipmentSlot.HAND, 1, true));
        }
        return arrow;
    }
    private void start() { blocking = false; listener.tick(player); blocking = true; listener.tick(player); }
    private ProjectileHitEvent hit(Projectile arrow) { var event = new ProjectileHitEvent(arrow, player); listener.onHit(event); return event; }
    private boolean cooling() { return PersistentCooldowns.active(player, ProjectileReflectListener.COOLDOWN, now); }
    private EntityDamageByEntityEvent damage(Projectile arrow, Entity victim) {
        var event = mock(EntityDamageByEntityEvent.class); when(event.getDamager()).thenReturn(arrow); when(event.getEntity()).thenReturn(victim);
        when(event.getCause()).thenReturn(EntityDamageEvent.DamageCause.PROJECTILE); return event;
    }

    @Test void windowIsHalfOpenAtExactMilliseconds() {
        start(); now = 1500; assertFalse(hit(arrow(Arrow.class, true)).isCancelled()); assertFalse(cooling());
        start(); now = 1999; assertTrue(hit(arrow(Arrow.class, true)).isCancelled()); assertTrue(cooling());
    }
    @Test void noWindowBeforeNativeBlockingAndContinuousBlockingNeverRefreshes() {
        listener.tick(player); assertFalse(hit(arrow(Arrow.class, true)).isCancelled());
        start(); now += 500; listener.tick(player); now += 1000; listener.tick(player);
        assertFalse(hit(arrow(Arrow.class, true)).isCancelled()); assertFalse(cooling());
        start(); assertTrue(hit(arrow(Arrow.class, true)).isCancelled());
    }
    @Test void successfulReflectionRetiresOriginalAndKeepsSupportedPropertiesWithoutAmmo() {
        start(); Arrow original = arrow(Arrow.class, true); assertTrue(hit(original).isCancelled()); verify(original).remove();
        assertEquals(1, spawned.size()); AbstractArrow returned = spawned.getFirst();
        verify(returned).setDamage(4.25); verify(returned).setCritical(true); verify(returned).setPierceLevel(2);
        verify(returned).setFireTicks(80); verify(returned).setGravity(true);
        verify(returned).setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED); verify(returned).setShooter(player, false);
        verify(returned).setVelocity(new Vector(0, 0, 2));
        assertEquals(shooter.getUniqueId().toString(), returned.getPersistentDataContainer().get(ProjectileReflectListener.ORIGINAL, org.bukkit.persistence.PersistentDataType.STRING));
        assertTrue(ProjectileReflectListener.marked(returned));
    }
    @Test void spectralArrowRetainsGlow() {
        start(); var original = arrow(SpectralArrow.class, true); when(original.getGlowingTicks()).thenReturn(137);
        assertTrue(hit(original).isCancelled()); assertInstanceOf(SpectralArrow.class, spawned.getFirst()); verify((SpectralArrow) spawned.getFirst()).setGlowingTicks(137);
    }
    @Test void oneWindowOneArrowAndPersistentCooldownSurvivesReloadQuitAndCopies() {
        var y = yaml(); y.set("slot", "any"); configs.put("mirror", ProjectileReflectMechanic.fromSection(y)); equip("mirror", EquipmentSlot.HAND);
        start(); var original = arrow(Arrow.class, true); assertTrue(hit(original).isCancelled()); hit(original);
        assertFalse(hit(arrow(Arrow.class, true)).isCancelled()); assertEquals(1, spawned.size());
        listener.reload(); listener.onQuit(new PlayerQuitEvent(player, net.kyori.adventure.text.Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        start(); assertFalse(hit(arrow(Arrow.class, true)).isCancelled()); assertTrue(cooling());
        now += 5000; start(); assertTrue(hit(arrow(Arrow.class, true)).isCancelled()); assertEquals(2, spawned.size());
    }
    @Test void protectionUnknownShooterAndUnknownCustomOrUnobservedArrowsFailClosed() {
        start(); permitted = false; assertFalse(hit(arrow(Arrow.class, true)).isCancelled()); permitted = true;
        assertFalse(hit(arrow(Arrow.class, false)).isCancelled());
        var arrow = arrow(Arrow.class, true); when(arrow.getShooter()).thenReturn(null); assertFalse(hit(arrow).isCancelled());
        vanilla = false; assertFalse(hit(arrow(Arrow.class, true)).isCancelled()); assertFalse(cooling()); assertTrue(spawned.isEmpty());
    }
    @Test void excludedProjectilesCannotConsumeWindow() {
        start();
        for (Class<? extends Projectile> type : List.of(ThrownPotion.class, Fireball.class, Trident.class, Snowball.class)) {
            Projectile projectile = mock(type); when(projectile.getPersistentDataContainer()).thenReturn(pdc());
            assertFalse(hit(projectile).isCancelled());
        }
        assertTrue(hit(arrow(Arrow.class, true)).isCancelled()); assertEquals(1, spawned.size());
    }
    @Test void unequipReplacementBlockEndDeathAndReloadCloseWindow() {
        start(); ItemStack original = equipment.remove(EquipmentSlot.OFF_HAND); listener.tick(player); equipment.put(EquipmentSlot.OFF_HAND, original);
        assertFalse(hit(arrow(Arrow.class, true)).isCancelled());
        start(); equip("mirror", EquipmentSlot.OFF_HAND); assertFalse(hit(arrow(Arrow.class, true)).isCancelled());
        start(); blocking = false; assertFalse(hit(arrow(Arrow.class, true)).isCancelled());
        start(); listener.reload(); assertFalse(hit(arrow(Arrow.class, true)).isCancelled());
        start(); when(player.isDead()).thenReturn(true); assertFalse(hit(arrow(Arrow.class, true)).isCancelled()); assertFalse(cooling());
    }
    @Test void laterImpactRechecksRulesAndAttributesShooterToReflectorWithoutTriggerLoops() {
        start(); hit(arrow(Arrow.class, true)); AbstractArrow returned = spawned.getFirst();
        var allowed = damage(returned, shooter); listener.earlyDamage(allowed); verify(allowed, never()).setCancelled(true);
        assertSame(player, TriggerEvents.responsibleAttacker(allowed)); assertTrue(TriggerEvents.secondary(allowed));
        permitted = false; var denied = damage(returned, shooter); listener.lateDamage(denied); verify(denied).setCancelled(true); verify(returned).remove();
    }
    @Test void reflectedProjectileNeverReflectsAgainAndSelfImpactIsRejected() {
        start(); hit(arrow(Arrow.class, true)); now += 6000; start();
        assertTrue(hit(spawned.getFirst()).isCancelled()); assertEquals(1, spawned.size());
    }
    @Test void failedSpawnDoesNotSpendCooldownAndReentrantCollisionIsProcessedOnce() {
        start(); spawnValid = false; assertFalse(hit(arrow(Arrow.class, true)).isCancelled()); assertFalse(cooling());
        spawnValid = true; var arrow = arrow(Arrow.class, true); duringSpawn = () -> hit(arrow);
        assertTrue(hit(arrow).isCancelled()); assertEquals(2, spawned.size()); assertTrue(cooling());
    }
    @Test void cancelledLaunchAndCancelledContactNeverReflect() {
        var arrow = arrow(Arrow.class, false); var bow = mock(ItemStack.class); when(bow.getType()).thenReturn(Material.BOW); when(bow.getPersistentDataContainer()).thenReturn(pdc());
        var event = new EntityShootBowEvent(shooter, bow, null, arrow, EquipmentSlot.HAND, 1, true); listener.onBow(event); event.setCancelled(true);
        start(); assertFalse(hit(arrow).isCancelled()); assertFalse(cooling());
        // Bukkit skips ignoreCancelled handlers; invoking directly is useful to ensure no bypass as well.
        var cancelled = new ProjectileHitEvent(arrow(Arrow.class, true), player); cancelled.setCancelled(true); listener.onHit(cancelled);
        assertTrue(spawned.isEmpty());
    }
    @Test void flightTimeoutCleansUpAndCannotBypassPolicyAfterReload() {
        start(); hit(arrow(Arrow.class, true)); var returned = spawned.getFirst(); listener.reload();
        var damage = damage(returned, shooter); listener.lateDamage(damage); verify(damage, never()).setCancelled(true);
        now += 30000; listener.cleanup(); verify(returned).remove();
        damage = damage(returned, shooter); listener.earlyDamage(damage); verify(damage).setCancelled(true);
    }
    @Test void frontConeIncomingDirectionAndVelocityCapAreIndependent() {
        var m = config(); var look = new Vector(0, 0, 1);
        assertEquals(new Vector(0, 0, 3), ProjectileReflectListener.returnVelocity(look, new Vector(0, 0, -20), look, m));
        assertNull(ProjectileReflectListener.returnVelocity(look, new Vector(0, 0, 1), look, m));
        assertNull(ProjectileReflectListener.returnVelocity(look, new Vector(0, 0, -1), look.clone().multiply(-1), m));
        assertNull(ProjectileReflectListener.returnVelocity(look, new Vector(0, 0, 0), look, m));
        assertNull(ProjectileReflectListener.returnVelocity(look, new Vector(Double.NaN, 0, -1), look, m));
        Vector boundary = new Vector(Math.sin(Math.toRadians(60)), 0, Math.cos(Math.toRadians(60)));
        assertNotNull(ProjectileReflectListener.returnVelocity(look, boundary.clone().multiply(-1), boundary, m));
        Vector beyond = new Vector(Math.sin(Math.toRadians(60.1)), 0, Math.cos(Math.toRadians(60.1)));
        assertNull(ProjectileReflectListener.returnVelocity(look, beyond.clone().multiply(-1), beyond, m));
    }
    @Test void configRejectsUnsafeTypesNumbersAndMoreThanOneReflection() {
        for (Object value : List.of("TRIDENT", "FIREBALL", "SPLASH_POTION", "SNOWBALL", "CUSTOM")) {
            var y = yaml(); y.set("projectiles", List.of(value)); assertThrows(IllegalArgumentException.class, () -> ProjectileReflectMechanic.fromSection(y));
        }
        for (String key : List.of("parry_window", "angle", "speed_multiplier", "max_speed", "reflections")) {
            var y = yaml(); y.set(key, Double.NaN); assertThrows(IllegalArgumentException.class, () -> ProjectileReflectMechanic.fromSection(y));
        }
        var y = yaml(); y.set("reflections", 2); assertThrows(IllegalArgumentException.class, () -> ProjectileReflectMechanic.fromSection(y));
        y.set("reflections", 1); y.set("max_speed", 4.1); assertThrows(IllegalArgumentException.class, () -> ProjectileReflectMechanic.fromSection(y));
        assertEquals(500, config().windowMillis()); assertEquals(5, config().cooldownSeconds());
    }

    @Test void usesDebitOnlySuccessfulReflectionAndNeverAnotherEquipmentCopy() {
        var y = yaml(); y.set("uses.max", 2); y.set("uses.on_empty", "keep"); y.set("uses.lore", "");
        var m = ProjectileReflectMechanic.fromSection(y); configs.put("mirror", m);
        var source = new IncomingDamageListenerTest.Stack(1); when(source.item.getType()).thenReturn(Material.SHIELD);
        equipment.put(EquipmentSlot.OFF_HAND, source.item); ids.put(source.item, "mirror");
        var duplicate = new IncomingDamageListenerTest.Stack(1); equipment.put(EquipmentSlot.HAND, duplicate.item); ids.put(duplicate.item, "mirror");
        start(); permitted = false; hit(arrow(Arrow.class, true)); assertEquals(2, m.limits().getUses(source.item));
        permitted = true; hit(arrow(Arrow.class, true)); assertEquals(1, m.limits().getUses(source.item)); assertEquals(2, m.limits().getUses(duplicate.item));
        hit(arrow(Arrow.class, true)); assertEquals(1, m.limits().getUses(source.item));
    }
    @Test void sharedWorldSetAndSlotPrerequisitesStayInForce() {
        var y = yaml(); y.set("worlds.deny", List.of("world")); configs.put("mirror", ProjectileReflectMechanic.fromSection(y));
        start(); assertFalse(hit(arrow(Arrow.class, true)).isCancelled());
        y = yaml(); y.set("conditions.sets", List.of(Map.of("set", "mirror_set", "min_parts", 1))); configs.put("mirror", ProjectileReflectMechanic.fromSection(y));
        start(); assertFalse(hit(arrow(Arrow.class, true)).isCancelled());
        y = yaml(); y.set("slot", "mainhand"); configs.put("mirror", ProjectileReflectMechanic.fromSection(y));
        start(); assertFalse(hit(arrow(Arrow.class, true)).isCancelled()); assertFalse(cooling());
    }
    @Test void spawnCallbackUnequipAbortsWithoutCooldownOrReturnedAmmo() {
        start(); duringSpawn = () -> equipment.clear();
        assertFalse(hit(arrow(Arrow.class, true)).isCancelled()); assertFalse(cooling()); verify(spawned.getFirst()).remove();
    }
    @Test void exampleSpiegelschildLoadsWithRequiredValues() throws Exception {
        try (var input = getClass().getClassLoader().getResourceAsStream("examples/PROJECTILE_REFLECT_CONFIG_EXAMPLE.yml")) {
            assertNotNull(input); var y = YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(input, java.nio.charset.StandardCharsets.UTF_8));
            var m = ProjectileReflectMechanic.fromSection(y.getConfigurationSection("spiegelschild.Mechanics.projectile_reflect"));
            assertEquals(500, m.windowMillis()); assertEquals(5, m.cooldownSeconds()); assertEquals("offhand", m.slot());
        }
    }
    @Test void pvpPolicyIsFrozenForFlightAndRecheckedAgainstActualVictim() {
        Player other = living(Player.class, EntityType.PLAYER); when(other.isOnline()).thenReturn(true);
        start(); hit(arrow(Arrow.class, true)); var returned = spawned.getFirst();
        var y = yaml(); y.set("targets.pvp", true); configs.put("mirror", ProjectileReflectMechanic.fromSection(y));
        var denied = damage(returned, other); listener.lateDamage(denied); verify(denied).setCancelled(true);
        now += 6000; start(); hit(arrow(Arrow.class, true)); returned = spawned.getLast();
        var allowed = damage(returned, other); listener.lateDamage(allowed); verify(allowed, never()).setCancelled(true);
        when(other.isInvulnerable()).thenReturn(true); denied = damage(returned, other); listener.earlyDamage(denied); verify(denied).setCancelled(true);
    }
    @Test void stopEventClosesBeforeNativeStateHasFinishedChanging() {
        start(); listener.onStop(new PlayerStopUsingItemEvent(player, equipment.get(EquipmentSlot.OFF_HAND), 8));
        assertFalse(hit(arrow(Arrow.class, true)).isCancelled()); assertFalse(cooling());
        start(); assertTrue(hit(arrow(Arrow.class, true)).isCancelled());
    }
}
