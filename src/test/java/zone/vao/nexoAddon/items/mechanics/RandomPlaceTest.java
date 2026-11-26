package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class RandomPlaceTest {
    @Test
    void defaultsToHotbarPalette() {
        var mechanic = RandomPlaceMechanic.fromSection(new YamlConfiguration(), id -> true);
        assertEquals("hotbar", mechanic.palette().source());
        assertTrue(mechanic.orientPlayer());
        assertTrue(mechanic.blocks().accepts(zone.vao.nexoAddon.utils.placement.BlockRef.nexo("any")));
    }

    @Test
    void fixedPaletteNeedsEntriesAndValidWeights() {
        var missing = new YamlConfiguration();
        missing.set("palette.source", "fixed");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> RandomPlaceMechanic.fromSection(missing, id -> true)).getMessage().startsWith("palette.entries"));

        var badWeight = new YamlConfiguration();
        badWeight.set("palette.source", "fixed");
        badWeight.set("palette.entries", List.of(Map.of("block", "nexo:path", "weight", 0)));
        var error = assertThrows(IllegalArgumentException.class, () -> RandomPlaceMechanic.fromSection(badWeight, id -> true));
        assertTrue(error.getMessage().startsWith("palette.entries[0].weight"), error.getMessage());

        var ok = new YamlConfiguration();
        ok.set("palette.source", "fixed");
        ok.set("palette.entries", List.of(Map.of("block", "nexo:path", "weight", 3)));
        assertEquals(3, RandomPlaceMechanic.fromSection(ok, id -> true).palette().entries().get(0).weight());
    }

    @Test
    void sourceSpecificKeysAreRejectedOnOtherSources() {
        var yaml = new YamlConfiguration();
        yaml.set("palette.source", "hotbar");
        yaml.set("palette.row", 2);
        assertTrue(assertThrows(IllegalArgumentException.class, () -> RandomPlaceMechanic.fromSection(yaml, id -> true)).getMessage().startsWith("palette.row"));
    }
}
