package zone.vao.nexoAddon.items.storage;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.StringReader;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;

/** An item id that exists twice (split stack, creative clone) must never be written to or inserted into. */
class ItemStorageUniquenessTest {

    // Location holds its world weakly: keep a strong reference for the whole run.
    private static final World WORLD = mock(World.class);

    private static ItemStack pouch(final UUID id) {
        final ItemStack item = mock(ItemStack.class);
        final ItemMeta meta = mock(ItemMeta.class);
        final PersistentDataContainer pdc = mock(PersistentDataContainer.class);
        when(pdc.get(any(NamespacedKey.class), any(PersistentDataType.class)))
            .thenAnswer(call -> call.<NamespacedKey>getArgument(0).getKey().equals("unique_id") ? id.toString() : null);
        when(meta.getPersistentDataContainer()).thenReturn(pdc);
        when(item.getItemMeta()).thenReturn(meta);
        when(item.hasItemMeta()).thenReturn(true);
        when(item.getType()).thenReturn(Material.LEATHER);
        when(item.getAmount()).thenReturn(1);
        return item;
    }

    private boolean available(final ItemStack... inventory) {
        final NexoAddon plugin = mock(NexoAddon.class);
        when(plugin.getName()).thenReturn("NexoAddon");
        when(plugin.namespace()).thenReturn("nexoaddon");
        final Mechanics mechanics = mock(Mechanics.class);
        final ItemStorageMechanic mechanic = ItemStorageMechanic.fromSection(
            YamlConfiguration.loadConfiguration(new StringReader("{}")), s -> null);
        when(mechanics.getItemStorageMechanic()).thenReturn(mechanic);
        when(plugin.getMechanics()).thenReturn(Map.of("pouch", mechanics));
        final Player player = mock(Player.class);
        final PlayerInventory contents = mock(PlayerInventory.class);
        when(contents.getContents()).thenReturn(inventory);
        when(player.getInventory()).thenReturn(contents);
        when(player.getItemOnCursor()).thenReturn(mock(ItemStack.class));
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getLocation()).thenReturn(new Location(WORLD, 0, 64, 0));
        ItemStorage.ids = stack -> "pouch";
        try (var bukkit = mockStatic(Bukkit.class); var nexo = mockStatic(NexoAddon.class)) {
            nexo.when(NexoAddon::getInstance).thenReturn(plugin);
            bukkit.when(() -> Bukkit.createInventory(any(), anyInt(), any(net.kyori.adventure.text.Component.class)))
                .thenReturn(mock(Inventory.class));
            return new ItemStorage((p, task) -> { }).targets(player).available();
        }
    }

    @Test
    void aSingleItemIsACandidate() {
        assertTrue(available(pouch(UUID.randomUUID())));
    }

    @Test
    void twoItemsWithTheSameIdAreBothRefused() {
        final UUID id = UUID.randomUUID();
        assertFalse(available(pouch(id), pouch(id)));
    }

    @Test
    void aDuplicateDoesNotHideAnotherUniqueItem() {
        final UUID id = UUID.randomUUID();
        assertTrue(available(pouch(id), pouch(id), pouch(UUID.randomUUID())));
    }
}
