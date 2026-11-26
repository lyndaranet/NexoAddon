package zone.vao.nexoAddon.utils.config;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.EquipmentSlot;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;

/** Reusable parser. Invalid explicit requirements fail closed instead of becoming unconditional. */
public final class EquipmentSetConfig {
    private EquipmentSetConfig() {}

    public static Set<String> memberships(ConfigurationSection item) {
        Object raw = item.get("Mechanics.equipment_sets");
        return raw == null ? Set.of() : ids(raw, "Mechanics.equipment_sets");
    }

    public static List<EquipmentSetCondition> conditions(ConfigurationSection section, String path) {
        if (!section.contains(path)) return List.of();
        Object raw = section.get(path);
        if (!(raw instanceof List<?> list)) throw new IllegalArgumentException(path + " must be a list");
        List<EquipmentSetCondition> result = new ArrayList<>();
        for (Object element : list) {
            if (!(element instanceof Map<?, ?> entry)) throw new IllegalArgumentException(path + " entries must be maps");
            for (Object key : entry.keySet()) {
                if (!(key instanceof String) || !Set.of("set", "min_parts", "slots", "required_parts").contains(key)) {
                    throw new IllegalArgumentException(path + ": unknown key " + key);
                }
            }
            if (!(entry.get("set") instanceof String name) || name.isBlank()) {
                throw new IllegalArgumentException(path + ": set must be a non-empty ID");
            }
            int min = 1;
            if (entry.containsKey("min_parts")) {
                Object value = entry.get("min_parts");
                if (!(value instanceof Number number) || !Double.isFinite(number.doubleValue())
                    || number.doubleValue() != number.intValue()) {
                    throw new IllegalArgumentException(path + ": min_parts must be a whole number");
                }
                min = number.intValue();
            }
            Set<EquipmentSlot> slots = EnumSet.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
            if (entry.containsKey("slots")) {
                slots = EnumSet.noneOf(EquipmentSlot.class);
                for (String slot : ids(entry.get("slots"), path + ".slots")) slots.add(slot(slot));
            }
            Set<String> parts = entry.containsKey("required_parts")
                ? ids(entry.get("required_parts"), path + ".required_parts") : Set.of();
            result.add(new EquipmentSetCondition(name, min, slots, parts));
        }
        return List.copyOf(result);
    }

    private static Set<String> ids(Object raw, String path) {
        if (!(raw instanceof List<?> list)) throw new IllegalArgumentException(path + " must be a list of IDs");
        Set<String> result = new LinkedHashSet<>();
        for (Object value : list) {
            if (!(value instanceof String id) || id.isBlank()) throw new IllegalArgumentException(path + " needs non-empty IDs");
            result.add(id);
        }
        return Set.copyOf(result);
    }

    private static EquipmentSlot slot(String slot) {
        return switch (slot.toLowerCase(Locale.ROOT)) {
            case "mainhand" -> EquipmentSlot.HAND;
            case "offhand" -> EquipmentSlot.OFF_HAND;
            case "armor_head" -> EquipmentSlot.HEAD;
            case "armor_chest" -> EquipmentSlot.CHEST;
            case "armor_legs" -> EquipmentSlot.LEGS;
            case "armor_feet" -> EquipmentSlot.FEET;
            default -> throw new IllegalArgumentException("Unknown equipment set slot: " + slot);
        };
    }
}
