package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static zone.vao.nexoAddon.items.mechanics.BlockStateMechanic.Operation.CYCLE_AXIS;
import static zone.vao.nexoAddon.items.mechanics.BlockStateMechanic.Operation.ROTATE_FACING;
import static zone.vao.nexoAddon.items.mechanics.BlockStateMechanic.Operation.TOGGLE_OPEN;
import static zone.vao.nexoAddon.items.mechanics.BlockStateTestSupport.Cell;
import static zone.vao.nexoAddon.items.mechanics.BlockStateTestSupport.defaults;
import static zone.vao.nexoAddon.items.mechanics.BlockStateTestSupport.door;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoFurniture;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Door;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BlockStateChangeTest {
    private World world;
    private Cell bottom, top;
    @BeforeEach void setup() {
        world = mock(World.class);
        when(world.getMinHeight()).thenReturn(-64);
        when(world.getMaxHeight()).thenReturn(320);
        bottom = new Cell(world, 64, door(Bisected.Half.BOTTOM).make());
        top = new Cell(world, 65, door(Bisected.Half.TOP).make());
        bottom.above(top);
    }
    private BlockStateMechanic mechanic(BlockStateMechanic.Operation operation) {
        return new BlockStateMechanic(operation, Set.of(Material.OAK_DOOR), 0, MechanicLimits.NONE);
    }

    @Test void eitherDoorHalfProducesTheSameTwoBlockOpenTransaction() {
        for (Cell clicked : new Cell[]{bottom, top}) {
            var change = BlockStateChange.plan(clicked.block, mechanic(TOGGLE_OPEN), b -> true);
            assertNotNull(change);
            assertEquals(java.util.List.of(bottom.block, top.block), change.blocks());
            assertTrue(change.commit(b -> true));
            for (Cell cell : new Cell[]{bottom, top}) {
                Door data = (Door) cell.state.get();
                assertEquals(clicked == bottom, data.isOpen()); // second click closes
                assertEquals(BlockFace.NORTH, data.getFacing());
                assertEquals(Door.Hinge.RIGHT, data.getHinge());
                assertFalse(data.isPowered());
            }
            assertEquals(Bisected.Half.BOTTOM, ((Door) bottom.state.get()).getHalf());
            assertEquals(Bisected.Half.TOP, ((Door) top.state.get()).getHalf());
        }
    }

    @Test void rotatingDoorUpdatesBothFacingsWithoutChangingOpenStateHingeOrHalf() {
        var change = BlockStateChange.plan(top.block, mechanic(ROTATE_FACING), b -> true);
        assertTrue(change.commit(b -> true));
        for (Cell cell : new Cell[]{bottom, top}) {
            Door data = (Door) cell.state.get();
            assertEquals(BlockFace.EAST, data.getFacing());
            assertFalse(data.isOpen());
            assertEquals(Door.Hinge.RIGHT, data.getHinge());
        }
    }

    @Test void incompleteInconsistentOrCustomPartnerDoorIsNeverChanged() {
        assertNull(BlockStateChange.plan(bottom.block, mechanic(TOGGLE_OPEN), b -> b != top.block));
        ((Door) top.state.get()).setOpen(true);
        assertNull(BlockStateChange.plan(bottom.block, mechanic(TOGGLE_OPEN), b -> true));
        top.state.set(door(Bisected.Half.BOTTOM).make());
        assertNull(BlockStateChange.plan(bottom.block, mechanic(TOGGLE_OPEN), b -> true));
        top.state.set(defaults(Material.STONE));
        assertNull(BlockStateChange.plan(bottom.block, mechanic(TOGGLE_OPEN), b -> true));
        verify(bottom.block, never()).setBlockData(any(), anyBoolean());
    }

    @Test void ignoredOrThrowingSecondWriteRestoresFirstHalfAndDoesNotConfirmSuccess() {
        for (boolean throwing : new boolean[]{false, true}) {
            String before = bottom.state.get().getAsString();
            if (throwing) doThrow(new IllegalStateException("setter rejected")).when(top.block).setBlockData(any(), eq(false));
            else doNothing().when(top.block).setBlockData(any(), eq(false));
            var change = BlockStateChange.plan(bottom.block, mechanic(TOGGLE_OPEN), b -> true);
            assertFalse(change.commit(b -> true));
            assertEquals(before, bottom.state.get().getAsString());
            assertFalse(((Door) top.state.get()).isOpen());
        }
    }

    @Test void foreignReplacementIsNotOverwrittenByRollback() {
        doAnswer(call -> { bottom.state.set(defaults(Material.STONE)); return null; })
            .when(top.block).setBlockData(any(), eq(false));
        var change = BlockStateChange.plan(bottom.block, mechanic(TOGGLE_OPEN), b -> true);
        assertFalse(change.commit(b -> true));
        assertEquals(Material.STONE, bottom.state.get().getMaterial());
    }

    @Test void stalePlanAndNoOpNeverWrite() {
        var change = BlockStateChange.plan(bottom.block, mechanic(TOGGLE_OPEN), b -> true);
        ((Door) top.state.get()).setPowered(true);
        assertFalse(change.commit(b -> true));
        verify(bottom.block, never()).setBlockData(any(), anyBoolean());
        assertNull(BlockStateChange.plan(bottom.block, mechanic(CYCLE_AXIS), b -> true));
    }

    @Test void customBlockAndFurnitureDetectionRejectVanillaCarriers() {
        try (var blocks = mockStatic(NexoBlocks.class); var furniture = mockStatic(NexoFurniture.class)) {
            assertTrue(BlockStateChange.vanilla(bottom.block));
            blocks.when(() -> NexoBlocks.isCustomBlock(bottom.block)).thenReturn(true);
            assertFalse(BlockStateChange.vanilla(bottom.block));
            blocks.when(() -> NexoBlocks.isCustomBlock(bottom.block)).thenReturn(false);
            furniture.when(() -> NexoFurniture.isFurniture(bottom.block.getLocation())).thenReturn(true);
            assertFalse(BlockStateChange.vanilla(bottom.block));
        }
    }
}
