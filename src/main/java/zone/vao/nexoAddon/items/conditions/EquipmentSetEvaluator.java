package zone.vao.nexoAddon.items.conditions;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Shared, stateless equipment evaluation; no passive-effect or scheduler dependency. */
public final class EquipmentSetEvaluator {
    public static final List<EquipmentSlot> SLOTS = List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND,
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

    private EquipmentSetEvaluator() {}

    /** Snapshot only equipped, non-empty stacks. A stack contributes exactly one physical slot. */
    public static Map<EquipmentSlot, String> snapshot(Player player, Function<ItemStack, String> itemId) {
        Map<EquipmentSlot, String> result = new EnumMap<>(EquipmentSlot.class);
        for (EquipmentSlot slot : SLOTS) {
            ItemStack item = player.getInventory().getItem(slot);
            if (item == null || item.getType().isAir() || item.getAmount() <= 0) continue;
            String id = itemId.apply(item);
            if (id != null) result.put(slot, id);
        }
        return Collections.unmodifiableMap(result);
    }

    /** Membership is resolved at evaluation time, so reloading definitions needs no evaluator cache. */
    public static boolean matches(List<EquipmentSetCondition> conditions, Map<EquipmentSlot, String> equipment,
                                  Function<String, Set<String>> memberships) {
        for (EquipmentSetCondition condition : conditions) {
            int count = 0;
            Set<String> parts = new HashSet<>();
            for (EquipmentSlot slot : condition.slots()) {
                String id = equipment.get(slot);
                if (id == null) continue;
                Set<String> sets = memberships.apply(id);
                if (sets == null || !sets.contains(condition.set())) continue;
                count++;
                parts.add(id);
            }
            if (count < condition.minParts() || !parts.containsAll(condition.requiredParts())) return false;
        }
        return true;
    }
}
