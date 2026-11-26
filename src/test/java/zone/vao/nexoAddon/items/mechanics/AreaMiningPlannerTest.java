package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.junit.jupiter.api.Test;

class AreaMiningPlannerTest {

    private static final Function<String, Material> RESOLVER = raw -> {
        try {
            return Material.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    };

    private static Set<String> asSet(List<int[]> offsets) {
        Set<String> set = new HashSet<>();
        for (int[] o : offsets) {
            set.add(o[0] + "," + o[1] + "," + o[2]);
        }
        return set;
    }

    // ---------------------------------------------------------------- Start der Flächenaktion

    @Test
    void cancelledMainBreakNeverStartsAreaAction() {
        assertFalse(AreaMiningPlanner.shouldStart(true, false));
    }

    @Test
    void successfulMainBreakStartsAreaActionEvenWithoutDrops() {
        // isDropItems() fließt bewusst nicht in die Entscheidung ein
        assertTrue(AreaMiningPlanner.shouldStart(false, false));
    }

    @Test
    void ownExtraBreaksDoNotRetrigger() {
        assertFalse(AreaMiningPlanner.shouldStart(false, true));
    }

    @Test
    void delayedStartNeedsRemovedMainBlockOnlineAndSameTool() {
        assertTrue(AreaMiningPlanner.shouldRunDelayed(true, true, "hammer", "hammer"));
        // Hauptblock noch da (Entfernung gescheitert) -> nichts
        assertFalse(AreaMiningPlanner.shouldRunDelayed(false, true, "hammer", "hammer"));
        // Werkzeug beim Hauptabbau zerbrochen (Slot leer) oder getauscht -> nichts
        assertFalse(AreaMiningPlanner.shouldRunDelayed(true, true, "hammer", null));
        assertFalse(AreaMiningPlanner.shouldRunDelayed(true, true, "hammer", "other"));
        assertFalse(AreaMiningPlanner.shouldRunDelayed(true, false, "hammer", "hammer"));
        assertFalse(AreaMiningPlanner.shouldRunDelayed(true, true, null, null));
    }

    @Test
    void handlerRunsAtMonitorAndSkipsCancelledEvents() throws Exception {
        // Späte Abbrüche (HIGH/HIGHEST) müssen vor der Flächenaktion entschieden sein
        var method = AreaMiningMechanic.AreaMiningMechanicListener.class.getMethod("onBreak", BlockBreakEvent.class);
        EventHandler handler = method.getAnnotation(EventHandler.class);
        assertEquals(EventPriority.MONITOR, handler.priority());
        assertTrue(handler.ignoreCancelled());
    }

    // ---------------------------------------------------------------- Materialfilter

    @Test
    void allowlistRestrictsAndDenylistWins() {
        Set<Material> allowed = Set.of(Material.STONE, Material.OBSIDIAN);
        Set<Material> denied = Set.of(Material.OBSIDIAN);
        assertTrue(AreaMiningPlanner.acceptsMaterial(Material.STONE, allowed, denied));
        assertFalse(AreaMiningPlanner.acceptsMaterial(Material.DIRT, allowed, denied));
        assertFalse(AreaMiningPlanner.acceptsMaterial(Material.OBSIDIAN, allowed, denied));
    }

    @Test
    void withoutFiltersEverythingPassesLikeBefore() {
        assertTrue(AreaMiningPlanner.acceptsMaterial(Material.DIRT, null, null));
        assertFalse(AreaMiningPlanner.acceptsMaterial(Material.BEDROCK, null, Set.of(Material.BEDROCK)));
    }

    @Test
    void parseMaterialsRejectsUnknownEmptyAndWrongType() {
        assertEquals(Set.of(Material.STONE, Material.DEEPSLATE),
            AreaMiningPlanner.parseMaterials(List.of("stone", "DEEPSLATE"), RESOLVER));
        assertThrows(IllegalArgumentException.class,
            () -> AreaMiningPlanner.parseMaterials(List.of("STONE", "NOPE"), RESOLVER));
        assertThrows(IllegalArgumentException.class, () -> AreaMiningPlanner.parseMaterials(List.of(), RESOLVER));
        assertThrows(IllegalArgumentException.class, () -> AreaMiningPlanner.parseMaterials("STONE", RESOLVER));
        assertThrows(IllegalArgumentException.class, () -> AreaMiningPlanner.parseMaterials(null, RESOLVER));
    }

    // ---------------------------------------------------------------- Orientierung

    @Test
    void squareAreaOnSideFaceSpansHeightAndSidewaysAndGoesInward() {
        // Treffer an der Südseite (Block liegt nördlich der Blickrichtung des Spielers): Tiefe entlang -Z... = NORTH
        Set<String> area = asSet(AreaMiningPlanner.areaOffsets(BlockFace.SOUTH, BlockFace.NORTH, 1, 1, 1, true));
        assertEquals(8, area.size()); // 3x3 ohne Hauptblock
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                if (x != 0 || y != 0) {
                    assertTrue(area.contains(x + "," + y + ",0"), x + "," + y);
                }
            }
        }
    }

    @Test
    void depthRunsOppositeTheHitFace() {
        Set<String> area = asSet(AreaMiningPlanner.areaOffsets(BlockFace.SOUTH, BlockFace.NORTH, 0, 0, 3, true));
        assertEquals(Set.of("0,0,-1", "0,0,-2"), area); // SOUTH-Treffer -> hinein = NORTH = -Z
        Set<String> top = asSet(AreaMiningPlanner.areaOffsets(BlockFace.UP, BlockFace.NORTH, 0, 0, 3, true));
        assertEquals(Set.of("0,-1,0", "0,-2,0"), top);
    }

    @Test
    void rectangularAreaIsOrientedWithTheMiningDirection() {
        // 5 breit x 1 hoch (radius_width 2, radius_height 0), Treffer an Ost/West-Seite -> Breite auf Z
        Set<String> eastWest = asSet(AreaMiningPlanner.areaOffsets(BlockFace.EAST, BlockFace.WEST, 2, 0, 1, true));
        assertEquals(Set.of("0,0,-2", "0,0,-1", "0,0,1", "0,0,2"), eastWest);
        // gleiche Fläche an Nord/Süd-Seite -> Breite auf X
        Set<String> northSouth = asSet(AreaMiningPlanner.areaOffsets(BlockFace.NORTH, BlockFace.SOUTH, 2, 0, 1, true));
        assertEquals(Set.of("-2,0,0", "-1,0,0", "1,0,0", "2,0,0"), northSouth);
    }

    @Test
    void heightFollowsWorldYOnSidesAndPlayerFacingOnTopOrBottom() {
        // 1 breit x 3 hoch an der Seite: senkrecht
        assertEquals(Set.of("0,-1,0", "0,1,0"),
            asSet(AreaMiningPlanner.areaOffsets(BlockFace.NORTH, BlockFace.SOUTH, 0, 1, 1, true)));
        // von oben, Spieler schaut nach Norden: Höhe entlang Z (Blickrichtung), Breite entlang X
        assertEquals(Set.of("0,0,-1", "0,0,1"),
            asSet(AreaMiningPlanner.areaOffsets(BlockFace.UP, BlockFace.NORTH, 0, 1, 1, true)));
        // Spieler schaut nach Osten: Höhe entlang X
        assertEquals(Set.of("-1,0,0", "1,0,0"),
            asSet(AreaMiningPlanner.areaOffsets(BlockFace.UP, BlockFace.EAST, 0, 1, 1, true)));
    }

    @Test
    void withoutLimitTheLegacyCubeOrderIsKeptExactly() {
        // Vorher: Y-Treffer -> (u, d*dirY, v); X-Treffer -> (d*dirX, u, v); Z-Treffer -> (u, v, d*dirZ);
        // Schleifen u außen, v, Tiefe innen. Die Reihenfolge entscheidet, was bei zerbrechendem Werkzeug übrig bleibt.
        for (BlockFace face : new BlockFace[]{BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
            BlockFace.EAST, BlockFace.WEST}) {
            for (BlockFace facing : new BlockFace[]{BlockFace.NORTH, BlockFace.EAST}) {
                List<String> expected = new ArrayList<>();
                BlockFace in = face.getOppositeFace();
                for (int u = -2; u <= 2; u++) {
                    for (int v = -2; v <= 2; v++) {
                        for (int d = 0; d < 3; d++) {
                            String pos;
                            if (in.getModY() != 0) pos = u + "," + in.getModY() * d + "," + v;
                            else if (in.getModX() != 0) pos = in.getModX() * d + "," + u + "," + v;
                            else pos = u + "," + v + "," + in.getModZ() * d;
                            if (!pos.equals("0,0,0")) expected.add(pos);
                        }
                    }
                }
                List<String> actual = new ArrayList<>();
                for (int[] o : AreaMiningPlanner.areaOffsets(face, facing, 2, 2, 3, false)) {
                    actual.add(o[0] + "," + o[1] + "," + o[2]);
                }
                assertEquals(expected, actual, face + "/" + facing);
            }
        }
    }

    @Test
    void offsetsAreOrderedNearestFirst() {
        List<int[]> offsets = AreaMiningPlanner.areaOffsets(BlockFace.NORTH, BlockFace.SOUTH, 2, 2, 2, true);
        int last = 0;
        for (int[] o : offsets) {
            int dist = o[0] * o[0] + o[1] * o[1] + o[2] * o[2];
            assertTrue(dist >= last);
            last = dist;
        }
    }

    // ---------------------------------------------------------------- Abbaulimit

    @Test
    void limitCountsOnlySuccessfulBreaks() {
        List<Integer> broken = new ArrayList<>();
        // 1 und 3 scheitern (z. B. Schutz/Event abgebrochen) -> sie zählen nicht zum Limit
        int count = AreaMiningPlanner.breakUpTo(List.of(1, 2, 3, 4, 5, 6), 2, () -> true, n -> {
            if (n == 1 || n == 3) return false;
            broken.add(n);
            return true;
        });
        assertEquals(2, count);
        assertEquals(List.of(2, 4), broken);
    }

    @Test
    void zeroLimitMeansUnlimited() {
        assertEquals(5, AreaMiningPlanner.breakUpTo(List.of(1, 2, 3, 4, 5), 0, () -> true, n -> true));
    }

    @Test
    void stopsWhenToolIsGone() {
        List<Integer> attempted = new ArrayList<>();
        boolean[] toolAlive = {true};
        int count = AreaMiningPlanner.breakUpTo(List.of(1, 2, 3, 4), 0, () -> toolAlive[0], n -> {
            attempted.add(n);
            if (n == 2) toolAlive[0] = false; // Werkzeug zerbricht beim zweiten Block
            return true;
        });
        assertEquals(2, count);
        assertEquals(List.of(1, 2), attempted);
    }
}
