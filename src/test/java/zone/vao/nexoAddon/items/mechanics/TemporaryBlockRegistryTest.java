package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.TemporaryBlockRegistry.Entry;
import zone.vao.nexoAddon.items.mechanics.TemporaryBlockRegistry.Position;

class TemporaryBlockRegistryTest {
    private final Position at = new Position(UUID.randomUUID(), -17, -20, 32);
    private Store store;
    private TemporaryBlockRegistry registry;
    private Entry entry;
    private static class Store implements TemporaryBlockRegistry.Access {
        final Map<Position, String> records = new HashMap<>(), world = new HashMap<>();
        boolean failStore, ignoreSet, failClear, vanilla = true;
        int writes, jobRestores;
        public String stored(Position at) { return records.get(at); }
        public void store(Entry entry) {
            if (failStore) throw new IllegalStateException("PDC unavailable");
            records.put(entry.position(), entry.encode());
        }
        public void clear(Entry entry) {
            if (failClear) throw new IllegalStateException("PDC removal unavailable");
            records.remove(entry.position(), entry.encode());
        }
        public String current(Position at) { return world.get(at); }
        public void set(Position at, String data) {
            assertNotNull(records.get(at), "complete write-ahead metadata must precede every world write");
            writes++;
            if (!ignoreSet) world.put(at, data);
        }
        public boolean vanilla(Position at) { return vanilla; }
        public void restoreJobMark(Entry entry) { jobRestores++; }
    }
    @BeforeEach void setup() {
        store = new Store();
        registry = new TemporaryBlockRegistry(store);
        entry = new Entry(UUID.randomUUID(), at, "minecraft:water[level=0]", "minecraft:ice", 6000, 0);
        store.world.put(at, entry.original());
    }

    @Test void writesMetadataBeforeWorldAndConfirmsTheCompleteTemporaryStateBeforeApproval() {
        assertTrue(registry.place(entry, () -> {
            assertEquals(entry.encode(), store.records.get(at));
            assertEquals(entry.expected(), store.world.get(at));
            assertTrue(registry.contains(at));
            return true;
        }));
        assertFalse(registry.settle(entry, 5999));
        assertEquals(entry.expected(), store.world.get(at));
        assertTrue(registry.settle(entry, 6000));
        assertEquals(entry.original(), store.world.get(at));
        assertFalse(registry.contains(at));
        assertFalse(store.records.containsKey(at));
        assertEquals(2, store.writes);
    }
    @Test void completeOriginalBlockDataSurvivesEncodingAndRestart() {
        entry = new Entry(UUID.randomUUID(), at, "minecraft:oak_log[axis=x]", "minecraft:slime_block", 6000, 1);
        store.world.put(at, entry.original());
        assertTrue(registry.place(entry, () -> true));
        Entry decoded = Entry.decode(store.records.get(at));
        assertEquals(entry, decoded);
        TemporaryBlockRegistry restarted = new TemporaryBlockRegistry(store);
        assertFalse(restarted.recover(decoded, 5999));
        assertTrue(restarted.contains(at));
        assertTrue(restarted.settle(decoded, 6000));
        assertEquals(entry.original(), store.world.get(at));
    }
    @Test void overduePersistedEntryRestoresOnNextChunkLoadWithoutPlayerOrItem() {
        assertTrue(registry.place(entry, () -> true));
        registry.forget(at); // chunk unload does not delete persisted ownership
        assertNotNull(store.records.get(at));
        Entry loaded = Entry.decode(store.records.get(at));
        assertTrue(new TemporaryBlockRegistry(store).recover(loaded, 7000));
        assertEquals(entry.original(), store.world.get(at));
        assertTrue(store.records.isEmpty());
    }
    @Test void interruptedBeforeWorldWriteIsDiscardedWithoutInventingATemporaryBlock() {
        store.records.put(at, entry.encode());
        assertTrue(registry.recover(entry, 1000));
        assertEquals(0, store.writes);
        assertEquals(entry.original(), store.world.get(at));
        assertTrue(store.records.isEmpty());
    }
    @Test void overlappingActivationCannotReplaceOrExtendTheOriginalOwnersLease() {
        assertTrue(registry.place(entry, () -> true));
        Entry other = new Entry(UUID.randomUUID(), at, entry.expected(), "minecraft:stone", 9000, -1);
        assertFalse(registry.place(other, () -> fail("overlap must not fire a place event")));
        assertEquals(entry.encode(), store.records.get(at));
        assertEquals(1, store.writes);
        assertTrue(registry.settle(entry, 6000));
    }
    @Test void foreignIntermediateStateOrCustomBlockIsNeverOverwritten() {
        assertTrue(registry.place(entry, () -> true));
        store.world.put(at, "minecraft:diamond_block");
        assertTrue(registry.settle(entry, 6000));
        assertEquals("minecraft:diamond_block", store.world.get(at));
        assertEquals(1, store.writes);
        setup();
        assertTrue(registry.place(entry, () -> true));
        store.vanilla = false;
        assertTrue(registry.settle(entry, 6000));
        assertEquals(entry.expected(), store.world.get(at));
        assertEquals(1, store.writes);
    }
    @Test void staleOwnerCannotClearANewerPersistedOperation() {
        assertTrue(registry.place(entry, () -> true));
        Entry other = new Entry(UUID.randomUUID(), at, "minecraft:air", "minecraft:slime_block", 9000, -1);
        store.records.put(at, other.encode());
        assertTrue(registry.settle(entry, 7000));
        assertEquals(other.encode(), store.records.get(at));
        assertEquals(entry.expected(), store.world.get(at));
    }
    @Test void cancelledPlacementRollsBackWithoutDropsAndCanBeRetried() {
        assertFalse(registry.place(entry, () -> false));
        assertEquals(entry.original(), store.world.get(at));
        assertTrue(store.records.isEmpty());
        assertTrue(registry.place(entry, () -> true));
    }
    @Test void missingPersistenceOrIgnoredWriteCannotReportSuccess() {
        store.failStore = true;
        assertFalse(registry.place(entry, () -> fail("no event without a recorded write")));
        assertEquals(0, store.writes);
        assertFalse(registry.contains(at));
        store.failStore = false;
        store.ignoreSet = true;
        assertFalse(registry.place(entry, () -> fail("ignored write must not fire placement")));
        assertTrue(store.records.isEmpty());
        assertEquals(entry.original(), store.world.get(at));
    }
    @Test void failedRestorationKeepsOwnershipAndRetriesInsteadOfLosingTheOriginal() {
        assertTrue(registry.place(entry, () -> true));
        store.ignoreSet = true;
        assertFalse(registry.settle(entry, 7000));
        assertTrue(registry.contains(at));
        assertEquals(entry.encode(), store.records.get(at));
        store.ignoreSet = false;
        assertTrue(registry.settle(entry, 8000));
        assertEquals(entry.original(), store.world.get(at));
    }
    @Test void interruptedMetadataCleanupRecoversAfterTheWorldWasAlreadyRestored() {
        assertTrue(registry.place(entry, () -> true));
        store.failClear = true;
        assertThrows(IllegalStateException.class, () -> registry.settle(entry, 7000));
        assertEquals(entry.original(), store.world.get(at));
        store.failClear = false;
        int writes = store.writes;
        assertTrue(new TemporaryBlockRegistry(store).recover(Entry.decode(store.records.get(at)), 8000));
        assertEquals(writes, store.writes);
        assertTrue(store.records.isEmpty());
    }
    @Test void failureDuringApprovalDoesNotOverwriteAForeignState() {
        assertFalse(registry.place(entry, () -> {
            store.world.put(at, "minecraft:gold_block");
            throw new IllegalStateException("external plugin changed world");
        }));
        assertEquals("minecraft:gold_block", store.world.get(at));
        assertFalse(registry.contains(at));
    }
    @Test void malformedOrUnknownRecordVersionsAreRejected() {
        for (String value : java.util.List.of("", "2\n" + entry.encode(), entry.encode().replace("minecraft:ice", ""),
            entry.encode().replace(entry.operation().toString(), "broken"))) {
            assertThrows(IllegalArgumentException.class, () -> Entry.decode(value));
        }
    }
}
