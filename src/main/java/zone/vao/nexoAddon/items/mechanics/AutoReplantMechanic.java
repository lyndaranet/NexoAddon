package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import org.bukkit.Material;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

/** Explicit Vanilla crop -> typed seed mapping. Custom seeds may plant supported Vanilla crops. */
public record AutoReplantMechanic(String slot, Map<Material, InventoryTransformMechanic.ItemRef> seeds,
                                 boolean inventoryFallback, MechanicLimits limits,
                                 List<EquipmentSetCondition> sets) {
    public static final Set<Material> SUPPORTED = Set.of(Material.WHEAT, Material.CARROTS, Material.POTATOES,
        Material.BEETROOTS, Material.NETHER_WART);
    public static final Map<Material, InventoryTransformMechanic.ItemRef> DEFAULT_SEEDS = Map.of(
        Material.WHEAT, new InventoryTransformMechanic.ItemRef(Material.WHEAT_SEEDS, null),
        Material.CARROTS, new InventoryTransformMechanic.ItemRef(Material.CARROT, null),
        Material.POTATOES, new InventoryTransformMechanic.ItemRef(Material.POTATO, null),
        Material.BEETROOTS, new InventoryTransformMechanic.ItemRef(Material.BEETROOT_SEEDS, null));

    public AutoReplantMechanic {
        if (!Set.of("mainhand", "any").contains(slot)) throw new IllegalArgumentException("slot: mainhand|any required");
        seeds = Map.copyOf(seeds); sets = List.copyOf(sets);
        if (seeds.isEmpty() || !SUPPORTED.containsAll(seeds.keySet())) throw new IllegalArgumentException("unsupported or empty crops mapping");
        for (var seed : seeds.values()) if ((seed.material() == null) == (seed.nexoId() == null))
            throw new IllegalArgumentException("seed must be exactly one Vanilla material or Nexo ID");
    }

    public boolean mature(Material type, BlockData data) {
        return seeds.containsKey(type) && data instanceof Ageable age && age.getAge() == age.getMaximumAge();
    }

    public static boolean matches(InventoryTransformMechanic.ItemRef seed, ItemStack stack, Function<ItemStack, String> ids) {
        if (stack == null || stack.getAmount() < 1) return false;
        String id = ids.apply(stack);
        return seed.nexoId() != null ? seed.nexoId().equals(id)
            : id == null && seed.material() == stack.getType() && !stack.hasItemMeta();
    }

    public static AutoReplantMechanic fromSection(ConfigurationSection section) {
        return fromSection(section, NexoItems::exists, m -> m.isItem() && !m.isAir() && !m.isLegacy());
    }

    static AutoReplantMechanic fromSection(ConfigurationSection section, Predicate<String> knownItem, Predicate<Material> item) {
        if (section == null) throw new IllegalArgumentException("auto_replant must be a section");
        for (String key : section.getKeys(false)) if (!Set.of("slot", "crops", "inventory_fallback", "worlds", "requires", "conditions").contains(key))
            throw new IllegalArgumentException("unknown field: " + key);
        Map<Material, InventoryTransformMechanic.ItemRef> seeds = new EnumMap<>(Material.class);
        if (!section.contains("crops")) seeds.putAll(DEFAULT_SEEDS);
        else {
            var crops = section.getConfigurationSection("crops");
            if (crops == null || crops.getKeys(false).isEmpty()) throw new IllegalArgumentException("crops: non-empty crop -> seed section required");
            for (String name : crops.getKeys(false)) {
                Material crop = vanilla(name);
                if (crop == null || !SUPPORTED.contains(crop)) throw new IllegalArgumentException("unsupported Vanilla crop: " + name);
                if (seeds.put(crop, seed(crops.get(name), knownItem, item)) != null) throw new IllegalArgumentException("duplicate crop: " + name);
            }
        }
        Object fallback = section.get("inventory_fallback", false);
        if (!(fallback instanceof Boolean inventory)) throw new IllegalArgumentException("inventory_fallback: boolean required");
        if (section.contains("conditions") && (!section.isConfigurationSection("conditions")
            || !section.getConfigurationSection("conditions").getKeys(false).stream().allMatch("sets"::equals)))
            throw new IllegalArgumentException("conditions supports sets only");
        IncomingDamageConfig.validateLimits(section);
        return new AutoReplantMechanic(section.getString("slot", "mainhand").toLowerCase(Locale.ROOT), seeds, inventory,
            MechanicLimits.fromSection(section), EquipmentSetConfig.conditions(section, "conditions.sets"));
    }

    private static InventoryTransformMechanic.ItemRef seed(Object raw, Predicate<String> knownItem, Predicate<Material> item) {
        if (!(raw instanceof String text) || text.isBlank() || !text.equals(text.trim())) throw new IllegalArgumentException("seed: exact material or nexo:<id> required");
        if (text.startsWith("nexo:")) {
            String id = text.substring(5);
            if (id.isBlank() || !knownItem.test(id)) throw new IllegalArgumentException("unknown Nexo seed: " + text);
            return new InventoryTransformMechanic.ItemRef(null, id);
        }
        Material material = vanilla(text);
        if (material == null || !item.test(material)) throw new IllegalArgumentException("invalid Vanilla seed: " + text + "; Nexo IDs require nexo:<id>");
        return new InventoryTransformMechanic.ItemRef(material, null);
    }

    private static Material vanilla(String text) {
        String name = text.startsWith("minecraft:") ? text.substring(10) : text.startsWith("mc:") ? text.substring(3) : text;
        try { return Material.valueOf(name.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException error) { return null; }
    }
}
