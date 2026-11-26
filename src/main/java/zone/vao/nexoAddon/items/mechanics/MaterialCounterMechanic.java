package zone.vao.nexoAddon.items.mechanics;

import java.util.BitSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

/** Read-only counter: identity follows inventory_transform, metadata does not split a material total. */
public record MaterialCounterMechanic(String slot, Target target, Set<String> scope, boolean includeNexo,
                                      String actionbar, MechanicLimits limits, List<EquipmentSetCondition> sets) {
    public static final String DEFAULT_ACTIONBAR = "<gray><material>: <white><amount>";
    private static final Set<String> SLOTS = Set.of("any", "mainhand", "offhand", "armor_head", "armor_chest", "armor_legs", "armor_feet");
    private static final Set<String> SCOPES = Set.of("storage", "hotbar", "main_inventory", "mainhand", "offhand", "armor");

    /** null in the mechanic means the current mainhand target; null from resolve means an empty hand. */
    public record Target(Material material, String nexoId) {
        public boolean matches(ItemStack item, Function<ItemStack, String> ids, boolean includeNexo) {
            if (empty(item)) return false;
            String id = ids.apply(item);
            if (nexoId != null) return nexoId.equals(id);
            return item.getType() == material && (includeNexo || id == null);
        }
    }

    public MaterialCounterMechanic {
        scope = Set.copyOf(scope);
        sets = List.copyOf(sets);
    }

    public Target resolve(PlayerInventory inventory, Function<ItemStack, String> ids) {
        if (target != null) return target;
        ItemStack main = inventory.getItemInMainHand();
        return empty(main) ? null : new Target(main.getType(), ids.apply(main));
    }

    public long count(PlayerInventory inventory, Target resolved, Function<ItemStack, String> ids) {
        long total = 0;
        // A BitSet deduplicates overlapping ranges, including mainhand inside storage/hotbar.
        BitSet slots = new BitSet(41);
        for (String range : scope) {
            switch (range) {
                case "storage" -> slots.set(0, 36);
                case "hotbar" -> slots.set(0, 9);
                case "main_inventory" -> slots.set(9, 36);
                case "mainhand" -> slots.set(inventory.getHeldItemSlot());
                case "offhand" -> slots.set(40);
                case "armor" -> slots.set(36, 40);
                default -> throw new IllegalStateException("Unknown counter scope: " + range);
            }
        }
        for (int slot = slots.nextSetBit(0); slot >= 0; slot = slots.nextSetBit(slot + 1)) {
            ItemStack item = inventory.getItem(slot);
            if (resolved.matches(item, ids, includeNexo)) total += item.getAmount();
        }
        return total;
    }

    static boolean empty(ItemStack item) {
        return item == null || item.getAmount() <= 0 || item.getType().isAir();
    }

    public static MaterialCounterMechanic fromSection(ConfigurationSection section, Predicate<String> knownNexo) {
        return fromSection(section, knownNexo, m -> m.isItem() && !m.isAir() && !m.isLegacy());
    }

    static MaterialCounterMechanic fromSection(ConfigurationSection section, Predicate<String> knownNexo,
                                               Predicate<Material> validMaterial) {
        for (String key : section.getKeys(false)) {
            if (!Set.of("slot", "target", "scope", "include_nexo", "actionbar", "worlds", "requires", "conditions").contains(key)) {
                throw new IllegalArgumentException(key + ": unknown field");
            }
        }
        String slot = text(section, "slot", "offhand").toLowerCase(Locale.ROOT);
        if (!SLOTS.contains(slot)) throw new IllegalArgumentException("slot: expected " + SLOTS);
        String raw = text(section, "target", "mainhand");
        Target target = null;
        if (raw.startsWith("nexo:")) {
            String id = raw.substring(5);
            if (id.isBlank() || !knownNexo.test(id)) throw new IllegalArgumentException("target: unknown exact Nexo ID '" + id + "'");
            target = new Target(null, id);
        } else if (!raw.equals("mainhand")) {
            String name = raw.startsWith("minecraft:") ? raw.substring(10) : raw;
            Material material;
            try { material = Material.valueOf(name.toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException error) { material = null; }
            if (material == null || !validMaterial.test(material)) throw new IllegalArgumentException("target: unknown Vanilla item '" + raw + "'");
            target = new Target(material, null);
        }
        if (section.contains("scope") && !section.isList("scope")) throw new IllegalArgumentException("scope: expected a non-empty list");
        Set<String> scope = new LinkedHashSet<>();
        for (Object value : section.getList("scope", List.of("storage"))) {
            if (!(value instanceof String range) || !SCOPES.contains(range)) throw new IllegalArgumentException("scope: expected " + SCOPES);
            scope.add(range);
        }
        if (scope.isEmpty()) throw new IllegalArgumentException("scope: must not be empty");
        Object include = section.get("include_nexo", false);
        if (!(include instanceof Boolean)) throw new IllegalArgumentException("include_nexo: expected boolean");
        String actionbar = text(section, "actionbar", DEFAULT_ACTIONBAR);
        IncomingDamageConfig.validateLimits(section);
        if (section.contains("conditions") && !section.isConfigurationSection("conditions")) throw new IllegalArgumentException("conditions: expected section");
        ConfigurationSection conditions = section.getConfigurationSection("conditions");
        if (conditions != null && !Set.of("sets").containsAll(conditions.getKeys(false))) throw new IllegalArgumentException("conditions: only sets supported");
        return new MaterialCounterMechanic(slot, target, scope, (boolean) include, actionbar,
            MechanicLimits.fromSection(section), EquipmentSetConfig.conditions(section, "conditions.sets"));
    }

    private static String text(ConfigurationSection section, String path, String fallback) {
        Object raw = section.get(path, fallback);
        if (!(raw instanceof String value) || (!path.equals("actionbar") && (value.isBlank() || !value.equals(value.trim())))) {
            throw new IllegalArgumentException(path + ": expected text");
        }
        return value;
    }
}
