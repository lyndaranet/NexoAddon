package zone.vao.nexoAddon.items.storage;

import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import org.jspecify.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.storage.ItemStorage.OpenResult;
import zone.vao.nexoAddon.utils.Messages;

/** Bukkit-Anbindung des Item-Speichers: Öffnen, Schutz der Ansicht und Sichern bei jedem Weg, das Item zu verlassen. */
public final class ItemStorageListener implements Listener {

    // HIGH: after mechanics that already consumed the block click.
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(final PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        final Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        final Player player = event.getPlayer();
        final ItemStack held = player.getInventory().getItemInMainHand();
        final ItemStorageMechanic mechanic = ItemStorage.mechanicOf(held);
        if (mechanic == null) return;

        // The base item is never placed, eaten or used, whether or not the storage opens.
        event.setUseItemInHand(Event.Result.DENY);
        if (mechanic.openTrigger() == ItemStorageMechanic.Trigger.SHIFT_RIGHT_CLICK && !player.isSneaking()) return;
        if (action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null
            && event.getClickedBlock().getType().isInteractable() && !player.isSneaking()) {
            return; // a chest, door, ... keeps its own interaction
        }

        final OpenResult result = NexoAddon.getInstance().getItemStorage().open(player, held, mechanic);
        final String key = switch (result) {
            case OPENED -> null;
            case BUSY -> "item_storage.busy";
            case DENIED -> "item_storage.denied";
            case EMPTY -> "item_storage.empty";
            case INVALID -> "item_storage.invalid_item";
            case UNREADABLE -> "item_storage.unreadable";
        };
        if (key != null) Messages.send(player, key);
        else event.setUseInteractedBlock(Event.Result.DENY);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(final BlockPlaceEvent event) {
        if (ItemStorage.isStorageItem(event.getItemInHand())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(final InventoryClickEvent event) {
        final Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof ItemStorage.View view) || !(event.getWhoClicked() instanceof Player player)) return;
        final ItemStorage storage = NexoAddon.getInstance().getItemStorage();
        final ItemStorageMechanic mechanic = storage.mechanic(player, view);
        if (mechanic == null || storage.locateStack(player, view.itemId()) == null) {
            event.setCancelled(true);
            player.closeInventory();
            return;
        }
        final boolean numberKey = event.getClick() == ClickType.NUMBER_KEY;
        final ItemStack hotbar = numberKey && event.getHotbarButton() >= 0
            ? player.getInventory().getItem(event.getHotbarButton()) : null;
        final StorageRules.Click<ItemStack> click = new StorageRules.Click<>(
            event.getRawSlot() >= 0 && event.getRawSlot() < top.getSize(), event.getClick(), event.getAction(),
            event.getCurrentItem(), event.getCursor(), hotbar, player.getInventory().getItemInOffHand());
        if (!StorageRules.allowed(click, ItemStorage::isStorageItem, stack -> ItemStorage.acceptable(mechanic, stack))) {
            event.setCancelled(true);
            return;
        }
        if (!event.isCancelled()) storage.viewTouched(player, view);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(final InventoryDragEvent event) {
        final Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof ItemStorage.View view) || !(event.getWhoClicked() instanceof Player player)) return;
        final ItemStorage storage = NexoAddon.getInstance().getItemStorage();
        final ItemStorageMechanic mechanic = storage.mechanic(player, view);
        if (mechanic == null) {
            event.setCancelled(true);
            player.closeInventory();
            return;
        }
        final boolean touchesTop = event.getRawSlots().stream().anyMatch(slot -> slot < top.getSize());
        if (!StorageRules.dragAllowed(event.getOldCursor(), touchesTop, ItemStorage::isStorageItem,
            stack -> ItemStorage.acceptable(mechanic, stack))) {
            event.setCancelled(true);
            return;
        }
        if (!event.isCancelled()) storage.viewTouched(player, view);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(final InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof ItemStorage.View && event.getPlayer() instanceof Player player) {
            NexoAddon.getInstance().getItemStorage().closed(player, event.getInventory());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(final PlayerDropItemEvent event) {
        NexoAddon.getInstance().getItemStorage().dropped(event.getPlayer(), event.getItemDrop());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(final PlayerDeathEvent event) {
        NexoAddon.getInstance().getItemStorage().died(event.getEntity(), event.getDrops());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(final PlayerQuitEvent event) {
        NexoAddon.getInstance().getItemStorage().release(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSlotChange(final PlayerInventorySlotChangeEvent event) {
        final Player player = event.getPlayer();
        if (!(player.getOpenInventory().getTopInventory().getHolder() instanceof ItemStorage.View view)) return;
        final UUID leaving = zone.vao.nexoAddon.items.mechanics.UniqueId.of(event.getOldItemStack());
        if (view.itemId().equals(leaving)
            && !view.itemId().equals(zone.vao.nexoAddon.items.mechanics.UniqueId.of(event.getNewItemStack()))) {
            NexoAddon.getInstance().getItemStorage().itemLeft(player, view.itemId());
        }
    }
}
