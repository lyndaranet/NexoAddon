package zone.vao.nexoAddon.items.furniture;

import com.nexomc.nexo.api.events.furniture.NexoFurnitureInteractEvent;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.Vector;
import org.jspecify.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.furniture.FurnitureGeometry.Vec;
import zone.vao.nexoAddon.items.mechanics.BeamCore;
import zone.vao.nexoAddon.items.mechanics.ItemCooldowns;
import zone.vao.nexoAddon.utils.ItemProtection;
import zone.vao.nexoAddon.utils.Messages;

/**
 * Löst die Fähigkeit eines Furnitures bei Klick aus. Rein ereignisgesteuert: kein Task, kein Zustand im Chunk, der
 * Cooldown liegt pro Spieler und Furniture-Instanz im Speicher und verschwindet beim Verlassen des Servers.
 *
 * <p>Das Nexo-Ereignis wird weder abgebrochen noch verändert (kein {@code setUse*}/{@code setCan*}): Nexos eigene
 * Interaktionen (Zustände, Licht, Sitzen) laufen unverändert weiter. Der Listener läuft bei {@code MONITOR} und
 * ignoriert abgebrochene oder verweigerte Interaktionen, also auch solche, die ein Schutz-Plugin gestoppt hat.
 */
public final class FurnitureAbilityListener implements Listener {

    private final ItemCooldowns cooldowns = new ItemCooldowns();

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInteract(final NexoFurnitureInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getUseFurniture() == Event.Result.DENY) {
            return;
        }
        final Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(event.getMechanic().getItemID());
        final FurnitureAbilityTrigger trigger = mechanics == null ? null : mechanics.getFurnitureAbilityTrigger();
        if (trigger == null) {
            return;
        }
        final Player player = event.getPlayer();
        if (trigger.click() == FurnitureAbilityTrigger.Click.SHIFT_RIGHT_CLICK && !player.isSneaking()) {
            return;
        }
        trigger(player, event.getBaseEntity(), trigger);
    }

    void trigger(final Player player, final ItemDisplay furniture, final FurnitureAbilityTrigger trigger) {
        final Location at = furniture.getLocation();
        if (!trigger.limits().isAllowedFor(player)) {
            return;
        }
        if (trigger.permission() != null && !player.hasPermission(trigger.permission())) {
            Messages.send(player, "furniture_ability.denied");
            return;
        }
        if (!ItemProtection.canInteract(player, at)) {
            Messages.send(player, "furniture_ability.denied");
            return;
        }
        if (!BeamCore.conditionsMet(player, trigger.beam())) {
            Messages.send(player, "furniture_ability.conditions");
            return;
        }
        final UUID instance = furniture.getUniqueId();
        final long now = System.currentTimeMillis();
        final long remaining = cooldowns.remainingMillisFor(player.getUniqueId(), instance.toString(),
            trigger.cooldownSeconds(), now);
        if (remaining > 0) {
            Messages.send(player, "furniture_ability.cooldown", (remaining + 999) / 1000);
            return;
        }
        final Vec start = FurnitureGeometry.start(at.getX(), at.getY(), at.getZ(), at.getYaw(),
            trigger.offset().right(), trigger.offset().up(), trigger.offset().forward());
        final Vector direction = direction(player, at, trigger.from());
        final Location origin = new Location(at.getWorld(), start.x(), start.y(), start.z());
        // Ability dispatch: add further abilities as cases here.
        switch (trigger.ability()) {
            case BEAM -> BeamCore.execute(player, trigger.beam(), origin, direction,
                new BeamCore.Limits(trigger.maxRange(), trigger.maxParticles(), true));
        }
        if (trigger.cooldownSeconds() > 0) {
            cooldowns.start(player.getUniqueId(), instance.toString(), now);
        }
    }

    private static Vector direction(final Player player, final Location furniture,
                                    final FurnitureAbilityTrigger.Origin from) {
        if (from == FurnitureAbilityTrigger.Origin.EYE_OF_PLAYER) {
            return player.getEyeLocation().getDirection();
        }
        final Vec front = FurnitureGeometry.front(furniture.getYaw());
        return new Vector(front.x(), front.y(), front.z());
    }

    @EventHandler
    public void onQuit(final PlayerQuitEvent event) {
        cooldowns.clear(event.getPlayer().getUniqueId());
    }
}
