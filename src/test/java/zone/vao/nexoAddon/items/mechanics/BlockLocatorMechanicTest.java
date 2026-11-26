package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexomc.nexo.api.NexoBlocks;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.LocatorMessages;
import zone.vao.nexoAddon.utils.config.BlockLoaders;

class BlockLocatorMechanicTest {
    private static BlockLocatorMechanic parse(YamlConfiguration config, Predicate<String> knownId) {
        return BlockLocatorMechanic.fromSection(config, knownId,
            Set.of(Material.AMETHYST_BLOCK, Material.BUDDING_AMETHYST, Material.AMETHYST_CLUSTER, Material.NOTE_BLOCK)::contains);
    }
    private YamlConfiguration config() {
        var config = new YamlConfiguration();
        config.set("targets", List.of("AMETHYST_BLOCK", "minecraft:amethyst_cluster", "nexo:lyndara_crystal"));
        return config;
    }

    @Test void exactNexoIdAndVanillaCarrierAreSeparateTargets() {
        var mechanic = parse(config(), Set.of("lyndara_crystal")::contains);
        assertTrue(mechanic.matches(Material.AMETHYST_BLOCK, null));
        assertTrue(mechanic.matches(Material.NOTE_BLOCK, "lyndara_crystal"));
        assertFalse(mechanic.matches(Material.AMETHYST_BLOCK, "other_crystal"));
        assertFalse(mechanic.matches(Material.NOTE_BLOCK, "Lyndara_crystal"));
        assertFalse(mechanic.matches(Material.NOTE_BLOCK, null));
        var carrier = new BlockLocatorMechanic(2, 1, 5, 0, Set.of(Material.NOTE_BLOCK), Set.of(), MechanicLimits.NONE);
        assertTrue(carrier.matches(Material.NOTE_BLOCK, null));
        assertFalse(carrier.matches(Material.NOTE_BLOCK, "lyndara_crystal"));
    }

    @Test void rejectsUnknownAndNonBlockTargetsWithFieldIndex() {
        for (Object target : List.of("nexo:Lyndara_crystal", "nexo:missing", "nexo:", "typo", "DIAMOND_SWORD", "AIR", 4, " nexo:lyndara_crystal")) {
            var config = config();
            config.set("targets", List.of(target));
            var error = assertThrows(IllegalArgumentException.class,
                () -> parse(config, Set.of("lyndara_crystal")::contains));
            assertTrue(error.getMessage().contains("targets[0]"), error.getMessage());
        }
        for (Object targets : List.of(List.of(), "AMETHYST_BLOCK")) {
            var config = config();
            config.set("targets", targets);
            assertThrows(IllegalArgumentException.class, () -> parse(config, id -> false));
        }
    }

    @Test void rejectsInvalidSearchBoundsInsteadOfClampingOrSilentlyDefaulting() {
        for (String field : List.of("radius", "vertical_range", "positions_per_tick", "cooldown")) {
            for (Object invalid : List.of(-1, 100000, 1.5, "32", Double.NaN, Double.POSITIVE_INFINITY)) {
                var config = config();
                config.set(field, invalid);
                var error = assertThrows(IllegalArgumentException.class,
                    () -> parse(config, id -> true));
                assertTrue(error.getMessage().contains(field));
            }
        }
        for (String field : List.of("radius", "positions_per_tick")) {
            var config = config();
            config.set(field, 0);
            assertThrows(IllegalArgumentException.class, () -> parse(config, id -> true));
        }
    }

    @Test void acceptsHardLimitsAndUsesMechanicLimits() {
        var config = config();
        config.set("radius", 64);
        config.set("vertical_range", 128);
        config.set("positions_per_tick", 4096);
        config.set("cooldown", 0);
        config.set("uses.max", 25);
        config.set("uses.on_empty", "keep");
        config.set("worlds.allow", List.of("farmwelt"));
        var mechanic = parse(config, id -> true);
        assertEquals(64, mechanic.radius());
        assertEquals(128, mechanic.verticalRange());
        assertEquals(4096, mechanic.positionsPerTick());
        assertTrue(mechanic.limits().hasUses());
        assertEquals(25, mechanic.limits().uses().max());
    }

    @Test void cardinalDirectionsRespectMinecraftAxes() {
        assertEquals("north", LocatorMessages.directionKey(0, -5));
        assertEquals("east", LocatorMessages.directionKey(5, 0));
        assertEquals("south", LocatorMessages.directionKey(0, 5));
        assertEquals("west", LocatorMessages.directionKey(-5, 0));
        assertEquals("north_east", LocatorMessages.directionKey(5, -5));
        assertEquals("here", LocatorMessages.directionKey(0, 0));
    }

    @Test void shippedFarmworldExamplesParseWithTheDocumentedSchema() throws Exception {
        YamlConfiguration yaml;
        try (var reader = new InputStreamReader(getClass().getResourceAsStream("/examples/BLOCK_LOCATOR_CONFIG_EXAMPLE.yml"),
            StandardCharsets.UTF_8)) {
            yaml = YamlConfiguration.loadConfiguration(reader);
        }
        for (String id : yaml.getKeys(false)) {
            var base = yaml.getConfigurationSection(id + ".Mechanics.block_locator");
            assertNotNull(base);
            var mechanic = BlockLocatorMechanic.fromSection(base, Set.of("lyndara_crystal_ore")::contains,
                Set.of(Material.BUDDING_AMETHYST, Material.AMETHYST_CLUSTER)::contains);
            assertTrue(mechanic.limits().hasUses());
            assertEquals(List.of("farmwelt"), base.getStringList("worlds.allow"));
            assertTrue(mechanic.cooldownSeconds() > 0);
        }
    }

    @Test void loaderReportsItemIdAndInvalidFieldAndLeavesMechanicDisabled() throws Exception {
        var yaml = new YamlConfiguration();
        yaml.set("broken_locator.Mechanics.block_locator.radius", 65);
        yaml.set("broken_locator.Mechanics.block_locator.targets", List.of("nexo:lyndara_crystal"));
        var loader = BlockLoaders.class.getDeclaredMethod("loadBlockLocatorMechanic", ConfigurationSection.class, Mechanics.class);
        loader.setAccessible(true);
        var plugin = mock(NexoAddon.class);
        var logger = mock(Logger.class);
        when(plugin.getLogger()).thenReturn(logger);
        NexoAddon previous = NexoAddon.instance;
        try (var blocks = mockStatic(NexoBlocks.class)) {
            blocks.when(NexoBlocks::blockIDs).thenReturn(new String[]{"lyndara_crystal"});
            NexoAddon.instance = plugin;
            Mechanics mechanics = new Mechanics("broken_locator");
            loader.invoke(null, yaml.getConfigurationSection("broken_locator"), mechanics);
            assertNull(mechanics.getBlockLocatorMechanic());
            verify(logger).warning(argThat((String text) -> text.contains("broken_locator")
                && text.contains("Mechanics.block_locator") && text.contains("radius")));
        } finally {
            NexoAddon.instance = previous;
        }
    }
}
