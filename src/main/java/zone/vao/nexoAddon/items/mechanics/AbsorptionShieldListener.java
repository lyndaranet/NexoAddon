package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

/** Right-click explicitly requests a shield; merely equipping an item never grants protection. */
public final class AbsorptionShieldListener implements Listener {
    private final AbsorptionShieldManager shields;
    public AbsorptionShieldListener(AbsorptionShieldManager shields) { this.shields = shields; }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.useItemInHand() == Event.Result.DENY
            || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) return;
        var player = event.getPlayer();
        var plugin = NexoAddon.getInstance();
        var equipment = EquipmentSetEvaluator.snapshot(player, NexoItems::idFromItem);
        for (EquipmentSlot physical : EquipmentSetEvaluator.SLOTS) {
            String id = equipment.get(physical);
            Mechanics source = id == null ? null : plugin.getMechanics().get(id);
            AbsorptionShieldMechanic m = source == null ? null : source.getAbsorptionShieldMechanic();
            if (m == null || !EquipmentConditions.matches(player, m.slot(), physical, m.limits(), m.sets(), equipment,
                itemId -> plugin.getMechanics().containsKey(itemId) ? plugin.getMechanics().get(itemId).getEquipmentSets() : java.util.Set.of())) continue;
            var cooldown = PersistentCooldowns.key("absorption_shield", m.id());
            if (PersistentCooldowns.active(player, cooldown, System.currentTimeMillis())) return;
            var bound = EquipmentBinding.capture(player, physical, id, m.slot(), m.limits(), m.sets(), NexoItems::idFromItem,
                CraftItemStack::unwrap, itemId -> plugin.getMechanics().containsKey(itemId) ? plugin.getMechanics().get(itemId).getEquipmentSets() : java.util.Set.of(),
                () -> plugin.getMechanics().get(id) == source && source.getAbsorptionShieldMechanic() == m);
            if (shields.activate(player, "item:" + m.id(), m.shield(), bound) && m.cooldownSeconds() > 0) {
                PersistentCooldowns.start(player, cooldown, System.currentTimeMillis() + m.cooldownSeconds() * 1000L);
            }
            return; // deterministic source selection; failed sources do not fan out into competing grants
        }
    }
}
