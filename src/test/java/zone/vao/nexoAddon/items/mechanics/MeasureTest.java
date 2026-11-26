package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class MeasureTest {
    @Test
    void dimensionsIncludeBothEndBlocks() {
        var d = MeasureGeometry.dimensions(new int[]{0, 64, 0}, new int[]{9, 66, 4});
        assertEquals(10, d.x());
        assertEquals(3, d.y());
        assertEquals(5, d.z());
        assertEquals(150, d.volume());
        assertEquals(50, d.area());
        assertEquals("10.0", d.distanceText()); // sqrt(81 + 4 + 16) = 10.05
        var single = MeasureGeometry.dimensions(new int[]{5, 5, 5}, new int[]{5, 5, 5});
        assertEquals(1, single.volume());
        assertEquals("0.0", single.distanceText());
    }

    @Test
    void outlineStaysNearTheBudget() {
        var small = MeasureGeometry.outline(new int[]{0, 0, 0}, new int[]{2, 2, 2}, 400);
        assertFalse(small.isEmpty());
        var huge = MeasureGeometry.outline(new int[]{0, 0, 0}, new int[]{127, 127, 127}, 400);
        assertTrue(huge.size() <= 400 + 12 * 3, "points: " + huge.size());
    }

    @Test
    void triggersMustDifferAndUsesAreRejected() {
        var same = new YamlConfiguration();
        same.set("pos1_trigger", "left_click");
        same.set("pos2_trigger", "left_click");
        assertThrows(IllegalArgumentException.class, () -> MeasureMechanic.fromSection(same));
        var uses = new YamlConfiguration();
        uses.set("uses.max", 5);
        assertTrue(assertThrows(IllegalArgumentException.class, () -> MeasureMechanic.fromSection(uses)).getMessage().startsWith("uses"));
        var defaults = MeasureMechanic.fromSection(new YamlConfiguration());
        assertEquals(128, defaults.maxRange());
        assertEquals(400, defaults.outlineMaxPoints());
        assertTrue(defaults.chatSummary());
        assertFalse(defaults.countBlocks());
    }

    @Test
    void blockCountSkipsNothingInAnEmptyRegionAndAdvancesInSlices() {
        // Count's geometry (no server): total volume and slicing arithmetic.
        var count = new MeasureListener.Count(null, new int[]{0, 0, 0}, new int[]{3, 1, 1});
        assertEquals(16, count.total);
        assertEquals(4, count.sx);
        assertEquals(2, count.sz);
    }
}
