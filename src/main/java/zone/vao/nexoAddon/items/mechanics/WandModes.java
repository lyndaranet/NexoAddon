package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.utils.placement.BlockRef;

/** Registry of {@link WandMode}s: surface, line and row. Add a mode with {@link #register}. */
public final class WandModes {
    private static final Map<String, WandMode> MODES = new LinkedHashMap<>();

    static {
        register(new Surface());
        register(new Line());
        register(new Row());
    }

    private WandModes() {}

    public static synchronized void register(WandMode mode) { MODES.put(mode.id(), mode); }
    @Nullable public static synchronized WandMode get(String id) { return MODES.get(id); }
    public static synchronized Set<String> ids() { return new LinkedHashSet<>(MODES.keySet()); }

    /** Extends the connected face of equal blocks by one layer outwards (breadth-first from the clicked block). */
    static final class Surface implements WandMode {
        @Override public String id() { return "surface"; }

        @Override public List<Block> plan(Context ctx) {
            Block start = ctx.clicked();
            BlockFace face = ctx.face();
            int max = ctx.config().maxBlocks();
            boolean byState = "state".equals(ctx.config().surfaceMatch());
            BlockRef startRef = BlockRef.of(start);
            var startData = start.getBlockData();
            int[][] axes = axes(face);
            List<Block> result = new ArrayList<>();
            ArrayDeque<Block> queue = new ArrayDeque<>(List.of(start));
            Set<Long> seen = new HashSet<>(List.of(key(start)));
            int visits = 0, limit = Math.max(64, max * 8);
            while (!queue.isEmpty() && result.size() < max && visits++ < limit) {
                Block at = queue.poll();
                if (at.getType() != start.getType() || (byState && !at.getBlockData().equals(startData))
                    || !Objects.equals(BlockRef.of(at), startRef)) continue;
                Block out = at.getRelative(face);
                if (ctx.free().test(out)) result.add(out);
                for (int[] axis : axes) for (int sign = -1; sign <= 1; sign += 2) {
                    int x = at.getX() + axis[0] * sign, y = at.getY() + axis[1] * sign, z = at.getZ() + axis[2] * sign;
                    if (y < at.getWorld().getMinHeight() || y >= at.getWorld().getMaxHeight()
                        || !at.getWorld().isChunkLoaded(x >> 4, z >> 4) || !seen.add(key(x, y, z))) continue;
                    queue.add(at.getWorld().getBlockAt(x, y, z));
                }
            }
            return result;
        }

        private static int[][] axes(BlockFace face) {
            if (face.getModY() != 0) return new int[][]{{1, 0, 0}, {0, 0, 1}};
            if (face.getModX() != 0) return new int[][]{{0, 1, 0}, {0, 0, 1}};
            return new int[][]{{1, 0, 0}, {0, 1, 0}};
        }
        private static long key(Block b) { return key(b.getX(), b.getY(), b.getZ()); }
        private static long key(int x, int y, int z) { return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF); }
    }

    /** Continues in the direction of the clicked face for {@code length} blocks, ending at the first obstacle. */
    static final class Line implements WandMode {
        @Override public String id() { return "line"; }

        @Override public List<Block> plan(Context ctx) {
            List<Block> result = new ArrayList<>();
            for (int i = 1; i <= ctx.config().length(); i++) {
                Block next = ctx.clicked().getRelative(ctx.face(), i);
                if (!ctx.free().test(next)) break;
                result.add(next);
            }
            return result;
        }
    }

    /** A horizontal row across the viewing direction in the layer next to the clicked face; blocked cells are skipped. */
    static final class Row implements WandMode {
        @Override public String id() { return "row"; }

        @Override public List<Block> plan(Context ctx) {
            BlockFace facing = ctx.player().getFacing();
            int rightX = -facing.getModZ(), rightZ = facing.getModX();
            int length = ctx.config().length();
            int from = switch (ctx.config().rowAnchor()) {
                case "right" -> 0;
                case "left" -> -(length - 1);
                default -> -(length / 2);
            };
            List<Integer> offsets = new ArrayList<>();
            for (int i = 0; i < length; i++) offsets.add(from + i);
            offsets.sort(Comparator.comparingInt(Math::abs));
            Block base = ctx.clicked().getRelative(ctx.face());
            List<Block> result = new ArrayList<>();
            for (int offset : offsets) {
                int x = base.getX() + rightX * offset, z = base.getZ() + rightZ * offset;
                if (!base.getWorld().isChunkLoaded(x >> 4, z >> 4)) continue;
                Block cell = base.getWorld().getBlockAt(x, base.getY(), z);
                if (ctx.free().test(cell)) result.add(cell);
            }
            return result;
        }
    }
}
