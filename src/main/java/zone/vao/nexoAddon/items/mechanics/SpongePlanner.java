package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Reine Flächensuche der {@code special_sponge}: breitensuche über zusammenhängende, freigegebene Flüssigkeitszellen.
 * Feste Blöcke, geschützte oder fremd belegte Zellen werden weder aufgesogen noch durchquert; die Suche ist durch
 * Radius, Trefferzahl und geprüfte Zellen hart begrenzt.
 */
final class SpongePlanner {
    private SpongePlanner() {}

    enum Fluid { WATER, LAVA }
    enum Kind {
        NONE(null, false), WATER_SOURCE(Fluid.WATER, true), WATER_FLOW(Fluid.WATER, false),
        LAVA_SOURCE(Fluid.LAVA, true), LAVA_FLOW(Fluid.LAVA, false), WATERLOGGED(Fluid.WATER, true);
        final Fluid fluid; final boolean source;
        Kind(Fluid fluid, boolean source) { this.fluid = fluid; this.source = source; }
    }
    interface Grid {
        /** Fluid kind of a loaded cell, {@link Kind#NONE} for everything else (also unloaded). */
        Kind kind(int x, int y, int z);
        /** Protection and ownership of this single position (including other mechanics' temporary blocks). */
        boolean allowed(int x, int y, int z);
    }
    record Cell(int x, int y, int z, Kind kind) {}
    record Options(Set<Fluid> fluids, int radius, int maxBlocks, int maxChecked, boolean sources, boolean flowing, boolean waterlogged) {}
    record Result(List<Cell> cells, int checked) {}

    static Result plan(Grid grid, int ox, int oy, int oz, Options o) {
        List<Cell> cells = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{ox, oy, oz}); seen.add(pack(ox, oy, oz));
        int checked = 0;
        long limit = (long) o.radius * o.radius;
        while (!queue.isEmpty() && cells.size() < o.maxBlocks && checked < o.maxChecked) {
            int[] at = queue.poll(); checked++;
            Kind kind = grid.kind(at[0], at[1], at[2]);
            if (kind == Kind.NONE || !o.fluids.contains(kind.fluid) || (kind == Kind.WATERLOGGED && !o.waterlogged)
                || !grid.allowed(at[0], at[1], at[2])) continue; // a denied cell is never used as a bridge
            if (kind == Kind.WATERLOGGED || (kind.source ? o.sources : o.flowing)) cells.add(new Cell(at[0], at[1], at[2], kind));
            for (int[] d : NEIGHBOURS) {
                int x = at[0] + d[0], y = at[1] + d[1], z = at[2] + d[2];
                long dx = x - ox, dy = y - oy, dz = z - oz;
                if (dx * dx + dy * dy + dz * dz > limit || !seen.add(pack(x, y, z))) continue;
                queue.add(new int[]{x, y, z});
            }
        }
        return new Result(List.copyOf(cells), checked);
    }

    private static final int[][] NEIGHBOURS = {{0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}};
    private static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }
}
