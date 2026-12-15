package zone.vao.nexoAddon.items.storage;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.Predicate;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.storage.StorageRules.Click;

/** Every way of moving the storage item or smuggling one into a storage must be refused. */
class StorageRulesTest {

    private static final Predicate<String> IS_STORAGE = "storage"::equals;
    private static final Predicate<String> ACCEPTABLE = s -> !s.equals("storage") && !s.equals("bundle") && !s.equals("junk");

    private static boolean allowed(final boolean top, final ClickType type, final String current, final String cursor,
                                   final String hotbar, final String offhand) {
        return StorageRules.allowed(new Click<>(top, type, InventoryAction.PICKUP_ALL, current, cursor, hotbar, offhand),
            IS_STORAGE, ACCEPTABLE);
    }

    @Test
    void storageItemUnderTheCursorOrClickedIsNeverMoved() {
        for (final ClickType type : ClickType.values()) {
            assertFalse(allowed(false, type, "storage", null, null, null), type.name());
            assertFalse(allowed(true, type, "storage", null, null, null), type.name());
            assertFalse(allowed(false, type, "apple", "storage", null, null), type.name());
            assertFalse(allowed(true, type, "apple", "storage", null, null), type.name());
        }
    }

    @Test
    void numberKeyAndOffhandSwapProtectTheOtherItemToo() {
        assertFalse(allowed(false, ClickType.NUMBER_KEY, "apple", null, "storage", null));
        assertFalse(allowed(true, ClickType.NUMBER_KEY, "apple", null, "storage", null));
        assertFalse(allowed(false, ClickType.SWAP_OFFHAND, "apple", null, null, "storage"));
        assertFalse(allowed(true, ClickType.SWAP_OFFHAND, "apple", null, null, "storage"));
        // The hotbar item only matters for a number key press.
        assertTrue(allowed(false, ClickType.LEFT, "apple", null, "storage", null));
    }

    @Test
    void nothingUnacceptableEntersTheTopInventory() {
        assertFalse(allowed(true, ClickType.LEFT, "apple", "junk", null, null));
        assertFalse(allowed(true, ClickType.NUMBER_KEY, "apple", null, "junk", null));
        assertFalse(allowed(true, ClickType.SWAP_OFFHAND, "apple", null, null, "bundle"));
        assertTrue(allowed(true, ClickType.LEFT, "apple", "stone", null, null));
    }

    @Test
    void shiftClickFromTheOwnInventoryNeedsAnAcceptableStack() {
        assertFalse(allowed(false, ClickType.SHIFT_LEFT, "junk", null, null, null));
        assertFalse(allowed(false, ClickType.SHIFT_RIGHT, "bundle", null, null, null));
        assertTrue(allowed(false, ClickType.SHIFT_LEFT, "apple", null, null, null));
        assertTrue(allowed(true, ClickType.SHIFT_LEFT, "junk", null, null, null)); // taking items out is always fine
    }

    @Test
    void unknownActionsAreRefused() {
        assertFalse(StorageRules.allowed(new Click<String>(true, ClickType.LEFT, InventoryAction.UNKNOWN, "apple", null,
            null, null), IS_STORAGE, ACCEPTABLE));
    }

    @Test
    void dragRules() {
        assertFalse(StorageRules.dragAllowed("storage", false, IS_STORAGE, ACCEPTABLE));
        assertFalse(StorageRules.dragAllowed("storage", true, IS_STORAGE, ACCEPTABLE));
        assertFalse(StorageRules.dragAllowed("junk", true, IS_STORAGE, ACCEPTABLE));
        assertTrue(StorageRules.dragAllowed("junk", false, IS_STORAGE, ACCEPTABLE));
        assertTrue(StorageRules.dragAllowed("apple", true, IS_STORAGE, ACCEPTABLE));
    }
}
