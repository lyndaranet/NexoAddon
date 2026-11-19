package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.config.CombatLoaders;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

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
}
