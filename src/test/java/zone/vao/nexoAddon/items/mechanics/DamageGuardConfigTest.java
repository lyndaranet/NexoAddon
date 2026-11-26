package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.config.CombatLoaders;

class DamageGuardConfigTest {
    private static final String BASE = "Mechanics.damage_guard.";

    private YamlConfiguration valid() {
        YamlConfiguration config = new YamlConfiguration();
        config.set(BASE + "slot", "offhand");
        config.set(BASE + "multiplier", .75);
        return config;
    }

    @Test void absentSectionDefaultsEndpointsAndCooldownUnits() {
        assertNull(DamageGuardMechanic.load(new YamlConfiguration(), "item", message -> fail(message)));
        for (var entry : Map.<Object, Integer>of(10, 10, "5min", 300, "500ms", 1, .4, 0, "2h", 7200).entrySet()) {
            YamlConfiguration config = valid();
            config.set(BASE + "cooldown", entry.getKey());
            DamageGuardMechanic guard = DamageGuardMechanic.load(config, "item", message -> fail(message));
            assertNotNull(guard);
            assertEquals(entry.getValue(), guard.cooldownSeconds());
            assertEquals(1, guard.chance());
            assertTrue(guard.causes().isEmpty());
            assertSame(MechanicLimits.NONE, guard.limits());
            assertNull(guard.window());
            assertTrue(guard.sets().isEmpty());
        }
        for (int endpoint : List.of(0, 1)) {
            YamlConfiguration config = valid();
            config.set(BASE + "multiplier", endpoint);
            assertEquals(endpoint, DamageGuardMechanic.load(config, "item", message -> fail(message)).multiplier());
        }
    }

    @Test void invalidValuesFailClosedWithItemAndPreciseFieldPath() {
        record Invalid(String field, Object value) {}
        List<Invalid> cases = List.of(
            new Invalid("slot", 1), new Invalid("slot", "helmet"),
            new Invalid("multiplier", -1), new Invalid("multiplier", 1.01), new Invalid("multiplier", "0.75"),
            new Invalid("multiplier", Double.NaN), new Invalid("multiplier", Double.POSITIVE_INFINITY),
            new Invalid("chance", -.01), new Invalid("chance", 1.01), new Invalid("chance", Double.NaN),
            new Invalid("chance", true), new Invalid("cooldown", -1), new Invalid("cooldown", "-5s"),
            new Invalid("cooldown", "3fortnights"), new Invalid("cooldown", "999999999999999999999d"),
            new Invalid("cooldown", Double.POSITIVE_INFINITY), new Invalid("causes", "FIRE"),
            new Invalid("causes", List.of("FIRE", "TYPO")), new Invalid("causes", List.of(1)),
            new Invalid("uses", "bad"), new Invalid("uses.max", 0), new Invalid("uses.max", 1.5),
            new Invalid("uses.on_empty", "empty"), new Invalid("uses.lore", 1), new Invalid("uses.typo", 1),
            new Invalid("worlds", "bad"), new Invalid("worlds.allow", "farmwelt"),
            new Invalid("worlds.deny", List.of(1)), new Invalid("worlds.typo", 1),
            new Invalid("requires", "bad"), new Invalid("requires.job", ""),
            new Invalid("requires.min_level", 0), new Invalid("requires.min_prestige", -1),
            new Invalid("requires.message", 1), new Invalid("requires.typo", true), new Invalid("typo", 1));
        for (Invalid invalid : cases) {
            YamlConfiguration config = valid();
            if (invalid.field().startsWith("uses.")) config.set(BASE + "uses.max", 1);
            if (invalid.field().startsWith("requires.")) config.set(BASE + "requires.job", "graeber");
            config.set(BASE + invalid.field(), invalid.value());
            List<String> warnings = new ArrayList<>();
            assertNull(DamageGuardMechanic.load(config, "test_item", warnings::add), invalid.toString());
            assertEquals(1, warnings.size(), invalid.toString());
            assertTrue(warnings.getFirst().contains("test_item"));
            assertTrue(warnings.getFirst().contains(BASE + invalid.field()), warnings.toString());
        }
        for (String required : List.of("slot", "multiplier")) {
            YamlConfiguration config = valid();
            config.set(BASE + required, null);
            List<String> warnings = new ArrayList<>();
            assertNull(DamageGuardMechanic.load(config, "test_item", warnings::add));
            assertTrue(warnings.getFirst().contains(BASE + required));
        }
    }

    @Test void nonSectionReportsItemAndMechanicPath() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("Mechanics.damage_guard", true);
        List<String> warnings = new ArrayList<>();
        assertNull(DamageGuardMechanic.load(config, "test_item", warnings::add));
        assertTrue(warnings.getFirst().contains("test_item"));
        assertTrue(warnings.getFirst().contains("Mechanics.damage_guard"));
    }

    @Test void allSlotsAndCaseInsensitiveCausesLoad() {
        for (String slot : List.of("MAINHAND", "offhand", "armor_head", "armor_chest", "armor_legs", "armor_feet", "any")) {
            YamlConfiguration config = valid();
            config.set(BASE + "slot", slot);
            config.set(BASE + "causes", List.of("fire", "FIRE_TICK", "lava"));
            DamageGuardMechanic guard = DamageGuardMechanic.load(config, "item", message -> fail(message));
            assertEquals(slot.toLowerCase(java.util.Locale.ROOT), guard.slot());
            assertEquals(Set.of(DamageCause.FIRE, DamageCause.FIRE_TICK, DamageCause.LAVA), guard.causes());
        }
    }

    @Test void bothShippedExamplesLoadThroughProductionLoader() throws Exception {
        var method = CombatLoaders.class.getDeclaredMethod("loadDamageGuardMechanic", ConfigurationSection.class, Mechanics.class);
        method.setAccessible(true);
        try (var input = getClass().getResourceAsStream("/examples/mmo/damage_guard_example.yml")) {
            assertNotNull(input);
            var config = YamlConfiguration.loadConfiguration(new InputStreamReader(input, StandardCharsets.UTF_8));
            assertEquals(2, config.getKeys(false).size());
            for (String id : config.getKeys(false)) {
                Mechanics mechanics = new Mechanics(id);
                method.invoke(null, config.getConfigurationSection(id), mechanics);
                var guard = mechanics.getDamageGuardMechanic();
                assertNotNull(guard);
                assertEquals(50, guard.limits().uses().max());
                if (id.equals("feuerschutztalisman")) {
                    assertEquals("offhand", guard.slot());
                    assertEquals(0, guard.multiplier());
                    assertTrue(guard.causes().contains(DamageCause.LAVA));
                } else {
                    assertEquals("armor_chest", guard.slot());
                    assertEquals(.75, guard.multiplier());
                    assertEquals(Set.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK), guard.causes());
                }
            }
        }
    }

    private YamlConfiguration windowConfig() throws Exception {
        var config = new YamlConfiguration();
        config.loadFromString("""
            Mechanics:
              damage_guard:
                slot: offhand
                cooldown: 90s
                window:
                  trigger_causes: [lava]
                  protected_causes: [LAVA, FIRE, FIRE_TICK]
                  duration: 5s
                  reduction_percent: 100
            """);
        return config;
    }

    @Test void windowDefaultsPercentagesDurationUnitsAndSetConditionsLoad() throws Exception {
        var config = windowConfig();
        var guard = DamageGuardMechanic.load(config, "heat", message -> fail(message));
        assertNotNull(guard); assertEquals(0, guard.multiplier()); assertEquals(90, guard.cooldownSeconds());
        assertEquals(5, guard.window().durationSeconds()); assertFalse(guard.window().protectTrigger());
        assertEquals(Set.of(DamageCause.LAVA), guard.window().triggerCauses());
        assertEquals(Set.of(DamageCause.LAVA, DamageCause.FIRE, DamageCause.FIRE_TICK), guard.window().protectedCauses());
        config.set(BASE + "window.duration", "2min");
        config.set(BASE + "window.reduction_percent", 25);
        config.set(BASE + "window.protect_trigger", true);
        config.set(BASE + "conditions.sets", List.of(Map.of("set", "heat", "min_parts", 2,
            "slots", List.of("armor_head", "armor_chest"), "required_parts", List.of("helm"))));
        guard = DamageGuardMechanic.load(config, "heat", message -> fail(message));
        assertNotNull(guard); assertEquals(.75, guard.multiplier());
        assertEquals(120, guard.window().durationSeconds()); assertTrue(guard.window().protectTrigger());
        assertEquals(2, guard.sets().getFirst().minParts());
        assertEquals(Set.of("helm"), guard.sets().getFirst().requiredParts());
        // The same shared set condition is available on legacy one-hit configurations.
        config.set(BASE + "window", null); config.set(BASE + "multiplier", .5);
        assertEquals(1, DamageGuardMechanic.load(config, "legacy", message -> fail(message)).sets().size());
    }

    @Test void invalidWindowsAndSetConditionsFailClosedWithPrecisePaths() throws Exception {
        record Invalid(String field, Object value) {}
        for (var invalid : List.of(new Invalid("window", true), new Invalid("window.duration", 0),
            new Invalid("window.duration", "400ms"), new Invalid("window.duration", -1),
            new Invalid("window.duration", "forever"), new Invalid("window.duration", Double.NaN),
            new Invalid("window.duration", 2147483648L), new Invalid("window.reduction_percent", -1),
            new Invalid("window.reduction_percent", 101), new Invalid("window.reduction_percent", "100"),
            new Invalid("window.reduction_percent", Double.POSITIVE_INFINITY),
            new Invalid("window.protect_trigger", 1), new Invalid("window.trigger_causes", List.of()),
            new Invalid("window.trigger_causes", "LAVA"), new Invalid("window.trigger_causes", List.of("LAVA", "TYPO")),
            new Invalid("window.protected_causes", List.of()), new Invalid("window.protected_causes", List.of(1)),
            new Invalid("window.typo", true), new Invalid("conditions", true),
            new Invalid("conditions.typo", true), new Invalid("conditions.sets", "heat"),
            new Invalid("conditions.sets", List.of(Map.of("set", "heat", "slots", List.of("typo")))))) {
            var config = windowConfig(); config.set(BASE + invalid.field(), invalid.value());
            var warnings = new ArrayList<String>();
            assertNull(DamageGuardMechanic.load(config, "heat", warnings::add), invalid.toString());
            assertEquals(1, warnings.size());
            // List-entry validation includes the index; the parent path remains present.
            assertTrue(warnings.getFirst().contains(BASE + invalid.field()), warnings.toString());
        }
        for (String field : List.of("duration", "reduction_percent", "trigger_causes", "protected_causes")) {
            var config = windowConfig(); config.set(BASE + "window." + field, null);
            assertNull(DamageGuardMechanic.load(config, "heat", ignored -> {}), field);
        }
        for (String ambiguous : List.of("multiplier", "causes")) {
            var config = windowConfig(); config.set(BASE + ambiguous, ambiguous.equals("causes") ? List.of("LAVA") : 0);
            assertNull(DamageGuardMechanic.load(config, "heat", ignored -> {}), ambiguous);
        }
    }

    @Test void shippedHeatShieldLoadsThroughProductionLoader() throws Exception {
        try (var input = getClass().getResourceAsStream("/examples/mmo/heat_shield_example.yml")) {
            assertNotNull(input);
            var config = YamlConfiguration.loadConfiguration(new InputStreamReader(input, StandardCharsets.UTF_8));
            var item = new Mechanics("hitzeschild");
            CombatLoaders.loadDamageGuardMechanic(config.getConfigurationSection("hitzeschild"), item);
            var guard = item.getDamageGuardMechanic();
            assertNotNull(guard); assertEquals(0, guard.multiplier()); assertEquals(90, guard.cooldownSeconds());
            assertEquals(5, guard.window().durationSeconds()); assertTrue(guard.window().protectTrigger());
            assertEquals(Set.of(DamageCause.LAVA, DamageCause.FIRE, DamageCause.FIRE_TICK), guard.window().protectedCauses());
        }
    }
}
