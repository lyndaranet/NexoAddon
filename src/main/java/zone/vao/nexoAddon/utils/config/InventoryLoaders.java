package zone.vao.nexoAddon.utils.config;

import com.nexomc.nexo.api.NexoItems;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.inventory.InventoryType;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.ContainerSortMechanic;
import zone.vao.nexoAddon.items.mechanics.ContainerSortPlanner;
import zone.vao.nexoAddon.items.mechanics.CraftingProtectionMechanic;
import zone.vao.nexoAddon.items.mechanics.DurabilityRegenMechanic;
import zone.vao.nexoAddon.items.mechanics.InventoryTransformMechanic;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;
import zone.vao.nexoAddon.items.mechanics.ModeSwitchMechanic;
import zone.vao.nexoAddon.utils.Messages;

import static zone.vao.nexoAddon.utils.config.ConfigParsers.parseCooldownSeconds;
import static zone.vao.nexoAddon.utils.config.ConfigParsers.resolveSound;

/** Config-Loader für Inventar- und Item-Zustands-Mechaniken. */
public final class InventoryLoaders {
    private InventoryLoaders() {}

    public static void loadCraftingProtectionMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.crafting_protection")) return;
        try {
            mechanic.setCraftingProtectionMechanic(CraftingProtectionMechanic
                .fromSection(section.getConfigurationSection("Mechanics.crafting_protection")));
        } catch (IllegalArgumentException error) {
            // A typo must not accidentally make a valuable item craftable.
            mechanic.setCraftingProtectionMechanic(new CraftingProtectionMechanic(true));
            NexoAddon.getInstance().getLogger().warning("Invalid crafting_protection for item '" + section.getName()
                + "' at Mechanics.crafting_protection: " + error.getMessage() + " - item remains protected");
        }
    }

    public static void loadMaterialCounterMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.material_counter")) return;
        try {
            ConfigurationSection base = section.getConfigurationSection("Mechanics.material_counter");
            if (base == null) throw new IllegalArgumentException("must be a section");
            mechanic.setMaterialCounterMechanic(zone.vao.nexoAddon.items.mechanics.MaterialCounterMechanic
                .fromSection(base, NexoItems::exists));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid material_counter for item '" + section.getName()
                + "' at Mechanics.material_counter: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadInventoryTransformMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.inventory_transform")) {
            return;
        }
        String itemName = section.getName();
        ConfigurationSection base = section.getConfigurationSection("Mechanics.inventory_transform");
        if (base == null) {
            NexoAddon.getInstance().getLogger().warning("inventory_transform of '" + itemName
                + "' must be a section with 'recipes' - mechanic not loaded");
            return;
        }

        List<InventoryTransformMechanic.Recipe> recipes = new ArrayList<>();
        int index = 0;
        for (Map<?, ?> entry : base.getMapList("recipes")) {
            index++;
            String name = entry.get("name") != null ? entry.get("name").toString() : "#" + index;
            String where = "inventory_transform of '" + itemName + "', recipe '" + name + "'";
            List<InventoryTransformMechanic.Entry> inputs = parseInventoryEntries(entry.get("inputs"), "inputs", where);
            List<InventoryTransformMechanic.Entry> outputs = parseInventoryEntries(entry.get("outputs"), "outputs", where);
            if (inputs == null || outputs == null) {
                NexoAddon.getInstance().getLogger().warning(where + " skipped");
                continue;
            }
            recipes.add(new InventoryTransformMechanic.Recipe(name, inputs, outputs));
        }
        if (recipes.isEmpty()) {
            NexoAddon.getInstance().getLogger().warning("inventory_transform of '" + itemName
                + "' has no valid recipes - mechanic not loaded");
            return;
        }

        int cooldownSeconds = parseCooldownSeconds(section, "Mechanics.inventory_transform.cooldown", 0);
        Sound sound = resolveSound(base.getString("sound"), "inventory_transform");
        MechanicLimits limits = MechanicLimits.fromSection(base);
        mechanic.setInventoryTransformMechanic(cooldownSeconds, recipes, sound,
            inventoryMessage(base, "success", InventoryTransformMechanic.DEFAULT_SUCCESS),
            inventoryMessage(base, "missing", InventoryTransformMechanic.DEFAULT_MISSING),
            inventoryMessage(base, "no_space", InventoryTransformMechanic.DEFAULT_NO_SPACE), limits);
    }

    /** {@code messages.<key>}: fehlt der Key, gilt der Default; ein leerer Text schaltet die Meldung ab. */
    static String inventoryMessage(ConfigurationSection base, String key, String defaultText) {
        String text = base.getString("messages." + key, defaultText);
        return text == null || text.isBlank() ? null : text;
    }

    /**
     * Liest {@code inputs}/{@code outputs} eines Rezepts. Ein einziger ungültiger Eintrag macht das ganze Rezept
     * ungültig ({@code null}) - ein verworfener Eintrag würde sonst Zutaten gratis machen oder Ausgaben verschlucken.
     * Gleiche Items innerhalb einer Liste werden zusammengezählt.
     */
    static List<InventoryTransformMechanic.Entry> parseInventoryEntries(Object raw, String key, String where) {
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            NexoAddon.getInstance().getLogger().warning(where + ": '" + key + "' must be a non-empty list");
            return null;
        }
        Map<String, InventoryTransformMechanic.Entry> merged = new LinkedHashMap<>();
        int position = 0;
        for (Object element : list) {
            position++;
            String entryWhere = where + ", " + key + " entry #" + position;
            if (!(element instanceof Map<?, ?> map)) {
                NexoAddon.getInstance().getLogger().warning(entryWhere + ": expected 'item' and 'amount'");
                return null;
            }
            InventoryTransformMechanic.ItemRef item;
            try {
                item = InventoryTransformMechanic.ItemRef.parse(map.get("item"));
            } catch (IllegalArgumentException e) {
                NexoAddon.getInstance().getLogger().warning(entryWhere + ": " + e.getMessage());
                return null;
            }
            Integer amount = parsePositiveAmount(map.get("amount"));
            if (amount == null) {
                NexoAddon.getInstance().getLogger().warning(entryWhere + ": 'amount' must be a positive whole number"
                    + " (got " + map.get("amount") + ")");
                return null;
            }
            String id = item.toString();
            InventoryTransformMechanic.Entry previous = merged.get(id);
            long total = previous != null ? (long) previous.amount() + amount : amount;
            if (total > 100_000) {
                NexoAddon.getInstance().getLogger().warning(entryWhere + ": total amount of " + id + " exceeds 100000");
                return null;
            }
            merged.put(id, new InventoryTransformMechanic.Entry(item, (int) total));
        }
        return new ArrayList<>(merged.values());
    }

    static Integer parsePositiveAmount(Object raw) {
        int value;
        if (raw instanceof Number number) {
            if (number.doubleValue() != Math.rint(number.doubleValue())) {
                return null;
            }
            value = number.intValue();
        } else if (raw instanceof String text) {
            try {
                value = Integer.parseInt(text.trim());
            } catch (NumberFormatException e) {
                return null;
            }
        } else {
            return null;
        }
        return value > 0 ? value : null;
    }

    public static void loadModeSwitchMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.mode_switch")) {
            return;
        }
        String base = "Mechanics.mode_switch.";
        String trigger = section.getString(base + "trigger", ModeSwitchMechanic.TRIGGER_SHIFT_RIGHT_CLICK).toLowerCase();
        if (!trigger.equals(ModeSwitchMechanic.TRIGGER_RIGHT_CLICK)
            && !trigger.equals(ModeSwitchMechanic.TRIGGER_SHIFT_RIGHT_CLICK)) {
            NexoAddon.getInstance().getLogger().warning("Invalid mode_switch trigger '" + trigger
                + "' (right_click|shift_right_click) - mechanic not loaded");
            return;
        }
        int cooldownSeconds = parseCooldownSeconds(section, base + "cooldown", 1);

        List<ModeSwitchMechanic.Mode> modes = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (Map<?, ?> entry : section.getMapList(base + "modes")) {
            Object rawName = entry.get("name");
            String name = rawName == null ? "" : String.valueOf(rawName);
            if (name.isBlank() || !names.add(name)) {
                NexoAddon.getInstance().getLogger().warning("mode_switch mode without unique name ('" + name
                    + "') - skipped");
                continue;
            }

            Map<Enchantment, Integer> enchantments = new LinkedHashMap<>();
            if (entry.get("enchantments") instanceof Map<?, ?> rawEnchants) {
                for (Map.Entry<?, ?> e : rawEnchants.entrySet()) {
                    String key = String.valueOf(e.getKey()).toLowerCase();
                    NamespacedKey namespacedKey = NamespacedKey.fromString(key.contains(":") ? key : "minecraft:" + key);
                    Enchantment enchantment = namespacedKey == null ? null : Registry.ENCHANTMENT.get(namespacedKey);
                    int level = e.getValue() instanceof Number number ? number.intValue() : 0;
                    if (enchantment == null || level <= 0) {
                        NexoAddon.getInstance().getLogger().warning("Invalid mode_switch enchantment '" + e.getKey()
                            + ": " + e.getValue() + "' in mode '" + name + "' - skipped");
                        continue;
                    }
                    enchantments.put(enchantment, level);
                }
            }

            Object rawLore = entry.get("lore");
            String lore = rawLore == null || String.valueOf(rawLore).isBlank() ? null : String.valueOf(rawLore);
            Sound sound = resolveSound(entry.get("sound") == null ? null : String.valueOf(entry.get("sound")),
                "mode_switch");
            modes.add(new ModeSwitchMechanic.Mode(name, enchantments, lore, sound));
        }
        if (modes.size() < 2) {
            NexoAddon.getInstance().getLogger().warning("mode_switch needs at least 2 valid modes - mechanic not loaded");
            return;
        }

        mechanic.setModeSwitchMechanic(trigger, cooldownSeconds, modes);
    }

    public static void loadContainerSortMechanic(ConfigurationSection section, Mechanics mechanic) {
        ConfigurationSection base = section.getConfigurationSection("Mechanics.container_sort");
        if (base == null) return;
        ContainerSortPlanner.Mode mode;
        ContainerSortPlanner.Mode then;
        ContainerSortMechanic.SortTarget target;
        ContainerSortMechanic.InventoryTrigger trigger;
        try {
            mode = containerSortEnum(ContainerSortPlanner.Mode.class, base, "mode", "type", "type, amount or category");
            then = containerSortEnum(ContainerSortPlanner.Mode.class, base, "then", "type", "type or amount");
            if (then == ContainerSortPlanner.Mode.CATEGORY) {
                throw new IllegalArgumentException("then: expected type or amount");
            }
            target = containerSortEnum(ContainerSortMechanic.SortTarget.class, base, "target", "container",
                "container, inventory or both");
            trigger = containerSortEnum(ContainerSortMechanic.InventoryTrigger.class, base, "inventory_trigger",
                "shift_right_click_air", "right_click_air, shift_right_click_air or shift_left_click_air");
        } catch (IllegalArgumentException e) {
            NexoAddon.getInstance().getLogger().warning("Invalid container_sort of '" + section.getName() + "': "
                + e.getMessage() + " - mechanic not loaded");
            return;
        }
        Map<String, String> messages = new HashMap<>();
        for (String key : Messages.names("container_sort")) {
            if (base.isString("messages." + key)) messages.put(key, base.getString("messages." + key));
        }
        String permission = base.getString("permission");
        mechanic.setContainerSortMechanic(new ContainerSortMechanic(mode, then, target, trigger,
            parseCooldownSeconds(base, "cooldown", 0), permission == null || permission.isBlank() ? null : permission,
            resolveSound(base.getString("sound"), "container_sort"), Map.copyOf(messages), MechanicLimits.fromSection(base)));
    }

    public static void loadItemStorageMechanic(ConfigurationSection section, Mechanics mechanic) {
        ConfigurationSection base = section.getConfigurationSection("Mechanics.item_storage");
        if (base == null) return;
        try {
            if (section.contains("Mechanics.uniqueid.enabled") && !section.getBoolean("Mechanics.uniqueid.enabled")) {
                throw new IllegalArgumentException("uniqueid.enabled: item_storage needs unique ids, it must not be false");
            }
            mechanic.setItemStorageMechanic(zone.vao.nexoAddon.items.storage.ItemStorageMechanic.fromSection(base,
                s -> ConfigParsers.parseDropFilter(s, "filter")));
            // Without its own id a storage item could stack and be duplicated.
            if (mechanic.getUniqueId() == null) mechanic.setUniqueId(true);
            // A stack shares one id, so a split stack would duplicate the content: never stackable.
            final var builder = com.nexomc.nexo.api.NexoItems.itemFromId(section.getName());
            if (builder != null) builder.maxStackSize(1).regenerateItem();
        } catch (IllegalArgumentException e) {
            NexoAddon.getInstance().getLogger().warning("Invalid item_storage of '" + section.getName() + "': "
                + e.getMessage() + " - mechanic not loaded");
        }
    }

    private static <E extends Enum<E>> E containerSortEnum(Class<E> type, ConfigurationSection base, String key,
                                                           String fallback, String expected) {
        Object raw = base.get(key);
        String text = raw == null ? fallback : raw.toString().trim();
        try {
            return Enum.valueOf(type, text.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(key + ": invalid value '" + raw + "' (expected " + expected + ")");
        }
    }

    public static void loadPortableInventoryMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.portable_inventory")) {
            return;
        }
        String base = "Mechanics.portable_inventory.";
        String typeRaw = section.getString(base + "type", "WORKBENCH");
        InventoryType type;
        try {
            type = InventoryType.valueOf(typeRaw.toUpperCase());
        } catch (IllegalArgumentException e) {
            NexoAddon.getInstance().getLogger().warning("Invalid portable_inventory type '" + typeRaw
                + "' - mechanic not loaded");
            return;
        }

        String titleRaw = section.getString(base + "title");
        Component title = titleRaw == null || titleRaw.isEmpty()
            ? type.defaultTitle() : MiniMessage.miniMessage().deserialize(titleRaw);

        if (section.contains(base + "require_not_in_combat")) {
            NexoAddon.getInstance().getLogger().warning("portable_inventory.require_not_in_combat is not supported "
                + "(no combat tag in NexoAddon) - ignored");
        }

        int cooldownSeconds = parseCooldownSeconds(section, base + "cooldown", 0);
        boolean cancelBlockInteraction = section.getBoolean(base + "cancel_block_interaction", false);
        String permission = section.getString(base + "permission", section.getString(base + "require_permission", ""));
        MechanicLimits limits = MechanicLimits.fromSection(section.getConfigurationSection("Mechanics.portable_inventory"));

        mechanic.setPortableInventoryMechanic(
            new zone.vao.nexoAddon.items.mechanics.InventoryType(type, title), cooldownSeconds,
            cancelBlockInteraction, permission == null || permission.isBlank() ? null : permission, limits);
    }

    public static void loadDurabilityRegenMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.durability_regen")) {
            return;
        }
        String base = "Mechanics.durability_regen.";
        String slot = section.getString(base + "slot", "offhand").toLowerCase();
        if (!DurabilityRegenMechanic.SLOTS.contains(slot)) {
            NexoAddon.getInstance().getLogger().warning("Invalid durability_regen slot '" + slot
                + "' (mainhand|offhand|armor_head|armor_chest|armor_legs|armor_feet) - mechanic not loaded");
            return;
        }
        String target = section.getString(base + "target", "mainhand").toLowerCase();
        if (!DurabilityRegenMechanic.TARGETS.contains(target)) {
            NexoAddon.getInstance().getLogger().warning("Invalid durability_regen target '" + target
                + "' (mainhand|offhand|both) - mechanic not loaded");
            return;
        }
        int intervalSeconds = Math.max(1, section.getInt(base + "interval_seconds", 10));
        int amount = Math.max(1, section.getInt(base + "amount", 1));
        boolean excludeSelf = section.getBoolean(base + "exclude_self", true);

        DurabilityRegenMechanic.ItemFilter whitelist = parseItemFilter(section.getStringList(base + "whitelist"), "whitelist");
        DurabilityRegenMechanic.ItemFilter blacklist = parseItemFilter(section.getStringList(base + "blacklist"), "blacklist");
        MechanicLimits limits = MechanicLimits.fromSection(section.getConfigurationSection("Mechanics.durability_regen"));

        mechanic.setDurabilityRegenMechanic(slot, target, intervalSeconds, amount, excludeSelf, whitelist, blacklist, limits);
    }

    /** Vanilla-Material hat Vorrang, sonst Nexo-ID; {@code nexo:<id>} erzwingt Nexo. */
    static DurabilityRegenMechanic.ItemFilter parseItemFilter(List<String> raw, String name) {
        if (raw.isEmpty()) {
            return DurabilityRegenMechanic.ItemFilter.EMPTY;
        }
        Set<Material> materials = new HashSet<>();
        Set<String> nexoIds = new HashSet<>();
        for (String entry : raw) {
            String text = entry.trim();
            boolean forceNexo = text.toLowerCase().startsWith("nexo:");
            if (forceNexo) {
                text = text.substring(5);
            } else {
                Material material = Material.matchMaterial(text);
                if (material != null) {
                    materials.add(material);
                    continue;
                }
            }
            if (NexoItems.exists(text)) {
                nexoIds.add(text);
            } else {
                NexoAddon.getInstance().getLogger()
                    .warning("Unknown item '" + entry + "' in durability_regen " + name + " - ignored");
            }
        }
        return new DurabilityRegenMechanic.ItemFilter(Set.copyOf(materials), Set.copyOf(nexoIds));
    }
}
