package zone.vao.nexoAddon.items.conditions;

import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Shared slot, world/job and set prerequisites for equipped mechanics. */
public final class EquipmentConditions {
    private EquipmentConditions() {}

    public static boolean matches(Player player, String configuredSlot, EquipmentSlot slot, MechanicLimits limits,
                                  List<EquipmentSetCondition> sets, Map<EquipmentSlot, String> equipment,
                                  Function<String, Set<String>> memberships) {
        return slotMatches(configuredSlot, slot) && limits.isAllowedFor(player)
            && EquipmentSetEvaluator.matches(sets, equipment, memberships);
    }

    public static boolean slotMatches(String configured, EquipmentSlot slot) {
        return switch (configured.toLowerCase(Locale.ROOT)) {
            case "any" -> slot == EquipmentSlot.HAND || slot == EquipmentSlot.OFF_HAND;
            case "mainhand" -> slot == EquipmentSlot.HAND;
            case "offhand" -> slot == EquipmentSlot.OFF_HAND;
            case "armor_head" -> slot == EquipmentSlot.HEAD;
            case "armor_chest" -> slot == EquipmentSlot.CHEST;
            case "armor_legs" -> slot == EquipmentSlot.LEGS;
            case "armor_feet" -> slot == EquipmentSlot.FEET;
            default -> false;
        };
    }
}
