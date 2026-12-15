package zone.vao.nexoAddon.items.biomes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class BiomeScanTest {

    private static final long FOREVER = Long.MAX_VALUE;

    @Test
    void visitsEveryGridPointInsideTheCircleExactlyOnceInRingOrder() {
        final BiomeScan scan = new BiomeScan(100, -50, 100, 25);
        final List<int[]> seen = new ArrayList<>();
        final Set<String> unique = new HashSet<>();
        scan.advance((x, z) -> {
            seen.add(new int[] {x, z});
            assertTrue(unique.add(x + "," + z), "visited twice: " + x + "," + z);
            return "minecraft:plains";
        }, b -> true, Integer.MAX_VALUE, FOREVER, () -> 0);
        assertTrue(scan.exhausted());
        int expected = 0;
        for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) if (Math.hypot(i * 25, j * 25) <= 100) expected++;
        assertEquals(expected, seen.size());
        assertEquals(expected, scan.processed());
        double previousRing = -1;
        for (int[] point : seen) {
            final double ring = Math.max(Math.abs(point[0] - 100), Math.abs(point[1] + 50)) / 25.0;
            assertTrue(ring >= previousRing, "rings must not go backwards");
            previousRing = ring;
        }
        assertEquals(100, seen.get(0)[0]);
        assertEquals(-50, seen.get(0)[1]);
    }

    @Test
    void recordsTheNearestHitPerBiome() {
        final BiomeScan scan = new BiomeScan(0, 0, 200, 50);
        scan.advance((x, z) -> x >= 100 ? "minecraft:desert" : x <= -50 ? "minecraft:snowy_plains" : "minecraft:plains",
            b -> true, Integer.MAX_VALUE, FOREVER, () -> 0);
        assertEquals(100, scan.nearest().get("minecraft:desert").distance());
        assertEquals(50, scan.nearest().get("minecraft:snowy_plains").distance());
        assertEquals(0, scan.nearest().get("minecraft:plains").distance());
    }

    @Test
    void acceptanceFilterKeepsOtherBiomesOutOfTheResult() {
        final BiomeScan scan = new BiomeScan(0, 0, 100, 50);
        scan.advance((x, z) -> x > 0 ? "minecraft:desert" : "minecraft:plains", "minecraft:desert"::equals,
            Integer.MAX_VALUE, FOREVER, () -> 0);
        assertEquals(Set.of("minecraft:desert"), scan.nearest().keySet());
        assertEquals(scan.processed(), 13); // filtering never skips the sampling itself
    }

    @Test
    void searchStopsAsSoonAsNoCloserCellCanExist() {
        final BiomeScan scan = new BiomeScan(0, 0, 4_000, 50);
        final int[] calls = {0};
        // The target lies on the +x axis, three rings out.
        final var sampler = (BiomeScan.Sampler) (x, z) -> {
            calls[0]++;
            return x == 150 && z == 0 ? "minecraft:cherry_grove" : "minecraft:plains";
        };
        final Set<String> targets = Set.of("minecraft:cherry_grove");
        while (!scan.finished(targets)) {
            scan.advance(sampler, "minecraft:cherry_grove"::equals, 10, FOREVER, () -> 0);
        }
        assertFalse(scan.exhausted());
        assertEquals(150.0, scan.nearest().get("minecraft:cherry_grove").distance());
        final long all = BiomeScan.maxCells(4_000, 50);
        assertTrue(calls[0] < all / 20, "early stop must save almost all samples, used " + calls[0] + " of " + all);
    }

    @Test
    void searchWithoutAHitScansEverythingAndEnds() {
        final BiomeScan scan = new BiomeScan(0, 0, 100, 50);
        final Set<String> targets = Set.of("minecraft:cherry_grove");
        int guard = 0;
        while (!scan.finished(targets) && guard++ < 100) {
            scan.advance((x, z) -> "minecraft:plains", "minecraft:cherry_grove"::equals, 3, FOREVER, () -> 0);
        }
        assertTrue(scan.exhausted());
        assertNull(scan.nearest().get("minecraft:cherry_grove"));
    }

    @Test
    void cellLimitSlicesTheWorkAndEverySliceMakesProgress() {
        final BiomeScan scan = new BiomeScan(0, 0, 1_000, 50);
        int slices = 0;
        int total = 0;
        while (!scan.exhausted()) {
            final int done = scan.advance((x, z) -> "minecraft:plains", b -> true, 7, FOREVER, () -> 0);
            assertTrue(done >= 1 && done <= 7);
            total += done;
            slices++;
        }
        assertEquals(scan.processed(), total);
        assertTrue(slices > 50);
    }

    @Test
    void timeBudgetEndsASliceEvenWhenTheCellLimitIsHuge() {
        final BiomeScan scan = new BiomeScan(0, 0, 1_000, 10);
        final AtomicLong clock = new AtomicLong();
        final int done = scan.advance((x, z) -> {
            clock.addAndGet(1_000_000); // every sample "costs" 1 ms
            return "minecraft:plains";
        }, b -> true, 1_000_000, 3_000_000, clock::get);
        assertEquals(3, done);
        assertFalse(scan.exhausted());
    }

    @Test
    void anExpiredBudgetStillProcessesOneCell() {
        final BiomeScan scan = new BiomeScan(0, 0, 100, 50);
        assertEquals(1, scan.advance((x, z) -> "minecraft:plains", b -> true, 100, 0, () -> 5));
    }

    @Test
    void ringZeroIsTheOriginAndHugeCoordinatesDoNotOverflow() {
        final BiomeScan scan = new BiomeScan(29_999_000, -29_999_000, 100, 50);
        final List<String> seen = new ArrayList<>();
        scan.advance((x, z) -> {
            seen.add(x + "," + z);
            return null;
        }, b -> true, Integer.MAX_VALUE, FOREVER, () -> 0);
        assertEquals("29999000,-29999000", seen.get(0));
        assertTrue(scan.nearest().isEmpty());
    }

    @Test
    void maxCellsMatchesTheGrid() {
        assertEquals(63L * 63, BiomeScan.maxCells(2_000, 64));
    }
}
