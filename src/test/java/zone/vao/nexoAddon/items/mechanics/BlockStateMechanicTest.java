package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static zone.vao.nexoAddon.items.mechanics.BlockStateMechanic.Operation.CYCLE_AXIS;
import static zone.vao.nexoAddon.items.mechanics.BlockStateMechanic.Operation.ROTATE_FACING;
import static zone.vao.nexoAddon.items.mechanics.BlockStateMechanic.Operation.TOGGLE_OPEN;
import static zone.vao.nexoAddon.items.mechanics.BlockStateTestSupport.Data;
import static zone.vao.nexoAddon.items.mechanics.BlockStateTestSupport.defaults;
import static zone.vao.nexoAddon.items.mechanics.BlockStateTestSupport.log;
import static zone.vao.nexoAddon.items.mechanics.BlockStateTestSupport.stairs;
import static zone.vao.nexoAddon.items.mechanics.BlockStateTestSupport.trapdoor;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Chest;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.config.BlockLoaders;

class BlockStateMechanicTest {
    @Test void rotatingStairsPreservesWaterloggingHalfAndShapeAndDoesNotMutateSource() {
        Stairs original = (Stairs) stairs().make();
        String before = original.getAsString();
        BlockData changed = original;
        for (BlockFace facing : List.of(BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST, BlockFace.NORTH)) {
            changed = ROTATE_FACING.next(changed);
            Stairs next = (Stairs) changed;
            assertEquals(facing, next.getFacing());
            assertTrue(next.isWaterlogged());
            assertEquals(original.getHalf(), next.getHalf());
            assertEquals(original.getShape(), next.getShape());
        }
        assertEquals(before, original.getAsString());
        assertNotSame(original, changed);
    }

    @Test void facingSkipsDisallowedDirectionsAndMovesVerticalFacingToNorth() {
        Data data = stairs();
        data.faces = Set.of(BlockFace.NORTH, BlockFace.SOUTH);
        assertEquals(BlockFace.SOUTH, ((Directional) ROTATE_FACING.next(data.make())).getFacing());
        data.properties.put("Facing", BlockFace.UP);
        assertEquals(BlockFace.NORTH, ((Directional) ROTATE_FACING.next(data.make())).getFacing());
        data.faces = Set.of(BlockFace.NORTH);
        assertNull(ROTATE_FACING.next(data.make()));
    }

    @Test void axesCycleOnlyAllowedAxesAndWrap() {
        BlockData original = log().make();
        BlockData changed = original;
        for (Axis axis : List.of(Axis.Z, Axis.X, Axis.Y)) {
            changed = CYCLE_AXIS.next(changed);
            assertEquals(axis, ((Orientable) changed).getAxis());
        }
        assertEquals(Axis.Y, ((Orientable) original).getAxis());
        Data restricted = log();
        restricted.axes = Set.of(Axis.X, Axis.Y);
        assertEquals(Axis.X, ((Orientable) CYCLE_AXIS.next(restricted.make())).getAxis());
        restricted.axes = Set.of(Axis.Y);
        assertNull(CYCLE_AXIS.next(restricted.make()));
    }

    @Test void openingTrapdoorPreservesAllOtherPropertiesAndCanCloseAgain() {
        TrapDoor original = (TrapDoor) trapdoor().make();
        TrapDoor changed = (TrapDoor) TOGGLE_OPEN.next(original);
        assertTrue(changed.isOpen());
        assertFalse(original.isOpen());
        assertEquals(original.getFacing(), changed.getFacing());
        assertEquals(original.getHalf(), changed.getHalf());
        assertTrue(changed.isWaterlogged());
        assertTrue(changed.isPowered());
        assertTrue(BlockStateMechanic.same(original, TOGGLE_OPEN.next(changed)));
    }

    private YamlConfiguration config() {
        var yaml = new YamlConfiguration();
        yaml.set("operation", "rotate_facing");
        yaml.set("materials", List.of("minecraft:oak_stairs"));
        return yaml;
    }
    @Test void rejectsInvalidOperationsMaterialsAndUnsupportedPropertyCombinations() {
        for (Object operation : List.of("typo", "", 1, true)) {
            var yaml = config();
            yaml.set("operation", operation);
            assertTrue(assertThrows(IllegalArgumentException.class, () -> BlockStateMechanic.fromSection(yaml,
                BlockStateTestSupport::defaults)).getMessage().contains("operation"));
        }
        for (Object materials : List.of(List.of(), "OAK_STAIRS", List.of(1), List.of("nexo:chair"),
            List.of("typo"), List.of("AIR"), List.of("DIAMOND_SWORD"), List.of("OAK_LOG"), List.of("STONE"),
            List.of("OAK_STAIRS", "STONE"))) {
            var yaml = config();
            yaml.set("materials", materials);
            assertTrue(assertThrows(IllegalArgumentException.class, () -> BlockStateMechanic.fromSection(yaml,
                BlockStateTestSupport::defaults)).getMessage().contains("materials"));
        }
        assertFalse(ROTATE_FACING.supports(mock(Bed.class)));
        assertFalse(ROTATE_FACING.supports(mock(Chest.class)));
        assertNull(TOGGLE_OPEN.next(log().make()));
    }
    @Test void loadsLimitsAndRejectsInvalidCooldowns() {
        var yaml = config();
        yaml.set("uses.max", 3);
        yaml.set("uses.on_empty", "keep");
        yaml.set("worlds.allow", List.of("plots"));
        var loaded = BlockStateMechanic.fromSection(yaml, BlockStateTestSupport::defaults);
        assertEquals(Set.of(Material.OAK_STAIRS), loaded.materials());
        assertEquals(ROTATE_FACING, loaded.operation());
        assertEquals(3, loaded.limits().uses().max());
        assertEquals(0, loaded.cooldownSeconds());
        for (Object invalid : List.of(-1, 86401, 1.5, "5s", Double.NaN, Double.POSITIVE_INFINITY)) {
            yaml.set("cooldown", invalid);
            assertTrue(assertThrows(IllegalArgumentException.class, () -> BlockStateMechanic.fromSection(yaml,
                BlockStateTestSupport::defaults)).getMessage().contains("cooldown"));
        }
    }

    @Test void loaderLogsItemIdAndReasonAndDoesNotRegisterInvalidMechanic() throws Exception {
        var root = new YamlConfiguration();
        var item = root.createSection("broken_wand");
        item.set("Mechanics.block_state.operation", "explode");
        NexoAddon plugin = mock(NexoAddon.class);
        Logger logger = mock(Logger.class);
        when(plugin.getLogger()).thenReturn(logger);
        try (var nexo = mockStatic(NexoAddon.class)) {
            nexo.when(NexoAddon::getInstance).thenReturn(plugin);
            var loader = BlockLoaders.class.getDeclaredMethod("loadBlockStateMechanic",
                org.bukkit.configuration.ConfigurationSection.class, Mechanics.class);
            loader.setAccessible(true);
            var mechanics = new Mechanics("broken_wand");
            loader.invoke(null, item, mechanics);
            assertNull(mechanics.getBlockStateMechanic());
            verify(logger).warning(argThat((String text) -> text.contains("broken_wand") && text.contains("operation")
                && text.contains("explode")));
        }
    }

    @Test void shippedExamplesParseAgainstTheirDocumentedOperations() throws Exception {
        try (var reader = new InputStreamReader(getClass().getResourceAsStream("/examples/BLOCK_STATE_CONFIG_EXAMPLE.yml"),
            StandardCharsets.UTF_8)) {
            var yaml = YamlConfiguration.loadConfiguration(reader);
            assertEquals(3, yaml.getKeys(false).size());
            for (String id : yaml.getKeys(false)) {
                var loaded = BlockStateMechanic.fromSection(yaml.getConfigurationSection(id + ".Mechanics.block_state"),
                    BlockStateTestSupport::defaults);
                assertTrue(loaded.limits().hasUses());
            }
        }
    }
}
