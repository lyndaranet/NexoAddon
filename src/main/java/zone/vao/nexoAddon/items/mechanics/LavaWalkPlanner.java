package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Pure platform geometry: a square centred slightly ahead of the walker, nearest cells to the player first. */
final class LavaWalkPlanner {
    private LavaWalkPlanner() {}
    /** How far the centre leads the walking direction; covers the block "immediately in front". */
    static final double LEAD = 0.6;

    /** Columns {x, z}; direction need not be normalised and may be zero. */
    static List<int[]> columns(double x, double z, double moveX, double moveZ, int radius) {
        double length = Math.hypot(moveX, moveZ);
        double lx = length > 1e-9 ? moveX / length * LEAD : 0, lz = length > 1e-9 ? moveZ / length * LEAD : 0;
        int cx = (int) Math.floor(x + lx), cz = (int) Math.floor(z + lz);
        List<int[]> result = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) result.add(new int[]{cx + dx, cz + dz});
        result.sort(Comparator.<int[]>comparingDouble(c -> Math.pow(c[0] + .5 - x, 2) + Math.pow(c[1] + .5 - z, 2))
            .thenComparingInt(c -> c[0]).thenComparingInt(c -> c[1]));
        return result;
    }
}
