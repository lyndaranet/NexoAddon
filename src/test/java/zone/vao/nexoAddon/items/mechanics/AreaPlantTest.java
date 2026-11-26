package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.utils.placement.BlockRef;

class AreaPlantTest {
    @Test
    void offsetsStartInTheCentreAndHonourSpacing() {
        var all = AreaPlantPlanner.offsets(1, 1);
        assertEquals(9, all.size());
        assertArrayEquals(new int[]{0, 0}, all.get(0));
        var spaced = AreaPlantPlanner.offsets(2, 2);
        assertEquals(9, spaced.size()); // -2, 0, 2 on both axes
        assertArrayEquals(new int[]{0, 0}, spaced.get(0));
        assertEquals(List.of(0, 1, -1, 2, -2), AreaPlantPlanner.levels(2));
    }

    @Test
    void defaultTableHasCropsAndSaplings() {
        var table = AreaPlantMechanic.defaultPlants();
        var wheat = table.get(BlockRef.vanilla(Material.WHEAT_SEEDS));
        assertEquals(Material.WHEAT, wheat.plant());
        assertEquals(java.util.Set.of(Material.FARMLAND), wheat.soils());
        assertEquals(java.util.Set.of(Material.SOUL_SAND), table.get(BlockRef.vanilla(Material.NETHER_WART)).soils());
        assertTrue(table.get(BlockRef.vanilla(Material.OAK_SAPLING)).soils().contains(Material.MOSS_BLOCK));
    }

    @Test
    void plantsOnlyGroupsAndBounds() {
        var yaml = new YamlConfiguration();
        yaml.set("plants_only", List.of("saplings"));
        var saplings = AreaPlantMechanic.fromSection(yaml, id -> true);
        assertTrue(saplings.plants().values().stream().allMatch(e -> e.plant().name().endsWith("_SAPLING")));
        var bad = new YamlConfiguration();
        bad.set("radius", 5);
        assertTrue(assertThrows(IllegalArgumentException.class, () -> AreaPlantMechanic.fromSection(bad, id -> true)).getMessage().startsWith("radius"));
        var perPlant = new YamlConfiguration();
        perPlant.set("uses_per", "plant");
        assertThrows(IllegalArgumentException.class, () -> AreaPlantMechanic.fromSection(perPlant, id -> true));
    }

    @Test
    void nexoSeedEntryNeedsAKnownItem() {
        var yaml = new YamlConfiguration();
        yaml.set("plants.nexo:magic_seed.plant", "CARROTS");
        var error = assertThrows(IllegalArgumentException.class, () -> AreaPlantMechanic.fromSection(yaml, id -> false));
        assertTrue(error.getMessage().startsWith("plants.nexo:magic_seed"), error.getMessage());
    }
}
