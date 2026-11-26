package zone.vao.nexoAddon.items.mechanics;

import static org.bukkit.inventory.EquipmentSlot.HAND;
import static org.bukkit.inventory.EquipmentSlot.HEAD;
import static org.bukkit.inventory.EquipmentSlot.OFF_HAND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import io.papermc.paper.event.entity.EntityEquipmentChangedEvent;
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
import java.util.function.BiPredicate;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Wither;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;

class HitComboTest {
    private static final PotionEffectType SLOW = IncomingDamageListenerTest.EFFECT;
    private static final PotionEffectType SPEED = IncomingDamageListenerTest.effectType();
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, HitComboMechanic> configs = new HashMap<>();
    private final Map<String, Set<String>> memberships = new HashMap<>();
    private final Map<NamespacedKey, Object> data = new HashMap<>();
    private final List<Runnable> watchers = new ArrayList<>();
    private final List<PotionEffect> effects = new ArrayList<>();
    private final List<LivingEntity> affected = new ArrayList<>();
    private final Map<LivingEntity, Double> health = new IdentityHashMap<>();
    private Player player;
    private LivingEntity target;
    private World world;
    private long now;
    private boolean access, owned;
    private int settlements;
    private BiPredicate<LivingEntity, PotionEffect> apply;
    private HitComboListener listener;

    @BeforeEach void setup() {
        when(SLOW.getEffectCategory()).thenReturn(PotionEffectType.Category.HARMFUL);
        when(SPEED.getEffectCategory()).thenReturn(PotionEffectType.Category.BENEFICIAL);
        now = 1000; access = owned = true;
        world = mock(World.class); when(world.getName()).thenReturn("world");
        player = living(Player.class, EntityType.PLAYER); when(player.isOnline()).thenReturn(true);
        var inventory = mock(PlayerInventory.class); when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(c -> equipment.get(c.getArgument(0)));
        var pdc = mock(PersistentDataContainer.class, c -> switch (c.getMethod().getName()) {
            case "get" -> data.get(c.getArgument(0));
            case "set" -> { data.put(c.getArgument(0), c.getArgument(2)); yield null; }
            case "remove" -> { data.remove(c.getArgument(0)); yield null; }
            default -> RETURNS_DEFAULTS.answer(c);
        });
        when(player.getPersistentDataContainer()).thenReturn(pdc);
        target = living(Zombie.class, EntityType.ZOMBIE);
        apply = (p, e) -> true; listener = listener();
        equip("hunter", HAND); configs.put("hunter", parse(yaml()));
    }
    private <T extends LivingEntity> T living(Class<T> type, EntityType entityType) {
        T entity = mock(type); when(entity.getUniqueId()).thenReturn(UUID.randomUUID());
        when(entity.isValid()).thenReturn(true); health.put(entity, 100.0);
        when(entity.getHealth()).thenAnswer(c -> health.get(entity));
        when(entity.getWorld()).thenReturn(world); when(entity.getType()).thenReturn(entityType); return entity;
    }
    private HitComboListener listener() {
        return new HitComboListener(ids::get, configs::get, id -> memberships.getOrDefault(id, Set.of()), i -> i,
            (p, task) -> { watchers.add(task); return () -> watchers.remove(task); }, t -> owned,
            (p, t) -> access, (t, e) -> { affected.add(t); effects.add(e); return apply.test(t, e); },
            () -> now, e -> settlements++, error -> { throw new AssertionError(error); });
    }
    private ItemStack equip(String id, EquipmentSlot slot) {
        var item = mock(ItemStack.class); when(item.getAmount()).thenReturn(1); when(item.getType()).thenReturn(Material.BOW);
        equipment.put(slot, item); ids.put(item, id); return item;
    }
    private YamlConfiguration yaml() {
        var y = new YamlConfiguration(); y.set("id", "hunter"); y.set("hits", 3); y.set("max_interval", "4s"); y.set("cooldown", "10s");
        y.set("action.type", "effects"); y.set("action.target", "target");
        y.set("action.effects", List.of(Map.of("type", "SLOWNESS", "amplifier", 1, "duration", 3))); return y;
    }
    private HitComboMechanic parse(YamlConfiguration y) { return HitComboMechanic.fromSection(y, n -> switch (n) { case "SLOWNESS" -> SLOW; case "SPEED" -> SPEED; default -> null; }); }
    private EntityDamageByEntityEvent event(Entity source, EntityDamageEvent.DamageCause cause) {
        var e = mock(EntityDamageByEntityEvent.class); when(e.getEntity()).thenReturn(target); when(e.getDamager()).thenReturn(source);
        when(e.getCause()).thenReturn(cause); when(e.getFinalDamage()).thenReturn(2.0); listener.onDamage(e); return e;
    }
    private EntityDamageByEntityEvent damage() { return event(player, EntityDamageEvent.DamageCause.ENTITY_ATTACK); }
    private void loseHealth() { health.compute(target, (t, h) -> h - 2); }
    private void hit() { damage(); loseHealth(); tick(); }
    private void hit(Projectile projectile) { event(projectile, EntityDamageEvent.DamageCause.PROJECTILE); loseHealth(); tick(); }
    private void tick() { new ArrayList<>(watchers).forEach(Runnable::run); }
    private boolean cooling() { return PersistentCooldowns.active(player, PersistentCooldowns.key("hit_combo", "hunter"), now); }
    private Arrow arrow() {
        var arrow = mock(Arrow.class); when(arrow.getUniqueId()).thenReturn(UUID.randomUUID()); when(arrow.getShooter()).thenReturn(player);
        when(arrow.isValid()).thenReturn(true); return arrow;
    }
    private EntityShootBowEvent launch(Projectile arrow, EquipmentSlot hand) {
        var e = mock(EntityShootBowEvent.class); when(e.getEntity()).thenReturn(player); when(e.getProjectile()).thenReturn(arrow);
        when(e.getBow()).thenReturn(equipment.get(hand)); when(e.getHand()).thenReturn(hand); listener.onBow(e); return e;
    }
    private void config(String key, Object value) { var y = yaml(); y.set(key, value); configs.put("hunter", parse(y)); }
    private void triple() { hit(); hit(); hit(); }

    @Test void thirdConfirmedHitAppliesSlownessIIAndCooldown() {
        hit(); hit(); assertTrue(effects.isEmpty()); damage(); assertTrue(effects.isEmpty()); loseHealth(); tick();
        assertEquals(List.of(target), affected); assertEquals(60, effects.getFirst().getDuration()); assertEquals(1, effects.getFirst().getAmplifier());
        assertEquals(3, settlements); assertTrue(cooling());
    }
    @Test void targetChangeResetsByDefault() {
        var first = target; hit(); hit(); target = living(Skeleton.class, EntityType.SKELETON); hit(); target = first;
        hit(); hit(); assertTrue(effects.isEmpty()); hit(); assertEquals(1, effects.size());
    }
    @Test void interleavedTargetsInOneTickKeepActualHitOrder() {
        var first = target;
        damage(); loseHealth(); damage(); loseHealth();
        target = living(Skeleton.class, EntityType.SKELETON); damage(); loseHealth();
        target = first; damage(); loseHealth(); tick();
        assertTrue(effects.isEmpty()); hit(); assertTrue(effects.isEmpty()); hit(); assertEquals(1, effects.size());
    }
    @Test void optionalIndependentTargetsStillShareCooldown() {
        config("reset_on_target_change", false); var first = target; hit(); hit(); target = living(Skeleton.class, EntityType.SKELETON); hit(); hit();
        target = first; hit(); assertEquals(List.of(first), affected); target = health.keySet().stream().filter(t -> t instanceof Skeleton).findFirst().orElseThrow();
        now += 10000; hit(); assertEquals(1, effects.size()); hit(); hit(); assertEquals(2, effects.size());
    }
    @Test void timeoutUsesGapWithInclusiveFourSecondBoundary() {
        hit(); now += 4000; hit(); now += 4000; hit(); assertEquals(1, effects.size());
        now += 10000; hit(); now += 4001; hit(); hit(); assertEquals(1, effects.size()); hit(); assertEquals(2, effects.size());
    }
    @Test void idleTimeoutCleansWatchersAndTargets() { hit(); now += 4001; tick(); assertTrue(watchers.isEmpty()); triple(); assertEquals(1, effects.size()); }
    @Test void duplicateEquipmentAndDuplicateEventCountOnce() {
        var y = yaml(); y.set("slot", "any"); var m = parse(y); configs.put("hunter", m); configs.put("other", m); equip("other", OFF_HAND);
        var e = damage(); listener.onDamage(e); loseHealth(); tick(); hit(); assertTrue(effects.isEmpty()); hit(); assertEquals(1, effects.size());
    }
    @Test void cancelledZeroAndUnappliedHitsNeverCount() {
        var e = damage(); when(e.isCancelled()).thenReturn(true); loseHealth(); tick();
        e = damage(); when(e.getFinalDamage()).thenReturn(0.0); loseHealth(); tick();
        damage(); tick(); hit(); hit(); assertTrue(effects.isEmpty()); hit(); assertEquals(1, effects.size());
    }
    @Test void laterDamageCannotLendHealthLossToEarlierUnappliedHit() { damage(); damage(); loseHealth(); tick(); hit(); assertTrue(effects.isEmpty()); hit(); assertEquals(1, effects.size()); }
    @Test void healBoundaryPreservesRealLoss() {
        damage(); loseHealth(); var heal = mock(EntityRegainHealthEvent.class); when(heal.getEntity()).thenReturn(target); listener.onHeal(heal);
        health.put(target, 100.0); tick(); hit(); hit(); assertEquals(1, effects.size());
    }
    @Test void arrowsRequireLaunchProvenance() { var arrow = arrow(); hit(arrow); launch(arrow, HAND); hit(arrow); hit(arrow); assertTrue(effects.isEmpty()); hit(arrow); assertEquals(1, effects.size()); }
    @Test void weaponEquippedOnlyAfterLaunchCannotClaimForeignArrow() {
        equipment.clear(); var arrow = arrow(); launch(arrow, HAND); equip("hunter", HAND); hit(arrow); hit(arrow); hit(arrow); assertTrue(effects.isEmpty());
    }
    @Test void differentBowCannotBorrowOffhandCombo() {
        var y = yaml(); y.set("slot", "any"); configs.put("hunter", parse(y)); equip("hunter", OFF_HAND); equip("plain", HAND);
        var arrow = arrow(); launch(arrow, HAND); hit(arrow); hit(arrow); hit(arrow); assertTrue(effects.isEmpty());
        launch(arrow, OFF_HAND); hit(arrow); hit(arrow); hit(arrow); assertEquals(1, effects.size());
    }
    @Test void launchCancellationIsRecheckedAfterMonitor() { var a = arrow(); var e = launch(a, HAND); when(e.isCancelled()).thenReturn(true); hit(a); hit(a); hit(a); assertTrue(effects.isEmpty()); tick(); assertTrue(watchers.isEmpty()); }
    @Test void sameIdReplacementBeforeLaunchCaptureCannotClaimOriginalBow() {
        var a = arrow(); var original = equipment.get(HAND); equip("hunter", HAND);
        var e = mock(EntityShootBowEvent.class); when(e.getEntity()).thenReturn(player); when(e.getProjectile()).thenReturn(a);
        when(e.getBow()).thenReturn(original); when(e.getHand()).thenReturn(HAND); listener.onBow(e);
        hit(a); hit(a); hit(a); assertTrue(effects.isEmpty());
    }
    @Test void originalArrowCannotSurviveWeaponSwitchEvenWhenSwitchedBack() {
        var a = arrow(); launch(a, HAND); var e = mock(PlayerItemHeldEvent.class); when(e.getPlayer()).thenReturn(player); listener.onHeld(e);
        hit(a); hit(a); hit(a); assertTrue(effects.isEmpty());
    }
    @Test void replacementItemCannotClaimOriginalArrowsOrCombo() {
        var a = arrow(); launch(a, HAND); hit(a); hit(a); equip("hunter", HAND); hit(a); assertTrue(effects.isEmpty()); triple(); assertEquals(1, effects.size());
    }
    @Test void projectileReceiptSurvivesArrowRemovalAfterImpact() {
        var a = arrow(); launch(a, HAND); hit(a); hit(a); event(a, EntityDamageEvent.DamageCause.PROJECTILE); loseHealth();
        when(a.isValid()).thenReturn(false); var remove = mock(com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent.class);
        when(remove.getEntity()).thenReturn(a); listener.onRemove(remove); tick(); assertEquals(1, effects.size());
    }
    @Test void expiredAndInvalidProjectilesAreCleanedWithoutHits() {
        var a = arrow(); launch(a, HAND); now += 60001; tick(); assertTrue(watchers.isEmpty()); hit(a); assertTrue(watchers.isEmpty());
        launch(a, HAND); when(a.isValid()).thenReturn(false); tick(); assertTrue(watchers.isEmpty());
    }
    @Test void blockImpactCleansProvenanceButEntityImpactKeepsPiercingHits() {
        var a = arrow(); launch(a, HAND);
        var e = mock(ProjectileHitEvent.class); when(e.getEntity()).thenReturn(a); listener.onProjectileHit(e);
        hit(a); hit(a); hit(a); assertEquals(1, effects.size());
        now += 10000; listener.reload(); launch(a, HAND);
        when(e.getHitBlock()).thenReturn(mock(org.bukkit.block.Block.class)); listener.onProjectileHit(e); tick();
        assertTrue(watchers.isEmpty()); hit(a); hit(a); hit(a); assertEquals(1, effects.size());
    }
    @Test void equipmentChangeLatchesLostProjectileSourceBeforeReequip() {
        var a = arrow(); var original = equipment.get(HAND); launch(a, HAND); equipment.clear();
        var e = mock(EntityEquipmentChangedEvent.class); when(e.getEntity()).thenReturn(player); listener.onEquipment(e);
        equipment.put(HAND, original); hit(a); hit(a); hit(a); assertTrue(effects.isEmpty());
    }
    @Test void independentAbilityIdsEachExecuteOnce() {
        var y = yaml(); y.set("slot", "offhand"); y.set("id", "second"); configs.put("other", parse(y)); equip("other", OFF_HAND);
        triple(); assertEquals(2, effects.size()); assertTrue(cooling());
        assertTrue(PersistentCooldowns.active(player, PersistentCooldowns.key("hit_combo", "second"), now));
    }
    @Test void thrownItemUsesPaperLaunchStackIdentity() {
        var a = arrow(); var e = mock(PlayerLaunchProjectileEvent.class); when(e.getPlayer()).thenReturn(player); when(e.getProjectile()).thenReturn(a);
        when(e.getItemStack()).thenReturn(equipment.get(HAND)); listener.onThrow(e); hit(a); hit(a); hit(a); assertEquals(1, effects.size());
    }
    @Test void foreignThrownStackIsNotInferredFromCurrentWeapon() {
        var a = arrow(); var e = mock(PlayerLaunchProjectileEvent.class); when(e.getPlayer()).thenReturn(player); when(e.getProjectile()).thenReturn(a);
        when(e.getItemStack()).thenReturn(mock(ItemStack.class)); listener.onThrow(e); hit(a); hit(a); hit(a); assertTrue(effects.isEmpty());
    }
    @Test void meleeAndProjectilesCanBeDisabledSeparately() {
        config("melee", false); triple(); assertTrue(effects.isEmpty()); var a = arrow(); launch(a, HAND); hit(a); hit(a); hit(a); assertEquals(1, effects.size());
        now += 10000; listener.reload(); config("projectiles", false); launch(a, HAND); hit(a); hit(a); hit(a); assertEquals(1, effects.size()); triple(); assertEquals(2, effects.size());
    }
    @Test void failedEffectResetsComboWithoutCooldown() {
        apply = (p, e) -> false; triple(); assertEquals(1, effects.size()); assertFalse(cooling());
        apply = (p, e) -> true; hit(); hit(); assertEquals(1, effects.size()); hit(); assertEquals(2, effects.size()); assertTrue(cooling());
    }
    @Test void cooldownNeverAccumulatesHitsIncludingArrowsLaunchedDuringCooldown() {
        triple(); hit(); hit(); var a = arrow(); launch(a, HAND); now += 10000;
        hit(a); hit(a); hit(a); assertEquals(1, effects.size()); hit(); hit(); assertEquals(1, effects.size()); hit(); assertEquals(2, effects.size());
    }
    @Test void positiveSelfActionUsesExistingBeneficialRules() {
        var y = yaml(); y.set("action.target", "self"); y.set("action.effects", List.of(Map.of("type", "SPEED", "duration", 2))); configs.put("hunter", parse(y));
        triple(); assertEquals(List.of(player), affected); assertEquals(40, effects.getFirst().getDuration()); assertTrue(cooling());
    }
    @Test void protectionAndPrerequisitesRecheckedBeforeCounting() {
        hit(); damage(); access = false; loseHealth(); tick(); access = true; hit(); assertTrue(effects.isEmpty()); hit(); assertEquals(1, effects.size());
    }
    @Test void originalEquipmentLossEndsComboAndPendingHit() {
        hit(); hit(); damage(); equipment.clear(); loseHealth(); tick(); equip("hunter", HAND); hit(); hit(); assertTrue(effects.isEmpty()); hit(); assertEquals(1, effects.size());
    }
    @Test void oneRemainingOriginalSourceCanKeepCombo() {
        var y = yaml(); y.set("slot", "any"); var m = parse(y); configs.put("hunter", m); configs.put("other", m); equip("other", OFF_HAND);
        hit(); equipment.remove(HAND); hit(); hit(); assertEquals(1, effects.size());
    }
    @Test void worldAndSetLossEndCombo() {
        var y = yaml(); y.set("conditions.sets", List.of(Map.of("set", "hunterset", "min_parts", 2, "slots", List.of("mainhand", "armor_head"))));
        configs.put("hunter", parse(y)); equip("hat", HEAD); memberships.put("hunter", Set.of("hunterset")); memberships.put("hat", Set.of("hunterset"));
        hit(); hit(); equipment.remove(HEAD); tick(); equip("hat", HEAD); hit(); hit(); assertTrue(effects.isEmpty()); hit(); assertEquals(1, effects.size());
    }
    @Test void changedWorldPrerequisiteEndsPartialCombo() {
        config("worlds.allow", List.of("world")); hit(); hit();
        when(world.getName()).thenReturn("forbidden"); tick(); when(world.getName()).thenReturn("world");
        hit(); hit(); assertTrue(effects.isEmpty()); hit(); assertEquals(1, effects.size());
    }
    @Test void targetDeathAndRemovalEndComboAndPendingReceipt() {
        hit(); hit(); damage(); loseHealth(); var e = mock(EntityDeathEvent.class); when(e.getEntity()).thenReturn(target); listener.onDeath(e); tick();
        assertTrue(effects.isEmpty()); triple(); assertEquals(1, effects.size());
    }
    @Test void deadInvalidInvulnerableAndRemoteTargetsAreIgnored() {
        when(target.isDead()).thenReturn(true); triple(); when(target.isDead()).thenReturn(false);
        when(target.isValid()).thenReturn(false); triple(); when(target.isValid()).thenReturn(true);
        when(target.isInvulnerable()).thenReturn(true); triple(); when(target.isInvulnerable()).thenReturn(false);
        owned = false; triple(); assertTrue(effects.isEmpty());
    }
    @Test void pvpPetsAndBossesUseSharedFilters() {
        target = living(Player.class, EntityType.PLAYER); when(((Player) target).isOnline()).thenReturn(true); triple(); assertTrue(effects.isEmpty());
        target = living(Wolf.class, EntityType.WOLF); when(((Wolf) target).isTamed()).thenReturn(true); triple(); assertTrue(effects.isEmpty());
        target = living(Wither.class, EntityType.WITHER); triple(); assertTrue(effects.isEmpty());
        config("targets.pvp", true); target = living(Player.class, EntityType.PLAYER); when(((Player) target).isOnline()).thenReturn(true); triple(); assertEquals(1, effects.size());
    }
    @Test void reactionCallbacksCannotQueueRecursionOrCrossListenerHits() {
        var other = listener(); apply = (p, e) -> { var nested = damage(); other.onDamage(nested); loseHealth(); return true; };
        triple(); tick(); assertEquals(1, effects.size()); assertFalse(TriggerEvents.reacting());
        now += 10000; hit(); hit(); assertEquals(1, effects.size()); hit(); assertEquals(2, effects.size());
    }
    @Test void successfulUnequipCallbackStillStartsCooldown() { apply = (p, e) -> { equipment.clear(); return true; }; triple(); assertTrue(cooling()); }
    @Test void reloadQuitAndListenerReplacementClearCombosButKeepCooldowns() {
        hit(); hit(); var a = arrow(); launch(a, HAND); listener.reload(); hit(a); hit(); hit(); assertTrue(effects.isEmpty()); hit(); assertTrue(cooling());
        listener.onQuit(new PlayerQuitEvent(player, net.kyori.adventure.text.Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED)); listener.close(); listener = listener();
        triple(); assertEquals(1, effects.size()); assertTrue(cooling()); now += 10000; triple(); assertEquals(2, effects.size());
    }
    @Test void reloadInvalidatesAlreadyScheduledReceipts() {
        hit(); hit(); damage(); loseHealth(); var old = new ArrayList<>(watchers); listener.reload(); old.forEach(Runnable::run);
        assertTrue(effects.isEmpty()); assertTrue(watchers.isEmpty()); triple(); assertEquals(1, effects.size());
    }
    @Test void definitionsCannotDisagreeForOneAbilityId() {
        var a = new Mechanics("a"); var b = new Mechanics("b"); a.setHitComboMechanic(parse(yaml())); var y = yaml(); y.set("hits", 4); b.setHitComboMechanic(parse(y));
        var warnings = new ArrayList<String>(); HitComboMechanic.validateDefinitions(List.of(a, b), warnings::add);
        assertNull(a.getHitComboMechanic()); assertNull(b.getHitComboMechanic()); assertEquals(2, warnings.size());
    }
    @Test void strictConfigRejectsUnsupportedOrAmbiguousActions() {
        for (String key : List.of("typo", "uses.max", "targets.typo", "conditions.typo", "action.commands")) {
            var y = yaml(); y.set(key, 1); assertThrows(IllegalArgumentException.class, () -> parse(y), key);
        }
        for (Object value : List.of(0, -1, 1.5, Double.NaN, "3")) { var y = yaml(); y.set("hits", value); assertThrows(IllegalArgumentException.class, () -> parse(y)); }
        for (Object value : List.of(0, -1, true, "nonsense")) { var y = yaml(); y.set("max_interval", value); assertThrows(IllegalArgumentException.class, () -> parse(y)); }
        for (String key : List.of("melee", "projectiles", "reset_on_target_change")) { var y = yaml(); y.set(key, "true"); assertThrows(IllegalArgumentException.class, () -> parse(y)); }
        var y = yaml(); y.set("melee", false); y.set("projectiles", false); var disabled = y; assertThrows(IllegalArgumentException.class, () -> parse(disabled));
        y = yaml(); y.set("action.target", "self"); var self = y; assertThrows(IllegalArgumentException.class, () -> parse(self));
        y = yaml(); y.set("action.effects", List.of(Map.of("type", "SPEED"))); var positive = y; assertThrows(IllegalArgumentException.class, () -> parse(positive));
    }
    private YamlConfiguration bonusYaml() {
        var y = yaml(); y.set("action.target", "self"); y.set("action.effects", null);
        y.set("action.next_hit.factor", 1.2); y.set("action.next_hit.window", "6s"); return y;
    }
    private Double bonusHit(Entity source, EntityDamageEvent.DamageCause cause) {
        var e = mock(EntityDamageByEntityEvent.class); when(e.getEntity()).thenReturn(target); when(e.getDamager()).thenReturn(source);
        when(e.getCause()).thenReturn(cause); when(e.getDamage()).thenReturn(10.0); listener.onBonusDamage(e);
        return mockingDetails(e).getInvocations().stream().filter(i -> i.getMethod().getName().equals("setDamage"))
            .map(i -> (Double) i.getArgument(0)).findFirst().orElse(null);
    }
    @Test void comboArmsNextHitBonusThatScalesBaseDamageExactlyOnce() {
        configs.put("hunter", parse(bonusYaml())); triple();
        assertTrue(effects.isEmpty()); assertTrue(cooling());
        assertEquals(12.0, bonusHit(player, EntityDamageEvent.DamageCause.ENTITY_ATTACK), 1e-9);
        assertNull(bonusHit(player, EntityDamageEvent.DamageCause.ENTITY_ATTACK));
    }
    @Test void bonusIsInactiveBeforeComboAndAfterWindow() {
        configs.put("hunter", parse(bonusYaml())); hit(); hit();
        assertNull(bonusHit(player, EntityDamageEvent.DamageCause.ENTITY_ATTACK)); hit();
        now += 6001; assertNull(bonusHit(player, EntityDamageEvent.DamageCause.ENTITY_ATTACK));
    }
    @Test void bonusHonoursMeleeProjectileFlagsAndIgnoresForeignDamage() {
        var y = bonusYaml(); y.set("action.next_hit.melee", false); configs.put("hunter", parse(y)); triple();
        assertNull(bonusHit(player, EntityDamageEvent.DamageCause.ENTITY_ATTACK));
        assertNull(bonusHit(target, EntityDamageEvent.DamageCause.ENTITY_ATTACK));
        assertEquals(12.0, bonusHit(arrow(), EntityDamageEvent.DamageCause.PROJECTILE), 1e-9);
    }
    @Test void bonusDiesWithItsOwnerAndOnReload() {
        configs.put("hunter", parse(bonusYaml())); triple(); listener.reload();
        assertNull(bonusHit(player, EntityDamageEvent.DamageCause.ENTITY_ATTACK));
        triple(); now += 10001; triple(); var death = mock(EntityDeathEvent.class); when(death.getEntity()).thenReturn(player); listener.onDeath(death);
        assertNull(bonusHit(player, EntityDamageEvent.DamageCause.ENTITY_ATTACK));
    }
    @Test void bonusCanBeCombinedWithEffectsAndNeedsEitherOne() {
        var y = bonusYaml(); y.set("action.effects", List.of(Map.of("type", "SPEED", "amplifier", 0, "duration", 3))); configs.put("hunter", parse(y)); triple();
        assertEquals(1, effects.size()); assertEquals(12.0, bonusHit(player, EntityDamageEvent.DamageCause.ENTITY_ATTACK), 1e-9);
        var none = yaml(); none.set("action.effects", null); assertThrows(IllegalArgumentException.class, () -> parse(none));
    }
    @Test void strictNextHitConfig() {
        for (Object value : List.of(0, 0.05, 5.5, "x", Double.NaN)) { var y = bonusYaml(); y.set("action.next_hit.factor", value); assertThrows(IllegalArgumentException.class, () -> parse(y), String.valueOf(value)); }
        for (Object value : List.of(0, 61, -1, "nonsense")) { var y = bonusYaml(); y.set("action.next_hit.window", value); assertThrows(IllegalArgumentException.class, () -> parse(y), String.valueOf(value)); }
        var both = bonusYaml(); both.set("action.next_hit.melee", false); both.set("action.next_hit.projectiles", false); assertThrows(IllegalArgumentException.class, () -> parse(both));
        var typo = bonusYaml(); typo.set("action.next_hit.typo", 1); assertThrows(IllegalArgumentException.class, () -> parse(typo));
        var scalar = bonusYaml(); scalar.set("action.next_hit", 1.2); assertThrows(IllegalArgumentException.class, () -> parse(scalar));
        var missing = bonusYaml(); missing.set("action.next_hit.factor", null); assertThrows(IllegalArgumentException.class, () -> parse(missing));
    }
    @Test void shippedPolarHunterParses() throws Exception {
        try (var stream = getClass().getClassLoader().getResourceAsStream("examples/HIT_COMBO_CONFIG_EXAMPLE.yml")) {
            var y = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
            var m = HitComboMechanic.fromSection(y.getConfigurationSection("polarjaeger.Mechanics.hit_combo"), n -> SLOW);
            assertEquals(1.2, m.ability().action().nextHit().factor(), 1e-9); assertEquals(6, m.ability().action().nextHit().windowSeconds());
            assertTrue(m.ability().action().effects().isEmpty());
        }
    }
    @Test void shippedHunterBowParses() throws Exception {
        try (var stream = getClass().getClassLoader().getResourceAsStream("examples/HIT_COMBO_CONFIG_EXAMPLE.yml")) {
            assertNotNull(stream); var y = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
            var m = HitComboMechanic.fromSection(y.getConfigurationSection("jaegerbogen.Mechanics.hit_combo"), n -> SLOW);
            assertEquals(3, m.ability().hits()); assertEquals(4, m.ability().maxIntervalSeconds()); assertFalse(m.ability().melee());
            assertEquals(10, m.ability().cooldownSeconds()); assertEquals(1, m.ability().action().effects().getFirst().amplifier());
        }
    }
}
