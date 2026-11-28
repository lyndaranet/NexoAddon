package zone.vao.nexoAddon.items.recipes;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CraftingProtectionRulesTest {
    private final Material rodType = mock(Material.class, "BLAZE_ROD");
    private final Material stoneType = mock(Material.class, "STONE");
    private final Material paperType = mock(Material.class, "PAPER");
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();

    @BeforeEach void setupMaterials() {
        for (Material type : List.of(rodType, stoneType, paperType)) when(type.isItem()).thenReturn(true);
    }

    private ItemStack item(Material type, String id) {
        ItemStack item = mock(ItemStack.class);
        when(item.getType()).thenReturn(type);
        when(item.getAmount()).thenReturn(1);
        if (id != null) ids.put(item, id);
        when(item.isSimilar(any(ItemStack.class))).thenAnswer(call -> {
            ItemStack other = call.getArgument(0);
            return other.getType() == type && java.util.Objects.equals(id, ids.get(other));
        });
        return item;
    }

    private ItemStack wand() { return item(rodType, "fire_wand"); }
    private RecipeChoice rod() { return new RecipeChoice.MaterialChoice(rodType); }
    private RecipeChoice exact(ItemStack item) { return new RecipeChoice.ExactChoice(item); }

    private ShapelessRecipe shapeless(RecipeChoice... choices) {
        ShapelessRecipe recipe = mock(ShapelessRecipe.class);
        when(recipe.getChoiceList()).thenReturn(List.of(choices));
        when(recipe.getKey()).thenReturn(new NamespacedKey("nexo", "custom_recipe"));
        return recipe;
    }

    private ShapedRecipe shaped(String[] shape, Map<Character, RecipeChoice> choices) {
        ShapedRecipe recipe = mock(ShapedRecipe.class);
        when(recipe.getShape()).thenReturn(shape);
        when(recipe.getChoiceMap()).thenReturn(choices);
        return recipe;
    }

    private boolean allows(Recipe recipe, ItemStack... matrix) {
        return CraftingProtectionRules.allows(recipe, matrix, ids::containsKey, ids::get);
    }

    @Test void ordinaryVanillaIngredientsRemainUsable() {
        assertTrue(allows(shapeless(rod()), item(rodType, null), null, null, null));
        assertTrue(allows(null, item(stoneType, null), null, null, null));
    }

    @Test void customBlazeRodCannotBecomeBlazePowder() {
        assertFalse(allows(shapeless(rod()), wand(), null, null, null));
    }

    @Test void customNamespaceOrCustomOutputDoesNotAuthorizeMaterialIngredients() {
        ShapelessRecipe recipe = shapeless(rod());
        ItemStack result = item(paperType, "fancy_reward");
        when(recipe.getResult()).thenReturn(result);
        assertFalse(allows(recipe, wand(), null, null, null));
    }

    @Test void customRecipeExplicitlyUsingTheCorrectNexoIngredientIsAllowed() {
        assertTrue(allows(shapeless(exact(wand())), wand(), null, null, null));
    }

    @Test void anotherNexoIdOrExactVanillaRodDoesNotAuthorizeTheWand() {
        assertFalse(allows(shapeless(exact(item(rodType, "other_wand"))), wand(), null, null, null));
        assertFalse(allows(shapeless(exact(item(rodType, null))), wand(), null, null, null));
    }

    @Test void aSingleExplicitIngredientCannotAuthorizeTwoProtectedItems() {
        assertFalse(allows(shapeless(exact(wand()), rod()), wand(), wand(), null, null));
        assertTrue(allows(shapeless(exact(wand()), rod()), item(rodType, null), wand(), null, null));
        assertTrue(allows(shapeless(exact(wand()), exact(wand())), wand(), wand(), null, null));
    }

    @Test void shapelessChoiceAssignmentCanReassignOverlappingChoices() {
        ItemStack a = item(rodType, "a");
        ItemStack b = item(rodType, "b");
        assertTrue(allows(shapeless(new RecipeChoice.ExactChoice(a, b), exact(a)), a, b, null, null));
        assertTrue(allows(shapeless(exact(a), new RecipeChoice.ExactChoice(a, b)), b, a, null, null));
    }

    @Test void missingExtraOrWrongIngredientsNeverAuthorizeACustomCraft() {
        assertFalse(allows(shapeless(exact(wand()), rod()), wand(), null, null, null));
        assertFalse(allows(shapeless(exact(wand())), wand(), item(stoneType, null), null, null));
        assertFalse(allows(shapeless(exact(wand()), rod()), wand(), item(stoneType, null), null, null));
    }

    @Test void shapedRecipeChecksTheActualSlotInsteadOfAnExactChoiceElsewhere() {
        ShapedRecipe recipe = shaped(new String[] {"AB"}, Map.of('A', exact(wand()), 'B', rod()));
        assertTrue(allows(recipe, wand(), item(rodType, null), null, null));
        assertFalse(allows(recipe, wand(), wand(), null, null));
    }

    @Test void shapedRecipesSupportOffsetsMirroringAndBothGridSizes() {
        ShapedRecipe recipe = shaped(new String[] {"AB"}, Map.of('A', exact(wand()),
            'B', new RecipeChoice.MaterialChoice(stoneType)));
        ItemStack stone = item(stoneType, null);
        assertTrue(allows(recipe, stone, wand(), null, null));
        assertTrue(allows(recipe, null, null, null, null, null, null, null, stone, wand()));
        assertTrue(allows(recipe, null, wand(), stone, null, null, null, null, null, null));
        assertFalse(allows(recipe, wand(), null, stone, null, null, null, null, null, null));
    }

    @Test void repeatedShapedSymbolsEachNeedAnExplicitProtectedChoice() {
        ShapedRecipe recipe = shaped(new String[] {"AA"}, Map.of('A', exact(wand())));
        assertTrue(allows(recipe, wand(), wand(), null, null));
        assertFalse(allows(recipe, wand(), item(rodType, null), null, null));
    }

    @Test void spacesInShapedRecipesAreEmptyAndCannotHideProtectedItems() {
        ShapedRecipe recipe = shaped(new String[] {"A A"}, Map.of('A', exact(wand())));
        assertTrue(allows(recipe, wand(), null, wand(), null, null, null, null, null, null));
        assertFalse(allows(recipe, wand(), wand(), wand(), null, null, null, null, null, null));
    }

    @Test void specialRepairDyeAndUnknownRecipesCannotConsumeProtectedItems() {
        assertFalse(allows(mock(Recipe.class), wand(), null, null, null));
        assertFalse(allows(null, wand(), null, null, null));
        assertFalse(allows(shaped(new String[] {"A"}, Map.of('A', exact(wand()))), wand()));
    }

    @Test void explicitPerItemOptOutDoesNotBlockNormalMatching() {
        assertTrue(CraftingProtectionRules.allows(shapeless(rod()), new ItemStack[] {wand(), null, null, null},
            item -> false, ids::get));
    }

    @Test void expectedNexoIdMustBelongToTheMatchingExactAlternative() {
        ItemStack expectedWand = wand();
        ItemStack actualWand = wand();
        when(expectedWand.isSimilar(actualWand)).thenReturn(false);
        when(actualWand.isSimilar(expectedWand)).thenReturn(false);
        ItemStack unrelated = item(rodType, null);
        when(actualWand.isSimilar(unrelated)).thenReturn(true);
        assertFalse(allows(shapeless(new RecipeChoice.ExactChoice(expectedWand, unrelated)), actualWand, null, null, null));
    }
}
