package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class TemporaryBlocksMechanicTest {
    private YamlConfiguration config() {
        var yaml = new YamlConfiguration();
        yaml.set("mode", "replace");
        yaml.set("material", "ICE");
        yaml.set("replace_materials", List.of("WATER"));
        return yaml;
    }
    private TemporaryBlocksMechanic parse(YamlConfiguration yaml) {
        return TemporaryBlocksMechanic.fromSection(yaml, Set.of(Material.ICE, Material.SLIME_BLOCK)::contains,
            Set.of(Material.WATER, Material.STONE)::contains);
    }
    @Test void platformReusesHorizontalNearestFirstGeometryWithoutDuplicates() {
        var mechanic = parse(config());
        var offsets = mechanic.offsets(BlockFace.EAST);
        assertEquals(9, offsets.size());
        assertArrayEquals(new int[]{0, 0, 0}, offsets.getFirst());
        assertTrue(offsets.stream().allMatch(p -> p[1] == 0 && Math.abs(p[0]) <= 1 && Math.abs(p[2]) <= 1));
        assertEquals(9, offsets.stream().map(Arrays::toString).collect(Collectors.toSet()).size());
    }
    @Test void lineFollowsPlayersHorizontalFacingAndCountsOriginInSize() {
        var yaml = config();
        yaml.set("shape", "line");
        yaml.set("size", 4);
        var offsets = parse(yaml).offsets(BlockFace.EAST);
        assertEquals(4, offsets.size());
        for (int i = 0; i < 4; i++) assertArrayEquals(new int[]{i, 0, 0}, offsets.get(i));
        assertArrayEquals(new int[]{0, 0, -3}, parse(yaml).offsets(BlockFace.NORTH).getLast());
    }
    @Test void invalidMaterialCombinationsShapesAndLimitsAreRejected() {
        record Invalid(String key, Object value) {}
        for (Invalid invalid : List.of(new Invalid("mode", "typo"), new Invalid("material", "CHEST"),
            new Invalid("material", "nexo:chair"), new Invalid("replace_materials", List.of("OAK_DOOR")),
            new Invalid("replace_materials", List.of()), new Invalid("replace_materials", "WATER"),
            new Invalid("shape", "cube"), new Invalid("size", 2), new Invalid("size", 17),
            new Invalid("size", -1), new Invalid("block_limit", 0), new Invalid("block_limit", 257),
            new Invalid("duration", 0), new Invalid("duration", 86401), new Invalid("cooldown", -1),
            new Invalid("duration", 1.5), new Invalid("duration", "10s"), new Invalid("cooldown", Double.NaN))) {
            var yaml = config();
            yaml.set(invalid.key(), invalid.value());
            assertThrows(IllegalArgumentException.class, () -> parse(yaml), invalid.toString());
        }
        var yaml = config();
        yaml.set("mode", "place");
        assertThrows(IllegalArgumentException.class, () -> parse(yaml));
    }
    @Test void limitsAndBothShippedConfigurationsUseTheActualSchema() throws Exception {
        try (var reader = new InputStreamReader(getClass().getResourceAsStream("/examples/TEMPORARY_BLOCKS_CONFIG_EXAMPLE.yml"),
            StandardCharsets.UTF_8)) {
            var yaml = YamlConfiguration.loadConfiguration(reader);
            assertEquals(2, yaml.getKeys(false).size());
            for (String id : yaml.getKeys(false)) {
                var section = yaml.getConfigurationSection(id + ".Mechanics.temporary_blocks");
                var mechanic = TemporaryBlocksMechanic.fromSection(section,
                    Set.of(Material.ICE, Material.SLIME_BLOCK)::contains, Set.of(Material.WATER)::contains);
                assertTrue(mechanic.limits().hasUses());
                assertEquals(50, mechanic.limits().uses().max());
                assertTrue(mechanic.durationSeconds() > mechanic.cooldownSeconds());
            }
        }
    }
}
