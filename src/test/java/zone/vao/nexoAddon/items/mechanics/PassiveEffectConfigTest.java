package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.ItemConfigUtil;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

class PassiveEffectConfigTest {
    private Mechanics load(ConfigurationSection config) throws Exception {
        var method = ItemConfigUtil.class.getDeclaredMethod("loadPassiveEffectMechanic", ConfigurationSection.class, Mechanics.class);
        method.setAccessible(true);
        Mechanics mechanic = new Mechanics("test");
        method.invoke(null, config, mechanic);
        return mechanic;
    }

    @Test void emptyExistingConfigRetainsAllDefaults() throws Exception {
        // Initialize registries before the loader's Particle/Sound/Attribute references.
        var effect = PassiveEffectMechanicTest.SPEED;
        YamlConfiguration config = new YamlConfiguration();
        config.createSection("Mechanics.passive_effect");
        var mechanic = load(config).getPassiveEffectMechanic();
        assertNotNull(mechanic);
        assertEquals("mainhand", mechanic.slot()); assertEquals(40, mechanic.reapplyTicks());
        assertTrue(mechanic.potionEffects().isEmpty()); assertTrue(mechanic.attributeModifiers().isEmpty());
        assertEquals(100, mechanic.conditions().healthBelowPercent());
        assertFalse(mechanic.conditions().onSneak()); assertFalse(mechanic.conditions().onSprint());
        assertEquals("any", mechanic.conditions().worldTime()); assertTrue(mechanic.conditions().biomes().isEmpty());
        assertTrue(mechanic.conditions().sets().isEmpty());
    }

    @Test void shippedExamplesLoadThroughExistingLoader() throws Exception {
        var effect = PassiveEffectMechanicTest.SPEED;
        when(Registry.EFFECT.get(any(org.bukkit.NamespacedKey.class))).thenReturn(effect);
        doAnswer(call -> mock(Attribute.class)).when(Registry.ATTRIBUTE).getOrThrow(any(net.kyori.adventure.key.Key.class));
        Attribute attribute = mock(Attribute.class);
        when(Registry.ATTRIBUTE.get(any(org.bukkit.NamespacedKey.class))).thenReturn(attribute);
        doAnswer(call -> mock(org.bukkit.Sound.class)).when(Registry.SOUNDS).getOrThrow(any(net.kyori.adventure.key.Key.class));
        org.bukkit.Sound sound = mock(org.bukkit.Sound.class);
        when(Registry.SOUNDS.get(any(org.bukkit.NamespacedKey.class))).thenReturn(sound);
        org.bukkit.UnsafeValues unsafe = mock(org.bukkit.UnsafeValues.class);
        when(unsafe.get(eq(io.papermc.paper.registry.RegistryKey.SOUND_EVENT), any(org.bukkit.NamespacedKey.class))).thenReturn(sound);
        try (var bukkit = mockStatic(org.bukkit.Bukkit.class);
             var input = getClass().getResourceAsStream("/examples/mmo/passive_effect_example.yml")) {
            bukkit.when(org.bukkit.Bukkit::getUnsafe).thenReturn(unsafe);
            assertNotNull(input);
            var config = YamlConfiguration.loadConfiguration(new InputStreamReader(input, StandardCharsets.UTF_8));
            for (String id : config.getKeys(false)) {
                var mechanic = load(config.getConfigurationSection(id)).getPassiveEffectMechanic();
                assertNotNull(mechanic, id);
                assertFalse(mechanic.potionEffects().isEmpty() && mechanic.attributeModifiers().isEmpty(), id);
            }
        }
    }

    @Test void absentConfigDoesNotCreateMechanic() throws Exception {
        assertNull(load(new YamlConfiguration()).getPassiveEffectMechanic());
    }

    @Test void setExampleLoadsMembershipsPartialFullAndMixedRequirementsThroughProductionParser() throws Exception {
        var effect = PassiveEffectMechanicTest.SPEED;
        when(Registry.EFFECT.get(any(org.bukkit.NamespacedKey.class))).thenReturn(effect);
        doAnswer(call -> mock(Attribute.class)).when(Registry.ATTRIBUTE).getOrThrow(any(net.kyori.adventure.key.Key.class));
        when(Registry.ATTRIBUTE.get(any(org.bukkit.NamespacedKey.class))).thenReturn(mock(Attribute.class));
        try (var input = getClass().getResourceAsStream("/examples/mmo/equipment_sets_example.yml")) {
            assertNotNull(input);
            var config = YamlConfiguration.loadConfiguration(new InputStreamReader(input, StandardCharsets.UTF_8));
            for (String id : config.getKeys(false)) {
                var section = config.getConfigurationSection(id);
                var item = load(section);
                item.setEquipmentSets(EquipmentSetConfig.memberships(section));
                assertFalse(item.getEquipmentSets().isEmpty(), id);
                assertEquals(section.contains("Mechanics.passive_effect"), item.getPassiveEffectMechanic() != null, id);
                if (item.getPassiveEffectMechanic() != null) assertFalse(item.getPassiveEffectMechanic().conditions().sets().isEmpty(), id);
            }
            var partial = load(config.getConfigurationSection("SET_GUARDIAN_HELMET")).getPassiveEffectMechanic();
            var full = load(config.getConfigurationSection("SET_GUARDIAN_CHESTPLATE")).getPassiveEffectMechanic();
            var mixed = load(config.getConfigurationSection("SET_MAGE_STAFF")).getPassiveEffectMechanic();
            assertEquals(2, partial.conditions().sets().getFirst().minParts());
            assertEquals(4, full.conditions().sets().getFirst().requiredParts().size());
            assertEquals(2, mixed.conditions().sets().size());
            assertTrue(mixed.conditions().onSneak());
        }
    }

    @Test void invalidSetConditionSkipsMechanicAndLogsWarning() throws Exception {
        var effect = PassiveEffectMechanicTest.SPEED;
        var plugin = mock(zone.vao.nexoAddon.NexoAddon.class);
        var logger = mock(java.util.logging.Logger.class);
        when(plugin.getLogger()).thenReturn(logger);
        try (var singleton = mockStatic(zone.vao.nexoAddon.NexoAddon.class)) {
            singleton.when(zone.vao.nexoAddon.NexoAddon::getInstance).thenReturn(plugin);
            var config = new YamlConfiguration();
            config.loadFromString("Mechanics:\n  passive_effect:\n    conditions:\n      sets: [{set: guardian, slots: [typo]}]\n");
            assertNull(load(config).getPassiveEffectMechanic());
            verify(logger).warning(contains("not loaded (set conditions)"));
        }
    }
}
