package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Öffnet beim Rechtsklick mit dem Item ein virtuelles Inventar (Werkbank, Amboss, Endertruhe, ...). Die
 * Öffnungs-Logik liegt in {@link InventoryType#open(Player)} und wird mit der {@code inventoryType}-Mechanic geteilt.
 */
public record PortableInventoryMechanic(InventoryType inventory, int cooldownSeconds, boolean cancelBlockInteraction,
                                        @Nullable String permission, MechanicLimits limits) {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    public static class PortableInventoryMechanicListener implements Listener {
        private static final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

        // HIGH: Nach Mechanics, die den Block-Klick schon verbraucht haben.
        @EventHandler(priority = EventPriority.HIGH)
        public void onInteract(PlayerInteractEvent event) {
            if (event.getHand() != EquipmentSlot.HAND) return;
            Action action = event.getAction();
            if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

            Player player = event.getPlayer();
            ItemStack item = player.getInventory().getItemInMainHand();
            PortableInventoryMechanic mechanic = resolve(item);
            if (mechanic == null) return;

            // Das Item selbst wird nie platziert/benutzt, egal ob die Mechanic gleich auslöst
            event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);

            if (action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
                if (mechanic.cancelBlockInteraction()) {
                    event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
                } else if (event.getClickedBlock().getType().isInteractable() && !player.isSneaking()) {
                    // Block (Truhe, Tür, ...) darf seine Interaktion behalten -> Item öffnet nichts
                    return;
                }
            }

            if (!mechanic.limits().isAllowedFor(player)) return;
            if (mechanic.permission() != null && !player.hasPermission(mechanic.permission())) {
                player.sendActionBar(MINI.deserialize("<red>Dafür fehlt dir die Berechtigung."));
                return;
            }

            UUID id = player.getUniqueId();
            long now = System.currentTimeMillis();
            long remaining = remainingCooldown(id, mechanic.cooldownSeconds(), now);
            if (remaining > 0) {
                player.sendActionBar(MINI.deserialize("<red>Noch <bold>" + ((remaining + 999) / 1000)
                    + "s</bold> Cooldown!"));
                return;
            }

            if (mechanic.limits().tryUse(item) == MechanicLimits.UseResult.EMPTY) return;
            player.getInventory().setItemInMainHand(item);

            if (mechanic.cooldownSeconds() > 0) {
                cooldowns.put(id, now);
            }
            mechanic.inventory().open(player);
        }

        // Absicherung: Basismaterial ist evtl. doch platzierbar (z. B. wenn ein anderes Plugin den Interact-Cancel umgeht)
        @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
        public void onPlace(BlockPlaceEvent event) {
            if (resolve(event.getItemInHand()) != null) {
                event.setCancelled(true);
            }
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent event) {
            cooldowns.remove(event.getPlayer().getUniqueId());
        }

        private static long remainingCooldown(UUID id, int cooldownSeconds, long now) {
            if (cooldownSeconds <= 0) return 0;
            Long last = cooldowns.get(id);
            if (last == null) return 0;
            long total = cooldownSeconds * 1000L;
            long elapsed = now - last;
            return elapsed >= total ? 0 : total - elapsed;
        }

        @Nullable
        private static PortableInventoryMechanic resolve(@Nullable ItemStack item) {
            String id = NexoItems.idFromItem(item);
            if (id == null) return null;
            Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(id);
            if (mechanics == null) return null;
            return mechanics.getPortableInventoryMechanic();
        }
    }
}
