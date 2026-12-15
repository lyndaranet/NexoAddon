package zone.vao.nexoAddon.items.biomes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

class BiomePagingTest {

    @Test
    void pageMath() {
        assertEquals(1, BiomePaging.pages(0));
        assertEquals(1, BiomePaging.pages(45));
        assertEquals(2, BiomePaging.pages(46));
        assertEquals(0, BiomePaging.clamp(-3, 10));
        assertEquals(1, BiomePaging.clamp(9, 65));
    }

    @Test
    void slotsMapToEntriesOnlyInsideThePageAndTheList() {
        assertEquals(0, BiomePaging.entryAt(0, 0, 65));
        assertEquals(44, BiomePaging.entryAt(44, 0, 65));
        assertEquals(45, BiomePaging.entryAt(0, 1, 65));
        assertEquals(64, BiomePaging.entryAt(19, 1, 65));
        assertEquals(-1, BiomePaging.entryAt(20, 1, 65)); // empty place on the last page
        assertEquals(-1, BiomePaging.entryAt(BiomePaging.PREVIOUS_SLOT, 0, 65)); // control row
        assertEquals(-1, BiomePaging.entryAt(-1, 0, 65));
    }

    @Test
    void everyBiomeKeyGetsAnIconIncludingUnknownDatapackOnes() {
        assertEquals(Material.SAND, BiomeIcons.of("minecraft:desert"));
        assertEquals(Material.CHERRY_SAPLING, BiomeIcons.of("minecraft:cherry_grove"));
        assertEquals(Material.GRASS_BLOCK, BiomeIcons.of("mypack:something_new"));
    }
}
