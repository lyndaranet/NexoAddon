package zone.vao.nexoAddon.items.mechanics;

import java.util.function.Predicate;

/** Incremental cylinder scan. Only the current chunk is visited; no volume-sized position list. */
public final class BlockLocatorScan {
    public record Position(int x, int y, int z) {
        public int chunkX() { return x >> 4; }
        public int chunkZ() { return z >> 4; }
    }

    private final double originX, originY, originZ;
    private final int radius, minX, maxX, minY, maxY, minZ, maxZ;
    private int chunkX, chunkZ, x, y, z;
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
        chunkX = minX >> 4;
        chunkZ = minZ >> 4;
        resetChunk();
        done = minY > maxY;
    }

    public boolean done() { return done; }
    public Position next() { return done ? null : new Position(x, y, z); }
    public Position best() { return best; }

    /** Called on the owning region only. Every enumerated position, including cylinder rejects, costs budget. */
    public int stepChunk(int budget, Predicate<Position> matches) {
        if (budget < 1) throw new IllegalArgumentException("budget must be positive");
        int initialChunkX = chunkX, initialChunkZ = chunkZ;
        int examined = 0;
        while (!done && chunkX == initialChunkX && chunkZ == initialChunkZ && examined < budget) {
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
        if (++chunkZ > (maxZ >> 4)) {
            chunkZ = minZ >> 4;
            if (++chunkX > (maxX >> 4)) { done = true; return; }
        }
        resetChunk();
    }

    private void resetChunk() {
        x = Math.max(minX, chunkX << 4);
        z = Math.max(minZ, chunkZ << 4);
        y = minY;
    }

    private void advance() {
        if (++y <= maxY) return;
        y = minY;
        if (++z <= Math.min(maxZ, (chunkZ << 4) + 15)) return;
        z = Math.max(minZ, chunkZ << 4);
        if (++x <= Math.min(maxX, (chunkX << 4) + 15)) return;
        skipChunk();
    }

    private static boolean before(Position a, Position b) {
        if (b == null || a.x != b.x) return b == null || a.x < b.x;
        if (a.y != b.y) return a.y < b.y;
        return a.z < b.z;
    }
}
