package zone.vao.nexoAddon.items.conditions;

import org.bukkit.inventory.EquipmentSlot;

import java.util.Set;

/** One set requirement. Multiple requirements are combined with AND. IDs are case-sensitive. */
public record EquipmentSetCondition(String set, int minParts, Set<EquipmentSlot> slots, Set<String> requiredParts) {
    public EquipmentSetCondition {
        if (set == null || set.isBlank()) throw new IllegalArgumentException("set must be a non-empty ID");
        slots = Set.copyOf(slots);
        requiredParts = Set.copyOf(requiredParts);
        if (slots.isEmpty() || minParts < 1 || minParts > slots.size() || requiredParts.size() > slots.size()) {
            throw new IllegalArgumentException("min_parts/required_parts must fit the non-empty slots list");
        }
    }
}
