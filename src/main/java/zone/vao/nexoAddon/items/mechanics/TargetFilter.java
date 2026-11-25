package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Allow/deny filter for target items: Vanilla materials, {@code nexo:<id>} (case-sensitive) and the categories
 * {@code tools}, {@code weapons}, {@code armor}, {@code damageable}, {@code any}. Deny beats allow; an empty allow
 * list allows everything. A Nexo item never counts as its carrier material.
 */
final class TargetFilter {
    enum Category {
        TOOLS, WEAPONS, ARMOR, DAMAGEABLE, ANY;

        boolean test(ItemStack item) {
            String name = item.getType().name();
            return switch (this) {
                case ANY -> true;
                case DAMAGEABLE -> maxDurability(item) > 0;
                case TOOLS -> name.endsWith("_PICKAXE") || name.endsWith("_AXE") || name.endsWith("_SHOVEL") || name.endsWith("_HOE")
                    || Set3.TOOLS.contains(item.getType());
                case WEAPONS -> name.endsWith("_SWORD") || name.endsWith("_AXE") || Set3.WEAPONS.contains(item.getType());
                case ARMOR -> name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") || name.endsWith("_LEGGINGS")
                    || name.endsWith("_BOOTS") || Set3.ARMOR.contains(item.getType());
            };
        }
    }

    private static final class Set3 {
        static final java.util.Set<Material> TOOLS = java.util.EnumSet.of(Material.SHEARS, Material.FISHING_ROD, Material.FLINT_AND_STEEL, Material.BRUSH);
        static final java.util.Set<Material> WEAPONS = java.util.EnumSet.of(Material.BOW, Material.CROSSBOW, Material.TRIDENT, Material.MACE);
        static final java.util.Set<Material> ARMOR = java.util.EnumSet.of(Material.ELYTRA, Material.TURTLE_HELMET, Material.SHIELD);
    }

    record Entry(Category category, Material material, String nexoId) {
        boolean matches(ItemStack item, String id) {
            if (category != null) return category.test(item);
            if (nexoId != null) return nexoId.equals(id);
            return id == null && item.getType() == material;
        }
    }

    private final List<Entry> allow, deny;

    TargetFilter(List<Entry> allow, List<Entry> deny) { this.allow = List.copyOf(allow); this.deny = List.copyOf(deny); }

    static final TargetFilter ANYTHING = new TargetFilter(List.of(), List.of());

    boolean matches(ItemStack item, String nexoId) {
        if (item == null || item.getType().isAir()) return false;
        for (Entry entry : deny) if (entry.matches(item, nexoId)) return false;
        if (allow.isEmpty()) return true;
        for (Entry entry : allow) if (entry.matches(item, nexoId)) return true;
        return false;
    }

    /** {@code section} is the {@code targets} section or null. */
    static TargetFilter parse(ConfigurationSection section, Predicate<String> knownNexoItem) {
        if (section == null) return ANYTHING;
        StrictConfig.keys(section, java.util.Set.of("allow", "deny"));
        return new TargetFilter(entries(section, "allow", knownNexoItem), entries(section, "deny", knownNexoItem));
    }

    private static List<Entry> entries(ConfigurationSection section, String key, Predicate<String> known) {
        List<Entry> result = new ArrayList<>();
        if (!section.contains(key)) return result;
        if (!(section.get(key) instanceof List<?> list)) throw new IllegalArgumentException("targets." + key + ": expected a list");
        for (int i = 0; i < list.size(); i++) {
            String where = "targets." + key + "[" + i + "]";
            if (!(list.get(i) instanceof String text) || text.isBlank() || !text.equals(text.trim()))
                throw new IllegalArgumentException(where + ": expected a material, category or nexo:<id>");
            if (text.startsWith("nexo:")) {
                String id = text.substring(5);
                if (id.isEmpty() || !known.test(id)) throw new IllegalArgumentException(where + ": unknown Nexo item " + text);
                result.add(new Entry(null, null, id));
                continue;
            }
            Category category = category(text);
            if (category != null) { result.add(new Entry(category, null, null)); continue; }
            Material material = StrictConfig.material(text);
            if (material == null || material.isLegacy() || material.isAir() || !material.isItem())
                throw new IllegalArgumentException(where + ": unknown material or category " + text + " (Nexo items need nexo:<id>)");
            result.add(new Entry(null, material, null));
        }
        return result;
    }

    private static Category category(String text) {
        try { return Category.valueOf(text.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException error) { return null; }
    }

    static int maxDurability(ItemStack item) {
        if (item.getItemMeta() instanceof Damageable meta && meta.hasMaxDamage()) return meta.getMaxDamage();
        return item.getType().getMaxDurability();
    }
}
