package zone.vao.nexoAddon.utils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoFurniture;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.Orientable;
import org.bukkit.entity.LivingEntity;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.util.BoundingBox;
import org.junit.jupiter.api.Test;

class PlacementSupportTest {
    private Material buildingMaterial(BlockData data) {
        Material material = mock(Material.class);
        when(material.name()).thenReturn("TEST_BUILDING_BLOCK");
        when(material.isBlock()).thenReturn(true);
        when(material.isSolid()).thenReturn(true);
        when(material.createBlockData()).thenReturn(data);
        return material;
    }
    @Test void conservativeMaterialBoundaryRejectsTileGravityInteractiveAndStatefulBlocks() {
        BlockData plain = mock(BlockData.class);
        when(plain.getAsString()).thenReturn("minecraft:stone");
        BlockState state = mock(BlockState.class);
        when(plain.createBlockState()).thenReturn(state);
        Material material = buildingMaterial(plain);
        assertTrue(PlacementSupport.simpleMaterial(material));
        when(material.hasGravity()).thenReturn(true);
        assertFalse(PlacementSupport.simpleMaterial(material));
        when(material.hasGravity()).thenReturn(false);
        when(material.isInteractable()).thenReturn(true);
        assertFalse(PlacementSupport.simpleMaterial(material));
        when(material.isInteractable()).thenReturn(false);
        when(plain.getAsString()).thenReturn("minecraft:oak_door[half=lower,open=false]");
        assertFalse(PlacementSupport.simpleMaterial(material));
        when(plain.getAsString()).thenReturn("minecraft:stone");
        TileState tile = mock(TileState.class);
        when(plain.createBlockState()).thenReturn(tile);
        assertFalse(PlacementSupport.simpleMaterial(material));
    }
    @Test void axisBlocksCanBeSnapshottedButUnbreakableAndNonSolidMaterialsCannot() {
        Orientable axis = mock(Orientable.class);
        when(axis.getAsString()).thenReturn("minecraft:oak_log[axis=x]");
        Material material = buildingMaterial(axis);
        assertTrue(PlacementSupport.simpleMaterial(material));
        when(material.getHardness()).thenReturn(-1f);
        assertFalse(PlacementSupport.simpleMaterial(material));
        when(material.getHardness()).thenReturn(1f);
        when(material.isSolid()).thenReturn(false);
        assertFalse(PlacementSupport.simpleMaterial(material));
    }
    @Test void waterSourcesOnlyAndNoCustomOrContainerSources() {
        Block block = mock(Block.class);
        when(block.getType()).thenReturn(Material.WATER);
        BlockState state = mock(BlockState.class);
        when(block.getState()).thenReturn(state);
        Levelled water = mock(Levelled.class);
        when(block.getBlockData()).thenReturn(water);
        try (var blocks = mockStatic(NexoBlocks.class); var furniture = mockStatic(NexoFurniture.class)) {
            assertTrue(PlacementSupport.simpleSource(block));
            when(water.getLevel()).thenReturn(4);
            assertFalse(PlacementSupport.simpleSource(block));
            when(water.getLevel()).thenReturn(0);
            blocks.when(() -> NexoBlocks.isCustomBlock(block)).thenReturn(true);
            assertFalse(PlacementSupport.simpleSource(block));
            blocks.when(() -> NexoBlocks.isCustomBlock(block)).thenReturn(false);
            // Query uses the actual position API; a furniture carrier cannot pass as Vanilla.
            furniture.when(() -> NexoFurniture.isFurniture(block.getLocation())).thenReturn(true);
            assertFalse(PlacementSupport.simpleSource(block));
            TileState tile = mock(TileState.class);
            when(block.getState()).thenReturn(tile);
            assertFalse(PlacementSupport.simpleSource(block));
        }
    }
    @Test void optionalJobTrackerSnapshotIsRestoredWithoutRemovingAnExistingMark() {
        PluginManager plugins = mock(PluginManager.class);
        Jobs plugin = mock(Jobs.class);
        Tracker tracker = new Tracker();
        when(plugin.isEnabled()).thenReturn(true);
        when(plugin.placedBlocks()).thenReturn(tracker);
        when(plugins.getPlugin("JobSystem")).thenReturn(plugin);
        Block block = mock(Block.class);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            assertEquals(0, PlacementSupport.jobMark(block));
            tracker.marked = true; // synthetic BlockPlaceEvent creates a mark
            PlacementSupport.restoreJobMark(block, 0);
            assertFalse(tracker.marked);
            tracker.marked = true;
            assertEquals(1, PlacementSupport.jobMark(block));
            PlacementSupport.restoreJobMark(block, 1);
            assertTrue(tracker.marked);
        }
    }
    @Test void missingJobPluginIsOptionalButIncompatibleSnapshotFailsClosed() {
        PluginManager plugins = mock(PluginManager.class);
        Block block = mock(Block.class);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            assertEquals(-1, PlacementSupport.jobMark(block));
            Plugin broken = mock(Plugin.class);
            when(broken.isEnabled()).thenReturn(true);
            when(plugins.getPlugin("JobSystem")).thenReturn(broken);
            assertThrows(IllegalStateException.class, () -> PlacementSupport.jobMark(block));
            assertDoesNotThrow(() -> PlacementSupport.restoreJobMark(block, 0));
        }
    }
    @Test void livingEntityCollisionAndForeignRegionEntitiesPreventSolidPlacement() {
        World world = mock(World.class);
        Block block = mock(Block.class);
        when(block.getWorld()).thenReturn(world);
        when(block.getLocation()).thenAnswer(call -> new Location(world, 0, 0, 0));
        LivingEntity entity = mock(LivingEntity.class);
        when(world.getNearbyLivingEntities(org.mockito.ArgumentMatchers.any(Location.class), org.mockito.ArgumentMatchers.eq(2.0)))
            .thenReturn(java.util.List.of(entity));
        when(entity.getBoundingBox()).thenReturn(new BoundingBox(.1, 0, .1, .8, 1.8, .8));
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(entity)).thenReturn(true);
            assertFalse(PlacementSupport.spaceForBlock(block));
            when(entity.getBoundingBox()).thenReturn(new BoundingBox(.1, 1, .1, .8, 2.8, .8));
            assertTrue(PlacementSupport.spaceForBlock(block)); // standing on the top surface is allowed
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(entity)).thenReturn(false);
            assertFalse(PlacementSupport.spaceForBlock(block));
        }
    }

    @Test void fluidRayStopsBeforeUnloadedChunksWithoutAnyBlockLookup() {
        World world = mock(World.class); when(world.isChunkLoaded(0, 0)).thenReturn(true);
        var eye = new Location(world, 15.5, 80, .5, -90, 0);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(org.mockito.ArgumentMatchers.any(Location.class))).thenReturn(true);
            assertEquals(.25, PlacementSupport.loadedRayRange(eye, 4.5));
            assertEquals(0, PlacementSupport.loadedRayRange(eye, Double.NaN));
            assertEquals(0, PlacementSupport.loadedRayRange(eye, -1));
            verify(world, never()).getBlockAt(anyInt(), anyInt(), anyInt());
            verify(world, never()).getChunkAt(anyInt(), anyInt());
        }
    }
    public interface Jobs extends Plugin { Tracker placedBlocks(); }
    public static class Tracker {
        boolean marked;
        public boolean isPlaced(Block block) { return marked; }
        public void unmark(Block block) { marked = false; }
    }
}
