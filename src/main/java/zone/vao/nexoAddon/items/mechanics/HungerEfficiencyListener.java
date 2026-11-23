package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityExhaustionEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

import java.util.Collection;
import java.util.Set;
import java.util.function.Function;

/**
 * Scales the current event's exhaustion value; food and saturation are never set. Equipment and conditions are read per
 * event, so nothing is cached or scheduled. The strongest valid source wins, sources never multiply.
 */
public final class HungerEfficiencyListener implements Listener {
    private final Function<ItemStack, String> ids;
    private final Function<String, HungerEfficiencyMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private volatile boolean active = true;

    public HungerEfficiencyListener() {
        this(NexoItems::idFromItem, id -> {
            var m = NexoAddon.getInstance().getMechanics().get(id);
            return m == null ? null : m.getHungerEfficiencyMechanic();
        }, id -> {
            var m = NexoAddon.getInstance().getMechanics().get(id);
            return m == null ? Set.of() : m.getEquipmentSets();
        });
    }

    HungerEfficiencyListener(Function<ItemStack, String> ids, Function<String, HungerEfficiencyMechanic> mechanics,
                             Function<String, Set<String>> memberships) {
        this.ids = ids; this.mechanics = mechanics; this.memberships = memberships;
    }

    /** Cheap fast path: with no configured item the per-move events cost one volatile read. */
    public void reload(Collection<Mechanics> sources) {
        active = sources.stream().anyMatch(m -> m.getHungerEfficiencyMechanic() != null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExhaustion(EntityExhaustionEvent event) {
        if (!active || !(event.getEntity() instanceof Player player)) return;
        float current = event.getExhaustion();
        if (!Float.isFinite(current) || current <= 0) return; // other plugins' zero/negative values stay untouched
        double percent = strongest(player, event.getExhaustionReason());
        if (percent <= 0) return;
        event.setExhaustion(percent >= 100 ? 0f : (float) (current * (1 - percent / 100)));
    }

    double strongest(Player player, EntityExhaustionEvent.ExhaustionReason reason) {
        var equipment = EquipmentSetEvaluator.snapshot(player, ids);
        double best = 0;
        for (EquipmentSlot physical : EquipmentSetEvaluator.SLOTS) {
            String id = equipment.get(physical);
            HungerEfficiencyMechanic m = id == null ? null : mechanics.apply(id);
            if (m == null) continue;
            double percent = m.percentFor(reason);
            if (percent > best && EquipmentConditions.matches(player, m.slot(), physical, m.limits(), m.sets(), equipment, memberships)) best = percent;
        }
        return best;
    }
}
