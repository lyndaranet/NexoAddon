package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Registry;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.entity.EntityPotionEffectEvent.Cause;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.config.CombatLoaders;

class EffectResistanceConfigTest {
    private static final PotionEffectType EFFECT = IncomingDamageListenerTest.EFFECT;
    private static final String BASE = "Mechanics.effect_resistance.";

    private YamlConfiguration config() throws Exception {
        var config = new YamlConfiguration();
        config.loadFromString("""
            Mechanics:
              effect_resistance:
                slot: offhand
                effects:
                  - type: WITHER
                    duration_factor: 0.7
            """);
        return config;
    }

    private EffectResistanceMechanic load(YamlConfiguration config) {
        return EffectResistanceMechanic.load(config, "filter", id -> EFFECT, message -> fail(message));
    }

    @Test void absentMechanicAndDefaultsRetainCompatibility() throws Exception {
        assertNull(load(new YamlConfiguration()));
        var resistance = load(config());
        assertNotNull(resistance); assertEquals("offhand", resistance.slot());
        assertEquals(.7, resistance.effects().get(EFFECT).durationFactor());
        assertEquals(0, resistance.effects().get(EFFECT).minDurationTicks());
        assertFalse(resistance.effects().get(EFFECT).immune());
        assertSame(MechanicLimits.NONE, resistance.limits());
        assertTrue(resistance.sets().isEmpty()); assertTrue(resistance.ignoreCauses().isEmpty());
    }

    @Test void immunityCauseExemptionsAndSharedSetRequirementsLoad() throws Exception {
        var config = config();
        config.set(BASE + "effects", List.of(Map.of("type", "POISON", "immune", true)));
        config.set(BASE + "ignore_causes", List.of("beacon", "COMMAND"));
        config.set(BASE + "conditions.sets", List.of(Map.of("set", "ash", "min_parts", 2)));
        var resistance = load(config);
        assertTrue(resistance.effects().get(EFFECT).immune());
        assertEquals(Set.of(Cause.BEACON, Cause.COMMAND), resistance.ignoreCauses());
        assertEquals(2, resistance.sets().getFirst().minParts());
    }

    @Test void finiteFactorsFloorAndNeverLengthenAndInfiniteRemainsInfinite() throws Exception {
        for (double factor : List.of(0.0, .7, 1.0)) {
            var config = config();
            config.set(BASE + "effects", List.of(Map.of("type", "WITHER", "duration_factor", factor, "min_duration_ticks", 20)));
            var rule = load(config).effects().get(EFFECT);
            assertEquals(Math.max(20, (int) Math.floor(100 * factor)), rule.duration(100));
            assertEquals(10, rule.duration(10)); assertEquals(-1, rule.duration(-1));
            if (factor == .7) {
                assertEquals(63, rule.duration(90));
                assertEquals(1503238552, rule.duration(Integer.MAX_VALUE));
            }
        }
    }

    @Test void invalidPerEffectFieldsAndDuplicatesDisableWholeMechanicWithPrecisePaths() throws Exception {
        record Invalid(Map<String, Object> effect, String path) {}
        for (var invalid : List.of(new Invalid(Map.of("type", "WITHER"), "duration_factor"),
            new Invalid(Map.of("type", "WITHER", "duration_factor", -.1), "duration_factor"),
            new Invalid(Map.of("type", "WITHER", "duration_factor", 1.1), "duration_factor"),
            new Invalid(Map.of("type", "WITHER", "duration_factor", "0.7"), "duration_factor"),
            new Invalid(Map.of("type", "WITHER", "duration_factor", Double.NaN), "duration_factor"),
            new Invalid(Map.of("type", "WITHER", "duration_factor", Double.POSITIVE_INFINITY), "duration_factor"),
            new Invalid(Map.of("type", "WITHER", "immune", "true"), "immune"),
            new Invalid(Map.of("type", "WITHER", "immune", true, "duration_factor", .7), "effects[0]"),
            new Invalid(Map.of("type", "WITHER", "immune", true, "min_duration_ticks", 1), "effects[0]"),
            new Invalid(Map.of("type", "WITHER", "duration_factor", .7, "min_duration_ticks", -1), "min_duration_ticks"),
            new Invalid(Map.of("type", "WITHER", "duration_factor", .7, "min_duration_ticks", 1.5), "min_duration_ticks"),
            new Invalid(Map.of("type", "WITHER", "duration_factor", .7, "min_duration_ticks", 2147483648L), "min_duration_ticks"),
            new Invalid(Map.of("type", "WITHER", "duration_factor", .7, "amplifier", 1), "amplifier"))) {
            var config = config(); config.set(BASE + "effects", List.of(invalid.effect()));
            var warnings = new ArrayList<String>();
            assertNull(EffectResistanceMechanic.load(config, "bad_filter", id -> EFFECT, warnings::add));
            assertEquals(1, warnings.size()); assertTrue(warnings.getFirst().contains("bad_filter"));
            assertTrue(warnings.getFirst().contains(invalid.path()), warnings.toString());
        }
        var duplicate = config(); duplicate.set(BASE + "effects", List.of(Map.of("type", "WITHER", "immune", true), Map.of("type", "WITHER", "immune", true)));
        assertNull(EffectResistanceMechanic.load(duplicate, "bad", id -> EFFECT, ignored -> {}));
        assertNull(EffectResistanceMechanic.load(config(), "bad", id -> null, ignored -> {}));
    }

    @Test void invalidTopLevelFieldsSlotsTypesAndPrerequisitesFailClosed() throws Exception {
        record Invalid(String field, Object value) {}
        for (var invalid : List.of(new Invalid("slot", "helmet"), new Invalid("slot", 1),
            new Invalid("effects", List.of()), new Invalid("effects", "WITHER"), new Invalid("effects", List.of("WITHER")),
            new Invalid("ignore_causes", "PLUGIN"), new Invalid("ignore_causes", List.of("BOSS")),
            new Invalid("ignore_causes", List.of(1)), new Invalid("uses", Map.of("max", 5)), new Invalid("typo", true),
            new Invalid("worlds", true), new Invalid("worlds.allow", "world"), new Invalid("worlds.typo", true),
            new Invalid("requires", true), new Invalid("requires.job", ""), new Invalid("conditions", true),
            new Invalid("conditions.typo", true), new Invalid("conditions.sets", List.of(Map.of("set", "ash", "min_parts", 7))))) {
            var config = config(); config.set(BASE + invalid.field(), invalid.value());
            var warnings = new ArrayList<String>();
            assertNull(EffectResistanceMechanic.load(config, "bad", id -> EFFECT, warnings::add), invalid.toString());
            assertEquals(1, warnings.size()); assertTrue(warnings.getFirst().contains(BASE + invalid.field()), warnings.toString());
        }
        var missingSlot = config(); missingSlot.set(BASE + "slot", null);
        assertNull(EffectResistanceMechanic.load(missingSlot, "bad", id -> EFFECT, ignored -> {}));
    }

    @Test void shippedExamplesLoadThroughProductionLoader() throws Exception {
        when(Registry.EFFECT.get(any(org.bukkit.NamespacedKey.class))).thenReturn(EFFECT);
        try (var input = getClass().getResourceAsStream("/examples/mmo/effect_resistance_example.yml")) {
            assertNotNull(input);
            var config = YamlConfiguration.loadConfiguration(new InputStreamReader(input, StandardCharsets.UTF_8));
            assertEquals(Set.of("aschefilter", "giftabwehr"), config.getKeys(false));
            for (String id : config.getKeys(false)) {
                var item = new Mechanics(id);
                CombatLoaders.loadEffectResistanceMechanic(config.getConfigurationSection(id), item);
                var rule = item.getEffectResistanceMechanic().effects().get(EFFECT);
                assertEquals(id.equals("giftabwehr"), rule.immune());
                if (!rule.immune()) assertEquals(.7, rule.durationFactor());
            }
        }
    }
}
