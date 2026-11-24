package zone.vao.nexoAddon.utils.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class SpecialSpongeOwnershipTest {
    @Test void conflictingRightClickConsumersAreRejected() {
        for (String other : List.of("infinite", "infinite_bucket", "infinite_fluid_bucket", "temporary_blocks",
            "block_state", "block_transform", "area_harvest", "harvesting", "growth", "consumable",
            "inventory_transform", "container_sort", "mob_capture")) {
            var item = new YamlConfiguration(); item.createSection("Mechanics.special_sponge");
            item.createSection("Mechanics." + other);
            assertThrows(IllegalArgumentException.class, () -> BlockLoaders.validateSpongeOwnership(item), other);
        }
    }
    @Test void standaloneSpongeAndPassiveEquipmentCanCoexist() {
        var item = new YamlConfiguration(); item.createSection("Mechanics.special_sponge");
        item.createSection("Mechanics.lava_walk"); item.createSection("Mechanics.passive_effect");
        assertDoesNotThrow(() -> BlockLoaders.validateSpongeOwnership(item));
    }
}
