package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.config.CombatLoaders;

class IncomingDamageConfigTest {
    private static final String BASE = "Mechanics.event_trigger.on_damage.";

    private YamlConfiguration valid() {
        YamlConfiguration config = new YamlConfiguration();
        config.set(BASE + "slot", "armor_chest");
        config.set(BASE + "effects", List.of(Map.of("type", "REGENERATION")));
        return config;
    }

    private EventTriggerMechanic.OnDamage load(YamlConfiguration config, List<String> warnings) {
        return IncomingDamageConfig.load(config, "test_item", name ->
            Set.of("REGENERATION", "minecraft:speed").contains(name) ? IncomingDamageListenerTest.EFFECT : null,
            warnings::add);
    }

    @Test void defaultsAndCooldownUnitsMatchExistingConventions() {
        for (Map.Entry<Object, Integer> entry : Map.<Object, Integer>of(10, 10, "10s", 10, "5min", 300,
            "2h", 7200, "500ms", 1, "1d", 86400, 0.4, 0).entrySet()) {
            YamlConfiguration config = valid();
            config.set(BASE + "cooldown", entry.getKey());
            List<String> warnings = new ArrayList<>();
            EventTriggerMechanic.OnDamage reaction = load(config, warnings);
            assertNotNull(reaction, warnings.toString());
            assertEquals(entry.getValue(), reaction.cooldownSeconds());
            assertEquals(1, reaction.chance());
            assertEquals(0, reaction.minDamage());
            assertTrue(reaction.causes().isEmpty());
            assertEquals(1, reaction.effects().getFirst().durationSeconds());
            assertEquals(0, reaction.effects().getFirst().amplifier());
        }
    }

    @Test void invalidFieldsFailClosedAndIdentifyItemAndFullField() {
        record Invalid(String field, Object value) {}
        List<Invalid> cases = List.of(
            new Invalid("slot", "helmet"), new Invalid("slot", 7),
            new Invalid("causes", "FALL"), new Invalid("causes", List.of("FALL", "TYPO")),
            new Invalid("causes", List.of(3)), new Invalid("min_damage", -1),
            new Invalid("min_damage", "2"), new Invalid("min_damage", Double.NaN),
            new Invalid("chance", -0.1), new Invalid("chance", 1.1), new Invalid("chance", Double.POSITIVE_INFINITY),
            new Invalid("cooldown", -1), new Invalid("cooldown", "-1s"), new Invalid("cooldown", "3fortnights"),
            new Invalid("cooldown", "999999999999999999999d"), new Invalid("cooldown", true),
            new Invalid("effects", List.of()), new Invalid("effects", "SPEED"), new Invalid("effects", List.of("SPEED")),
            new Invalid("effects", List.of(Map.of("type", "TYPO"))), new Invalid("effects", List.of(Map.of("duration", 1))),
            new Invalid("effects", List.of(Map.of("type", "REGENERATION", "target", "attacker"))),
            new Invalid("effects", List.of(Map.of("type", "REGENERATION", "duration", 0))),
            new Invalid("effects", List.of(Map.of("type", "REGENERATION", "duration", 1.5))),
            new Invalid("effects", List.of(Map.of("type", "REGENERATION", "duration", Integer.MAX_VALUE))),
            new Invalid("effects", List.of(Map.of("type", "REGENERATION", "amplifier", -1))),
            new Invalid("effects", List.of(Map.of("type", "REGENERATION", "amplifier", 256))),
            new Invalid("uses", "bad"), new Invalid("uses.max", 0), new Invalid("uses.on_empty", "invalid"),
            new Invalid("worlds.allow", "farmwelt"), new Invalid("requires", "bad"),
            new Invalid("requires.job", ""), new Invalid("requires.min_level", -1), new Invalid("typo", 1));
        for (Invalid invalid : cases) {
            YamlConfiguration config = valid();
            if (invalid.field().startsWith("uses.")) config.set(BASE + "uses.max", 1);
            if (invalid.field().startsWith("requires.")) config.set(BASE + "requires.job", "graeber");
            config.set(BASE + invalid.field(), invalid.value());
            List<String> warnings = new ArrayList<>();
            assertNull(load(config, warnings), invalid.toString());
            assertEquals(1, warnings.size(), invalid.toString());
            assertTrue(warnings.getFirst().contains("test_item"), warnings.toString());
            assertTrue(warnings.getFirst().contains(BASE + invalid.field()), warnings.toString());
        }
        YamlConfiguration config = valid();
        config.set(BASE + "slot", null);
        List<String> warnings = new ArrayList<>();
        assertNull(load(config, warnings));
        assertTrue(warnings.getFirst().contains(BASE + "slot"));
    }

    @Test void everySupportedSlotMatchesOnlyItsPhysicalSlot() {
        Map<String, EquipmentSlot> slots = Map.of("mainhand", EquipmentSlot.HAND, "offhand", EquipmentSlot.OFF_HAND,
            "armor_head", EquipmentSlot.HEAD, "armor_chest", EquipmentSlot.CHEST,
            "armor_legs", EquipmentSlot.LEGS, "armor_feet", EquipmentSlot.FEET);
        for (var entry : slots.entrySet()) {
            YamlConfiguration config = valid();
            config.set(BASE + "slot", entry.getKey().toUpperCase());
            assertNotNull(load(config, new ArrayList<>()));
            for (EquipmentSlot physical : slots.values()) {
                assertEquals(entry.getValue() == physical, IncomingDamageListener.slotMatches(entry.getKey(), physical));
            }
        }
        assertTrue(IncomingDamageListener.slotMatches("any", EquipmentSlot.HAND));
        assertTrue(IncomingDamageListener.slotMatches("any", EquipmentSlot.OFF_HAND));
        assertFalse(IncomingDamageListener.slotMatches("any", EquipmentSlot.FEET));
    }

    @Test void shippedExamplesLoadThroughActualItemConfigLoader() throws Exception {
        // Initialize the test registry before referencing Registry's legacy aliases.
        var type = IncomingDamageListenerTest.EFFECT;
        when(Registry.EFFECT.get(any(org.bukkit.NamespacedKey.class))).thenReturn(type);
        var method = CombatLoaders.class.getDeclaredMethod("loadEventTriggerMechanic",
            org.bukkit.configuration.ConfigurationSection.class, Mechanics.class);
        method.setAccessible(true);
        try (var input = getClass().getResourceAsStream("/examples/mmo/event_trigger_damage_example.yml")) {
            assertNotNull(input);
            YamlConfiguration config = YamlConfiguration.loadConfiguration(new InputStreamReader(input, StandardCharsets.UTF_8));
            for (String id : config.getKeys(false)) {
                Mechanics mechanic = new Mechanics(id);
                method.invoke(null, config.getConfigurationSection(id), mechanic);
                assertNotNull(mechanic.getEventTriggerMechanic());
                var reaction = mechanic.getEventTriggerMechanic().onDamage();
                assertNotNull(reaction);
                if (id.equals("regenerationsbrust")) {
                    assertEquals(Set.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK), reaction.causes());
                    assertEquals(.25, reaction.chance());
                    assertEquals(50, reaction.limits().uses().max());
                } else {
                    assertEquals(Set.of(DamageCause.FALL), reaction.causes());
                    assertEquals("armor_feet", reaction.slot());
                    assertEquals(8, reaction.effects().getFirst().durationSeconds());
                }
            }
        }
    }

    @Test void absentSectionDoesNotLoadAReaction() {
        assertNull(load(new YamlConfiguration(), new ArrayList<>()));
    }
}
