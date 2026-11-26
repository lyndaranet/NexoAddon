package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

class MobPullPlannerTest {
    private static final Vector PLAYER = new Vector(0, 64, 0);

    @Test void respectsMaximumRangeIncludingExactBoundary() {
        assertTrue(MobPullPlanner.plan(PLAYER, new Vector(0, 64, 16), 16, 1, 2, 2).isPresent());
        assertTrue(MobPullPlanner.plan(PLAYER, new Vector(0, 64, 16.001), 16, 1, 2, 2).isEmpty());
    }
    @Test void refusesCoincidentOrTooCloseTargets() {
        for (double distance : new double[]{0, .01, 1.999, 2}) {
            assertTrue(MobPullPlanner.plan(PLAYER, new Vector(0, 64, distance), 16, 1, 2, 2).isEmpty());
        }
        assertTrue(MobPullPlanner.plan(PLAYER, PLAYER, 16, 1, 0, 2).isEmpty());
    }
    @Test void clampsVelocityAndStopsDestinationAtMinimum() {
        var plan = MobPullPlanner.plan(PLAYER, new Vector(0, 64, 8), 16, 10000, 2, 1.5).orElseThrow();
        assertEquals(1.5, plan.velocity().length(), 1e-9);
        assertEquals(new Vector(0, 0, -1.5), plan.velocity());
        assertEquals(new Vector(0, 64, 2), plan.destination());
    }
    @Test void nearTargetCannotReceiveImpulseBeyondRemainingGap() {
        var plan = MobPullPlanner.plan(PLAYER, new Vector(0, 64, 2.01), 16, 100, 2, 3).orElseThrow();
        assertEquals(.01, plan.velocity().length(), 1e-9);
        assertTrue(MobPullPlanner.finite(plan.velocity()));
    }
    @Test void diagonalAndVerticalDirectionsRemainFiniteAndBounded() {
        Vector mob = new Vector(3, 68, 5);
        var plan = MobPullPlanner.plan(PLAYER, mob, 16, 5, 2, 2).orElseThrow();
        assertEquals(2, plan.velocity().length(), 1e-9);
        assertEquals(2, plan.destination().distance(PLAYER), 1e-9);
        assertTrue(plan.velocity().dot(PLAYER.clone().subtract(mob)) > 0);
        assertTrue(MobPullPlanner.finite(plan.velocity()));
        assertEquals(new Vector(3, 68, 5), mob, "Never mutate input vectors");
    }
    @Test void refusesNonFiniteInputAndUnsafeSettings() {
        assertTrue(MobPullPlanner.plan(PLAYER, new Vector(Double.NaN, 64, 1), 16, 1, 2, 2).isEmpty());
        assertTrue(MobPullPlanner.plan(PLAYER, new Vector(Double.POSITIVE_INFINITY, 64, 1), 16, 1, 2, 2).isEmpty());
        for (double speed : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY, 3.1}) {
            assertFalse(MobPullPlanner.validSettings(16, 1, 2, speed));
        }
        assertFalse(MobPullPlanner.validSettings(65, 1, 2, 2));
        assertFalse(MobPullPlanner.validSettings(16, Double.NaN, 2, 2));
        assertFalse(MobPullPlanner.validSettings(16, 1, 16, 2));
    }
    @Test void corridorCoversSourceDestinationAndIntermediateForeignPlotCells() {
        var cells = MobPullPlanner.corridor(new Vector(.5, 64, .5), new Vector(8.5, 64, .5), .6, 1.8);
        for (int x = 0; x <= 8; x++) assertTrue(cells.contains(new MobPullPlanner.Cell(x, 64, 0)));
        assertTrue(cells.stream().anyMatch(c -> c.x() == 4), "A one-block foreign plot strip cannot be skipped");
    }
    @Test void corridorIncludesMobWidthAndNegativeCoordinateBoundary() {
        var cells = MobPullPlanner.corridor(new Vector(-.01, 64, 0), new Vector(.01, 64, 4), 2, 2);
        assertTrue(cells.contains(new MobPullPlanner.Cell(-2, 64, 0)));
        assertTrue(cells.contains(new MobPullPlanner.Cell(1, 64, 4)));
    }
    @Test void residualMovementCannotJumpAcrossMinimumDistanceSphere() {
        assertTrue(MobPullPlanner.reachesMinimum(new Vector(0, 64, 4), new Vector(0, 64, -4), PLAYER, 2));
        assertFalse(MobPullPlanner.reachesMinimum(new Vector(0, 64, 8), new Vector(0, 64, 6), PLAYER, 2));
    }
    @Test void invalidOrExcessiveCorridorsFailClosed() {
        assertThrows(IllegalArgumentException.class, () -> MobPullPlanner.corridor(PLAYER, new Vector(100, 64, 0), 1, 2));
        assertThrows(IllegalArgumentException.class, () -> MobPullPlanner.corridor(PLAYER, PLAYER, Double.NaN, 2));
        assertThrows(IllegalArgumentException.class, () -> MobPullPlanner.corridor(PLAYER, PLAYER, 17, 2));
    }
}
