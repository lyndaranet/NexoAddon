package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/** Bind a finite action to its original equipped source while sharing the standard prerequisites. */
final class EquipmentBinding {
    private EquipmentBinding() {}

    static BooleanSupplier capture(Player player, EquipmentSlot physical, String id, String slot, MechanicLimits limits,
                                   List<EquipmentSetCondition> sets, Function<ItemStack, String> ids,
                                   Function<ItemStack, Object> identity, Function<String, Set<String>> memberships,
                                   BooleanSupplier sameDefinition) {
        ItemStack original = player.getInventory().getItem(physical);
        Object instance = identity.apply(original);
        return () -> {
            ItemStack current = player.getInventory().getItem(physical);
            return sameDefinition.getAsBoolean() && current != null && current.getAmount() > 0 && !current.getType().isAir()
                && id.equals(ids.apply(current)) && identity.apply(current) == instance
                && EquipmentConditions.matches(player, slot, physical, limits, sets,
                    EquipmentSetEvaluator.snapshot(player, ids), memberships);
        };
    }
}
