package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.util.Vector;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

/** Server-independent movement and conservative swept-volume planning. */
public final class MobPullPlanner {
    private MobPullPlanner() {}
    public static final double HARD_MAX_SPEED = 3;
    private static final double EPSILON = 1e-6;

    public record Plan(Vector velocity, Vector destination) {}
    public record Cell(int x, int y, int z) {}

    public static Optional<Plan> plan(Vector player, Vector mob, double range, double strength,
                                       double minDistance, double maxVelocity) {
        if (!finite(player) || !finite(mob) || !validSettings(range, strength, minDistance, maxVelocity)) {
            return Optional.empty();
        }
        Vector towards = player.clone().subtract(mob);
        double distance = towards.length();
        if (!Double.isFinite(distance) || distance > range || distance <= minDistance + EPSILON) return Optional.empty();
        double gap = distance - minDistance;
        Vector direction = towards.multiply(1 / distance);
        double speed = Math.min(Math.min(strength, maxVelocity), gap);
        if (speed <= EPSILON) return Optional.empty();
        return Optional.of(new Plan(direction.clone().multiply(speed), mob.clone().add(direction.multiply(gap))));
    }

    public static boolean validSettings(double range, double strength, double minDistance, double maxVelocity) {
        return Double.isFinite(range) && range > 0 && range <= 64
            && Double.isFinite(strength) && strength > 0
            && Double.isFinite(minDistance) && minDistance >= 0 && minDistance < range
            && Double.isFinite(maxVelocity) && maxVelocity > 0 && maxVelocity <= HARD_MAX_SPEED;
    }

    public static boolean finite(Vector value) {
        return value != null && Double.isFinite(value.getX()) && Double.isFinite(value.getY()) && Double.isFinite(value.getZ());
    }

    /** Quarter-block steps plus a quarter-block margin cover even briefly crossed block/plot boundaries. */
    public static Set<Cell> corridor(Vector from, Vector to, double width, double height) {
        if (!finite(from) || !finite(to) || !Double.isFinite(width) || !Double.isFinite(height)
            || width <= 0 || width > 16 || height <= 0 || height > 16) throw new IllegalArgumentException("Invalid mob volume");
        Vector delta = to.clone().subtract(from);
        double distance = delta.length();
        if (!Double.isFinite(distance) || distance > 65) throw new IllegalArgumentException("Invalid pull path");
        int steps = Math.max(1, (int) Math.ceil(distance * 4));
        Set<Cell> cells = new LinkedHashSet<>();
        double radius = width / 2 + .25;
        for (int i = 0; i <= steps; i++) {
            Vector point = from.clone().add(delta.clone().multiply((double) i / steps));
            for (int x = floor(point.getX() - radius); x <= floor(point.getX() + radius); x++) {
                for (int y = floor(point.getY() - .25); y <= floor(point.getY() + height + .25); y++) {
                    for (int z = floor(point.getZ() - radius); z <= floor(point.getZ() + radius); z++) {
                        cells.add(new Cell(x, y, z));
                        if (cells.size() > 32768) throw new IllegalArgumentException("Pull path too large");
                    }
                }
            }
        }
        return cells;
    }

    public static boolean reachesMinimum(Vector from, Vector to, Vector anchor, double minimum) {
        if (!finite(from) || !finite(to) || !finite(anchor)) return true;
        Vector segment = to.clone().subtract(from);
        double lengthSquared = segment.lengthSquared();
        double t = lengthSquared < EPSILON * EPSILON ? 0
            : Math.max(0, Math.min(1, anchor.clone().subtract(from).dot(segment) / lengthSquared));
        return from.clone().add(segment.multiply(t)).distanceSquared(anchor) <= minimum * minimum + EPSILON;
    }

    private static int floor(double coordinate) {
        if (Math.abs(coordinate) > 30000128) throw new IllegalArgumentException("Position outside world bounds");
        return (int) Math.floor(coordinate);
    }
}
