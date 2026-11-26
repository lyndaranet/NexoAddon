package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.BlockLocatorScan.Position;

class BlockLocatorScanTest {
    private static void complete(BlockLocatorScan scan, Set<Position> targets) {
        while (!scan.done()) scan.stepChunk(13, targets::contains);
    }

    @Test void nearestUsesThreeDimensionalDistanceAndStableCoordinates() {
        var scan = new BlockLocatorScan(0.5, 64.5, 0.5, 8, 8, -64, 320);
        complete(scan, Set.of(new Position(-4, 64, 0), new Position(1, 70, 0),
            new Position(2, 64, 0), new Position(-2, 64, 0), new Position(0, 66, 0)));
        assertEquals(new Position(-2, 64, 0), scan.best());
    }

    @Test void fractionalPlayerPositionChangesNearestBlock() {
        var scan = new BlockLocatorScan(0.9, 64.1, 0.5, 4, 1, -64, 320);
        complete(scan, Set.of(new Position(1, 64, 0), new Position(-1, 64, 0)));
        assertEquals(new Position(1, 64, 0), scan.best());
    }

    @Test void inclusiveCylinderAndVerticalLimitsExcludeCubeCorners() {
        var scan = new BlockLocatorScan(0.5, 64.5, 0.5, 5, 2, -64, 320);
        Set<Position> visited = new HashSet<>();
        while (!scan.done()) scan.stepChunk(100, p -> { visited.add(p); return false; });
        assertTrue(visited.contains(new Position(3, 66, 4))); // exactly radius 5, upper layer
        assertTrue(visited.contains(new Position(-5, 62, 0)));
        assertFalse(visited.contains(new Position(5, 64, 5)));
        assertFalse(visited.contains(new Position(0, 67, 0)));
        assertFalse(visited.contains(new Position(0, 61, 0)));
        assertNull(scan.best());
    }

    @Test void clampsWorldHeightAndZeroVerticalRangeScansOneLayer() {
        var scan = new BlockLocatorScan(0.5, -64, 0.5, 2, 128, -64, 64);
        while (!scan.done()) scan.stepChunk(4096, p -> { assertTrue(p.y() >= -64 && p.y() < 64); return false; });
        var flat = new BlockLocatorScan(0.5, 64, 0.5, 1, 0, -64, 320);
        while (!flat.done()) flat.stepChunk(4096, p -> { assertEquals(64, p.y()); return false; });
    }

    @Test void budgetIncludesMissesAndEachBatchStaysInsideOneChunk() {
        var scan = new BlockLocatorScan(-15.5, 64.5, -15.5, 17, 1, -64, 320);
        Set<Position> unique = new HashSet<>();
        int enumerated = 0;
        while (!scan.done()) {
            Position chunk = scan.next();
            int[] reads = {0};
            int examined = scan.stepChunk(7, p -> {
                assertEquals(chunk.chunkX(), p.chunkX());
                assertEquals(chunk.chunkZ(), p.chunkZ());
                assertTrue(unique.add(p), "position must never be read twice");
                reads[0]++;
                return false;
            });
            assertTrue(examined > 0 && examined <= 7);
            assertTrue(reads[0] <= examined);
            enumerated += examined;
        }
        assertEquals(35 * 35 * 3, enumerated);
        assertNull(scan.best());
    }

    @Test void unloadedChunkCanBeSkippedWithoutReadingPositions() {
        var scan = new BlockLocatorScan(15.5, 64.5, 15.5, 2, 0, -64, 320);
        Position first = scan.next();
        scan.skipChunk();
        assertTrue(scan.next().chunkX() != first.chunkX() || scan.next().chunkZ() != first.chunkZ());
        complete(scan, Set.of(new Position(14, 64, 14)));
        assertNull(scan.best());
    }

    @Test void adjacentMatchEndsTheScanBeforeTheFarChunksAreRead() {
        var scan = new BlockLocatorScan(0.5, 64.5, 0.5, 48, 2, -64, 320);
        int[] reads = {0};
        while (!scan.done()) scan.stepChunk(4096, p -> { reads[0]++; return p.equals(new Position(1, 64, 0)); });
        assertEquals(new Position(1, 64, 0), scan.best());
        assertTrue(reads[0] < 49 * 256 * 5 / 4, "far chunks must not be scanned, read " + reads[0]);
    }

    @Test void equallyDistantMatchInALaterChunkStillWinsTheStableTieBreak() {
        var scan = new BlockLocatorScan(0.5, 64.5, 0.5, 8, 0, -64, 320);
        complete(scan, Set.of(new Position(-1, 64, 0), new Position(1, 64, 0)));
        assertEquals(new Position(-1, 64, 0), scan.best());
    }
}
