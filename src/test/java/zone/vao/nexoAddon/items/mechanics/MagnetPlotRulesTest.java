package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.MagnetPlotRules.Where;

class MagnetPlotRulesTest {

    /** Item an einer Position: Plot-Lage + Rechte des Spielers dort. */
    private record Drop(String name, Where where, boolean owner, boolean trusted) {}

    private static List<String> pulled(List<Drop> drops, boolean allowTrusted) {
        return drops.stream().filter(d -> MagnetPlotRules.mayPull(d.where(), d.owner(), d.trusted(), allowTrusted))
            .map(Drop::name).toList();
    }

    @Test
    void ownPlotDropIsPulledForeignPlotDropStays() {
        // Spieler steht auf eigenem Plot; Drop A auf dem eigenen, Drop B auf dem Nachbarplot im Radius
        List<Drop> drops = List.of(
            new Drop("own", Where.CLAIMED, true, false),
            new Drop("foreign", Where.CLAIMED, false, false));
        assertEquals(List.of("own"), pulled(drops, false));
        assertEquals(List.of("own"), pulled(drops, true));
    }

    @Test
    void visitorWithoutGrantPullsNothingFromClaimedPlot() {
        assertFalse(MagnetPlotRules.mayPull(Where.CLAIMED, false, false, true));
    }

    @Test
    void trustedPlayerNeedsTrustedPlotsFlag() {
        assertTrue(MagnetPlotRules.mayPull(Where.CLAIMED, false, true, true));
        assertFalse(MagnetPlotRules.mayPull(Where.CLAIMED, false, true, false));
    }

    @Test
    void ownerAlwaysAllowedAlsoOnMergedPlot() {
        // Merged: Owner-Flag kommt aus Plot#isOwner (alle verbundenen Plots) - die Regel bleibt gleich
        assertTrue(MagnetPlotRules.mayPull(Where.CLAIMED, true, false, false));
    }

    @Test
    void roadUnclaimedAndNonPlotWorldAreNobodysPlot() {
        for (Where where : List.of(Where.ROAD, Where.UNCLAIMED, Where.NOT_PLOT_WORLD)) {
            assertTrue(MagnetPlotRules.mayPull(where, false, false, false), where.name());
        }
    }
}
