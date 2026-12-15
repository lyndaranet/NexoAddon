package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.Magnet.MagnetListener;
import zone.vao.nexoAddon.items.storage.ItemStorage;
import zone.vao.nexoAddon.items.storage.ItemStorageMechanic;
import zone.vao.nexoAddon.items.storage.ItemStorageMechanic.Trigger;

/** Magnet-Toggle gegen item_storage auf demselben Item: Shift + Rechtsklick gehört dem Lager. */
class MagnetStorageToggleTest {

    private final Player player = mock(Player.class);
    private final ItemStack item = mock(ItemStack.class);

    private boolean opensStorage(final boolean sneaking, final Trigger trigger) {
        when(player.isSneaking()).thenReturn(sneaking);
        final ItemStorageMechanic storage = trigger == null ? null : mock(ItemStorageMechanic.class);
        if (storage != null) when(storage.openTrigger()).thenReturn(trigger);
        try (var storages = mockStatic(ItemStorage.class)) {
            storages.when(() -> ItemStorage.mechanicOf(item)).thenReturn(storage);
            return MagnetListener.opensStorageInstead(player, item);
        }
    }

    @Test void sneakClickOnShiftStorageItemOpensStorageAndDoesNotToggle() {
        assertEquals(true, opensStorage(true, Trigger.SHIFT_RIGHT_CLICK));
    }

    @Test void plainClickStillTogglesTheMagnet() {
        assertEquals(false, opensStorage(false, Trigger.SHIFT_RIGHT_CLICK));
    }

    @Test void itemsWithoutStorageOrWithPlainRightClickStorageKeepTheOldBehaviour() {
        assertEquals(false, opensStorage(true, null));
        assertEquals(false, opensStorage(true, Trigger.RIGHT_CLICK));
    }
}
