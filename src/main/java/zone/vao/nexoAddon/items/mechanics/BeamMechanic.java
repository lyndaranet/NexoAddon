package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import java.util.List;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.AreaAbilityMechanic.AbilityEffect;

/**
 * Generic beam mechanic — ray-marches a visible particle beam in the player's look direction,
 * applying hit actions to entities (and optionally piercing blocks/entities) along the path.
 * One config block ({@code Mechanics.beam}).
 */
public record BeamMechanic(String trigger, int cooldownSeconds, double range, double width, double height,
                           boolean pierce, boolean pierceBlocks, double damage, double knockback,
                           List<AbilityEffect> effects, List<String> commands, List<AbilityEffect> selfEffects,
                           double selfDamage, BeamConditions conditions, List<BeamSegment> beamSegments,
                           @Nullable Particle hitParticle, @Nullable Sound sound, @Nullable Sound soundHit) {

    public static final String TRIGGER_RIGHT_CLICK = "right_click";
    public static final String TRIGGER_SHIFT_RIGHT_CLICK = "shift_right_click";
    public static final String TRIGGER_LEFT_CLICK = "left_click";
    public static final String TRIGGER_ON_HIT = "on_hit";

    public record BeamSegment(int fromPct, int toPct, Particle particle, int count) {
    }

    public record BeamConditions(boolean requireSneaking, int requireHealthBelowPercent,
                                 @Nullable String requirePermission) implements AbilityActions.Requirements {
    }

    public static class BeamMechanicListener implements Listener {

        private static final ItemCooldowns cooldowns = new ItemCooldowns();

        @EventHandler
        public void onInteract(PlayerInteractEvent event) {
            if (event.getHand() != EquipmentSlot.HAND) {
                return;
            }
            Action action = event.getAction();
            boolean right = action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK;
            boolean left = action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK;
            if (!right && !left) {
                return;
            }

            Player player = event.getPlayer();
            BeamMechanic mechanic = resolve(event.getItem());
            if (mechanic == null) {
                return;
            }

            switch (mechanic.trigger()) {
                case TRIGGER_RIGHT_CLICK -> {
                    if (!right) return;
                }
                case TRIGGER_SHIFT_RIGHT_CLICK -> {
                    if (!right || !player.isSneaking()) return;
                }
                case TRIGGER_LEFT_CLICK -> {
                    if (!left) return;
                }
                default -> {
                    return;
                }
            }

            handleBeam(player, mechanic, NexoItems.idFromItem(event.getItem()), player.getEyeLocation());
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onEntityDamage(EntityDamageByEntityEvent event) {
            if (!(event.getDamager() instanceof Player player)) {
                return;
            }
            if (!(event.getEntity() instanceof LivingEntity hit)) {
                return;
            }
            BeamMechanic mechanic = resolve(player.getEquipment().getItemInMainHand());
            if (mechanic == null || !TRIGGER_ON_HIT.equals(mechanic.trigger())) {
                return;
            }
            // Beam originates from the struck entity, travelling in the player's look direction.
            Location start = hit.getLocation().clone();
            start.setY(hit.getEyeLocation().getY());
            handleBeam(player, mechanic, NexoItems.idFromItem(player.getEquipment().getItemInMainHand()), start);
        }

        // --- Core ------------------------------------------------------------

        private static void handleBeam(Player player, BeamMechanic mechanic, @Nullable String itemId, Location start) {
            UUID playerId = player.getUniqueId();

            if (!AbilityActions.conditionsMet(player, mechanic.conditions())) {
                AbilityActions.actionBar(player, "<red>Du kannst das gerade nicht benutzen.");
                return;
            }

            long now = System.currentTimeMillis();
            long remainingMs = cooldowns.remainingMillisFor(playerId, itemId, mechanic.cooldownSeconds(), now);
            if (remainingMs > 0) {
                long remainingSeconds = (remainingMs + 999) / 1000;
                AbilityActions.actionBar(player, "<red>Noch <bold>" + remainingSeconds + "s</bold> Cooldown!");
                return;
            }

            BeamCore.execute(player, mechanic, start, player.getEyeLocation().getDirection(),
                BeamCore.Limits.UNLIMITED);

            if (mechanic.cooldownSeconds() > 0) {
                cooldowns.start(playerId, itemId, now);
            }
        }

        // --- Shared helpers --------------------------------------------------

        @Nullable
        private static BeamMechanic resolve(@Nullable ItemStack item) {
            String id = NexoItems.idFromItem(item);
            if (id == null) {
                return null;
            }
            Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(id);
            if (mechanics == null) {
                return null;
            }
            return mechanics.getBeamMechanic();
        }
    }
}
