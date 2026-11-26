package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.InfiniteMechanic.Application;
import zone.vao.nexoAddon.items.mechanics.InfiniteSupport.Resolved;

class InfiniteTntTest {
    private static final Object REGISTRY = IncomingDamageListenerTest.EFFECT;
    private final Map<NamespacedKey, Object> chunkData = new HashMap<>();
    private final Chunk chunk = mock(Chunk.class);
    private final ItemStack infiniteItem = mock(ItemStack.class), plainItem = mock(ItemStack.class);
    private InfiniteTntListener listener;

    @BeforeEach void setup() {
        when(chunk.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class, c -> switch (c.getMethod().getName()) {
            case "get" -> chunkData.get(c.getArgument(0)); case "set" -> { chunkData.put(c.getArgument(0), c.getArgument(2)); yield null; }
            case "remove" -> { chunkData.remove(c.getArgument(0)); yield null; } default -> RETURNS_DEFAULTS.answer(c); }));
        var resolved = new Resolved("tnt", new InfiniteMechanic(Application.PLACEABLE, 0, MechanicLimits.NONE));
        listener = new InfiniteTntListener(item -> item == infiniteItem ? resolved : null);
    }
    private Block block(int x, int y, int z, Material type) {
        var b = mock(Block.class); when(b.getX()).thenReturn(x); when(b.getY()).thenReturn(y); when(b.getZ()).thenReturn(z); when(b.getType()).thenReturn(type); when(b.getChunk()).thenReturn(chunk); return b;
    }
    private BlockPlaceEvent place(Block b, ItemStack item) {
        var e = mock(BlockPlaceEvent.class); when(e.getBlockPlaced()).thenReturn(b); when(e.getItemInHand()).thenReturn(item); when(e.canBuild()).thenReturn(true); return e;
    }

    @Test void materialMappingAndConfigurationAreOptInAndCompatible() {
        assertEquals(Application.PLACEABLE, InfiniteMechanic.derive(Material.TNT)); assertTrue(InfiniteMechanic.accepts(Application.PLACEABLE, Material.TNT));
        assertFalse(InfiniteMechanic.accepts(Application.PLACEABLE, Material.STONE)); assertTrue(InfiniteMechanic.accepts(Application.CONSUMABLE, Material.MILK_BUCKET));
        assertEquals(Application.CONSUMABLE, InfiniteMechanic.derive(Material.MILK_BUCKET)); // existing mapping unchanged
        var y = new org.bukkit.configuration.file.YamlConfiguration(); var warnings = new ArrayList<String>();
        assertEquals(Application.PLACEABLE, InfiniteMechanic.parse("t", y, "TNT", null, warnings::add).application()); assertTrue(warnings.isEmpty());
        assertNull(InfiniteMechanic.parse("t", y, "STONE", null, warnings::add)); y.set("application", "placeable");
        assertNull(InfiniteMechanic.parse("t", y, "STONE", null, warnings::add));
    }
    @Test void infinitePlacementIsMarkedAndSurvivesLookupsAfterUnload() {
        var b = block(5, 70, -3, Material.TNT); listener.markPlace(place(b, infiniteItem));
        assertTrue(InfiniteTntOrigins.marked(b)); assertTrue(InfiniteTntOrigins.marked(block(5, 70, -3, Material.TNT)));
        assertFalse(InfiniteTntOrigins.marked(block(5, 71, -3, Material.TNT))); assertFalse(InfiniteTntOrigins.marked(block(6, 70, -3, Material.TNT)));
        assertInstanceOf(long[].class, chunkData.get(InfiniteTntOrigins.KEY)); // plain PDC state: persisted with the chunk
    }
    @Test void ordinaryTntPlacementClearsAStaleMarkerAndOtherBlocksAreIgnored() {
        var b = block(1, 64, 1, Material.TNT); listener.markPlace(place(b, infiniteItem)); listener.markPlace(place(b, plainItem)); assertFalse(InfiniteTntOrigins.marked(b));
        assertTrue(chunkData.isEmpty()); var stone = block(2, 64, 2, Material.STONE); listener.markPlace(place(stone, infiniteItem)); assertFalse(InfiniteTntOrigins.marked(stone));
        var cancelled = place(b, infiniteItem); when(cancelled.canBuild()).thenReturn(false); listener.markPlace(cancelled); assertFalse(InfiniteTntOrigins.marked(b));
    }
    @Test void markedTntNeverDropsAsAnItem() {
        var b = block(1, 64, 1, Material.TNT); listener.markPlace(place(b, infiniteItem));
        var ordinary = block(9, 64, 9, Material.TNT);
        var normal = mock(BlockBreakEvent.class); when(normal.getBlock()).thenReturn(ordinary); listener.onBreak(normal); verify(normal, never()).setDropItems(false);
        var event = mock(BlockBreakEvent.class); when(event.getBlock()).thenReturn(b); listener.onBreak(event); verify(event).setDropItems(false);
        var drop = mock(Item.class); var stack = mock(ItemStack.class); when(stack.getType()).thenReturn(Material.TNT); when(drop.getItemStack()).thenReturn(stack);
        var other = mock(Item.class); var gold = mock(ItemStack.class); when(gold.getType()).thenReturn(Material.GOLD_INGOT); when(other.getItemStack()).thenReturn(gold);
        var drops = mock(BlockDropItemEvent.class); when(drops.getBlock()).thenReturn(b); var state = mock(org.bukkit.block.BlockState.class); when(state.getType()).thenReturn(Material.TNT); when(drops.getBlockState()).thenReturn(state); var items = new ArrayList<>(List.of(drop, other)); when(drops.getItems()).thenReturn(items);
        listener.onDrops(drops); assertEquals(List.of(other), items); verify(drop).remove();
        listener.afterBreak(event); verify(event, times(2)).setCancelled(true); assertTrue(InfiniteTntOrigins.marked(b));
    }
    @Test void pistonsCannotMoveMarkedTntOrOrdinaryTntIsFree() {
        var b = block(1, 64, 1, Material.TNT); listener.markPlace(place(b, infiniteItem)); var free = block(3, 64, 3, Material.TNT);
        var extend = mock(BlockPistonExtendEvent.class); when(extend.getBlocks()).thenReturn(List.of(free, b)); listener.onExtend(extend); verify(extend).setCancelled(true);
        var retract = mock(BlockPistonRetractEvent.class); when(retract.getBlocks()).thenReturn(List.of(free)); listener.onRetract(retract); verify(retract, never()).setCancelled(true);
    }
    @Test void cancellationAndListenerRecreationNeverLoseOrigin() {
        var b = block(0, 64, 0, Material.TNT); listener.markPlace(place(b, infiniteItem));
        var cancelled = place(b, infiniteItem); when(cancelled.isCancelled()).thenReturn(true);
        // Native event registration skips markPlace on cancellation; existing origin is unaffected.
        assertTrue(InfiniteTntOrigins.marked(b));
        var fresh = new InfiniteTntListener(item -> null);
        var broken = mock(BlockBreakEvent.class); when(broken.getBlock()).thenReturn(b);
        fresh.onBreak(broken); verify(broken).setCancelled(true);
        assertTrue(InfiniteTntOrigins.marked(b));
    }
    @Test void airBlockDropsStillRespectThePersistedTombstone() {
        var b = block(2, 64, 3, Material.TNT); listener.markPlace(place(b, infiniteItem));
        when(b.getType()).thenReturn(Material.AIR);
        var item = mock(Item.class); var stack = mock(ItemStack.class);
        when(stack.getType()).thenReturn(Material.TNT); when(item.getItemStack()).thenReturn(stack);
        var drops = mock(BlockDropItemEvent.class); when(drops.getBlock()).thenReturn(b); var state = mock(org.bukkit.block.BlockState.class); when(state.getType()).thenReturn(Material.TNT); when(drops.getBlockState()).thenReturn(state);
        var loot = new ArrayList<>(List.of(item)); when(drops.getItems()).thenReturn(loot);
        listener.onDrops(drops); assertTrue(loot.isEmpty()); verify(item).remove();
    }
    @Test void perChunkCapRefusesFurtherInfinitePlacement() {
        for (int i = 0; i < InfiniteTntOrigins.MAX_PER_CHUNK; i++) assertTrue(InfiniteTntOrigins.mark(block(i & 15, 64 + (i >> 8), (i >> 4) & 15, Material.TNT)));
        when(chunk.getBlock(anyInt(), anyInt(), anyInt())).thenAnswer(c -> block(c.getArgument(0), c.getArgument(1), c.getArgument(2), Material.TNT));
        var b = block(0, 200, 0, Material.TNT); assertFalse(InfiniteTntOrigins.mark(b)); var e = place(b, infiniteItem); listener.gatePlace(e); verify(e).setCancelled(true);
        var plain = place(b, plainItem); listener.gatePlace(plain); verify(plain, never()).setCancelled(true);
    }
}
