package zone.vao.nexoAddon.events;

import com.nexomc.nexo.api.NexoItems;
import java.util.function.Function;
import org.bukkit.block.Crafter;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.recipes.CraftingProtectionRules;

/** Never consumes ingredients itself. Native recipe matching and consumption remain authoritative. */
public final class CraftingProtectionListener implements Listener {
    private final NexoAddon plugin;
    private final Function<ItemStack, String> itemId;

    public CraftingProtectionListener(NexoAddon plugin) { this(plugin, NexoItems::idFromItem); }

    CraftingProtectionListener(NexoAddon plugin, Function<ItemStack, String> itemId) {
        this.plugin = plugin;
        this.itemId = itemId;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepare(PrepareItemCraftEvent event) {
        if (!allows(event.getRecipe(), event.getInventory().getMatrix())) event.getInventory().setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        // Recheck the current grid, including shift-clicks, number keys and recipe-book crafts.
        if (allows(event.getRecipe(), event.getInventory().getMatrix())) return;
        event.setCancelled(true);
        event.getInventory().setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent event) {
        if (!enabled()) return;
        if (!(event.getBlock().getState() instanceof Crafter crafter)
            || !allows(event.getRecipe(), crafter.getInventory().getContents())) event.setCancelled(true);
    }

    private boolean enabled() { return plugin.getGlobalConfig().getBoolean("crafting_protection.enabled", true); }

    private boolean allows(Recipe recipe, ItemStack[] matrix) {
        if (!enabled()) return true;
        try {
            return CraftingProtectionRules.allows(recipe, matrix, this::protectedItem, itemId);
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
    }

    private boolean protectedItem(ItemStack item) {
        String id = itemId.apply(item);
        if (id == null) return false;
        var mechanics = plugin.getMechanics().get(id);
        if (mechanics != null && mechanics.getCraftingProtectionMechanic() != null) {
            return mechanics.getCraftingProtectionMechanic().enabled();
        }
        return plugin.getGlobalConfig().getBoolean("crafting_protection.protect_all_nexo_items", true);
    }
}
