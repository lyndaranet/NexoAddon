package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@SuppressWarnings("deprecation")
class AbsorptionShieldTest {
    private static final Object REGISTRY_FIXTURE = IncomingDamageListenerTest.EFFECT;
    private Player player;
    private AbsorptionShieldManager manager;
    private final Map<NamespacedKey, Object> persisted = new HashMap<>();
    private final Map<UUID, Runnable> watchers = new HashMap<>();
    private final Map<String, Boolean> allowed = new HashMap<>();
    private final FakeAccess access = new FakeAccess();
    private long now;

    static class FakeAccess implements AbsorptionShieldManager.Access {
        double current, foreignCapacity, ownCapacity;
        double serverLimit = Double.MAX_VALUE;
        @Override public double amount(Player p) { return current; }
        @Override public void amount(Player p, double value) { current = Math.min(value, Math.min(serverLimit, foreignCapacity + ownCapacity)); }
        @Override public boolean capacity(Player p, double points) { ownCapacity = Math.max(points, ownCapacity); return Math.min(serverLimit, foreignCapacity + ownCapacity) > current; }
        @Override public boolean releaseCapacity(Player p) {
            if (current > foreignCapacity) return false;
            ownCapacity = 0;
            return true;
        }
    }

    @BeforeEach void setup() {
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID()); when(player.isOnline()).thenReturn(true);
        when(player.isValid()).thenReturn(true); when(player.getHealth()).thenReturn(20.0);
        PersistentDataContainer pdc = mock(PersistentDataContainer.class, call -> switch (call.getMethod().getName()) {
            case "get" -> persisted.get(call.getArgument(0));
            case "set" -> { persisted.put(call.getArgument(0), call.getArgument(2)); yield null; }
            case "remove" -> { persisted.remove(call.getArgument(0)); yield null; }
            default -> RETURNS_DEFAULTS.answer(call);
        });
        when(player.getPersistentDataContainer()).thenReturn(pdc);
        manager = manager();
    }

    private AbsorptionShieldManager manager() {
        return new AbsorptionShieldManager(access, () -> now, (p, task) -> {
            watchers.put(p.getUniqueId(), task); return () -> watchers.remove(p.getUniqueId());
        });
    }
    private boolean activate(String id, double points) {
        allowed.putIfAbsent(id, true);
        return manager.activate(player, id, new AbsorptionShieldMechanic.Shield(points, 10), () -> allowed.get(id));
    }
    private void tick() { new ArrayList<>(watchers.values()).forEach(Runnable::run); }
    private double remaining(String id) { return manager.remaining(player, id); }
    private EntityDamageEvent damage(double absorbed, boolean cancelled) {
        EntityDamageEvent event = mock(EntityDamageEvent.class);
        when(event.getEntity()).thenReturn(player); when(event.getFinalDamage()).thenReturn(0.0);
        when(event.isApplicable(EntityDamageEvent.DamageModifier.ABSORPTION)).thenReturn(true);
        when(event.getDamage(EntityDamageEvent.DamageModifier.ABSORPTION)).thenReturn(-absorbed);
        when(event.isCancelled()).thenReturn(cancelled);
        manager.onDamage(event);
        if (!cancelled) access.current = Math.max(0, access.current - absorbed);
        return event;
    }

    @Test void pointsAreNotHeartsAndFractionalAmountsAreSupported() {
        assertTrue(activate("a", 8)); assertEquals(8, access.current); assertEquals(8, remaining("a"));
        manager.end(player); now = 10000;
        assertTrue(activate("a", 1.5)); assertEquals(1.5, access.current);
    }

    @Test void actualDamageDepletesShieldAndExpiryAfterPartialConsumptionRemovesOnlyItsRemainder() {
        access.foreignCapacity = 4; access.current = 4;
        assertTrue(activate("a", 8)); assertEquals(12, access.current);
        damage(3, false); tick(); assertEquals(5, remaining("a")); assertEquals(9, access.current);
        now = 10000; tick(); assertEquals(4, access.current); assertEquals(0, access.ownCapacity); assertTrue(watchers.isEmpty());
    }

    @Test void fullConsumptionNeverRefillsOnRefreshOrReactivationUntilOriginalDeadline() {
        assertTrue(activate("a", 8)); damage(8, false); tick();
        assertEquals(0, access.current); assertEquals(0, remaining("a")); assertTrue(watchers.isEmpty());
        manager.refresh(player); assertFalse(activate("a", 8)); assertEquals(0, access.current);
        now = 10000; assertTrue(activate("a", 8)); assertEquals(8, access.current);
    }

    @Test void cancelledAndZeroAbsorptionDamageDoNotConsumeAnything() {
        activate("a", 8); damage(4, true); damage(0, false); tick();
        assertEquals(8, remaining("a")); assertEquals(8, access.current);
    }

    @Test void repeatedDamageBeforeOneTickAndDuplicateDispatchDebitExactlyOnce() {
        activate("a", 8); var first = damage(2, false); manager.onDamage(first); damage(3, false); tick();
        assertEquals(3, remaining("a")); assertEquals(3, access.current);
    }

    @Test void strongerSourcesGrantOnlyDifferenceAndAllSourcesShareDamageWithoutBackupRefills() {
        assertTrue(activate("a", 8)); assertFalse(activate("weak", 4)); assertEquals(8, access.current);
        assertTrue(activate("b", 12)); assertEquals(12, access.current); assertEquals(1, watchers.size());
        damage(3, false); tick(); assertEquals(5, remaining("a")); assertEquals(9, remaining("b"));
        allowed.put("b", false); tick(); assertEquals(5, access.current); assertEquals(5, remaining("a"));
        allowed.put("b", true); tick(); assertEquals(5, access.current); assertFalse(activate("b", 12));
    }

    @Test void sameRunningSourceRejectsEvenABiggerRequestAndDoesNotExtendDuration() {
        activate("a", 8); damage(2, false); tick(); now = 5000;
        assertFalse(activate("a", 20)); assertEquals(6, access.current);
        now = 10000; tick(); assertEquals(0, access.current);
    }

    @Test void foreignIncreaseSurvivesExpiryAndNoOldTotalIsRestored() {
        access.foreignCapacity = 20; access.current = 4; activate("a", 8);
        damage(3, false); tick(); access.current += 6; tick();
        now = 10000; tick(); assertEquals(10, access.current);
    }

    @Test void foreignGainInSameTickCannotHideKnownDamageConsumption() {
        access.foreignCapacity = 20; activate("a", 8);
        damage(3, false); access.current += 3; tick(); assertEquals(5, remaining("a"));
        now = 10000; tick(); assertEquals(3, access.current);
    }

    @Test void lifecycleRemovalBeforeWatcherAlsoAccountsForDamageHiddenByAForeignGain() {
        access.foreignCapacity = 20; activate("a", 8);
        damage(3, false); access.current += 3; manager.end(player); assertEquals(3, access.current);
        activate("b", 8); damage(2, false); access.current += 2; now = 10000;
        manager.refresh(player); assertEquals(5, access.current);
    }

    @Test void opaqueForeignDecreaseSurrendersOwnershipInsteadOfRemovingTheReplacementOnExpiry() {
        activate("a", 8); access.current = 2; tick(); assertEquals(0, remaining("a"));
        now = 10000; tick(); assertEquals(2, access.current);
        access.current = 0; tick(); assertEquals(0, access.ownCapacity); assertTrue(watchers.isEmpty());
    }

    @Test void foreignPotionMutationSupersedesOwnShieldBeforeVanillaAppliesItsAbsorption() {
        access.foreignCapacity = 4; access.current = 4; activate("a", 8);
        EntityPotionEffectEvent event = mock(EntityPotionEffectEvent.class);
        when(event.getEntity()).thenReturn(player); when(event.getModifiedType()).thenReturn(PotionEffectType.ABSORPTION);
        manager.onPotion(event); assertEquals(4, access.current); assertEquals(0, access.ownCapacity);
        access.foreignCapacity = 8; access.current = Math.max(access.current, 8); // native application after event
        now = 10000; tick(); assertEquals(8, access.current);
    }

    @Test void cancelledForeignPotionMutationLeavesOwnShieldAlone() {
        activate("a", 8);
        EntityPotionEffectEvent event = mock(EntityPotionEffectEvent.class);
        when(event.getEntity()).thenReturn(player); when(event.getModifiedType()).thenReturn(PotionEffectType.ABSORPTION); when(event.isCancelled()).thenReturn(true);
        manager.onPotion(event); assertEquals(8, access.current); assertEquals(8, remaining("a"));
    }

    @Test void foreignPointsUsingOurCapacityAreKeptUntilCapacityCanBeRemovedSafely() {
        activate("a", 8); access.current += 4; tick(); // simulate an opaque plugin using additional capacity
        manager.end(player); assertEquals(4, access.current); assertEquals(8, access.ownCapacity);
        access.foreignCapacity = 4; tick(); assertEquals(4, access.current); assertEquals(0, access.ownCapacity); assertTrue(watchers.isEmpty());
    }

    @Test void sourceLossEndsShieldWithoutRefillOnEquipAndPersistedLockSurvivesReloadAndListenerReplacement() {
        activate("a", 8); damage(2, false); tick(); allowed.put("a", false); tick(); assertEquals(0, access.current);
        allowed.put("a", true); tick(); assertEquals(0, access.current); assertFalse(activate("a", 8));
        manager.reload(); manager.close(); manager = manager(); assertFalse(activate("a", 8));
        now = 10000; assertTrue(activate("a", 8));
    }

    @Test void deathLogoutAndReloadRemoveOnlyOwnRemainingAndKeepSourceLocks() {
        access.foreignCapacity = 4; access.current = 4; activate("a", 8); damage(3, false); tick();
        PlayerDeathEvent death = mock(PlayerDeathEvent.class); when(death.getEntity()).thenReturn(player); manager.onDeath(death);
        assertEquals(4, access.current); assertFalse(activate("a", 8));
        activate("b", 8); PlayerQuitEvent quit = mock(PlayerQuitEvent.class); when(quit.getPlayer()).thenReturn(player); manager.onQuit(quit);
        assertEquals(4, access.current); assertFalse(activate("b", 8));
        activate("c", 8); manager.reload(); assertEquals(4, access.current); assertFalse(activate("c", 8)); assertTrue(watchers.isEmpty());
    }

    @Test void actualReadbackControlsSuccessAndFailedGrantCreatesNoSourceLockOrWatcher() {
        access.serverLimit = 0; assertFalse(activate("a", 8)); assertTrue(persisted.isEmpty()); assertTrue(watchers.isEmpty());
        access.serverLimit = 3; assertTrue(activate("a", 8)); assertEquals(3, remaining("a"));
        now = 10000; tick(); assertEquals(0, access.current);
    }

    @Test void reconnectRecoversOnlyForeignCapacityLeaseWithoutRegrantingProtection() {
        activate("a", 8); access.current += 4; tick();
        PlayerQuitEvent quit = mock(PlayerQuitEvent.class); when(quit.getPlayer()).thenReturn(player); manager.onQuit(quit);
        assertEquals(4, access.current); assertTrue(watchers.isEmpty());
        manager.recover(player); assertEquals(4, access.current); assertEquals(0, remaining("a")); assertFalse(activate("a", 8));
        access.current = 0; tick(); assertTrue(watchers.isEmpty()); assertEquals(0, access.ownCapacity);
    }

    @Test void invalidBindingOfflineAndClosedManagerCannotGrant() {
        allowed.put("a", false); assertFalse(activate("a", 8)); allowed.put("a", true);
        when(player.isOnline()).thenReturn(false); assertFalse(activate("a", 8)); when(player.isOnline()).thenReturn(true);
        manager.close(); assertFalse(activate("a", 8)); assertTrue(watchers.isEmpty());
    }

    @Test void rejectedGrantNeverClampsAnOpaqueForeignValueAboveALoweredServerLimit() {
        access.current = 20; access.serverLimit = 10;
        assertFalse(activate("a", 8)); assertEquals(20, access.current); assertTrue(persisted.isEmpty());
    }

    @Test void sourceRemovalBeforeDamageRecalculatesAlreadyComputedAbsorptionModifier() {
        activate("a", 8); allowed.put("a", false);
        var event = mock(EntityDamageEvent.class); when(event.getEntity()).thenReturn(player);
        when(event.isApplicable(EntityDamageEvent.DamageModifier.ABSORPTION)).thenReturn(true);
        when(event.getDamage(EntityDamageEvent.DamageModifier.ABSORPTION)).thenReturn(-4.0); when(event.getFinalDamage()).thenReturn(0.0);
        manager.onDamage(event); assertEquals(0, access.current); verify(event).setDamage(EntityDamageEvent.DamageModifier.ABSORPTION, -0.0);
    }

    @Test void invalidConfigurationFailsClosedAndDurationUsesExistingTimeParser() {
        for (var bad : List.<Map.Entry<String, Object>>of(Map.entry("points", 0), Map.entry("points", -1), Map.entry("points", Double.NaN),
            Map.entry("duration", 0), Map.entry("duration", -1), Map.entry("duration", "typo"), Map.entry("slot", "bag"), Map.entry("uses", Map.of("max", 3)), Map.entry("conditions.sets", "miner"))) {
            var config = new YamlConfiguration(); config.set("points", 8); config.set("duration", "10s"); config.set(bad.getKey(), bad.getValue());
            assertThrows(IllegalArgumentException.class, () -> AbsorptionShieldMechanic.fromSection(config, "test"), bad.toString());
        }
        var config = new YamlConfiguration(); config.set("points", 1.5); config.set("duration", "2min");
        assertEquals(new AbsorptionShieldMechanic.Shield(1.5, 120), AbsorptionShieldMechanic.fromSection(config, "test").shield());
    }

    @Test void shippedSteinpanzerExampleUsesThirtyStoneBreaksEightPointsAndTenSeconds() throws Exception {
        try (var reader = new InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream("/examples/ABSORPTION_SHIELD_CONFIG_EXAMPLE.yml")), StandardCharsets.UTF_8)) {
            var yaml = YamlConfiguration.loadConfiguration(reader);
            var charged = ChargedAbilityMechanic.fromSection(yaml.getConfigurationSection("steinpanzer.Mechanics.charged_ability"), id -> false, name -> null, material -> true);
            assertEquals(30, charged.ability().threshold()); assertEquals(new AbsorptionShieldMechanic.Shield(8, 10), charged.ability().shield());
            assertNotNull(AbsorptionShieldMechanic.fromSection(yaml.getConfigurationSection("schildtalisman.Mechanics.absorption_shield"), "schildtalisman"));
        }
    }
}
