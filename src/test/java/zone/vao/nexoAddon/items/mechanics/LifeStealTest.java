package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyDouble;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Cow;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LifeStealTest {
    static {
        var ignored = IncomingDamageListenerTest.EFFECT;
        doAnswer(c -> mock(Attribute.class)).when(Registry.ATTRIBUTE).getOrThrow(any(net.kyori.adventure.key.Key.class));
    }
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, LifeSteal> configs = new HashMap<>();
    private final Map<String, Set<String>> memberships = new HashMap<>();
    private final Map<LivingEntity, Double> hp = new IdentityHashMap<>();
    private final List<Double> heals = new ArrayList<>();
    private Player player;
    private LivingEntity target;
    private LifeStealListener listener;
    private double maximum = 20, roll;
    private long now = 1000;
    private boolean permitted = true;
    private Consumer<EntityRegainHealthEvent> healHandler = e -> {};

    @BeforeEach void setup() {
        player = living(Player.class, EntityType.PLAYER, 10); when(player.isOnline()).thenReturn(true);
        var inv = mock(PlayerInventory.class); when(player.getInventory()).thenReturn(inv);
        when(inv.getItem(any(EquipmentSlot.class))).thenAnswer(c -> equipment.get(c.getArgument(0)));
        when(player.getPersistentDataContainer()).thenReturn(ProjectileReflectTest.pdc());
        var attribute = mock(AttributeInstance.class); when(attribute.getValue()).thenAnswer(c -> maximum);
        when(player.getAttribute(Attribute.MAX_HEALTH)).thenReturn(attribute);
        target = living(Cow.class, EntityType.COW, 20);
        equip("vampire", EquipmentSlot.HAND); configure("percentage: 10");
        listener = listener();
    }
    private <T extends LivingEntity> T living(Class<T> type, EntityType entityType, double health) {
        T e = mock(type); hp.put(e, health); when(e.getUniqueId()).thenReturn(UUID.randomUUID()); when(e.getType()).thenReturn(entityType);
        when(e.isValid()).thenReturn(true); when(e.getHealth()).thenAnswer(c -> hp.get(e));
        doAnswer(c -> { hp.put(e, c.getArgument(0)); return null; }).when(e).setHealth(anyDouble());
        var world = mock(World.class); when(world.getName()).thenReturn("world"); when(e.getWorld()).thenReturn(world); return e;
    }
    private ItemStack equip(String id, EquipmentSlot slot) {
        var item = mock(ItemStack.class); when(item.getType()).thenReturn(Material.DIAMOND_SWORD); when(item.getAmount()).thenReturn(1);
        ids.put(item, id); equipment.put(slot, item); return item;
    }
    private LifeStealListener listener() {
        return new LifeStealListener(ids::get, configs::get, id -> memberships.getOrDefault(id, Set.of()), i -> i,
            (p, t) -> permitted, (p, amount, budget, allowed) -> RecoveryHealing.apply(p, amount, budget, allowed, event -> {
                heals.add(event.getAmount()); listener.beforeHeal(event); healHandler.accept(event); listener.afterHeal(event);
            }), () -> now, () -> roll, e -> {}, e -> { throw new AssertionError(e); });
    }
    private YamlConfiguration yaml(String text) {
        var y = new YamlConfiguration(); try { y.loadFromString(text); } catch (Exception e) { throw new AssertionError(e); } return y;
    }
    private void configure(String text) { configs.put("vampire", LifeSteal.fromSection(yaml(text))); }
    private EntityDamageByEntityEvent event(Entity damager, double finalDamage) {
        var e = mock(EntityDamageByEntityEvent.class); when(e.getEntity()).thenReturn(target); when(e.getDamager()).thenReturn(damager);
        when(e.getCause()).thenReturn(damager instanceof Projectile ? EntityDamageEvent.DamageCause.PROJECTILE : EntityDamageEvent.DamageCause.ENTITY_ATTACK);
        when(e.getFinalDamage()).thenReturn(finalDamage); return e;
    }
    private EntityDamageByEntityEvent hit(double finalDamage, double actualLoss) {
        var e = event(player, finalDamage); listener.begin(e); listener.finish(e); hp.put(target, Math.max(0, target.getHealth() - actualLoss)); return e;
    }
    private boolean cooling() { return PersistentCooldowns.active(player, LifeStealListener.COOLDOWN, now); }
    private void health(double expected) { assertEquals(expected, player.getHealth(), 0.00001); }

    @Test void oldMinimalDefaultsAndFourArgumentConstructorRemainCompatible() {
        var m = configs.get("vampire"); assertEquals(new LifeSteal(10, 0, 0, false), m);
        assertEquals(1, m.options().chance()); assertEquals(0, m.options().cooldownSeconds()); assertTrue(m.options().melee());
        assertFalse(m.options().projectiles()); assertEquals("mainhand", m.options().slot());
        assertTrue(m.options().targets().pvp()); assertFalse(m.options().excludePets()); assertFalse(m.options().targets().excludeBosses());
        hit(10, 10); health(10); listener.flush(); health(11); assertFalse(cooling());
    }
    @Test void actualOldExampleFileIsAnUnchangedRegressionFixture() throws Exception {
        byte[] old, current;
        try (var in = getClass().getResourceAsStream("/lifesteal-legacy.yml")) { old = Objects.requireNonNull(in).readAllBytes(); }
        try (var in = getClass().getResourceAsStream("/examples/LIFESTEAL_CONFIG_EXAMPLE.yml")) { current = Objects.requireNonNull(in).readAllBytes(); }
        assertArrayEquals(old, current);
        var y = YamlConfiguration.loadConfiguration(new InputStreamReader(new ByteArrayInputStream(old), StandardCharsets.UTF_8));
        assertEquals(new LifeSteal(10, .5, 5, false), LifeSteal.fromSection(y.getConfigurationSection("vampire_sword.Mechanics.lifesteal")));
        assertEquals(new LifeSteal(25, 1, 10, true), LifeSteal.fromSection(y.getConfigurationSection("blood_axe.Mechanics.lifesteal")));
        assertEquals(new LifeSteal(5, 0, 0, false), LifeSteal.fromSection(y.getConfigurationSection("basic_vampire_dagger.Mechanics.lifesteal")));
    }
    @Test void legacyBoundsUnitsNumericCoercionAndLargePercentageRemain() {
        assertEquals(10, LifeSteal.fromSection(yaml("min_heal: 0")).percentage());
        var y = yaml("percentage: 150\nmin_heal: -1\nmax_heal: -1\nignored_legacy_field: value\nuses: ignored");
        assertEquals(3, LifeSteal.fromSection(y).healing(2));
        y.set("percentage", "25.0"); assertEquals(y.getDouble("percentage", 10), LifeSteal.fromSection(y).percentage());
        assertEquals(.5, new LifeSteal(10, .5, 5, false).healing(2));
        assertEquals(5, new LifeSteal(25, 1, 5, true).healing(100));
    }
    @Test void zeroHealthLossNeverUsesMinimumEvenWithPositiveEventDamage() {
        configure("percentage: 10\nmin_heal: 5"); hit(0, 0); listener.flush(); hit(10, 0); listener.flush();
        health(10); assertTrue(heals.isEmpty()); assertFalse(cooling());
    }
    @Test void minimumIsCappedByRealLossAndOverkillCannotHealFromMissingHealth() {
        configure("percentage: 10\nmin_heal: 5"); hp.put(target, .25); hit(100, .25); listener.flush(); health(10.25);
    }
    @Test void lethalOverkillWithoutMinimumUsesOnlyRemainingLife() {
        hp.put(target, 1.0); hit(100, 1); when(target.isDead()).thenReturn(true); listener.flush(); health(10.1);
    }
    @Test void absorptionAndFinalDamageCapAreNotHealthLoss() {
        hit(0, 0); listener.flush(); health(10);
        hit(2, 2); listener.flush(); health(10.2);
        hit(1, 3); listener.flush(); health(10.3); // unrelated/uncertain extra loss is never overcredited
    }
    @Test void multipleHitsInOneTickAllocateEachHealthSegmentOnlyOnce() {
        hit(4, 4); hit(6, 6); listener.flush(); health(11); assertEquals(2, heals.size()); listener.flush(); health(11);
    }
    @Test void nestedDamageBeforeOuterMonitorAllocatesInnerAndOuterSeparately() {
        var outer = event(player, 4); listener.begin(outer);
        hit(2, 2); listener.finish(outer); hp.put(target, target.getHealth() - 4);
        listener.flush(); health(10.6); assertEquals(2, heals.size());
    }
    @Test void untrackedForeignHitCannotBeAttributedToPreviousLifestealHit() {
        hit(2, 2); var foreign = event(mock(Zombie.class), 8); listener.begin(foreign); listener.finish(foreign); hp.put(target, target.getHealth() - 8);
        listener.flush(); health(10.2);
    }
    @Test void healingBetweenHitsDoesNotMergeTheirHealthLoss() {
        hit(2, 2); var heal = new EntityRegainHealthEvent(target, 2, EntityRegainHealthEvent.RegainReason.CUSTOM);
        listener.beforeHeal(heal); listener.afterHeal(heal); hp.put(target, 20.0); hit(3, 3); listener.flush(); health(10.5);
    }
    @Test void lateCancellationOrFinalZeroDiscardsObservedLoss() {
        configure("percentage: 10\nmin_heal: 5"); var cancelled = hit(10, 2); when(cancelled.isCancelled()).thenReturn(true);
        var zero = hit(10, 2); when(zero.getFinalDamage()).thenReturn(0.0); listener.flush(); health(10); assertTrue(heals.isEmpty());
    }
    @Test void duplicateEventAndMultipleEquippedCopiesDoNotMultiplyHealing() {
        configure("percentage: 10\nslot: any"); equip("vampire", EquipmentSlot.OFF_HAND);
        var e = hit(10, 10); listener.begin(e); listener.finish(e); listener.flush(); health(11); assertEquals(1, heals.size());
    }
    @Test void fullHealthAndCancelledOrZeroHealingStartNoCooldown() {
        configure("percentage: 10\ncooldown: 2s"); hp.put(player, 20.0); hit(2, 2); listener.flush(); assertFalse(cooling()); assertTrue(heals.isEmpty());
        hp.put(player, 10.0); healHandler = e -> e.setCancelled(true); hit(2, 2); listener.flush(); health(10); assertFalse(cooling());
        healHandler = e -> e.setAmount(0); hit(2, 2); listener.flush(); health(10); assertFalse(cooling());
    }
    @Test void modifiedHealingAndChangedMaximumAreRespectedWithinConfiguredCap() {
        configure("percentage: 10\nmax_heal: 2\ncooldown: 2"); healHandler = e -> { e.setAmount(8); maximum = 11; };
        hit(10, 10); listener.flush(); health(11); assertTrue(cooling());
    }
    @Test void modifiedHealingCanDecreaseOrIncreaseAndForeignHealingIsNotOurSuccess() {
        healHandler = e -> e.setAmount(.5); hit(10, 10); listener.flush(); health(10.5);
        healHandler = e -> e.setAmount(2); hit(2, 2); listener.flush(); health(12.5);
        configure("percentage: 10\ncooldown: 2"); healHandler = e -> { hp.put(player, player.getHealth() + 1); e.setCancelled(true); };
        hit(2, 2); listener.flush(); health(13.5); assertFalse(cooling());
    }
    @Test void cooldownSurvivesSwapReloadQuitAndListenerReplacement() {
        configure("percentage: 10\ncooldown: 2"); hit(2, 2); listener.flush(); assertTrue(cooling());
        equip("vampire", EquipmentSlot.HAND); listener.reload();
        listener.onQuit(new PlayerQuitEvent(player, net.kyori.adventure.text.Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        listener = listener(); hit(2, 2); listener.flush(); health(10.2);
        now += 2000; hit(2, 2); listener.flush(); health(10.4);
    }
    @Test void sameTickCooldownIsStartedByFirstActuallyGrantedHealOnly() {
        configure("percentage: 10\ncooldown: 2"); hit(2, 2); hit(2, 2); listener.flush(); health(10.2); assertEquals(1, heals.size());
    }
    @Test void hitDuringCooldownCannotWaitInQueueUntilDeadlineExpires() {
        configure("percentage: 10\ncooldown: 2"); hit(2, 2); listener.flush(); health(10.2);
        now += 1999; hit(2, 2); now++; listener.flush(); health(10.2);
        hit(2, 2); listener.flush(); health(10.4);
    }
    @Test void chanceDefaultsToOneAndOptionalFailedRollSpendsNothing() {
        configure("percentage: 10\nchance: 0.5\ncooldown: 2"); roll = .5; hit(2, 2); listener.flush(); health(10); assertFalse(cooling());
        roll = .49; hit(2, 2); listener.flush(); health(10.2); assertTrue(cooling());
    }
    @Test void defaultPvpPetsAndBossesAreUnrestrictedExceptHistoricalUndeadList() {
        target = living(Player.class, EntityType.PLAYER, 20); hit(2, 2); listener.flush(); health(10.2);
        var wolf = living(Wolf.class, EntityType.WOLF, 20); when(wolf.isTamed()).thenReturn(true); target = wolf; hit(2, 2); listener.flush(); health(10.4);
        target = living(EnderDragon.class, EntityType.ENDER_DRAGON, 20); hit(2, 2); listener.flush(); health(10.6);
        target = living(Zombie.class, EntityType.ZOMBIE, 20); hit(2, 2); listener.flush(); health(10.6);
        configure("percentage: 10\naffect_undead: true"); hit(2, 2); listener.flush(); health(10.8);
    }
    @Test void explicitTargetFieldsAddOnlyRequestedRestrictions() {
        configure("percentage: 10\ntargets:\n  pvp: false"); target = living(Player.class, EntityType.PLAYER, 20); hit(2, 2); listener.flush(); health(10);
        target = living(Wolf.class, EntityType.WOLF, 20); when(((Wolf) target).isTamed()).thenReturn(true); hit(2, 2); listener.flush(); health(10.2);
        configure("percentage: 10\ntargets:\n  exclude_pets: true"); hit(2, 2); listener.flush(); health(10.2);
        target = living(Cow.class, EntityType.COW, 20); configure("percentage: 10\ntargets:\n  deny: [COW]"); hit(2, 2); listener.flush(); health(10.2);
    }
    @Test void explicitSlotsWorldsSetsAndSourceBindingAreApplied() {
        configure("percentage: 10\nslot: offhand"); hit(2, 2); listener.flush(); health(10);
        equip("vampire", EquipmentSlot.OFF_HAND); hit(2, 2); listener.flush(); health(10.2);
        configure("percentage: 10\nworlds:\n  deny: [world]"); hit(2, 2); listener.flush(); health(10.2);
        configure("percentage: 10\nconditions:\n  sets:\n    - set: vampire\n      min_parts: 1\n      slots: [mainhand]"); hit(2, 2); listener.flush(); health(10.2);
        memberships.put("vampire", Set.of("vampire")); hit(2, 2); listener.flush(); health(10.4);
    }
    @Test void protectionIsRecheckedButEarnedMeleeHitIsNotRedirectedOrLostOnWeaponSwap() {
        permitted = false; hit(2, 2); permitted = true; listener.flush(); health(10);
        hit(2, 2); permitted = false; listener.flush(); health(10);
        permitted = true; hit(2, 2); equip("vampire", EquipmentSlot.HAND); listener.flush(); health(10.2);
    }
    private Arrow shot(boolean capture) {
        var arrow = mock(Arrow.class); when(arrow.getUniqueId()).thenReturn(UUID.randomUUID()); when(arrow.getShooter()).thenReturn(player);
        when(arrow.isValid()).thenReturn(true); when(arrow.getPersistentDataContainer()).thenReturn(ProjectileReflectTest.pdc());
        if (capture) listener.onBow(new EntityShootBowEvent(player, equipment.get(EquipmentSlot.HAND), null, arrow, EquipmentSlot.HAND, 1, true));
        return arrow;
    }
    @Test void projectilesAreOffByDefaultAndRequireCapturedLaunchingItem() {
        var arrow = shot(true); var e = event(arrow, 2); listener.begin(e); listener.finish(e); hp.put(target, 18.0); listener.flush(); health(10);
        configure("percentage: 10\nprojectiles: true\nmelee: false");
        arrow = shot(false); e = event(arrow, 2); listener.begin(e); listener.finish(e); hp.put(target, 16.0); listener.flush(); health(10);
        arrow = shot(true); e = event(arrow, 2); listener.begin(e); listener.finish(e); hp.put(target, 14.0); listener.flush(); health(10.2);
        hit(2, 2); listener.flush(); health(10.2);
    }
    @Test void swappingLaunchingItemAndReflectedOrCancelledShotsDoNotGrantHealing() {
        configure("percentage: 10\nprojectiles: true"); var arrow = shot(true); equip("vampire", EquipmentSlot.HAND);
        var e = event(arrow, 2); listener.begin(e); listener.finish(e); hp.put(target, 18.0); listener.flush(); health(10);
        arrow = shot(true); arrow.getPersistentDataContainer().set(ProjectileReflectListener.REFLECTOR, org.bukkit.persistence.PersistentDataType.STRING, "owner");
        e = event(arrow, 2); listener.begin(e); listener.finish(e); hp.put(target, 16.0); listener.flush(); health(10);
        arrow = shot(false); var launch = new EntityShootBowEvent(player, equipment.get(EquipmentSlot.HAND), null, arrow, EquipmentSlot.HAND, 1, true);
        listener.onBow(launch); launch.setCancelled(true); e = event(arrow, 2); listener.begin(e); listener.finish(e); hp.put(target, 14.0); listener.flush(); health(10);
    }
    @Test void reactionProvenanceAndReentrantHealingCannotProduceChains() {
        TriggerEvents.reaction(() -> { hit(2, 2); return true; }); listener.flush(); health(10);
        healHandler = e -> { hit(2, 2); listener.flush(); };
        hit(2, 2); listener.flush(); listener.flush(); health(10.2); assertEquals(1, heals.size());
    }
    @Test void invalidNewOptionsAreRejectedButLegacyUnboundedValuesRemain() {
        for (String text : List.of("chance: 2", "chance: .NaN", "projectiles: maybe", "slot: inventory", "cooldown: -1", "targets: nope", "targets:\n  pvp: maybe"))
            assertThrows(IllegalArgumentException.class, () -> LifeSteal.fromSection(yaml("percentage: 10\n" + text)));
        assertEquals(3, new LifeSteal(150, 0, 0, true).healing(2));
        assertEquals(0, new LifeSteal(Double.NaN, 0, 0, true).healing(2));
    }
    @Test void actualItemLoaderRetainsPercentageActivationAndDoesNotMutateYaml() throws Exception {
        var method = zone.vao.nexoAddon.utils.ItemConfigUtil.class.getDeclaredMethod("loadLifeStealMechanic", org.bukkit.configuration.ConfigurationSection.class, zone.vao.nexoAddon.items.Mechanics.class);
        method.setAccessible(true);
        var m = new zone.vao.nexoAddon.items.Mechanics("old"); var y = yaml("Mechanics:\n  lifesteal:\n    cooldown: 2");
        method.invoke(null, y, m); assertNull(m.getLifeSteal());
        y = yaml("Mechanics:\n  lifesteal:\n    percentage: 10.0\n    min_heal: 0.5\n    max_heal: 5.0\n    affect_undead: false");
        String before = y.saveToString(); method.invoke(null, y, m);
        assertEquals(new LifeSteal(10, .5, 5, false), m.getLifeSteal()); assertEquals(before, y.saveToString());
    }
    @Test void breakingOriginalWeaponAfterHitDoesNotEraseEarnedMeleeHealing() {
        var original = equipment.get(EquipmentSlot.HAND); hit(2, 2);
        when(original.getAmount()).thenReturn(0); equipment.clear(); listener.flush(); health(10.2);
    }
    @Test void cancelledFirstHealDoesNotReserveCooldownAgainstNextSameTickHit() {
        configure("percentage: 10\ncooldown: 2"); healHandler = e -> { if (heals.size() == 1) e.setCancelled(true); };
        hit(2, 2); hit(3, 3); listener.flush(); health(10.3); assertTrue(cooling()); assertEquals(2, heals.size());
    }
    @Test void cooldownSettlementUsesEventOrderAcrossDifferentVictims() {
        configure("percentage: 10\ncooldown: 2"); hit(2, 2); target = living(Cow.class, EntityType.COW, 20); hit(10, 10);
        listener.flush(); health(10.2); assertEquals(1, heals.size());
    }
    @Test void newExampleLoadsWithoutChangingOldDefaults() throws Exception {
        try (var in = getClass().getResourceAsStream("/examples/LIFESTEAL_COOLDOWN_CONFIG_EXAMPLE.yml")) {
            var y = YamlConfiguration.loadConfiguration(new InputStreamReader(Objects.requireNonNull(in), StandardCharsets.UTF_8));
            var m = LifeSteal.fromSection(y.getConfigurationSection("blutklinge.Mechanics.lifesteal"));
            assertEquals(10, m.percentage()); assertEquals(2, m.maxHeal()); assertEquals(2, m.options().cooldownSeconds());
            assertFalse(m.options().targets().pvp()); assertTrue(m.options().excludePets()); assertFalse(m.options().projectiles());
        }
    }
}
