package zone.vao.nexoAddon.events;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.function.Function;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Crafter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CrafterInventory;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapelessRecipe;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.CraftingProtectionMechanic;

class CraftingProtectionListenerTest {
    private final Material rodType = mock(Material.class, "BLAZE_ROD");
    private final NexoAddon plugin = mock(NexoAddon.class);
    @SuppressWarnings("unchecked")
    private final Function<ItemStack, String> itemId = mock(Function.class);
    private final YamlConfiguration config = new YamlConfiguration();
    private final HashMap<String, Mechanics> mechanics = new HashMap<>();
    private final ItemStack wand = mock(ItemStack.class);
    private final CraftingInventory inventory = mock(CraftingInventory.class);
    private final ShapelessRecipe vanilla = mock(ShapelessRecipe.class);

    @BeforeEach void setupMaterial() { when(rodType.isItem()).thenReturn(true); }

    private CraftingProtectionListener listener() {
        when(plugin.getGlobalConfig()).thenReturn(config);
        when(plugin.getMechanics()).thenReturn(mechanics);
        when(wand.getType()).thenReturn(rodType);
        when(wand.getAmount()).thenReturn(1);
        when(inventory.getMatrix()).thenReturn(new ItemStack[] {wand, null, null, null});
        var choices = List.<RecipeChoice>of(new RecipeChoice.MaterialChoice(rodType));
        when(vanilla.getChoiceList()).thenReturn(choices);
        return new CraftingProtectionListener(plugin, itemId);
    }

    @Test void clearsUnsafePreviewAndCancelsActualCraftWithoutConsumingAnyIngredients() {
        var listener = listener();
        var prepare = mock(PrepareItemCraftEvent.class);
        when(prepare.getRecipe()).thenReturn(vanilla);
        when(prepare.getInventory()).thenReturn(inventory);
        var craft = mock(CraftItemEvent.class);
        when(craft.getRecipe()).thenReturn(vanilla);
        when(craft.getInventory()).thenReturn(inventory);
        when(itemId.apply(wand)).thenReturn("fire_wand");
        listener.onPrepare(prepare);
        verify(inventory).setResult(null);
        listener.onCraft(craft);
        verify(craft).setCancelled(true);
        verify(wand, never()).setAmount(org.mockito.ArgumentMatchers.anyInt());
        verify(inventory, never()).setMatrix(any());
    }

    @Test void automaticCrafterCannotTurnProtectedRodIntoVanillaIngredient() {
        var listener = listener();
        var event = mock(CrafterCraftEvent.class);
        Block block = mock(Block.class);
        Crafter crafter = mock(Crafter.class);
        CrafterInventory slots = mock(CrafterInventory.class);
        when(event.getRecipe()).thenReturn(vanilla);
        when(event.getBlock()).thenReturn(block);
        when(block.getState()).thenReturn(crafter);
        when(crafter.getInventory()).thenReturn(slots);
        when(slots.getContents()).thenReturn(new ItemStack[] {wand, null, null, null, null, null, null, null, null});
        when(itemId.apply(wand)).thenReturn("fire_wand");
        listener.onCrafter(event);
        verify(event).setCancelled(true);
        verify(wand, never()).setAmount(org.mockito.ArgumentMatchers.anyInt());
        verify(slots, never()).setContents(any());
    }

    @Test void takingResultRechecksIngredientsAfterPreviouslySafePreview() {
        var listener = listener();
        ItemStack normal = mock(ItemStack.class);
        when(normal.getType()).thenReturn(rodType);
        when(normal.getAmount()).thenReturn(1);
        var prepare = mock(PrepareItemCraftEvent.class);
        when(prepare.getRecipe()).thenReturn(vanilla);
        when(prepare.getInventory()).thenReturn(inventory);
        var craft = mock(CraftItemEvent.class);
        when(craft.getRecipe()).thenReturn(vanilla);
        when(craft.getInventory()).thenReturn(inventory);
        when(itemId.apply(wand)).thenReturn("fire_wand");
        when(inventory.getMatrix()).thenReturn(new ItemStack[] {normal, null, null, null});
        listener.onPrepare(prepare);
        verify(inventory, never()).setResult(any());
        when(inventory.getMatrix()).thenReturn(new ItemStack[] {wand, null, null, null});
        listener.onCraft(craft);
        verify(craft).setCancelled(true);
    }

    @Test void explicitlyMatchingCustomCraftIsLeftToNativeCrafting() {
        var listener = listener();
        when(wand.isSimilar(wand)).thenReturn(true);
        var choices = List.<RecipeChoice>of(new RecipeChoice.ExactChoice(wand));
        when(vanilla.getChoiceList()).thenReturn(choices);
        var event = mock(CraftItemEvent.class);
        when(event.getRecipe()).thenReturn(vanilla);
        when(event.getInventory()).thenReturn(inventory);
        when(itemId.apply(wand)).thenReturn("fire_wand");
        listener.onCraft(event);
        verify(event, never()).setCancelled(true);
        verify(inventory, never()).setResult(any());
    }

    @Test void scopeCanBeLimitedToExplicitMechanicAndPerItemOverrideCanOptOut() {
        var listener = listener();
        config.set("crafting_protection.protect_all_nexo_items", false);
        var event = mock(CraftItemEvent.class);
        when(event.getRecipe()).thenReturn(vanilla);
        when(event.getInventory()).thenReturn(inventory);
        when(itemId.apply(wand)).thenReturn("fire_wand");
        listener.onCraft(event);
        verify(event, never()).setCancelled(true);
        var item = new Mechanics("fire_wand");
        item.setCraftingProtectionMechanic(new CraftingProtectionMechanic(true));
        mechanics.put("fire_wand", item);
        listener.onCraft(event);
        verify(event).setCancelled(true);
        org.mockito.Mockito.clearInvocations(event, inventory);
        item.setCraftingProtectionMechanic(new CraftingProtectionMechanic(false));
        config.set("crafting_protection.protect_all_nexo_items", true);
        listener.onCraft(event);
        verify(event, never()).setCancelled(true);
    }

    @Test void globalDisableTakesEffectOnExistingListenerAfterReload() {
        var listener = listener();
        config.set("crafting_protection.enabled", false);
        var event = mock(CraftItemEvent.class);
        when(event.getRecipe()).thenReturn(vanilla);
        when(event.getInventory()).thenReturn(inventory);
        when(itemId.apply(wand)).thenReturn("fire_wand");
        listener.onCraft(event);
        verify(event, never()).setCancelled(true);
        config.set("crafting_protection.enabled", true);
        listener.onCraft(event);
        verify(event).setCancelled(true);
    }

    @Test void failedNexoLookupCannotAuthorizeIngredientConsumption() {
        var listener = listener();
        var event = mock(CraftItemEvent.class);
        when(event.getRecipe()).thenReturn(vanilla);
        when(event.getInventory()).thenReturn(inventory);
        when(itemId.apply(wand)).thenThrow(new IllegalStateException("items unavailable"));
        listener.onCraft(event);
        verify(event).setCancelled(true);
    }
}
