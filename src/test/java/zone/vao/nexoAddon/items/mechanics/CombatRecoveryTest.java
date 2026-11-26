package zone.vao.nexoAddon.items.mechanics;

import static org.bukkit.inventory.EquipmentSlot.CHEST;
import static org.bukkit.inventory.EquipmentSlot.HAND;
import static org.bukkit.inventory.EquipmentSlot.HEAD;
import static org.bukkit.inventory.EquipmentSlot.OFF_HAND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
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
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.projectiles.BlockProjectileSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;

class CombatRecoveryTest {
    static {
        var ignored = IncomingDamageListenerTest.EFFECT;
        doAnswer(c -> mock(Attribute.class)).when(Registry.ATTRIBUTE).getOrThrow(any(net.kyori.adventure.key.Key.class));
    }
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, CombatRecoveryMechanic> configs = new HashMap<>();
    private final Map<String, Set<String>> memberships = new HashMap<>();
    private final Map<LivingEntity, List<Runnable>> watchers = new IdentityHashMap<>();
    private final List<Double> requested = new ArrayList<>();
    private Player player;
    private LivingEntity target;
    private double health, maximum, targetHealth;
    private long now;
    private boolean remote;
    private CombatRecoveryListener listener;
    private Consumer<EntityRegainHealthEvent> eventHandler;

    @BeforeEach void setup() {
        now = 1000; health = 10; maximum = 20; targetHealth = 20;
        player = mock(Player.class); when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true); when(player.isValid()).thenReturn(true); when(player.getHealth()).thenAnswer(c -> health);
        doAnswer(c -> { health = c.getArgument(0); return null; }).when(player).setHealth(anyDouble());
        var attribute = mock(AttributeInstance.class); when(attribute.getValue()).thenAnswer(c -> maximum); when(player.getAttribute(Attribute.MAX_HEALTH)).thenReturn(attribute);
        var inventory = mock(PlayerInventory.class); when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(c -> equipment.get(c.getArgument(0)));
        var world = mock(World.class); when(world.getName()).thenReturn("world"); when(player.getWorld()).thenReturn(world);
        target = mock(Zombie.class); when(target.getUniqueId()).thenReturn(UUID.randomUUID()); when(target.getHealth()).thenAnswer(c -> targetHealth);
        eventHandler = e -> {};
        equip("medic", CHEST); configs.put("medic", parse(yaml())); listener = listener(); listener.recover(player);
    }
    private CombatRecoveryListener listener() {
        return new CombatRecoveryListener(ids::get, configs::get, id -> memberships.getOrDefault(id, Set.of()), i -> i,
            (entity, task) -> { watchers.computeIfAbsent(entity, k -> new ArrayList<>()).add(task); return () -> watchers.get(entity).remove(task); },
            e -> !remote || e != player,
            (p, amount, budget, allowed) -> RecoveryHealing.apply(p, amount, budget, allowed, event -> {
                requested.add(event.getAmount()); listener.onHeal(event); eventHandler.accept(event);
            }), () -> now, event -> {}, error -> { throw new AssertionError(error); });
    }
    private YamlConfiguration yaml() {
        var y = new YamlConfiguration(); y.set("id", "medic"); y.set("slot", "armor_chest"); y.set("wait", "8s");
        y.set("amount", 1); y.set("interval", "2s"); y.set("budget", 6); y.set("max_duration", "30s"); return y;
    }
    private CombatRecoveryMechanic parse(YamlConfiguration y) { return CombatRecoveryMechanic.fromSection(y); }
    private ItemStack equip(String id, EquipmentSlot slot) {
        var item = mock(ItemStack.class); when(item.getAmount()).thenReturn(1); when(item.getType()).thenReturn(Material.IRON_CHESTPLATE);
        ids.put(item, id); equipment.put(slot, item); return item;
    }
    private EntityDamageEvent damage(LivingEntity victim, Entity source, EntityDamageEvent.DamageCause cause) {
        EntityDamageEvent event;
        if (source == null) event = mock(EntityDamageEvent.class);
        else { var hit = mock(EntityDamageByEntityEvent.class); when(hit.getDamager()).thenReturn(source); event = hit; }
        when(event.getEntity()).thenReturn(victim); when(event.getFinalDamage()).thenReturn(2.0); when(event.getCause()).thenReturn(cause);
        listener.onDamage(event); return event;
    }
    private void incoming() { damage(player, target, EntityDamageEvent.DamageCause.ENTITY_ATTACK); health -= 2; tick(); }
    private void outgoing() { damage(target, player, EntityDamageEvent.DamageCause.ENTITY_ATTACK); targetHealth -= 2; tick(); }
    private void tickEntity(LivingEntity entity) { new ArrayList<>(watchers.getOrDefault(entity, List.of())).forEach(Runnable::run); }
    private void tick() { for (int pass = 0; pass < 2; pass++) for (var entity : new ArrayList<>(watchers.keySet())) tickEntity(entity); }
    private void advance(long millis) { now += millis; tick(); }

    @Test void injuredHealthAloneEquipJoinAndReloadNeverStartPhase() {
        advance(60000); assertEquals(10, health); assertTrue(requested.isEmpty());
        listener.reload(); listener.recover(player); equip("medic", CHEST); advance(60000); assertTrue(requested.isEmpty());
    }
    @Test void firstHealAtEightSecondsThenEveryTwoSecondsUpToSixPoints() {
        incoming(); assertEquals(8, health); advance(7999); assertTrue(requested.isEmpty()); advance(1); assertEquals(9, health);
        advance(1999); assertEquals(9, health); advance(1); assertEquals(10, health);
        for (int i = 0; i < 4; i++) advance(2000);
        assertEquals(14, health); assertEquals(6, requested.size()); advance(100000); assertEquals(14, health);
    }
    @Test void outgoingDamageArmsRecoveryAndNewCombatRestartsWaitAndBudget() {
        outgoing(); advance(8000); assertEquals(11, health);
        outgoing(); advance(7999); assertEquals(11, health); advance(1); assertEquals(12, health);
        for (int i = 0; i < 5; i++) advance(2000); assertEquals(17, health); advance(10000); assertEquals(17, health);
    }
    @Test void environmentalDamageInterruptsAndRestartsWait() {
        outgoing(); advance(8000); assertEquals(11, health);
        damage(player, null, EntityDamageEvent.DamageCause.FALL); health -= 2; tick();
        advance(7999); assertEquals(9, health); advance(1); assertEquals(10, health);
    }
    @Test void cancelledZeroAbsorbedAndUnappliedHitsNeverArm() {
        var e = damage(player, target, EntityDamageEvent.DamageCause.ENTITY_ATTACK); when(e.isCancelled()).thenReturn(true); health -= 2; tick();
        e = damage(player, target, EntityDamageEvent.DamageCause.ENTITY_ATTACK); when(e.getFinalDamage()).thenReturn(0.0); health -= 2; tick();
        damage(player, target, EntityDamageEvent.DamageCause.ENTITY_ATTACK); tick();
        damage(target, player, EntityDamageEvent.DamageCause.ENTITY_ATTACK); tick(); advance(10000); assertTrue(requested.isEmpty());
    }
    @Test void rejectedHitsDoNotResetExistingWait() {
        outgoing(); advance(7000); var e = damage(player, target, EntityDamageEvent.DamageCause.ENTITY_ATTACK); when(e.isCancelled()).thenReturn(true); tick();
        advance(1000); assertEquals(11, health);
    }
    @Test void projectileShooterGetsOutgoingCombatEvenAfterProjectileIsRemoved() {
        var arrow = mock(Arrow.class); when(arrow.getShooter()).thenReturn(player);
        damage(target, arrow, EntityDamageEvent.DamageCause.PROJECTILE); targetHealth -= 2; tick(); advance(8000); assertEquals(11, health);
    }
    @Test void attributedMagicDamageAlsoCountsAsOutgoingCombat() {
        var potion = mock(ThrownPotion.class); when(potion.getShooter()).thenReturn(player);
        damage(target, potion, EntityDamageEvent.DamageCause.MAGIC); targetHealth -= 2; tick(); advance(8000); assertEquals(11, health);
    }
    @Test void nullAndBlockShootersDoNotGiveOutgoingCreditButIncomingDamageStillCounts() {
        var arrow = mock(Arrow.class); damage(target, arrow, EntityDamageEvent.DamageCause.PROJECTILE); targetHealth -= 2; tick();
        when(arrow.getShooter()).thenReturn(mock(BlockProjectileSource.class)); damage(target, arrow, EntityDamageEvent.DamageCause.PROJECTILE); targetHealth -= 2; tick();
        advance(10000); assertTrue(requested.isEmpty()); damage(player, arrow, EntityDamageEvent.DamageCause.PROJECTILE); health -= 2; tick(); advance(8000); assertEquals(9, health);
    }
    @Test void remoteShooterUsesPublishedOriginalBindingsAndHealsOnlyOnOwnerTick() {
        remote = true; var arrow = mock(Arrow.class); when(arrow.getShooter()).thenReturn(player);
        damage(target, arrow, EntityDamageEvent.DamageCause.PROJECTILE); targetHealth -= 2;
        now += 8000; tickEntity(player); assertTrue(requested.isEmpty()); tickEntity(target); assertTrue(requested.isEmpty());
        remote = false; tickEntity(player); assertEquals(11, health);
    }
    @Test void remoteShooterCannotEquipAfterImpactAndBorrowDamage() {
        equipment.clear(); tick(); remote = true;
        var arrow = mock(Arrow.class); when(arrow.getShooter()).thenReturn(player); damage(target, arrow, EntityDamageEvent.DamageCause.PROJECTILE); targetHealth -= 2;
        equip("medic", CHEST); remote = false; tick(); advance(10000); assertTrue(requested.isEmpty());
    }
    @Test void cancelledHealingCostsNoBudgetAndEndsAtRuntimeLimit() {
        eventHandler = e -> e.setCancelled(true); outgoing(); advance(8000);
        for (int i = 0; i < 3; i++) advance(2000); assertEquals(10, health);
        eventHandler = e -> {}; for (int i = 0; i < 6; i++) advance(2000); assertEquals(16, health); // still the complete original budget
        var y = yaml(); y.set("max_duration", "4s"); configs.put("medic", parse(y)); eventHandler = e -> e.setCancelled(true);
        outgoing(); advance(8000); advance(4000); eventHandler = e -> {}; advance(2000); assertEquals(16, health);
    }
    @Test void modifiedHealingChargesOnlyActualAndNeverExceedsBudget() {
        eventHandler = e -> e.setAmount(.5); outgoing(); for (int i = 0; i < 12; i++) advance(i == 0 ? 8000 : 2000);
        assertEquals(16, health); assertEquals(12, requested.size()); advance(2000); assertEquals(16, health);
    }
    @Test void increasedEventAmountIsRespectedUpToRemainingBudget() {
        eventHandler = e -> e.setAmount(4); outgoing(); advance(8000); assertEquals(14, health); advance(2000); assertEquals(16, health);
        assertEquals(List.of(1.0, 1.0), requested); advance(10000); assertEquals(16, health);
    }
    @Test void foreignHealingInsideEventIsNotDebitedFromOwnBudget() {
        eventHandler = e -> { health += 2; }; outgoing(); advance(8000); assertEquals(13, health);
        eventHandler = e -> {}; for (int i = 0; i < 5; i++) advance(2000); assertEquals(18, health); advance(2000); assertEquals(18, health);
    }
    @Test void nonFiniteNegativeZeroAndCancelledChangesGrantNothing() {
        outgoing(); for (double value : new double[]{Double.NaN, Double.POSITIVE_INFINITY, -1, 0}) {
            eventHandler = e -> e.setAmount(value); advance(requested.isEmpty() ? 8000 : 2000); assertEquals(10, health);
        }
        eventHandler = e -> {}; for (int i = 0; i < 6; i++) advance(2000); assertEquals(16, health);
    }
    @Test void fullHealthEndsWaitingOrActivePhaseAndDoesNotRestartOnMissingHealth() {
        health = 20; outgoing(); advance(8000); health = 10; advance(10000); assertEquals(10, health); assertTrue(requested.isEmpty());
        outgoing(); advance(8000); health = 20; advance(1000); health = 10; advance(10000); assertEquals(10, health); assertEquals(1, requested.size());
    }
    @Test void healCapsToCurrentMaximumAndMaximumIncreaseCannotRestartEndedPhase() {
        health = 19.5; outgoing(); advance(8000); assertEquals(20, health); maximum = 40; advance(10000); assertEquals(20, health);
    }
    @Test void maximumChangesDuringWaitAndHealAreRespected() {
        outgoing(); maximum = 10.5; advance(8000); assertEquals(10.5, health);
        health = 10; maximum = 20; outgoing(); eventHandler = e -> maximum = 10.25; advance(8000); assertEquals(10.25, health);
        maximum = 20; outgoing(); eventHandler = e -> maximum = 8; advance(8000); assertEquals(10.25, health); // never lower health as a heal
    }
    @Test void fractionalBudgetDoesNotOverspendNativeFloatPrecision() {
        var y = yaml(); y.set("amount", .1); y.set("budget", .3); configs.put("medic", parse(y));
        outgoing(); for (int i = 0; i < 15; i++) advance(i == 0 ? 8000 : 2000);
        assertTrue(health <= 10.3); assertTrue(health > 10.29);
    }
    @Test void runtimeExpiresAtBoundaryAndLagNeverProducesCatchupBurst() {
        var y = yaml(); y.set("max_duration", "4s"); configs.put("medic", parse(y)); outgoing();
        advance(8000); advance(4000); assertEquals(11, health); advance(10000); assertEquals(11, health);
        configs.put("medic", parse(yaml())); outgoing(); advance(15000); assertEquals(12, health); assertEquals(2, requested.size());
    }
    @Test void duplicateSourcesAndDispatchDoNotMultiplyHealingOrBudget() {
        var y = yaml(); y.set("slot", "any"); var m = parse(y); configs.put("medic", m); configs.put("other", m);
        equipment.clear(); equip("medic", HAND); equip("other", OFF_HAND);
        var e = damage(player, target, EntityDamageEvent.DamageCause.ENTITY_ATTACK); listener.onDamage(e); health -= 2; tick();
        for (int i = 0; i < 6; i++) advance(i == 0 ? 8000 : 2000); assertEquals(14, health); assertEquals(6, requested.size());
    }
    @Test void unequipReequipAndReplacementCannotResumeOrRefillBudget() {
        outgoing(); advance(8000); equipment.clear(); tick(); equip("medic", CHEST); advance(10000); assertEquals(11, health);
        outgoing(); advance(8000); equip("medic", CHEST); advance(2000); assertEquals(12, health); advance(10000); assertEquals(12, health);
    }
    @Test void originalAlternativeSourceContinuesWithoutMultiplyingBudget() {
        var y = yaml(); y.set("slot", "any"); var m = parse(y); configs.put("medic", m); configs.put("other", m);
        equipment.clear(); equip("medic", HAND); equip("other", OFF_HAND); outgoing(); equipment.remove(HAND); tick(); advance(8000); assertEquals(11, health);
    }
    @Test void worldAndSetPrerequisiteLossEndsPhasePermanently() {
        var y = yaml(); y.set("worlds.allow", List.of("world")); configs.put("medic", parse(y)); outgoing(); advance(8000);
        var other = mock(World.class); when(other.getName()).thenReturn("other"); var original = player.getWorld(); when(player.getWorld()).thenReturn(other); tick();
        when(player.getWorld()).thenReturn(original); advance(2000); assertEquals(11, health);
        y.set("conditions.sets", List.of(Map.of("set", "medic", "min_parts", 2))); configs.put("medic", parse(y));
        equip("hat", HEAD); memberships.put("medic", Set.of("medic")); memberships.put("hat", Set.of("medic")); outgoing(); equipment.remove(HEAD); tick(); equip("hat", HEAD); advance(8000); assertEquals(11, health);
    }
    @Test void damageDuringHealListenerPreventsOwnHealingAndRestartsWait() {
        outgoing(); eventHandler = e -> { damage(player, null, EntityDamageEvent.DamageCause.FIRE); health -= 2; };
        advance(8000); assertEquals(8, health); eventHandler = e -> {}; tick(); advance(7999); assertEquals(8, health); advance(1); assertEquals(9, health);
    }
    @Test void unequipOrLogoutInsideHealCallbackPreventsCommit() {
        outgoing(); eventHandler = e -> equipment.clear(); advance(8000); assertEquals(10, health);
        equip("medic", CHEST); outgoing(); eventHandler = e -> quit(); advance(8000); assertEquals(10, health);
    }
    private void quit() { listener.onQuit(new PlayerQuitEvent(player, net.kyori.adventure.text.Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED)); }
    @Test void reconnectReloadAndListenerReplacementDiscardActivePhaseWithoutFreshBudget() {
        outgoing(); advance(8000); quit(); listener.recover(player); advance(10000); assertEquals(11, health);
        outgoing(); advance(8000); listener.reload(); listener.recover(player); advance(10000); assertEquals(12, health);
        outgoing(); advance(8000); listener.close(); listener = listener(); listener.recover(player); advance(10000); assertEquals(13, health);
    }
    @Test void pendingReceiptsCannotFollowAcrossSessionsOrReload() {
        damage(target, player, EntityDamageEvent.DamageCause.ENTITY_ATTACK); targetHealth -= 2; quit(); listener.recover(player); tick(); advance(10000); assertTrue(requested.isEmpty());
        damage(player, target, EntityDamageEvent.DamageCause.ENTITY_ATTACK); health -= 2; listener.reload(); listener.recover(player); tick(); advance(10000); assertTrue(requested.isEmpty());
    }
    @Test void deathAndOfflineStateEndPhaseAndStaleCallbacksCannotHeal() {
        outgoing(); var callbacks = new ArrayList<>(watchers.get(player)); health = 0; when(player.isDead()).thenReturn(true);
        var death = mock(PlayerDeathEvent.class); when(death.getEntity()).thenReturn(player); listener.onDeath(death); now += 8000; callbacks.forEach(Runnable::run); assertTrue(requested.isEmpty());
        health = 10; when(player.isDead()).thenReturn(false); listener.recover(player); advance(10000); assertTrue(requested.isEmpty());
        outgoing(); when(player.isOnline()).thenReturn(false); advance(8000); assertTrue(requested.isEmpty()); when(player.isOnline()).thenReturn(true); listener.recover(player); advance(10000); assertTrue(requested.isEmpty());
    }
    @Test void lethalOutgoingHitStillCountsForLivingAttacker() {
        damage(target, player, EntityDamageEvent.DamageCause.ENTITY_ATTACK); targetHealth = 0;
        var death = mock(EntityDeathEvent.class); when(death.getEntity()).thenReturn(target); listener.onDeath(death); tick(); advance(8000); assertEquals(11, health);
    }
    @Test void removedVictimSettlesOutgoingReceiptAndReleasesPendingBarrier() {
        damage(target, player, EntityDamageEvent.DamageCause.ENTITY_ATTACK); targetHealth -= 2;
        var removed = mock(com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent.class); when(removed.getEntity()).thenReturn(target);
        listener.onRemove(removed); tick(); advance(8000); assertEquals(11, health);
    }
    @Test void distinctIdsAreIndependentAndDefinitionReloadInvalidatesExistingPhase() {
        var y = yaml(); y.set("id", "other"); y.set("slot", "armor_head"); configs.put("other", parse(y)); equip("other", HEAD);
        outgoing(); advance(8000); assertEquals(12, health);
        configs.put("medic", parse(yaml())); configs.put("other", parse(y)); advance(2000); assertEquals(12, health);
    }
    @Test void expirationDuringHealEventPreventsLateCommit() {
        outgoing(); eventHandler = e -> now += 30000; advance(8000); assertEquals(10, health);
    }
    @Test void healingBoundaryPreventsLaterHealingFromHidingRealDamage() {
        damage(player, target, EntityDamageEvent.DamageCause.ENTITY_ATTACK); health -= 2;
        var heal = mock(EntityRegainHealthEvent.class); when(heal.getEntity()).thenReturn(player); listener.onHeal(heal); health = 10;
        tick(); advance(8000); assertEquals(11, health);
    }
    @Test void cancelledReceiptCannotBorrowLaterHitsHealthLoss() {
        var first = damage(player, target, EntityDamageEvent.DamageCause.ENTITY_ATTACK); when(first.isCancelled()).thenReturn(true);
        damage(player, target, EntityDamageEvent.DamageCause.ENTITY_ATTACK); tick(); advance(10000); assertTrue(requested.isEmpty());
    }
    @Test void strictConfigurationConflictsAndExample() throws Exception {
        for (String key : List.of("typo", "uses.max", "conditions.typo")) { var y = yaml(); y.set(key, 1); assertThrows(IllegalArgumentException.class, () -> parse(y)); }
        for (Object value : List.of(0, -1, Double.NaN, true)) { var y = yaml(); y.set("budget", value); assertThrows(IllegalArgumentException.class, () -> parse(y)); }
        for (String key : List.of("interval", "max_duration")) { var y = yaml(); y.set(key, "0s"); assertThrows(IllegalArgumentException.class, () -> parse(y)); }
        var a = new Mechanics("a"); var b = new Mechanics("b"); a.setCombatRecoveryMechanic(parse(yaml())); var y = yaml(); y.set("budget", 7); b.setCombatRecoveryMechanic(parse(y));
        CombatRecoveryMechanic.validateDefinitions(List.of(a, b), message -> {}); assertNull(a.getCombatRecoveryMechanic()); assertNull(b.getCombatRecoveryMechanic());
        try (var stream = getClass().getClassLoader().getResourceAsStream("examples/COMBAT_RECOVERY_CONFIG_EXAMPLE.yml")) {
            assertNotNull(stream); var sample = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
            var m = CombatRecoveryMechanic.fromSection(sample.getConfigurationSection("feldsanitaeter.Mechanics.combat_recovery"));
            assertEquals(8, m.ability().waitSeconds()); assertEquals(2, m.ability().intervalSeconds()); assertEquals(1, m.ability().amount()); assertEquals(6, m.ability().budget());
        }
    }
}
