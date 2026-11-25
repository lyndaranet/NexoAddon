package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Pure geometry of {@code area_plant}: grid offsets, centre first, then by distance; only every n-th cell with spacing n. */
final class AreaPlantPlanner {
    private AreaPlantPlanner() {}

    static List<int[]> offsets(int radius, int spacing) {
        List<int[]> result = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++)
            if (x % spacing == 0 && z % spacing == 0) result.add(new int[]{x, z});
        result.sort(Comparator.<int[]>comparingInt(p -> p[0] * p[0] + p[1] * p[1]).thenComparingInt(p -> p[0]).thenComparingInt(p -> p[1]));
        return result;
    }

    /** Vertical search order inside the height tolerance: same level first, then up and down alternately. */
    static List<Integer> levels(int tolerance) {
        List<Integer> result = new ArrayList<>(List.of(0));
        for (int i = 1; i <= tolerance; i++) { result.add(i); result.add(-i); }
        return result;
    }
}
