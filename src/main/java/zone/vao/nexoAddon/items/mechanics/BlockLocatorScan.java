package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * Incremental cylinder scan. Only the current chunk is visited; no volume-sized position list.
 * Chunks are visited nearest-first and the scan ends as soon as no remaining chunk can contain a closer match.
 */
public final class BlockLocatorScan {
    public record Position(int x, int y, int z) {
        public int chunkX() { return x >> 4; }
        public int chunkZ() { return z >> 4; }
    }

    private record ChunkSlot(int chunkX, int chunkZ, double minDistanceSquared) {}

    private final double originX, originY, originZ;
    private final int radius, minX, maxX, minY, maxY, minZ, maxZ;
    private final List<ChunkSlot> chunks;
    private int index, x, y, z;
    private boolean done;
    private Position best;
    private double bestDistance = Double.POSITIVE_INFINITY;

    public BlockLocatorScan(double originX, double originY, double originZ, int radius, int verticalRange,
                            int worldMinY, int worldMaxY) {
        this.originX = originX;
        this.originY = originY;
        this.originZ = originZ;
        this.radius = radius;
        minX = (int) Math.ceil(originX - radius - 0.5);
        maxX = (int) Math.floor(originX + radius - 0.5);
        minZ = (int) Math.ceil(originZ - radius - 0.5);
        maxZ = (int) Math.floor(originZ + radius - 0.5);
        minY = Math.max(worldMinY, (int) Math.floor(originY) - verticalRange);
        maxY = Math.min(worldMaxY - 1, (int) Math.floor(originY) + verticalRange);
        chunks = nearestFirst();
        done = minY > maxY || chunks.isEmpty();
        if (!done) resetChunk();
    }

    public boolean done() { return done; }
    public Position next() { return done ? null : new Position(x, y, z); }
    public Position best() { return best; }

    /** Called on the owning region only. Every enumerated position, including cylinder rejects, costs budget. */
    public int stepChunk(int budget, Predicate<Position> matches) {
        if (budget < 1) throw new IllegalArgumentException("budget must be positive");
        int initialIndex = index;
        int examined = 0;
        while (!done && index == initialIndex && examined < budget) {
            Position position = next();
            examined++;
            double dx = x + 0.5 - originX, dz = z + 0.5 - originZ;
            if (dx * dx + dz * dz <= (double) radius * radius && matches.test(position)) {
                double dy = y + 0.5 - originY;
                double distance = dx * dx + dy * dy + dz * dz;
                if (distance < bestDistance || (Double.compare(distance, bestDistance) == 0 && before(position, best))) {
                    best = position;
                    bestDistance = distance;
                }
            }
            advance();
        }
        return examined;
    }

    /** Skip an unloaded chunk without obtaining a Chunk or reading any blocks. */
    public void skipChunk() {
        if (done) return;
        if (++index >= chunks.size()) {
            done = true;
            return;
        }
        // Strict comparison: an equally distant block in a later chunk could still win the stable tie-break.
        if (best != null && bestDistance < chunks.get(index).minDistanceSquared()) {
            done = true;
            return;
        }
        resetChunk();
    }

    private List<ChunkSlot> nearestFirst() {
        List<ChunkSlot> slots = new ArrayList<>();
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                double fromX = Math.max(minX, cx << 4) + 0.5, toX = Math.min(maxX, (cx << 4) + 15) + 0.5;
                double fromZ = Math.max(minZ, cz << 4) + 0.5, toZ = Math.min(maxZ, (cz << 4) + 15) + 0.5;
                double dx = Math.max(Math.max(fromX - originX, originX - toX), 0);
                double dz = Math.max(Math.max(fromZ - originZ, originZ - toZ), 0);
                slots.add(new ChunkSlot(cx, cz, dx * dx + dz * dz));
            }
        }
        slots.sort(Comparator.comparingDouble(ChunkSlot::minDistanceSquared)
            .thenComparingInt(ChunkSlot::chunkX).thenComparingInt(ChunkSlot::chunkZ));
        return slots;
    }

    private void resetChunk() {
        ChunkSlot slot = chunks.get(index);
        x = Math.max(minX, slot.chunkX() << 4);
        z = Math.max(minZ, slot.chunkZ() << 4);
        y = minY;
    }

    private void advance() {
        ChunkSlot slot = chunks.get(index);
        if (++y <= maxY) return;
        y = minY;
        if (++z <= Math.min(maxZ, (slot.chunkZ() << 4) + 15)) return;
        z = Math.max(minZ, slot.chunkZ() << 4);
        if (++x <= Math.min(maxX, (slot.chunkX() << 4) + 15)) return;
        skipChunk();
    }

    private static boolean before(Position a, Position b) {
        if (b == null || a.x != b.x) return b == null || a.x < b.x;
        if (a.y != b.y) return a.y < b.y;
        return a.z < b.z;
    }
}
