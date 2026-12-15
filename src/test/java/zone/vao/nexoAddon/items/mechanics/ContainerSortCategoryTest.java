package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.ContainerSortPlanner.Mode;
import zone.vao.nexoAddon.items.mechanics.ContainerSortPlanner.TypeKey;

/** Category mode, secondary order, key precomputation and the sub-range plan used for the own inventory. */
class ContainerSortCategoryTest {
    private record Stack(String material, int amount, int max) {}

    private static final Map<String, Integer> CATEGORY = Map.of("PICKAXE", 0, "SWORD", 0, "APPLE", 1, "BREAD", 1);
    private static final int UNKNOWN = 99;

    private static class Adapter implements ContainerSortPlanner.Stacks<Stack> {
        final AtomicInteger typeCalls = new AtomicInteger();
        final AtomicInteger categoryCalls = new AtomicInteger();
        public boolean empty(Stack s) { return s == null || s.amount <= 0; }
        public int amount(Stack s) { return s.amount; }
        public int maxStack(Stack s) { return s.max; }
        public TypeKey type(Stack s) {
            typeCalls.incrementAndGet();
            return new TypeKey(s.material, null);
        }
        public boolean similar(Stack a, Stack b) { return a.material.equals(b.material) && a.max == b.max; }
        public Stack copy(Stack s, int amount) { return new Stack(s.material, amount, s.max); }
        public int category(Stack s) {
            categoryCalls.incrementAndGet();
            return CATEGORY.getOrDefault(s.material, UNKNOWN);
        }
    }

    private static Stack s(String material, int amount) { return new Stack(material, amount, 64); }
    private static List<Stack> slots(Stack... stacks) { return Arrays.asList(stacks); }
    private static List<String> names(List<Stack> stacks) {
        return stacks.stream().map(x -> x == null ? "-" : x.material + "x" + x.amount).toList();
    }

    @Test
    void categoryOrdersByRankThenTypeAndPutsUnknownItemsLast() {
        var before = slots(s("STICK", 3), s("BREAD", 2), s("SWORD", 1), null, s("APPLE", 5), s("PICKAXE", 1));
        var after = ContainerSortPlanner.plan(before, new Adapter(), Mode.CATEGORY, Mode.TYPE, 64).orElseThrow();
        assertEquals(List.of("PICKAXEx1", "SWORDx1", "APPLEx5", "BREADx2", "STICKx3", "-"), names(after));
    }

    @Test
    void secondaryAmountOrdersLargestFirstInsideACategoryOnly() {
        var before = slots(s("APPLE", 2), s("BREAD", 40), s("SWORD", 1), s("PICKAXE", 5), s("STICK", 64));
        var after = ContainerSortPlanner.plan(before, new Adapter(), Mode.CATEGORY, Mode.AMOUNT, 64).orElseThrow();
        assertEquals(List.of("PICKAXEx5", "SWORDx1", "BREADx40", "APPLEx2", "STICKx64"), names(after));
    }

    @Test
    void sortIsStableForEqualKeysAndEqualStacksAreMergedFirst() {
        var before = slots(s("APPLE", 60), s("BREAD", 10), s("APPLE", 10), s("BREAD", 10));
        var after = ContainerSortPlanner.plan(before, new Adapter(), Mode.CATEGORY, Mode.AMOUNT, 64).orElseThrow();
        // Both totals are 70 and 20: APPLE 64+6 and BREAD 20; equal amounts keep their packed order.
        assertEquals(List.of("APPLEx64", "BREADx20", "APPLEx6", "-"), names(after));
    }

    @Test
    void sortKeysAreResolvedOncePerStackNotPerComparison() {
        var adapter = new Adapter();
        var before = new ArrayList<Stack>();
        for (int i = 0; i < 40; i++) before.add(s("ITEM_" + (39 - i), 1 + i));
        var after = ContainerSortPlanner.plan(before, adapter, Mode.CATEGORY, Mode.TYPE, 64).orElseThrow();
        assertEquals("ITEM_0", after.get(0).material);
        assertEquals(40, adapter.categoryCalls.get());
        // merge (n) + totals check (2n); the old comparator needed ~2 lookups per comparison (>= 200 for 40 stacks)
        assertTrue(adapter.typeCalls.get() <= 4 * 40, "type() calls: " + adapter.typeCalls.get());
    }

    @Test
    void planRangeNeverTouchesSlotsOutsideTheRange() {
        var contents = new ArrayList<Stack>();
        for (int i = 0; i < 36; i++) contents.add(null);
        var hotbarSword = s("SWORD", 1);
        contents.set(0, hotbarSword);
        contents.set(8, s("APPLE", 7));
        contents.set(9, s("STICK", 2));
        contents.set(10, s("PICKAXE", 1));
        contents.set(35, s("APPLE", 3));
        var after = ContainerSortPlanner.planRange(contents, 9, 36, new Adapter(), Mode.CATEGORY, Mode.TYPE, 64)
            .orElseThrow();
        assertEquals(36, after.size());
        for (int i = 0; i < 9; i++) assertSame(contents.get(i), after.get(i), "hotbar slot " + i + " must stay identical");
        assertEquals(List.of("PICKAXEx1", "APPLEx3", "STICKx2", "-"), names(after.subList(9, 13)));
        assertEquals(List.of(), after.subList(13, 36).stream().filter(x -> x != null).toList());
    }

    @Test
    void rangeIsPlannedAloneSoItemsDoNotMergeAcrossTheBoundary() {
        var contents = new ArrayList<Stack>(Arrays.asList(new Stack[36]));
        contents.set(3, s("APPLE", 10));
        contents.set(20, s("APPLE", 10));
        var after = ContainerSortPlanner.planRange(contents, 9, 36, new Adapter(), Mode.TYPE, Mode.TYPE, 64).orElseThrow();
        assertEquals("APPLEx10", names(after).get(3));
        assertEquals("APPLEx10", names(after).get(9));
    }

    @Test
    void aPlanThatWouldChangeTheItemTotalsIsRejected() {
        var lossy = new Adapter() {
            @Override public Stack copy(Stack s, int amount) { return new Stack(s.material, Math.min(amount, 30), s.max); }
        };
        var before = slots(s("APPLE", 20), s("APPLE", 20), null);
        assertTrue(ContainerSortPlanner.plan(before, lossy, Mode.TYPE, 64).isEmpty(),
            "merging 40 apples into a stack that silently caps at 30 loses items");
        assertTrue(ContainerSortPlanner.plan(slots(s("APPLE", 5)), new Adapter(), Mode.TYPE, 64).isPresent());
    }

    @Test
    void invalidRangesAndSecondaryModesAreRejected() {
        var before = slots(s("APPLE", 1), null);
        assertTrue(ContainerSortPlanner.planRange(before, 1, 1, new Adapter(), Mode.TYPE, Mode.TYPE, 64).isEmpty());
        assertTrue(ContainerSortPlanner.planRange(before, 0, 3, new Adapter(), Mode.TYPE, Mode.TYPE, 64).isEmpty());
        assertTrue(ContainerSortPlanner.plan(before, new Adapter(), Mode.CATEGORY, Mode.CATEGORY, 64).isEmpty());
    }
}
