package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.PluginManager;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.mechanics.Magnet.Collect;
import zone.vao.nexoAddon.items.storage.ItemStorage;

class MagnetCollectTest {

    private static final Vector PULL = new Vector(.3, 0, 0);

    private final World world = mock(World.class);
    private final Player player = mock(Player.class);
    private final PlayerInventory inventory = mock(PlayerInventory.class);
    private final Item item = mock(Item.class);
    private final ItemStack stack = mock(ItemStack.class);

    private void arrange() {
        when(world.getName()).thenReturn("world");
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getWorld()).thenReturn(world);
        final Location destination = new Location(world, 4, 64, 0);
        when(player.getLocation()).thenReturn(destination);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getContents()).thenReturn(new ItemStack[0]);
        when(item.getType()).thenReturn(EntityType.ITEM);
        when(item.isValid()).thenReturn(true);
        when(item.getLocation()).thenReturn(new Location(world, 0, 64, 0));
        when(item.getItemStack()).thenReturn(stack);
        when(stack.getAmount()).thenReturn(5);
        when(world.getNearbyEntities(destination, 5, 5, 5)).thenReturn(List.of(item));
    }

    private void pull(final Collect collect) throws Exception {
        final NexoAddon plugin = mock(NexoAddon.class);
        when(plugin.getName()).thenReturn("NexoAddon");
        when(plugin.namespace()).thenReturn("nexoaddon");
        when(plugin.getItemStorage()).thenReturn(new ItemStorage((p, task) -> { }));
        final PluginManager plugins = mock(PluginManager.class);
        final var method = Magnet.MagnetListener.class.getDeclaredMethod("pullItemsToPlayer", Player.class, Magnet.class);
        method.setAccessible(true);
        try (var bukkit = mockStatic(Bukkit.class); var nexo = mockStatic(NexoAddon.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            nexo.when(NexoAddon::getInstance).thenReturn(plugin);
            method.invoke(null, player, new Magnet(true, 5, .3, "", 0, "", 0, 0, "", "", false, true, false, null, true,
                false, WorldFilter.NONE, collect));
        }
    }

    @Test
    void pullKeepsTheOldBehaviour() throws Exception {
        arrange();
        pull(Collect.PULL);
        verify(item).setVelocity(PULL);
        verify(item, never()).remove();
    }

    @Test
    void directPutsTheItemIntoTheInventoryAndRemovesTheEntity() throws Exception {
        arrange();
        when(inventory.addItem(any(ItemStack.class))).thenReturn(new HashMap<>());
        pull(Collect.DIRECT);
        verify(item).remove();
        verify(item, never()).setVelocity(PULL);
    }

    @Test
    void directKeepsWhatDoesNotFitOnTheGroundAndDoesNotPullIt() throws Exception {
        arrange();
        final ItemStack rest = mock(ItemStack.class);
        when(rest.getAmount()).thenReturn(2);
        when(inventory.addItem(any(ItemStack.class))).thenReturn(new HashMap<>(java.util.Map.of(0, rest)));
        pull(Collect.DIRECT);
        verify(item).setItemStack(rest);
        verify(item, never()).remove();
        verify(item, never()).setVelocity(PULL);
    }

    @Test
    void itemsInTheirPickupDelayAreOnlyPulled() throws Exception {
        arrange();
        when(item.getPickupDelay()).thenReturn(10);
        pull(Collect.DIRECT);
        verify(inventory, never()).addItem(any(ItemStack.class));
        verify(item).setVelocity(PULL);
    }

    @Test
    void storageModeWithoutAStorageItemFallsBackToPulling() throws Exception {
        arrange();
        pull(Collect.STORAGE);
        verify(item).setVelocity(PULL);
        verify(item, never()).remove();
    }

    @Test
    void collectParsesStrictlyAndDefaultsToPull() {
        assertEquals(Collect.PULL, Collect.parse(null));
        assertEquals(Collect.STORAGE, Collect.parse(" Storage "));
        assertThrows(IllegalArgumentException.class, () -> Collect.parse("vacuum"));
    }
}
