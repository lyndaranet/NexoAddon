package zone.vao.nexoAddon.items.mechanics;

import static org.bukkit.inventory.EquipmentSlot.HAND;
import static org.bukkit.inventory.EquipmentSlot.OFF_HAND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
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

class LowHealthTriggerTest {
    private static final PotionEffectType REGEN = IncomingDamageListenerTest.EFFECT;
    static {
        doAnswer(call -> mock(Attribute.class)).when(Registry.ATTRIBUTE).getOrThrow(any(net.kyori.adventure.key.Key.class));
    }
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, LowHealthTriggerMechanic> configs = new HashMap<>();
    private final Map<String, Set<String>> memberships = new HashMap<>();
    private final Map<NamespacedKey, Object> data = new HashMap<>();
    private final List<Runnable> watchers = new ArrayList<>();
    private final List<PotionEffect> applied = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private Player player;
    private LowHealthTriggerListener listener;
    private double health, maximum;
    private long now;
    private BiPredicate<Player, PotionEffect> effect;

    @BeforeEach void setup() {
        health = maximum = 20; now = 1000;
        when(REGEN.getEffectCategory()).thenReturn(PotionEffectType.Category.BENEFICIAL);
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true); when(player.isValid()).thenReturn(true);
        when(player.getHealth()).thenAnswer(c -> health);
        AttributeInstance attribute = mock(AttributeInstance.class);
        when(attribute.getValue()).thenAnswer(c -> maximum); when(player.getAttribute(Attribute.MAX_HEALTH)).thenReturn(attribute);
        PlayerInventory inventory = mock(PlayerInventory.class); when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(c -> equipment.get(c.getArgument(0)));
        World world = mock(World.class); when(world.getName()).thenReturn("world"); when(player.getWorld()).thenReturn(world);
        PersistentDataContainer pdc = mock(PersistentDataContainer.class, c -> switch(c.getMethod().getName()) {
            case "get" -> data.get(c.getArgument(0));
            case "has" -> data.containsKey(c.getArgument(0));
            case "getKeys" -> new HashSet<>(data.keySet());
            case "set" -> { data.put(c.getArgument(0), c.getArgument(2)); yield null; }
            case "remove" -> { data.remove(c.getArgument(0)); yield null; }
            default -> RETURNS_DEFAULTS.answer(c);
        });
        when(player.getPersistentDataContainer()).thenReturn(pdc);
        effect = (p, e) -> true;
        listener = listener(null);
        equip("amulet", HAND); configs.put("amulet", parse(yaml()));
    }
    private LowHealthTriggerListener listener(AbsorptionShieldManager shields) {
        return new LowHealthTriggerListener(ids::get, configs::get, id -> memberships.getOrDefault(id, Set.of()), item -> item,
            (p, action) -> { watchers.add(action); return () -> watchers.remove(action); },
            (p, e) -> { applied.add(e); return effect.test(p, e); }, () -> now, warnings::add, event -> {}, shields);
    }
    private ItemStack equip(String id, EquipmentSlot slot) {
        ItemStack item = mock(ItemStack.class); when(item.getType()).thenReturn(Material.STICK); when(item.getAmount()).thenReturn(1);
        ids.put(item, id); equipment.put(slot, item); return item;
    }
    private YamlConfiguration yaml() {
        var yaml = new YamlConfiguration(); yaml.set("id", "second_wind"); yaml.set("slot", "any");
        yaml.set("threshold", "30%"); yaml.set("recovery", "60%"); yaml.set("cooldown", "90s");
        yaml.set("action.effects", List.of(Map.of("type", "REGENERATION", "amplifier", 1, "duration", 5)));
        return yaml;
    }
    private LowHealthTriggerMechanic parse(YamlConfiguration yaml) { return LowHealthTriggerMechanic.fromSection(yaml, name -> name.equals("REGENERATION") ? REGEN : null); }
    private EntityDamageEvent damage(double finalDamage) {
        EntityDamageEvent event = mock(EntityDamageEvent.class); when(event.getEntity()).thenReturn(player);
        when(event.getFinalDamage()).thenReturn(finalDamage); listener.onDamage(event); return event;
    }
    private void hit(double after) { damage(health - after); health = after; tick(); }
    private void tick() { new ArrayList<>(watchers).forEach(Runnable::run); }
    private boolean cooling() { return PersistentCooldowns.active(player, PersistentCooldowns.key("low_health_trigger", "second_wind"), now); }
    private void recover() { health = 12; tick(); now += 90001; }

    @Test void exactThresholdAndOneConfirmedTransition() {
        hit(6); assertEquals(1, applied.size()); assertTrue(cooling());
        assertEquals(100, applied.getFirst().getDuration()); assertEquals(1, applied.getFirst().getAmplifier());
        hit(5); now += 100000; hit(4); tick(); assertEquals(1, applied.size());
    }
    @Test void equippingLowNeverTriggersAndNeedsRecoveryEvenWithoutAnEarlierAttempt() {
        health = 5; listener.recover(player); tick(); assertTrue(applied.isEmpty());
        health = 8; tick(); hit(6); assertTrue(applied.isEmpty());
        recover(); hit(6); assertEquals(1, applied.size());
    }
    @Test void recoveryIsInclusiveAndCooldownExpiryIsNotARecovery() {
        hit(6); now += 100000; health = 11.99; tick(); hit(6); assertEquals(1, applied.size());
        health = 12; tick(); hit(6); assertEquals(2, applied.size());
    }
    @Test void crossingDuringCooldownIsConsumedWithoutRetry() {
        hit(6); health = 12; tick(); hit(6); assertEquals(1, applied.size());
        now += 100000; tick(); health = 8; hit(6); assertEquals(1, applied.size());
        health = 12; tick(); hit(6); assertEquals(2, applied.size());
    }
    @Test void absoluteThresholdIgnoresMaximum() {
        var y = yaml(); y.set("threshold", 6); y.set("recovery", 12); configs.put("amulet", parse(y));
        maximum = 40; health = 13; hit(7); assertTrue(applied.isEmpty()); hit(6); assertEquals(1, applied.size());
    }
    @Test void percentagesUseCurrentMaximumForBothSidesOfDamage() {
        maximum = 40; hit(12); assertEquals(1, applied.size());
        now += 100000; health = 15; tick(); hit(12); assertEquals(1, applied.size());
        maximum = 20; health = 12; tick(); hit(6); assertEquals(2, applied.size());
    }
    @Test void maximumChangeAloneAndUnchangedHealthNeverTrigger() {
        health = 10; listener.recover(player); tick(); maximum = 40; tick(); assertTrue(applied.isEmpty());
        damage(5); tick(); assertTrue(applied.isEmpty());
    }
    @Test void changedMaximumAtSettlementCannotCreateAHealthCrossing() {
        health = 10; damage(1); maximum = 40; health = 9; tick(); assertTrue(applied.isEmpty());
    }
    @Test void cancelledOrFullyAbsorbedOrUnappliedDamageDoesNotTrigger() {
        var cancelled = damage(15); when(cancelled.isCancelled()).thenReturn(true); health = 5; tick(); assertTrue(applied.isEmpty());
        health = 20; tick(); var absorbed = damage(0); health = 6; tick(); assertTrue(applied.isEmpty());
        health = 20; tick(); damage(15); tick(); assertTrue(applied.isEmpty()); assertFalse(cooling());
    }
    @Test void lateDamageChangesAreRespected() {
        var event = damage(15); when(event.getFinalDamage()).thenReturn(1.0); health = 19; tick(); assertTrue(applied.isEmpty());
        event = damage(1); when(event.getFinalDamage()).thenReturn(14.0); health = 5; tick(); assertEquals(1, applied.size());
    }
    @Test void partialAbsorptionTriggersOnlyWhenRealHealthCrosses() { hit(7); hit(6); assertEquals(1, applied.size()); }
    @Test void fatalDamageNeverRescues() {
        damage(100); health = 0; when(player.isDead()).thenReturn(true); tick(); assertTrue(applied.isEmpty()); assertFalse(cooling());
    }
    @Test void vanillaTotemSurvivorUsesActualFinalHealth() {
        damage(100); health = 1; tick(); assertEquals(1, applied.size());
    }
    @Test void cancelledCustomTotemDamageDoesNotTrigger() {
        var event = damage(100); when(event.isCancelled()).thenReturn(true); health = 1; tick(); assertTrue(applied.isEmpty());
    }
    @Test void failedActionHasNoCooldownAndNoRetryUntilRecovery() {
        effect = (p, e) -> false; hit(6); assertFalse(cooling());
        effect = (p, e) -> true; tick(); health = 8; hit(6); assertEquals(1, applied.size());
        recover(); hit(6); assertEquals(2, applied.size()); assertTrue(cooling());
    }
    @Test void exceptionsConsumeAttemptAndAreReportedOnce() {
        effect = (p, e) -> { throw new IllegalStateException("test"); }; hit(6); assertFalse(cooling());
        recover(); hit(6); assertEquals(2, applied.size()); assertEquals(1, warnings.size());
    }
    @Test void duplicateItemsAndDuplicateDispatchOnlyAttemptOnce() {
        configs.put("ring", configs.get("amulet")); equip("ring", OFF_HAND);
        var event = damage(14); listener.onDamage(event); health = 6; tick(); assertEquals(1, applied.size());
    }
    @Test void validSecondCapturedSourceCanExecuteIfFirstWasRemoved() {
        configs.put("ring", configs.get("amulet")); equip("ring", OFF_HAND);
        damage(14); equipment.remove(HAND); health = 6; tick(); assertEquals(1, applied.size());
    }
    @Test void replacementOrUnequipBeforeExecutionConsumesAttempt() {
        damage(14); equip("amulet", HAND); health = 6; tick(); assertTrue(applied.isEmpty());
        health = 8; hit(6); assertTrue(applied.isEmpty()); recover(); hit(6); assertEquals(1, applied.size());
    }
    @Test void worldPrerequisitesAreRecheckedImmediately() {
        var y = yaml(); y.set("worlds.allow", List.of("world")); configs.put("amulet", parse(y));
        damage(14); World other = mock(World.class); when(other.getName()).thenReturn("other"); when(player.getWorld()).thenReturn(other);
        health = 6; tick(); assertTrue(applied.isEmpty()); assertFalse(cooling());
    }
    @Test void followupDamageCannotReenterEvenAfterHealingAndRecovery() {
        effect = (p, e) -> { health = 20; damage(15); health = 5; return true; };
        hit(6); tick(); tick(); assertEquals(1, applied.size());
    }
    @Test void multipleHitsInOneTickUseIntermediateHealthAndDoNotPoisonFirstCrossing() {
        damage(14); health = 6; damage(1); health = 5; tick(); assertEquals(1, applied.size());
    }
    @Test void cancelledReceiptCannotBorrowLaterHitsHealthLoss() {
        var first = damage(14); when(first.isCancelled()).thenReturn(true);
        damage(1); health = 19; tick(); assertTrue(applied.isEmpty());
    }
    @Test void healingBeforeSettlementDoesNotGrantAnOutdatedRescue() {
        damage(14); health = 6;
        EntityRegainHealthEvent heal = mock(EntityRegainHealthEvent.class); when(heal.getEntity()).thenReturn(player); listener.onHeal(heal);
        health = 20; tick(); assertTrue(applied.isEmpty());
    }
    @Test void unequippedRecoveryIsObservedAndDoesNotEraseCooldown() {
        hit(6); equipment.clear(); health = 12; tick(); equip("amulet", HAND); hit(6); assertEquals(1, applied.size());
        recover(); hit(6); assertEquals(2, applied.size());
    }
    @Test void reconnectAndListenerReplacementRetainRecoveryAndCooldown() {
        hit(6); listener.onQuit(new PlayerQuitEvent(player, net.kyori.adventure.text.Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        listener = listener(null); listener.recover(player); now += 100000; health = 8; hit(6); assertEquals(1, applied.size());
        recover(); hit(6); assertEquals(2, applied.size());
    }
    @Test void reloadSettlesPendingCrossingButNeverRunsStaleAction() {
        damage(14); health = 6; var old = new ArrayList<>(watchers); listener.reload(); old.forEach(Runnable::run);
        listener.recover(player); health = 8; hit(6); assertTrue(applied.isEmpty());
        recover(); hit(6); assertEquals(1, applied.size());
    }
    @Test void definitionReplacementBetweenCaptureAndExecutionFailsClosed() {
        damage(14); configs.put("amulet", parse(yaml())); health = 6; tick(); assertTrue(applied.isEmpty());
        health = 8; hit(6); assertTrue(applied.isEmpty());
    }
    @Test void reloadCannotLowerOutstandingRecoveryObligation() {
        hit(6); var y = yaml(); y.set("recovery", "40%"); configs.put("amulet", parse(y)); listener.reload(); listener.recover(player);
        now += 100000; health = 10; tick(); hit(6); assertEquals(1, applied.size()); health = 12; tick(); hit(6); assertEquals(2, applied.size());
    }
    @Test void shieldUsesExistingManagerAndSuccessCooldown() {
        AbsorptionShieldManager shields = mock(AbsorptionShieldManager.class); listener = listener(shields);
        var y = yaml(); y.set("action", null); y.set("action.type", "absorption_shield"); y.set("action.points", 8); y.set("action.duration", "5s"); configs.put("amulet", parse(y));
        when(shields.activate(eq(player), eq("low_health:second_wind"), any(), any())).thenReturn(true);
        hit(6); assertTrue(applied.isEmpty()); assertTrue(cooling()); verify(shields, times(1)).activate(eq(player), eq("low_health:second_wind"), any(), any());
    }
    @Test void conflictingDefinitionsDisableEverySource() {
        Mechanics a = new Mechanics("a"), b = new Mechanics("b"); a.setLowHealthTriggerMechanic(parse(yaml()));
        var y = yaml(); y.set("threshold", "25%"); b.setLowHealthTriggerMechanic(parse(y));
        LowHealthTriggerMechanic.validateDefinitions(List.of(a, b), warnings::add);
        assertNull(a.getLowHealthTriggerMechanic()); assertNull(b.getLowHealthTriggerMechanic()); assertEquals(2, warnings.size());
    }
    @Test void strictConfigurationRejectsInvalidThresholdsAndUnknownFields() {
        for (Object value : List.of(0, -1, Double.NaN, "0%", "101%", "no", true)) {
            var y = yaml(); y.set("threshold", value); assertThrows(IllegalArgumentException.class, () -> parse(y), value.toString());
        }
        for (Object value : List.of("30%", "20%", 12, "101%", false)) {
            var y = yaml(); y.set("recovery", value); assertThrows(IllegalArgumentException.class, () -> parse(y));
        }
        for (String key : List.of("typo", "uses.max", "action.commands", "conditions.typo")) {
            var y = yaml(); y.set(key, 1); assertThrows(IllegalArgumentException.class, () -> parse(y), key);
        }
        var y = yaml(); y.set("action.effects", List.of(Map.of("type", "UNKNOWN"))); assertThrows(IllegalArgumentException.class, () -> parse(y));
    }
    @Test void setPrerequisitesAreRecheckedAfterDamage() {
        var y = yaml(); y.set("conditions.sets", List.of(Map.of("set", "wind", "min_parts", 2, "slots", List.of("mainhand", "offhand"))));
        configs.put("amulet", parse(y)); equip("part", OFF_HAND);
        memberships.put("amulet", Set.of("wind")); memberships.put("part", Set.of("wind"));
        damage(14); health = 6; equipment.remove(OFF_HAND); tick(); assertTrue(applied.isEmpty());
        health = 8; hit(6); assertTrue(applied.isEmpty());
    }
    @Test void eachEffectRechecksEquipmentAfterSynchronousCallbacks() {
        var y = yaml(); y.set("action.effects", List.of(Map.of("type", "REGENERATION"), Map.of("type", "REGENERATION", "amplifier", 2)));
        configs.put("amulet", parse(y)); effect = (p, e) -> { equipment.clear(); return true; };
        hit(6); assertEquals(1, applied.size()); assertTrue(cooling());
    }
    @Test void cooldownSurvivesReconnectAndReloadEvenAfterRecovery() {
        hit(6); health = 12; tick(); listener.reload(); listener = listener(null); listener.recover(player);
        assertTrue(cooling()); hit(6); assertEquals(1, applied.size()); assertTrue(cooling());
        now += 100000; tick(); assertEquals(1, applied.size()); recover(); hit(6); assertEquals(2, applied.size());
    }
    @Test void deathConsumesPendingCrossingAndInvalidatesCallbacks() {
        damage(100); health = 0;
        PlayerDeathEvent death = mock(PlayerDeathEvent.class); when(death.getEntity()).thenReturn(player); listener.onDeath(death); tick();
        assertTrue(applied.isEmpty()); health = 8; listener.recover(player); hit(6); assertTrue(applied.isEmpty());
        recover(); hit(6); assertEquals(1, applied.size());
    }
    @Test void closeInvalidatesTasksAndRetainsUnrecoveredCrossing() {
        damage(14); health = 6; var old = new ArrayList<>(watchers); listener.close(); old.forEach(Runnable::run);
        listener = listener(null); listener.recover(player); health = 8; hit(6); assertTrue(applied.isEmpty());
    }
    @Test void rejectedShieldConsumesAttemptWithoutCooldown() {
        var shields = mock(AbsorptionShieldManager.class); listener = listener(shields);
        var y = yaml(); y.set("action", null); y.set("action.type", "absorption_shield"); y.set("action.points", 8); y.set("action.duration", "5s"); configs.put("amulet", parse(y));
        hit(6); assertFalse(cooling()); tick(); health = 8; hit(6);
        verify(shields, times(1)).activate(eq(player), anyString(), any(), any());
    }
    @Test void harmfulAndNeutralActionsAreRejected() {
        when(REGEN.getEffectCategory()).thenReturn(PotionEffectType.Category.HARMFUL);
        assertThrows(IllegalArgumentException.class, () -> parse(yaml()));
        when(REGEN.getEffectCategory()).thenReturn(PotionEffectType.Category.NEUTRAL);
        assertThrows(IllegalArgumentException.class, () -> parse(yaml()));
    }
    @Test void cancelledHealingNeverRearmsFromItsRequestedAmount() {
        hit(6); now += 100000;
        EntityRegainHealthEvent heal = mock(EntityRegainHealthEvent.class); when(heal.getEntity()).thenReturn(player);
        when(heal.getAmount()).thenReturn(14.0); when(heal.isCancelled()).thenReturn(true); listener.onHeal(heal); tick();
        health = 8; hit(6); assertEquals(1, applied.size());
    }
    @Test void twoIndependentAbilityIdsCanEachAttemptOnce() {
        var y = yaml(); y.set("id", "other_wind"); configs.put("other", parse(y)); equip("other", OFF_HAND);
        hit(6); assertEquals(2, applied.size()); tick(); assertEquals(2, applied.size());
    }
    @Test void newlyObservedLowAbilityCannotBorrowAnotherAbilitiesPendingReceipt() {
        damage(14); health = 6;
        var y = yaml(); y.set("id", "late_wind"); configs.put("other", parse(y)); equip("other", OFF_HAND);
        damage(1); health = 5;
        health = 8; damage(2); health = 6; tick();
        assertEquals(1, applied.size()); // only the original high-to-low crossing
    }
    @Test void recoverySnapshotUsesMaximumAtThatMomentWithinTheSameTick() {
        var y = yaml(); y.set("cooldown", 0); configs.put("amulet", parse(y));
        damage(14); health = 6;
        health = 12; damage(1); health = 11;
        maximum = 40; health = 20; tick(); // recovery at 12/20 happened before maximum changed
        assertTrue(applied.isEmpty()); // already healed above the trigger at execution time
        maximum = 20; health = 8; hit(6); assertEquals(1, applied.size());
    }
    @Test void shippedSecondWindExampleParses() throws Exception {
        try (var stream = getClass().getClassLoader().getResourceAsStream("examples/LOW_HEALTH_TRIGGER_CONFIG_EXAMPLE.yml")) {
            assertNotNull(stream); var y = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
            var m = LowHealthTriggerMechanic.fromSection(y.getConfigurationSection("zweiter_atem.Mechanics.low_health_trigger"), name -> REGEN);
            assertEquals(30, m.ability().threshold().value()); assertEquals(60, m.ability().recovery().value());
            assertEquals(90, m.ability().cooldownSeconds()); assertEquals(5, m.ability().effects().getFirst().durationSeconds());
        }
    }
}
