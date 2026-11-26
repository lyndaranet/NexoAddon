package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.utils.EventUtil;

class TemporaryBlocksGuardTest {
    private Block temporary, normal;
    private TemporaryBlocksGuard guard;
    @BeforeEach void setup() {
        temporary = mock(Block.class);
        normal = mock(Block.class);
        guard = new TemporaryBlocksGuard(mock(TemporaryBlocks.class), block -> block == temporary);
    }
    @Test void normalBreakAndFinalRecheckCancelAllItemsAndExperience() {
        var event = new BlockBreakEvent(temporary, mock(Player.class));
        event.setExpToDrop(12);
        guard.onBreak(event);
        assertTrue(event.isCancelled());
        assertFalse(event.isDropItems());
        assertEquals(0, event.getExpToDrop());
        event.setCancelled(false);
        event.setExpToDrop(7);
        guard.onBreakFinal(event);
        assertTrue(event.isCancelled());
        assertEquals(0, event.getExpToDrop());
        var ordinary = new BlockBreakEvent(normal, mock(Player.class));
        guard.onBreak(ordinary);
        assertFalse(ordinary.isCancelled());
    }
    @Test void directTelekinesisCompletionCannotFallThroughToVanillaDrops() {
        var event = new BlockBreakEvent(temporary, mock(Player.class));
        ItemStack tool = mock(ItemStack.class);
        try (var blocks = mockStatic(TemporaryBlocks.class)) {
            blocks.when(() -> TemporaryBlocks.isTemporary(temporary)).thenReturn(true);
            assertTrue(Telekinesis.completeExtraBreak(event.getPlayer(), temporary, tool, event));
            assertTrue(event.isCancelled());
            assertFalse(event.isDropItems());
            verify(temporary, never()).getDrops(any(), any());
            verify(temporary, never()).setType(any());
        }
    }
    @Test void explosionsRemoveOnlyTemporaryPositionsAndFallbackDropsAreDestroyed() {
        var explosion = mock(EntityExplodeEvent.class);
        var blocks = new ArrayList<>(List.of(temporary, normal));
        when(explosion.blockList()).thenReturn(blocks);
        guard.onExplosion(explosion);
        assertEquals(List.of(normal), blocks);
        var drop = mock(BlockDropItemEvent.class);
        when(drop.getBlock()).thenReturn(temporary);
        Item item = mock(Item.class);
        var items = new ArrayList<>(List.of(item));
        when(drop.getItems()).thenReturn(items);
        guard.onDrops(drop);
        verify(drop).setCancelled(true);
        verify(item).remove();
        assertTrue(items.isEmpty());
    }
    @Test void pistonCannotMoveATemporaryBlockOrPushIntoItsPosition() {
        Block piston = mock(Block.class);
        when(piston.getRelative(BlockFace.EAST)).thenReturn(normal);
        var event = mock(BlockPistonExtendEvent.class);
        when(event.getBlock()).thenReturn(piston);
        when(event.getDirection()).thenReturn(BlockFace.EAST);
        when(event.getBlocks()).thenReturn(List.of(temporary));
        guard.onExtend(event);
        verify(event).setCancelled(true);
        var into = mock(BlockPistonExtendEvent.class);
        when(into.getBlock()).thenReturn(piston);
        when(into.getDirection()).thenReturn(BlockFace.EAST);
        when(into.getBlocks()).thenReturn(List.of(normal));
        when(normal.getRelative(BlockFace.EAST)).thenReturn(temporary);
        guard.onExtend(into);
        verify(into).setCancelled(true);
    }
    @Test void physicsMeltingFluidsAndEntityChangesAreStoppedAtOwnedPositions() {
        var physics = mock(BlockPhysicsEvent.class);
        when(physics.getBlock()).thenReturn(temporary);
        guard.onPhysics(physics);
        verify(physics).setCancelled(true);
        var fade = mock(BlockFadeEvent.class);
        when(fade.getBlock()).thenReturn(temporary);
        guard.onFade(fade);
        verify(fade).setCancelled(true);
        var flow = mock(BlockFromToEvent.class);
        when(flow.getBlock()).thenReturn(normal);
        when(flow.getToBlock()).thenReturn(temporary);
        guard.onFlow(flow);
        verify(flow).setCancelled(true);
        var entity = mock(EntityChangeBlockEvent.class);
        when(entity.getBlock()).thenReturn(temporary);
        guard.onEntityChange(entity);
        verify(entity).setCancelled(true);
    }

    @Test void allFourDirectMultiBlockPathsSkipTemporaryPositionsBeforeEventsDropsOrSchedulers() throws Exception {
        NexoAddon plugin = mock(NexoAddon.class);
        when(plugin.getName()).thenReturn("NexoAddon");
        when(plugin.namespace()).thenReturn("nexoaddon");
        Player player = mock(Player.class);
        ItemStack tool = mock(ItemStack.class);
        try (var nexo = mockStatic(NexoAddon.class); var blocks = mockStatic(TemporaryBlocks.class);
             var events = mockStatic(EventUtil.class)) {
            nexo.when(NexoAddon::getInstance).thenReturn(plugin);
            blocks.when(() -> TemporaryBlocks.isTemporary(temporary)).thenReturn(true);
            var big = BigMining.BigMiningListener.class.getDeclaredMethod("attemptBlockBreak",
                Player.class, Block.class, ItemStack.class, BigMining.class);
            big.setAccessible(true);
            big.invoke(null, player, temporary, tool, null);
            for (Class<?> listener : List.of(VeinMiner.VeinMinerListener.class, Timber.TimberListener.class)) {
                var method = listener.getDeclaredMethod("attemptBlockBreak", Player.class, Block.class, ItemStack.class);
                method.setAccessible(true);
                method.invoke(null, player, temporary, tool);
            }
            var area = AreaMiningMechanic.AreaMiningMechanicListener.class.getDeclaredMethod("tryBreakExtra",
                Player.class, Block.class, Block.class, ItemStack.class, AreaMiningMechanic.class);
            area.setAccessible(true);
            assertEquals(false, area.invoke(null, player, temporary, normal, tool, null));
            events.verifyNoInteractions();
            verifyNoInteractions(player, tool, temporary);
            verify(plugin, never()).getFoliaLib();
        }
    }
}
