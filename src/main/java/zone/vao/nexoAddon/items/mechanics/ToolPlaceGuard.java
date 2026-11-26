package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.items.Mechanics;

/**
 * Ein Werkzeug ist nie ein Block: Items mit builder_wand, random_place, area_plant oder measure werden nicht platziert.
 * Abgebrochen auf niedrigster Priorität, damit kein anderes Plugin eine Platzierung sieht.
 */
public final class ToolPlaceGuard implements Listener {
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(final BlockPlaceEvent event) {
        if (!isTool(event.getItemInHand())) {
            return;
        }
        event.setBuild(false);
        event.setCancelled(true);
    }

    private static boolean isTool(final ItemStack item) {
        return Boolean.TRUE.equals(ItemMechanics.of(item, ToolPlaceGuard::hasTool));
    }

    private static boolean hasTool(final Mechanics mechanics) {
        return mechanics.getBuilderWandMechanic() != null || mechanics.getRandomPlaceMechanic() != null
            || mechanics.getAreaPlantMechanic() != null || mechanics.getMeasureMechanic() != null;
    }
}
