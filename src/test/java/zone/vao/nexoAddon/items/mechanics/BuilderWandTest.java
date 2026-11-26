package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class BuilderWandTest {
    @Test
    void defaultsAndBounds() {
        var yaml = new YamlConfiguration();
        var wand = BuilderWandMechanic.fromSection(yaml, id -> true);
        assertEquals(java.util.List.of("surface"), wand.modes());
        assertEquals(16, wand.maxBlocks());
        assertEquals("shift_left_click", wand.switchTrigger());
        assertTrue(wand.preview());
        yaml.set("max_blocks", 500);
        var error = assertThrows(IllegalArgumentException.class, () -> BuilderWandMechanic.fromSection(yaml, id -> true));
        assertTrue(error.getMessage().startsWith("max_blocks"), error.getMessage());
    }

    @Test
    void rejectsUnknownModesKeysAndUsesPerWithoutUses() {
        var modes = new YamlConfiguration();
        modes.set("modes", java.util.List.of("surface", "teleport"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> BuilderWandMechanic.fromSection(modes, id -> true)).getMessage().startsWith("modes[1]"));
        var unknown = new YamlConfiguration();
        unknown.set("lenght", 4);
        assertThrows(IllegalArgumentException.class, () -> BuilderWandMechanic.fromSection(unknown, id -> true));
        var perBlock = new YamlConfiguration();
        perBlock.set("uses_per", "block");
        assertThrows(IllegalArgumentException.class, () -> BuilderWandMechanic.fromSection(perBlock, id -> true));
    }

    @Test
    void nexoBlocksInListsMustExist() {
        var yaml = new YamlConfiguration();
        yaml.set("blocks.allow", java.util.List.of("nexo:Missing"));
        var error = assertThrows(IllegalArgumentException.class, () -> BuilderWandMechanic.fromSection(yaml, id -> false));
        assertTrue(error.getMessage().startsWith("blocks.allow[0]"), error.getMessage());
    }
}
