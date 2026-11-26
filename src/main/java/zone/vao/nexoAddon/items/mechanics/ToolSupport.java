package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

import java.util.List;

/** Gemeinsames der Haupthand-Werkzeuge builder_wand, random_place, area_plant und measure. */
final class ToolSupport {
    private ToolSupport() {
    }

    /** Welt, Job-Voraussetzung und Equipment-Sets des Werkzeugs in der Haupthand. */
    static boolean allowed(final Player player, final MechanicLimits limits, final List<EquipmentSetCondition> sets) {
        return EquipmentConditions.matches(player, "mainhand", EquipmentSlot.HAND, limits, sets,
            EquipmentSetEvaluator.snapshot(player, NexoItems::idFromItem), ItemMechanics::memberships);
    }

    /**
     * Bucht {@code times} Nutzungen vom Werkzeug in der Haupthand ab. Wurde das Item seit {@code before} durch einen
     * Callback ersetzt, wird nichts überschrieben.
     */
    static void charge(final Player player, final ItemStack before, final MechanicLimits limits, final int times) {
        if (!limits.hasUses()) {
            return;
        }
        final ItemStack hand = player.getInventory().getItemInMainHand();
        if (!hand.isSimilar(before)) {
            return;
        }
        final ItemStack charged = hand.clone();
        for (int i = 0; i < times; i++) {
            final MechanicLimits.UseResult result = limits.tryUse(charged);
            if (result == MechanicLimits.UseResult.EMPTY || result == MechanicLimits.UseResult.LAST_USE) {
                break;
            }
        }
        player.getInventory().setItemInMainHand(charged.getAmount() <= 0 ? null : charged);
    }
}
