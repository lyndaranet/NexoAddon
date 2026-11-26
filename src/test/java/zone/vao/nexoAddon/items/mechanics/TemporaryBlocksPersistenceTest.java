package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jeff_media.customblockdata.CustomBlockData;
import com.tcoded.folialib.wrapper.task.WrappedTask;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.mechanics.TemporaryBlockRegistry.Entry;
import zone.vao.nexoAddon.items.mechanics.TemporaryBlockRegistry.Position;
import zone.vao.nexoAddon.utils.PlacementSupport;

/** Exercise the service's chunk/PDC/scheduler wiring; the registry tests cover the write protocol itself. */
class TemporaryBlocksPersistenceTest {
    private final Map<NamespacedKey, Object> pdc = new HashMap<>();
    private final List<Consumer<WrappedTask>> tasks = new ArrayList<>();
    private final NamespacedKey recordKey = new NamespacedKey("nexoaddon", "temporary_blocks");
    private NexoAddon plugin;
    private World world;
    private Block block;
    private Chunk chunk;
    private String state;
    private boolean ignoreWrites;
    private TemporaryBlocks service;
    private Entry entry;
    private MockedStatic<Bukkit> bukkit;
    private MockedStatic<CustomBlockData> custom;
    private MockedStatic<PlacementSupport> placement;
    private MockedConstruction<CustomBlockData> containers;

    @BeforeEach @SuppressWarnings("unchecked") void setup() {
        pdc.clear(); tasks.clear();
        plugin = mock(NexoAddon.class, RETURNS_DEEP_STUBS);
        when(plugin.getLogger()).thenReturn(mock(Logger.class));
        world = mock(World.class);
        UUID worldId = UUID.randomUUID();
        when(world.getUID()).thenReturn(worldId);
        when(world.isChunkLoaded(0, 0)).thenReturn(true);
        block = mock(Block.class);
        when(block.getWorld()).thenReturn(world);
        when(block.getY()).thenReturn(64);
        chunk = mock(Chunk.class);
        when(chunk.getWorld()).thenReturn(world);
        when(chunk.isLoaded()).thenReturn(true);
        when(world.getBlockAt(0, 64, 0)).thenReturn(block);
        entry = new Entry(UUID.randomUUID(), new Position(worldId, 0, 64, 0), "minecraft:water[level=0]",
            "minecraft:ice", System.currentTimeMillis() - 1000, -1);
        state = entry.expected();
        pdc.put(recordKey, entry.encode());
        when(block.getBlockData()).thenAnswer(call -> data(state));
        doAnswer(call -> {
            assertTrue(pdc.containsKey(recordKey), "service must retain the record until restore confirmation");
            if (!ignoreWrites) state = ((BlockData) call.getArgument(0)).getAsString();
            return null;
        }).when(block).setBlockData(any(BlockData.class), eq(false));
        var scheduler = plugin.getFoliaLib().getScheduler();
        doAnswer(call -> { tasks.add(call.getArgument(1)); return null; })
            .when(scheduler).runAtLocationLater(any(Location.class), any(Consumer.class), anyLong());
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(() -> Bukkit.getWorld(worldId)).thenReturn(world);
        bukkit.when(() -> Bukkit.createBlockData(anyString())).thenAnswer(call -> data(call.getArgument(0)));
        placement = mockStatic(PlacementSupport.class);
        placement.when(() -> PlacementSupport.ownedAndLoaded(block)).thenReturn(true);
        placement.when(() -> PlacementSupport.vanilla(block)).thenReturn(true);
        custom = mockStatic(CustomBlockData.class);
        custom.when(() -> CustomBlockData.getBlocksWithCustomData(plugin, chunk)).thenReturn(Set.of(block));
        containers = mockConstruction(CustomBlockData.class, (container, context) -> {
            when(container.get(any(), any())).thenAnswer(call -> pdc.get(call.getArgument(0)));
            when(container.has(any(NamespacedKey.class))).thenAnswer(call -> pdc.containsKey(call.getArgument(0)));
            doAnswer(call -> { pdc.remove(call.getArgument(0)); return null; }).when(container).remove(any());
        });
        service = new TemporaryBlocks(plugin);
    }
    @AfterEach void cleanup() {
        if (service != null) service.close();
        if (containers != null) containers.close();
        if (custom != null) custom.close();
        if (placement != null) placement.close();
        if (bukkit != null) bukkit.close();
    }
    private BlockData data(String value) {
        BlockData result = mock(BlockData.class);
        when(result.getAsString()).thenReturn(value);
        return result;
    }
    @Test void closeAndRecreateServiceRetainsPersistedOwnershipAndRestoresOverdueEntry() {
        assertTrue(TemporaryBlocks.isTemporary(block)); // PDC fallback before the startup scan
        service.close();
        assertTrue(pdc.containsKey(recordKey));
        service = new TemporaryBlocks(plugin);
        service.scan(chunk);
        assertEquals(entry.original(), state);
        assertFalse(pdc.containsKey(recordKey));
        assertFalse(TemporaryBlocks.isTemporary(block));
    }
    @Test void futureEntryWaitsAndChunkUnloadDoesNotEraseItsPersistedRecord() {
        entry = new Entry(entry.operation(), entry.position(), entry.original(), entry.expected(),
            System.currentTimeMillis() + 60000, -1);
        pdc.put(recordKey, entry.encode());
        service.scan(chunk);
        assertEquals(entry.expected(), state);
        assertEquals(1, tasks.size());
        service.unload(chunk);
        assertTrue(pdc.containsKey(recordKey));
        tasks.getFirst().accept(null); // stale scheduled task must not touch the unloaded operation
        assertEquals(entry.expected(), state);
        verify(block, never()).setBlockData(any(), anyBoolean());
    }
    @Test void foreignStateIsKeptAndWrongPositionRecordsAreQuarantined() {
        state = "minecraft:diamond_block";
        service.scan(chunk);
        assertEquals("minecraft:diamond_block", state);
        assertFalse(pdc.containsKey(recordKey));
        entry = new Entry(entry.operation(), new Position(entry.position().world(), 1, 64, 0), entry.original(),
            entry.expected(), entry.expiresAt(), -1);
        pdc.put(recordKey, entry.encode());
        service.scan(chunk);
        assertTrue(pdc.containsKey(recordKey));
        assertTrue(TemporaryBlocks.isTemporary(block));
        verify(block, never()).setBlockData(any(), anyBoolean());
    }
    @Test void unconfirmedRestoreKeepsRecordAndQueuesRetry() {
        ignoreWrites = true;
        service.scan(chunk);
        assertEquals(entry.expected(), state);
        assertTrue(pdc.containsKey(recordKey));
        assertEquals(1, tasks.size());
        assertTrue(TemporaryBlocks.isTemporary(block));
        ignoreWrites = false;
        service.close();
        service = new TemporaryBlocks(plugin);
        service.scan(chunk);
        assertEquals(entry.original(), state);
        assertTrue(pdc.isEmpty());
    }
}
