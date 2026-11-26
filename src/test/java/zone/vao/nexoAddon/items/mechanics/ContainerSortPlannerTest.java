package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.ContainerSortPlanner.Mode;
import zone.vao.nexoAddon.items.mechanics.ContainerSortPlanner.TypeKey;

/** Serverless planner contract. Real Bukkit component/PDC round-trips additionally belong in staging. */
class ContainerSortPlannerTest {
    private record Stack(String material, String nexoId, Map<String, String> metadata, int amount, int max) {}
    private static final ContainerSortPlanner.Stacks<Stack> STACKS = new ContainerSortPlanner.Stacks<>() {
        public boolean empty(Stack s) { return s == null || s.amount <= 0; }
        public int amount(Stack s) { return s.amount; }
        public int maxStack(Stack s) { return s.max; }
        public TypeKey type(Stack s) { return new TypeKey(s.material, s.nexoId); }
        public boolean similar(Stack a, Stack b) {
            return a.material.equals(b.material) && java.util.Objects.equals(a.nexoId, b.nexoId)
                && a.metadata.equals(b.metadata) && a.max == b.max;
        }
        public Stack copy(Stack s, int amount) {
            return new Stack(s.material, s.nexoId, new HashMap<>(s.metadata), amount, s.max);
        }
    };

    private static Stack stack(String material, int amount) {
        return new Stack(material, null, Map.of(), amount, 64);
    }

    private static Stack custom(String material, String nexoId, String variant, int amount, int max) {
        return new Stack(material, nexoId, Map.of("variant", variant), amount, max);
    }

    private static List<Stack> slots(Stack... stacks) { return Arrays.asList(stacks); }
    private static List<Stack> plan(List<Stack> before, Mode mode) {
        return ContainerSortPlanner.plan(before, STACKS, mode, 64).orElseThrow();
    }

    private static Map<String, Long> totals(List<Stack> stacks) {
        Map<String, Long> totals = new HashMap<>();
        for (Stack s : stacks) {
            if (!STACKS.empty(s)) totals.merge(s.material + ":" + s.nexoId + ":" + s.metadata + ":" + s.max,
                (long) s.amount, Long::sum);
        }
        return totals;
    }

    @Test
    void typeOrdersMaterialThenExactNexoIdWithEmptySlotsLast() {
        var before = slots(custom("PAPER", "ruby", "ruby", 4, 64), null, stack("STONE", 9),
            custom("PAPER", "Ruby", "capital", 3, 64), stack("PAPER", 1), stack("DIRT", 2));
        var after = plan(before, Mode.TYPE);
        assertEquals(List.of(new TypeKey("DIRT", null), new TypeKey("PAPER", null), new TypeKey("PAPER", "Ruby"),
            new TypeKey("PAPER", "ruby"), new TypeKey("STONE", null)),
            after.stream().filter(s -> s != null).map(STACKS::type).toList());
        assertNull(after.get(5));
        assertEquals(totals(before), totals(after));
    }

    @Test
    void amountOrdersConsolidatedStacksDescendingThenType() {
        var before = slots(stack("STONE", 12), stack("DIRT", 10), stack("STONE", 60), stack("COAL", 10), null);
        var after = plan(before, Mode.AMOUNT);
        assertEquals(slots(stack("STONE", 64), stack("COAL", 10), stack("DIRT", 10), stack("STONE", 8), null), after);
    }

    @Test
    void metadataVariantsNeverMergeAndKeepStableOrder() {
        var named = custom("PAPER", null, "name", 7, 64);
        var pdc = custom("PAPER", null, "pdc:unique-uuid", 9, 64);
        var before = slots(named, pdc, custom("PAPER", null, "name", 8, 64));
        var after = plan(before, Mode.TYPE);
        assertEquals(15, after.get(0).amount);
        assertEquals(pdc, after.get(1));
        assertNull(after.get(2));
        assertEquals(totals(before), totals(after));
    }

    @Test
    void allOpaqueDataIsCopiedIncludingEnchantmentsDamageAndPdc() {
        Map<String, String> data = Map.of("display", "Named tool", "pdc:uuid", "a123", "enchantments", "fortune:3",
            "damage", "74", "components", "individual opaque payload", "lore", "keep me");
        var source = new Stack("DIAMOND_PICKAXE", "tool", data, 1, 1);
        var before = slots(null, source);
        var after = plan(before, Mode.TYPE);
        assertEquals(source, after.get(0));
        assertNotSame(source, after.get(0));
        assertNotSame(source.metadata, after.get(0).metadata);
        assertSame(source, before.get(1));
        assertNull(before.get(0));
    }

    @Test
    void differentDurabilityEnchantmentsAndIndividualIdsRemainSeparate() {
        var before = slots(custom("DIAMOND_PICKAXE", "tool", "damage:10,uuid:1", 1, 1),
            custom("DIAMOND_PICKAXE", "tool", "damage:11,uuid:2", 1, 1),
            custom("DIAMOND_PICKAXE", "tool", "fortune:3,uuid:3", 1, 1));
        assertEquals(before, plan(before, Mode.TYPE));
    }

    @Test
    void sameCarrierMaterialDoesNotMergeDifferentNexoIdsOrVanilla() {
        var before = slots(custom("PAPER", "gem", "gem", 20, 64), custom("PAPER", "GEM", "capital", 10, 64),
            custom("PAPER", "gem_block", "block", 12, 64), stack("PAPER", 5),
            custom("PAPER", "gem", "gem", 30, 64));
        var after = plan(before, Mode.TYPE);
        assertEquals(4, after.stream().filter(s -> s != null).count());
        assertEquals(totals(before), totals(after));
        assertEquals(50, after.stream().filter(s -> s != null && "gem".equals(s.nexoId)).findFirst().orElseThrow().amount);
    }

    @Test
    void exactNexoIdentityIsRequiredEvenWithOverlyBroadSimilarity() {
        var broad = new ContainerSortPlanner.Stacks<Stack>() {
            public boolean empty(Stack s) { return STACKS.empty(s); }
            public int amount(Stack s) { return s.amount; }
            public int maxStack(Stack s) { return s.max; }
            public TypeKey type(Stack s) { return STACKS.type(s); }
            public boolean similar(Stack a, Stack b) { return true; }
            public Stack copy(Stack s, int amount) { return STACKS.copy(s, amount); }
        };
        var before = slots(custom("PAPER", "gem", "same", 2, 64), custom("PAPER", "Gem", "same", 3, 64));
        var after = ContainerSortPlanner.plan(before, broad, Mode.TYPE, 64).orElseThrow();
        assertEquals(totals(before), totals(after));
    }

    @Test
    void individualLimitsOverrideMaterialDefaults() {
        var before = slots(custom("PAPER", "small", "small", 5, 7), custom("PAPER", "small", "small", 6, 7),
            custom("PAPER", "single", "single", 1, 1), custom("PAPER", "single", "single", 1, 1));
        var after = plan(before, Mode.AMOUNT);
        assertEquals(List.of(7, 4, 1, 1), after.stream().map(Stack::amount).toList());
        assertEquals(totals(before), totals(after));
    }

    @Test
    void inventoryLimitAlsoCapsMergedAndSplitStacks() {
        var before = slots(stack("COAL", 20), stack("COAL", 20), null);
        var after = ContainerSortPlanner.plan(before, STACKS, Mode.TYPE, 16).orElseThrow();
        assertEquals(List.of(16, 16, 8), after.stream().map(Stack::amount).toList());
        assertEquals(totals(before), totals(after));
    }

    @Test
    void overfullInputFailsWithoutLosingItemsWhenSplittingCannotFit() {
        var before = slots(custom("PAPER", "small", "x", 30, 7));
        assertTrue(ContainerSortPlanner.plan(before, STACKS, Mode.TYPE, 64).isEmpty());
        assertEquals(30, before.get(0).amount);
    }

    @Test
    void zeroLimitsAreRejectedRatherThanLooping() {
        assertTrue(ContainerSortPlanner.plan(slots(stack("COAL", 1)), STACKS, Mode.TYPE, 0).isEmpty());
        assertTrue(ContainerSortPlanner.plan(slots(custom("PAPER", "bad", "x", 1, 0)), STACKS, Mode.TYPE, 64).isEmpty());
    }

    @Test
    void equalSortKeysKeepTheirOriginalVariantOrderInBothModes() {
        var before = slots(custom("PAPER", "gem", "z", 3, 64), custom("PAPER", "gem", "a", 3, 64),
            custom("PAPER", "gem", "m", 3, 64));
        for (Mode mode : Mode.values()) assertEquals(before, plan(before, mode));
    }

    @Test
    void emptyAndAlreadySortedInventoriesAreNoOps() {
        for (Mode mode : Mode.values()) {
            for (var before : List.of(slots(null, null), slots(stack("COAL", 64), stack("COAL", 3), null))) {
                assertTrue(ContainerSortPlanner.matches(before, plan(before, mode), STACKS));
            }
        }
    }

    @Test
    void concurrentSlotOrMetadataChangesAbortCommitWithoutCallingWriter() {
        var before = slots(stack("STONE", 2), stack("COAL", 1));
        var after = plan(before, Mode.TYPE);
        AtomicInteger writes = new AtomicInteger();
        for (var current : List.of(slots(stack("STONE", 3), stack("COAL", 1)),
            slots(custom("STONE", null, "new-pdc", 2, 64), stack("COAL", 1)),
            slots(stack("COAL", 1), stack("STONE", 2)))) {
            assertFalse(ContainerSortPlanner.commitIfUnchanged(before, after, STACKS, () -> current,
                ignored -> writes.incrementAndGet()));
        }
        assertEquals(0, writes.get());
        assertTrue(ContainerSortPlanner.commitIfUnchanged(before, after, STACKS, () -> before,
            committed -> { assertEquals(after, committed); writes.incrementAndGet(); }));
        assertEquals(1, writes.get());
    }

    @Test
    void randomizedConservationLimitsStabilityAndIdempotenceForDoubleChestSize() {
        Random random = new Random(512977);
        for (Mode mode : Mode.values()) {
            for (int iteration = 0; iteration < 500; iteration++) {
                List<Stack> before = new ArrayList<>();
                for (int i = 0; i < 54; i++) {
                    int variant = random.nextInt(15);
                    int max = new int[]{1, 7, 16, 64}[variant % 4];
                    before.add(random.nextInt(4) == 0 ? null : custom("MATERIAL_" + variant % 3,
                        variant % 3 == 0 ? null : "id_" + variant % 5, "data_" + variant,
                        1 + random.nextInt(max), max));
                }
                var original = new ArrayList<>(before);
                var after = plan(before, mode);
                assertEquals(original, before, "input must remain untouched");
                assertEquals(totals(before), totals(after));
                assertEquals(54, after.size());
                boolean sawEmpty = false;
                for (Stack s : after) {
                    if (s == null) { sawEmpty = true; continue; }
                    assertFalse(sawEmpty);
                    assertTrue(s.amount > 0 && s.amount <= s.max);
                }
                assertTrue(ContainerSortPlanner.matches(after, plan(after, mode), STACKS),
                    "sorting a sorted inventory must be a no-op");
            }
        }
    }
}
