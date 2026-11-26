package zone.vao.nexoAddon.items.mechanics;

import static org.bukkit.inventory.EquipmentSlot.CHEST;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Villager;
import org.bukkit.entity.Wither;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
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

class RetaliationPulseTest {
    private static final PotionEffectType SLOW = IncomingDamageListenerTest.EFFECT;
    private static final PotionEffectType WEAK = mock(PotionEffectType.class);
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, RetaliationPulseMechanic> configs = new HashMap<>();
    private final Map<NamespacedKey, Object> data = new HashMap<>();
    private final List<Runnable> watchers = new ArrayList<>();
    private final List<LivingEntity> applied = new ArrayList<>();
    private final List<PotionEffect> effects = new ArrayList<>();
    private final Map<LivingEntity, Double> distances = new IdentityHashMap<>();
    private final List<LivingEntity> nearby = new ArrayList<>();
    private final Set<LivingEntity> blind = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<LivingEntity> denied = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<LivingEntity> immune = Collections.newSetFromMap(new IdentityHashMap<>());
    private Player player;
    private World world;
    private double health;
    private long now;
    private int rolls, protectionChecks;
    private boolean owned;
    private Consumer<LivingEntity> onApply = t -> {};
    private RetaliationPulseListener listener;

    @BeforeEach void setup() {
        when(SLOW.getEffectCategory()).thenReturn(PotionEffectType.Category.HARMFUL);
        when(WEAK.getEffectCategory()).thenReturn(PotionEffectType.Category.HARMFUL);
        health = 20; now = 1000; owned = true;
        world = mock(World.class); when(world.getName()).thenReturn("world");
        player = living(Player.class, EntityType.PLAYER); when(player.isOnline()).thenReturn(true);
        when(player.getHealth()).thenAnswer(c -> health);
        var inventory = mock(PlayerInventory.class); when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(c -> equipment.get(c.getArgument(0)));
        var pdc = mock(PersistentDataContainer.class, c -> switch (c.getMethod().getName()) {
            case "get" -> data.get(c.getArgument(0));
            case "set" -> { data.put(c.getArgument(0), c.getArgument(2)); yield null; }
            case "remove" -> { data.remove(c.getArgument(0)); yield null; }
            default -> RETURNS_DEFAULTS.answer(c);
        });
        when(player.getPersistentDataContainer()).thenReturn(pdc);
        listener = listener(); equip("frost", CHEST); configs.put("frost", parse(yaml()));
    }
    private <T extends LivingEntity> T living(Class<T> type, EntityType entityType) {
        T entity = mock(type); when(entity.getUniqueId()).thenReturn(UUID.randomUUID());
        when(entity.isValid()).thenReturn(true); when(entity.getHealth()).thenReturn(20.0);
        when(entity.getWorld()).thenReturn(world); when(entity.getType()).thenReturn(entityType); return entity;
    }
    private Zombie zombie(double distance) {
        var z = living(Zombie.class, EntityType.ZOMBIE); distances.put(z, distance); nearby.add(z); return z;
    }
    private RetaliationPulseListener listener() {
        return new RetaliationPulseListener(ids::get, configs::get, id -> Set.of(), i -> i,
            (p, task) -> { watchers.add(task); return () -> watchers.remove(task); },
            (target, effect) -> { onApply.accept(target); applied.add(target); effects.add(effect); return !immune.contains(target); },
            (p, t) -> { protectionChecks++; return !denied.contains(t); }, t -> owned,
            (p, radius) -> new ArrayList<>(nearby), (p, t) -> distances.getOrDefault(t, 1.0), (p, t) -> !blind.contains(t),
            () -> now, () -> { rolls++; return .5; }, event -> {}, error -> { throw new AssertionError(error); });
    }
    private ItemStack equip(String id, EquipmentSlot slot) {
        var item = mock(ItemStack.class); when(item.getAmount()).thenReturn(1); when(item.getType()).thenReturn(Material.LEATHER_CHESTPLATE);
        equipment.put(slot, item); ids.put(item, id); return item;
    }
    private YamlConfiguration yaml() {
        var y = new YamlConfiguration(); y.set("id", "frost"); y.set("slot", "armor_chest"); y.set("cooldown", "15s");
        y.set("radius", 3); y.set("max_targets", 5);
        y.set("effects", List.of(Map.of("type", "SLOWNESS", "amplifier", 0, "duration", 3))); return y;
    }
    private RetaliationPulseMechanic parse(ConfigurationSection y) {
        return RetaliationPulseMechanic.fromSection(y, name -> switch (name) { case "SLOWNESS" -> SLOW; case "WEAKNESS" -> WEAK; default -> null; });
    }
    private EntityDamageEvent damage(EntityDamageEvent.DamageCause cause, double amount) {
        var event = mock(EntityDamageEvent.class); when(event.getEntity()).thenReturn(player);
        when(event.getCause()).thenReturn(cause); when(event.getFinalDamage()).thenReturn(amount); listener.onDamage(event); return event;
    }
    private EntityDamageEvent damage() { return damage(EntityDamageEvent.DamageCause.ENTITY_ATTACK, 2); }
    private void hit() { damage(); health -= 2; tick(); }
    private void tick() { new ArrayList<>(watchers).forEach(Runnable::run); }
    private boolean cooling() { return PersistentCooldowns.active(player, PersistentCooldowns.key("retaliation_pulse", "frost"), now); }

    @Test void confirmedHealthLossPulsesNearbyEnemiesWithoutNeedingAnAttacker() {
        var a = zombie(1); var b = zombie(2);
        damage(EntityDamageEvent.DamageCause.ENTITY_ATTACK, 2); assertTrue(applied.isEmpty()); health = 18; tick();
        assertEquals(List.of(a, b), applied); assertEquals(60, effects.getFirst().getDuration()); assertEquals(0, effects.getFirst().getAmplifier());
        assertTrue(cooling()); assertTrue(watchers.isEmpty());
    }
    @Test void cancelledBlockedAndAbsorbedHitsNeverPulse() {
        zombie(1); damage(); tick(); assertTrue(applied.isEmpty()); // no health change: fully absorbed
        var event = damage(); when(event.isCancelled()).thenReturn(true); health -= 2; tick();
        event = damage(); when(event.getFinalDamage()).thenReturn(0.0); health -= 2; tick();
        assertTrue(applied.isEmpty()); assertFalse(cooling());
    }
    @Test void partiallyAbsorbedHitWithHealthLossPulses() { zombie(1); hit(); assertEquals(1, applied.size()); }
    @Test void onlyConfiguredCausesTrigger() {
        zombie(1); damage(EntityDamageEvent.DamageCause.FALL, 2); health -= 2; tick(); assertTrue(applied.isEmpty());
        var y = yaml(); y.set("causes", List.of("fall")); configs.put("frost", parse(y));
        damage(EntityDamageEvent.DamageCause.FALL, 2); health -= 2; tick(); assertEquals(1, applied.size());
        now += 15000; damage(EntityDamageEvent.DamageCause.ENTITY_ATTACK, 2); health -= 2; tick(); assertEquals(1, applied.size());
    }
    @Test void mixedTargetGroupsOnlyHitHostileMobs() {
        var enemy = zombie(3);
        var other = living(Player.class, EntityType.PLAYER); when(other.isOnline()).thenReturn(true); distances.put(other, 1.0); nearby.add(other);
        var wolf = living(Wolf.class, EntityType.WOLF); when(wolf.isTamed()).thenReturn(true); distances.put(wolf, 1.0); nearby.add(wolf);
        var villager = living(Villager.class, EntityType.VILLAGER); distances.put(villager, 1.0); nearby.add(villager);
        var stand = living(ArmorStand.class, EntityType.ARMOR_STAND); distances.put(stand, 1.0); nearby.add(stand);
        var wither = living(Wither.class, EntityType.WITHER); distances.put(wither, 1.0); nearby.add(wither);
        distances.put(player, 0.0); nearby.add(player);
        var dead = zombie(1); when(dead.isDead()).thenReturn(true);
        hit(); assertEquals(List.of(enemy), applied);
    }
    @Test void hostileOnlyCanBeLiftedAndPlayersNeedPvpOptIn() {
        var villager = living(Villager.class, EntityType.VILLAGER); distances.put(villager, 1.0); nearby.add(villager);
        var other = living(Player.class, EntityType.PLAYER); when(other.isOnline()).thenReturn(true); distances.put(other, 2.0); nearby.add(other);
        var y = yaml(); y.set("targets.hostile_only", false); configs.put("frost", parse(y)); hit(); assertEquals(List.of(villager), applied);
        now += 15000; applied.clear(); y.set("targets.pvp", true); configs.put("frost", parse(y)); hit(); assertEquals(List.of(villager, other), applied);
        now += 15000; applied.clear(); y.set("targets.hostile_only", true); configs.put("frost", parse(y)); hit(); assertEquals(List.of(other), applied);
    }
    @Test void allowDenyAndBossFiltersUseExistingSharedPolicy() {
        var z = zombie(1); var s = living(Skeleton.class, EntityType.SKELETON); distances.put(s, 2.0); nearby.add(s);
        var y = yaml(); y.set("targets.allow", List.of("SKELETON")); configs.put("frost", parse(y)); hit(); assertEquals(List.of(s), applied);
        now += 15000; applied.clear(); y.set("targets.allow", List.of()); y.set("targets.deny", List.of("SKELETON")); configs.put("frost", parse(y)); hit(); assertEquals(List.of(z), applied);
    }
    @Test void lineOfSightIsRequiredByDefaultAndBlockedTargetsDoNotConsumeSlots() {
        var y = yaml(); y.set("max_targets", 1); configs.put("frost", parse(y));
        var hidden = zombie(1); var visible = zombie(2); blind.add(hidden);
        hit(); assertEquals(List.of(visible), applied);
        now += 15000; applied.clear(); y.set("line_of_sight", false); configs.put("frost", parse(y)); hit(); assertEquals(List.of(hidden), applied);
    }
    @Test void targetsAreLimitedByDistanceWithDeterministicTieBreak() {
        var y = yaml(); y.set("max_targets", 3); configs.put("frost", parse(y));
        List<Zombie> tied = new ArrayList<>();
        for (int i = 0; i < 4; i++) tied.add(zombie(2));
        var near = zombie(1); Collections.reverse(nearby);
        var expected = new ArrayList<>(tied); expected.sort(Comparator.comparing(Entity::getUniqueId));
        hit(); assertEquals(List.of(near, expected.get(0), expected.get(1)), applied);
    }
    @Test void outOfRangeTargetsAreIgnoredAndCrowdsAreBounded() {
        var y = yaml(); y.set("max_targets", 64); configs.put("frost", parse(y));
        var far = zombie(100); // beyond radius squared
        for (int i = 0; i < 80; i++) { var z = zombie(1); denied.add(z); }
        hit(); assertTrue(applied.isEmpty()); assertFalse(applied.contains(far));
        assertEquals(RetaliationPulseListener.MAX_SCANNED, protectionChecks); assertFalse(cooling());
    }
    @Test void protectionIsCheckedPerTargetAndDeniedTargetsDoNotConsumeSlots() {
        var y = yaml(); y.set("max_targets", 1); configs.put("frost", parse(y));
        var blocked = zombie(1); var allowed = zombie(2); denied.add(blocked);
        hit(); assertEquals(List.of(allowed), applied); assertEquals(2, protectionChecks);
        denied.add(allowed); now += 15000; applied.clear(); hit(); assertTrue(applied.isEmpty());
    }
    @Test void allDeniedMeansNoCooldown() { denied.add(zombie(1)); hit(); assertTrue(applied.isEmpty()); assertFalse(cooling()); }
    @Test void immuneTargetsStartNoCooldownUnlessSomeoneReceivesTheEffect() {
        var a = zombie(1); immune.add(a); hit(); assertEquals(1, applied.size()); assertFalse(cooling());
        var b = zombie(2); hit(); assertTrue(cooling()); assertEquals(List.of(a, a, b), applied);
    }
    @Test void everyConfiguredEffectIsAppliedAndPartialSuccessCounts() {
        var y = yaml(); y.set("effects", List.of(Map.of("type", "SLOWNESS", "duration", 3), Map.of("type", "WEAKNESS", "amplifier", 1, "duration", 5)));
        configs.put("frost", parse(y)); zombie(1); hit(); assertEquals(2, effects.size()); assertEquals(100, effects.get(1).getDuration());
    }
    @Test void cooldownBlocksWaveAndExpiresByAbsoluteDeadline() {
        zombie(1); hit(); hit(); assertEquals(1, applied.size()); now += 14999; hit(); assertEquals(1, applied.size()); now += 1; hit(); assertEquals(2, applied.size());
    }
    @Test void severalHitsInOneTickYieldOneWaveWithCooldownAndEachRollsWithout() {
        zombie(1); damage(); damage(); damage(); health -= 6; tick(); assertEquals(1, applied.size());
        var y = yaml(); y.set("cooldown", 0); configs.put("frost", parse(y)); applied.clear(); data.clear();
        damage(); damage(); health -= 4; tick(); assertEquals(1, applied.size()); // later hit cannot borrow the loss of the earlier hit
        applied.clear(); damage(); health -= 2; damage(); health -= 2; tick(); assertEquals(2, applied.size()); // loss recorded at the boundary of each hit
    }
    @Test void duplicateEquipmentOfOneAbilityRollsAndPulsesOnce() {
        var y = yaml(); y.set("slot", "any"); y.set("chance", .6); var m = parse(y);
        equipment.clear(); equip("frost", HAND); equip("other", OFF_HAND); equip("third", CHEST); configs.put("frost", m); configs.put("other", m); configs.put("third", m);
        zombie(1); hit(); assertEquals(1, applied.size()); assertEquals(1, rolls);
    }
    @Test void failedRollKeepsCooldownFreeAndZeroChanceNeverRolls() {
        var y = yaml(); y.set("chance", .4); configs.put("frost", parse(y)); zombie(1); hit(); assertTrue(applied.isEmpty()); assertEquals(1, rolls); assertFalse(cooling());
        y.set("chance", 0); configs.put("frost", parse(y)); hit(); assertEquals(1, rolls); assertTrue(applied.isEmpty());
    }
    @Test void distinctAbilitiesPulseIndependentlyWithOwnCooldowns() {
        var y = yaml(); y.set("id", "second"); y.set("slot", "armor_head"); equip("hat", HEAD); configs.put("hat", parse(y)); zombie(1);
        hit(); assertEquals(2, applied.size());
        assertTrue(PersistentCooldowns.active(player, PersistentCooldowns.key("retaliation_pulse", "second"), now));
    }
    @Test void ownFollowUpActionsCannotCreateRetaliationLoops() {
        zombie(1); var other = listener();
        onApply = t -> {
            var nested = mock(EntityDamageEvent.class); when(nested.getEntity()).thenReturn(player);
            when(nested.getCause()).thenReturn(EntityDamageEvent.DamageCause.ENTITY_ATTACK); when(nested.getFinalDamage()).thenReturn(1.0);
            other.onDamage(nested); listener.onDamage(nested); health -= 1;
        };
        hit(); tick(); assertEquals(1, applied.size()); assertTrue(watchers.isEmpty());
        onApply = t -> {}; assertFalse(TriggerEvents.reacting());
    }
    @Test void reentrantCompletionCannotRunTheWaveTwice() {
        var y = yaml(); y.set("cooldown", 0); configs.put("frost", parse(y)); zombie(1); zombie(2);
        var tasks = new ArrayList<>(watchers); onApply = t -> new ArrayList<>(watchers).forEach(Runnable::run);
        hit(); assertEquals(2, applied.size()); assertTrue(watchers.isEmpty()); assertTrue(tasks.isEmpty());
    }
    @Test void cooldownStartsAtFirstSuccessEvenIfCallbackUnequipsAndEndsWave() {
        zombie(1); zombie(2); onApply = t -> equipment.clear(); hit(); assertEquals(1, applied.size()); assertTrue(cooling());
    }
    @Test void equipmentWorldAndSetRequirementsAreRecheckedBeforeExecution() {
        zombie(1); damage(); equip("frost", CHEST); health -= 2; tick(); assertTrue(applied.isEmpty()); assertFalse(cooling());
        damage(); configs.put("frost", parse(yaml())); health -= 2; tick(); assertTrue(applied.isEmpty());
        var y = yaml(); y.set("worlds.allow", List.of("world")); configs.put("frost", parse(y)); equip("frost", CHEST);
        damage(); var other = mock(World.class); when(other.getName()).thenReturn("other"); when(player.getWorld()).thenReturn(other);
        health -= 2; tick(); assertTrue(applied.isEmpty());
    }
    @Test void alternativeOriginalSourceCanStillExecute() {
        var y = yaml(); y.set("slot", "any"); var m = parse(y); equipment.clear(); equip("frost", HAND); equip("other", OFF_HAND);
        configs.put("frost", m); configs.put("other", m); zombie(1); damage(); equipment.remove(HAND); health -= 2; tick(); assertEquals(1, applied.size());
    }
    @Test void deathQuitReloadAndCloseDiscardPendingWavesButKeepCooldowns() {
        zombie(1); damage(); health = 0; when(player.isDead()).thenReturn(true); tick(); assertTrue(applied.isEmpty()); when(player.isDead()).thenReturn(false); health = 20;
        damage(); listener.onQuit(new PlayerQuitEvent(player, net.kyori.adventure.text.Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        health -= 2; tick(); assertTrue(applied.isEmpty()); assertTrue(watchers.isEmpty());
        damage(); listener.onDeath(mock(PlayerDeathEvent.class, c -> c.getMethod().getName().equals("getEntity") ? player : RETURNS_DEFAULTS.answer(c)));
        health -= 2; tick(); assertTrue(applied.isEmpty());
        damage(); listener.reload(); health -= 2; tick(); assertTrue(applied.isEmpty());
        hit(); assertEquals(1, applied.size()); assertTrue(cooling());
        listener.reload(); assertTrue(cooling()); var replacement = listener(); listener.close(); listener = replacement; hit(); assertEquals(1, applied.size());
        damage(); listener.close(); health -= 2; tick(); assertEquals(1, applied.size());
    }
    @Test void unownedTargetsAreDroppedBeforeAnyStateIsRead() {
        var z = zombie(1); owned = false; hit(); assertTrue(applied.isEmpty()); verify(z, never()).getHealth();
    }
    @Test void targetsFromAnotherWorldAreIgnored() {
        var z = zombie(1); when(z.getWorld()).thenReturn(mock(World.class)); hit(); assertTrue(applied.isEmpty());
    }
    @Test void mutationDuringWaveIsRevalidatedPerTarget() {
        var a = zombie(1); var b = zombie(2); onApply = t -> when(b.isDead()).thenReturn(true); hit(); assertEquals(List.of(a), applied);
    }
    @Test void strictConfigRejectsUnknownAndHarmfulOnlyRules() {
        for (String key : List.of("typo", "uses.max", "conditions.typo", "targets.typo", "effect.type")) {
            var y = yaml(); y.set(key, 1); assertThrows(IllegalArgumentException.class, () -> parse(y), key);
        }
        for (var entry : Map.<String, Object>of("radius", 0, "max_targets", 0, "chance", 2, "line_of_sight", "yes", "causes", List.of(),
            "targets.hostile_only", "yes", "cooldown", -1).entrySet()) {
            var y = yaml(); y.set(entry.getKey(), entry.getValue()); assertThrows(IllegalArgumentException.class, () -> parse(y), entry.getKey());
        }
        for (Object value : List.of(17, Double.NaN)) { var y = yaml(); y.set("radius", value); assertThrows(IllegalArgumentException.class, () -> parse(y)); }
        for (Object value : List.of(65, 1.5)) { var y = yaml(); y.set("max_targets", value); assertThrows(IllegalArgumentException.class, () -> parse(y)); }
        var causes = yaml(); causes.set("causes", List.of("NOT_A_CAUSE")); assertThrows(IllegalArgumentException.class, () -> parse(causes));
        var type = yaml(); type.set("effects", List.of(Map.of("type", "UNKNOWN"))); assertThrows(IllegalArgumentException.class, () -> parse(type));
        var empty = yaml(); empty.set("effects", List.of()); assertThrows(IllegalArgumentException.class, () -> parse(empty));
        var missingId = yaml(); missingId.set("id", " x"); assertThrows(IllegalArgumentException.class, () -> parse(missingId));
        when(SLOW.getEffectCategory()).thenReturn(PotionEffectType.Category.BENEFICIAL);
        assertThrows(IllegalArgumentException.class, () -> parse(yaml()));
        when(SLOW.getEffectCategory()).thenReturn(PotionEffectType.Category.NEUTRAL);
        assertThrows(IllegalArgumentException.class, () -> parse(yaml()));
    }
    @Test void defaultsMatchTheDocumentedContract() {
        var y = new YamlConfiguration(); y.set("id", "x"); y.set("effects", List.of(Map.of("type", "SLOWNESS"))); var a = parse(y).ability();
        assertEquals(3, a.radius()); assertEquals(5, a.maxTargets()); assertEquals(1, a.chance()); assertEquals(0, a.cooldownSeconds());
        assertTrue(a.lineOfSight()); assertTrue(a.hostileOnly()); assertFalse(a.targets().pvp()); assertTrue(a.targets().excludeBosses());
        assertEquals(Set.of(EntityDamageEvent.DamageCause.ENTITY_ATTACK, EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK, EntityDamageEvent.DamageCause.PROJECTILE), a.causes());
        assertEquals("armor_chest", parse(y).slot());
    }
    @Test void conflictingDefinitionsOfOneIdAreNotLoaded() {
        var a = new Mechanics("a"); var b = new Mechanics("b"); var c = new Mechanics("c");
        a.setRetaliationPulseMechanic(parse(yaml())); c.setRetaliationPulseMechanic(parse(yaml()));
        var y = yaml(); y.set("radius", 4); b.setRetaliationPulseMechanic(parse(y)); var warnings = new ArrayList<String>();
        RetaliationPulseMechanic.validateDefinitions(List.of(a, b, c), warnings::add);
        assertNull(a.getRetaliationPulseMechanic()); assertNull(b.getRetaliationPulseMechanic()); assertNull(c.getRetaliationPulseMechanic()); assertEquals(3, warnings.size());
    }
    @Test void shippedFrostwaveParses() throws Exception {
        try (var stream = getClass().getClassLoader().getResourceAsStream("examples/RETALIATION_PULSE_CONFIG_EXAMPLE.yml")) {
            assertNotNull(stream); var y = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
            var a = parse(y.getConfigurationSection("frostwelle.Mechanics.retaliation_pulse")).ability();
            assertEquals(3, a.radius()); assertEquals(5, a.maxTargets()); assertEquals(15, a.cooldownSeconds()); assertTrue(a.hostileOnly());
            assertEquals(1, a.effects().size()); assertEquals(3, a.effects().getFirst().durationSeconds()); assertEquals(0, a.effects().getFirst().amplifier());
        }
    }
    @Test void existingItemsWithoutTheMechanicAreUnaffected() {
        configs.clear(); zombie(1); hit(); assertTrue(applied.isEmpty()); assertTrue(watchers.isEmpty());
    }
}
