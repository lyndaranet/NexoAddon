package zone.vao.nexoAddon.items.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class ItemStorageMechanicTest {

    private static ItemStorageMechanic parse(final String yaml) {
        return ItemStorageMechanic.fromSection(YamlConfiguration.loadConfiguration(new java.io.StringReader(yaml)), s -> null);
    }

    @Test
    void defaultsAreSafe() {
        final ItemStorageMechanic mechanic = parse("{}");
        assertEquals(27, mechanic.slots());
        assertEquals(ItemStorageMechanic.Trigger.RIGHT_CLICK, mechanic.openTrigger());
        assertNull(mechanic.filter());
        assertNull(mechanic.permission());
    }

    @Test
    void readsTriggerAndSlots() {
        final ItemStorageMechanic mechanic = parse("slots: 54\nopen_trigger: shift_right_click\npermission: x.y");
        assertEquals(54, mechanic.slots());
        assertEquals(ItemStorageMechanic.Trigger.SHIFT_RIGHT_CLICK, mechanic.openTrigger());
        assertEquals("x.y", mechanic.permission());
    }

    @Test
    void invalidValuesFailClosedWithThePath() {
        assertThrows(IllegalArgumentException.class, () -> parse("slots: 10"));
        assertThrows(IllegalArgumentException.class, () -> parse("slots: 63"));
        assertThrows(IllegalArgumentException.class, () -> parse("slots: lots"));
        assertThrows(IllegalArgumentException.class, () -> parse("open_trigger: left_click"));
    }

    @Test
    void aUsedUpStorageMayNeverDestroyItsContent() {
        assertThrows(IllegalArgumentException.class, () -> parse("uses:\n  max: 3\n  on_empty: destroy"));
        assertEquals(27, parse("uses:\n  max: 3\n  on_empty: keep").slots());
    }
}
