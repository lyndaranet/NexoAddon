package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class ItemSealTest {
    @Test
    void breakGuardLeavesConfiguredDurability() {
        assertEquals(5, BreakGuardSeal.limitDamage(100, 10, 5, 1));    // enough durability left: untouched
        assertEquals(89, BreakGuardSeal.limitDamage(100, 10, 200, 1)); // would break: 1 point stays
        assertEquals(0, BreakGuardSeal.limitDamage(100, 99, 1, 1));    // already at the floor: no damage at all
        assertEquals(87, BreakGuardSeal.limitDamage(100, 10, 90, 3));
    }

    @Test
    void loaderRejectsBadValuesWithPath() {
        var yaml = new YamlConfiguration();
        yaml.set("type", "break_guard");
        yaml.set("targets.allow", java.util.List.of("tools", "NOT_A_MATERIAL"));
        var error = assertThrows(IllegalArgumentException.class, () -> ItemSealMechanic.fromSection(yaml, id -> true));
        assertTrue(error.getMessage().startsWith("targets.allow[1]"), error.getMessage());

        var wrongKey = new YamlConfiguration();
        wrongKey.set("type", "soulbound");
        wrongKey.set("leave_durability", 2);
        assertThrows(IllegalArgumentException.class, () -> ItemSealMechanic.fromSection(wrongKey, id -> true));
    }

    @Test
    void nexoTargetsMustExist() {
        var yaml = new YamlConfiguration();
        yaml.set("type", "soulbound");
        yaml.set("targets.deny", java.util.List.of("nexo:Missing"));
        assertThrows(IllegalArgumentException.class, () -> ItemSealMechanic.fromSection(yaml, id -> false));
        assertDoesNotThrow(() -> ItemSealMechanic.fromSection(yaml, id -> true));
    }
}
