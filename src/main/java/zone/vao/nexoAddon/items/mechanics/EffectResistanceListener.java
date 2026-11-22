package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

import java.util.*;
import java.util.function.Function;

/** Intercepts new applications only; never removes a type or edits a running/hidden instance. */
public final class EffectResistanceListener implements Listener {
    @FunctionalInterface interface Apply {
        boolean apply(Player player, PotionEffect effect, EntityPotionEffectEvent.Cause cause);
    }

    private final Function<ItemStack, String> itemId;
    private final Function<String, EffectResistanceMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final Apply apply;
    private final Map<EntityPotionEffectEvent, Boolean> handled = Collections.synchronizedMap(new WeakHashMap<>());

    public EffectResistanceListener() {
        this(NexoItems::idFromItem, id -> {
            Mechanics m = NexoAddon.getInstance().getMechanics().get(id);
            return m == null ? null : m.getEffectResistanceMechanic();
        }, id -> {
            Mechanics m = NexoAddon.getInstance().getMechanics().get(id);
            return m == null ? Set.of() : m.getEquipmentSets();
        }, PotionApplications::nativeApply);
    }

    EffectResistanceListener(Function<ItemStack, String> itemId, Function<String, EffectResistanceMechanic> mechanics,
                             Function<String, Set<String>> memberships, Apply apply) {
        this.itemId = itemId; this.mechanics = mechanics; this.memberships = memberships; this.apply = apply;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onStart(EntityPotionEffectEvent event) { PotionApplications.bind(event); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChange(EntityPotionEffectEvent event) {
        if (!(event.getEntity() instanceof Player player) || event.isCancelled() || event.getNewEffect() == null
            || (event.getAction() != EntityPotionEffectEvent.Action.ADDED && event.getAction() != EntityPotionEffectEvent.Action.CHANGED)
            || event.getCause() == EntityPotionEffectEvent.Cause.EXPIRATION || PotionApplications.isInternal(event)
            || handled.putIfAbsent(event, Boolean.TRUE) != null) return;
        PotionEffect incoming = event.getNewEffect();
        Map<EquipmentSlot, String> equipment = EquipmentSetEvaluator.snapshot(player, itemId);
        EffectResistanceMechanic.Resistance best = null;
        int duration = incoming.getDuration();
        // First physical slot wins ties. Evaluate resulting duration because minima can change the winner.
        for (EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            String id = equipment.get(slot);
            EffectResistanceMechanic mechanic = id == null ? null : mechanics.apply(id);
            if (mechanic == null || mechanic.ignoreCauses().contains(event.getCause())
                || !EquipmentConditions.matches(player, mechanic.slot(), slot, mechanic.limits(), mechanic.sets(), equipment, memberships)) continue;
            var resistance = mechanic.effects().get(incoming.getType());
            if (resistance == null) continue;
            int reduced = resistance.duration(incoming.getDuration());
            if (resistance.immune() || (reduced >= 0 && (duration < 0 || reduced < duration))) {
                best = resistance; duration = reduced;
                if (resistance.immune()) break;
            }
        }
        if (best == null) return;
        event.setCancelled(true); // Cancellation leaves the visible effect and its entire hidden chain intact.
        if (best.immune() || duration == 0) { PotionApplications.replaced(event, false); return; }
        PotionEffect shortened = new PotionEffect(incoming.getType(), duration, incoming.getAmplifier(),
            incoming.isAmbient(), incoming.hasParticles(), incoming.hasIcon());
        boolean result = PotionApplications.internal(player, shortened, event.getCause(),
            () -> apply.apply(player, shortened, event.getCause()));
        PotionApplications.replaced(event, result);
    }
}
