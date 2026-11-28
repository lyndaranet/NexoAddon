package zone.vao.nexoAddon.items.recipes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;

/** A protected ingredient needs its own explicitly matching ExactChoice, regardless of recipe namespace/output. */
public final class CraftingProtectionRules {
    private CraftingProtectionRules() {}

    public static boolean allows(Recipe recipe, ItemStack[] matrix, Predicate<ItemStack> protectedItem,
                                 Function<ItemStack, String> nexoId) {
        boolean[] protectedSlots = new boolean[matrix.length];
        boolean anyProtected = false;
        for (int slot = 0; slot < matrix.length; slot++) {
            protectedSlots[slot] = !empty(matrix[slot]) && protectedItem.test(matrix[slot]);
            anyProtected |= protectedSlots[slot];
        }
        if (!anyProtected) return true;
        if (recipe instanceof ShapedRecipe shaped) {
            int size = matrix.length == 4 ? 2 : matrix.length == 9 ? 3 : 0;
            if (size == 0) return false;
            String[] shape = shaped.getShape();
            if (shape.length == 0 || shape.length > size) return false;
            int width = shape[0].length();
            if (width == 0 || width > size) return false;
            Map<Character, RecipeChoice> choices = shaped.getChoiceMap();
            for (int y = 0; y <= size - shape.length; y++) {
                for (int x = 0; x <= size - width; x++) {
                    if (matchesShape(matrix, protectedSlots, nexoId, size, shape, choices, x, y, false)
                        || matchesShape(matrix, protectedSlots, nexoId, size, shape, choices, x, y, true)) return true;
                }
            }
            return false;
        }
        if (recipe instanceof ShapelessRecipe shapeless) {
            List<ItemStack> items = new ArrayList<>();
            List<Boolean> guarded = new ArrayList<>();
            for (int slot = 0; slot < matrix.length; slot++) {
                if (empty(matrix[slot])) continue;
                items.add(matrix[slot]);
                guarded.add(protectedSlots[slot]);
            }
            List<RecipeChoice> choices = shapeless.getChoiceList();
            if (items.size() != choices.size() || items.size() > 9) return false;
            boolean[][] matches = new boolean[items.size()][choices.size()];
            for (int item = 0; item < items.size(); item++) {
                for (int choice = 0; choice < choices.size(); choice++) {
                    matches[item][choice] = matches(choices.get(choice), items.get(item), guarded.get(item), nexoId);
                }
            }
            int[] assigned = new int[choices.size()];
            Arrays.fill(assigned, -1);
            for (int item = 0; item < items.size(); item++) {
                if (!assign(item, matches, assigned, new boolean[choices.size()])) return false;
            }
            return true;
        }
        // Repair, dye and other special recipes do not explicitly request a Nexo ingredient.
        return false;
    }

    private static boolean matchesShape(ItemStack[] matrix, boolean[] protectedSlots, Function<ItemStack, String> nexoId,
                                         int size, String[] shape, Map<Character, RecipeChoice> choices,
                                         int offsetX, int offsetY, boolean mirror) {
        int width = shape[0].length();
        for (int slot = 0; slot < matrix.length; slot++) {
            int x = slot % size - offsetX;
            int y = slot / size - offsetY;
            RecipeChoice choice = x < 0 || x >= width || y < 0 || y >= shape.length ? null
                : choices.get(shape[y].charAt(mirror ? width - x - 1 : x));
            if (!matches(choice, matrix[slot], protectedSlots[slot], nexoId)) return false;
        }
        return true;
    }

    private static boolean matches(RecipeChoice choice, ItemStack item, boolean guarded,
                                    Function<ItemStack, String> nexoId) {
        if (choice == null) return empty(item);
        if (empty(item) || !choice.test(item)) return false;
        if (!guarded) return true;
        if (!(choice instanceof RecipeChoice.ExactChoice exact)) return false;
        String id = nexoId.apply(item);
        return id != null && exact.getChoices().stream().anyMatch(expected ->
            expected.getType() == item.getType() && id.equals(nexoId.apply(expected)) && expected.isSimilar(item));
    }

    private static boolean assign(int item, boolean[][] matches, int[] assigned, boolean[] visited) {
        for (int choice = 0; choice < assigned.length; choice++) {
            if (!matches[item][choice] || visited[choice]) continue;
            visited[choice] = true;
            if (assigned[choice] < 0 || assign(assigned[choice], matches, assigned, visited)) {
                assigned[choice] = item;
                return true;
            }
        }
        return false;
    }

    private static boolean empty(ItemStack item) {
        return item == null || item.getType().isAir() || item.getAmount() <= 0;
    }
}
