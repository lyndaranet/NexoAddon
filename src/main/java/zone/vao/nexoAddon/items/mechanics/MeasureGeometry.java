package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Pure maths of the measuring wand: box dimensions between two block positions and the point set of its outline. */
final class MeasureGeometry {
    private MeasureGeometry() {}

    /** Edge lengths including both end blocks, volume, floor area (x * z) and the distance between the block centres. */
    record Dimensions(int x, int y, int z, long volume, long area, double distance) {
        String distanceText() { return String.format(Locale.ROOT, "%.1f", distance); }
        int longestEdge() { return Math.max(x, Math.max(y, z)); }
    }

    static Dimensions dimensions(int[] a, int[] b) {
        int x = Math.abs(a[0] - b[0]) + 1, y = Math.abs(a[1] - b[1]) + 1, z = Math.abs(a[2] - b[2]) + 1;
        double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return new Dimensions(x, y, z, (long) x * y * z, (long) x * z, Math.sqrt(dx * dx + dy * dy + dz * dz));
    }

    /** Points (x, y, z doubles) along the 12 edges of the box around both blocks, at most about {@code budget} of them. */
    static List<double[]> outline(int[] a, int[] b, int budget) {
        double minX = Math.min(a[0], b[0]), minY = Math.min(a[1], b[1]), minZ = Math.min(a[2], b[2]);
        double maxX = Math.max(a[0], b[0]) + 1, maxY = Math.max(a[1], b[1]) + 1, maxZ = Math.max(a[2], b[2]) + 1;
        double total = 4 * ((maxX - minX) + (maxY - minY) + (maxZ - minZ));
        double step = Math.max(0.5, total / Math.max(12, budget - 12)); // wider spacing for big boxes keeps the budget
        List<double[]> points = new ArrayList<>();
        double[] xs = {minX, maxX}, ys = {minY, maxY}, zs = {minZ, maxZ};
        for (double y : ys) for (double z : zs) line(points, minX, y, z, maxX, y, z, step);   // edges along x
        for (double x : xs) for (double z : zs) line(points, x, minY, z, x, maxY, z, step);   // edges along y
        for (double x : xs) for (double y : ys) line(points, x, y, minZ, x, y, maxZ, step);   // edges along z
        return points;
    }

    private static void line(List<double[]> points, double x1, double y1, double z1, double x2, double y2, double z2, double step) {
        double length = Math.abs(x2 - x1) + Math.abs(y2 - y1) + Math.abs(z2 - z1);
        int segments = Math.max(1, (int) Math.ceil(length / step));
        for (int i = 0; i <= segments; i++) {
            double t = (double) i / segments;
            points.add(new double[]{x1 + (x2 - x1) * t, y1 + (y2 - y1) * t, z1 + (z2 - z1) * t});
        }
    }
}
