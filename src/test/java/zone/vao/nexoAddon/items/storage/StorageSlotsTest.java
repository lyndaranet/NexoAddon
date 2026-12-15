package zone.vao.nexoAddon.items.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.ContainerSortPlanner;
import zone.vao.nexoAddon.items.mechanics.ContainerSortPlanner.TypeKey;

/** Insert merges first, then fills empty slots, hands back what does not fit and never loses an item. */
class StorageSlotsTest {

    private record Stack(String material, int amount, int max) {}

    private static final ContainerSortPlanner.Stacks<Stack> STACKS = new ContainerSortPlanner.Stacks<>() {
        public boolean empty(Stack s) { return s == null || s.amount <= 0; }
        public int amount(Stack s) { return s.amount; }
        public int maxStack(Stack s) { return s.max; }
        public TypeKey type(Stack s) { return new TypeKey(s.material, null); }
        public boolean similar(Stack a, Stack b) { return a.material.equals(b.material); }
        public Stack copy(Stack s, int amount) { return new Stack(s.material, amount, s.max); }
    };

    private static StorageSlots.Slots<Stack> view(final Stack[] array) {
        return new StorageSlots.Slots<>() {
            public int size() { return array.length; }
            public Stack get(int slot) { return array[slot]; }
            public void set(int slot, Stack stack) { array[slot] = stack; }
        };
    }

    private static int total(final Stack[] array) {
        return Arrays.stream(array).filter(s -> s != null).mapToInt(Stack::amount).sum();
    }

    @Test
    void mergesIntoSimilarStacksBeforeUsingEmptySlots() {
        final Stack[] slots = {null, new Stack("APPLE", 60, 64), null};
        assertNull(StorageSlots.insert(view(slots), STACKS, new Stack("APPLE", 10, 64)));
        assertEquals(new Stack("APPLE", 64, 64), slots[1]);
        assertEquals(new Stack("APPLE", 6, 64), slots[0]);
        assertNull(slots[2]);
    }

    @Test
    void returnsTheRestWhenFullAndConservesTheTotal() {
        final Stack[] slots = {new Stack("STONE", 64, 64), new Stack("APPLE", 63, 64)};
        final Stack rest = StorageSlots.insert(view(slots), STACKS, new Stack("APPLE", 5, 64));
        assertEquals(new Stack("APPLE", 4, 64), rest);
        assertEquals(64 + 64, total(slots));
    }

    @Test
    void fullStorageTakesNothing() {
        final Stack[] slots = {new Stack("STONE", 64, 64)};
        final Stack in = new Stack("APPLE", 3, 64);
        assertEquals(in, StorageSlots.insert(view(slots), STACKS, in));
    }

    @Test
    void nonStackableItemsGetOneSlotEach() {
        final Stack[] slots = {null, null};
        assertNull(StorageSlots.insert(view(slots), STACKS, new Stack("SWORD", 1, 1)));
        assertEquals(1, total(slots));
    }
}
