package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Talisman der Erneuerung: repariert passiv alle {@code intervalSeconds} {@code amount} Haltbarkeit
 * an den Werkzeugen in Haupt-/Nebenhand, solange das Item im konfigurierten Slot liegt.
 *
 * @param slot       mainhand | offhand | armor_head | armor_chest | armor_legs | armor_feet
 * @param target     mainhand | offhand | both
 * @param whitelist  nur diese Items reparieren (leer = alle)
 * @param blacklist  diese Items nie reparieren
 */
public record DurabilityRegenMechanic(String slot, String target, int intervalSeconds, int amount,
                                      boolean excludeSelf, ItemFilter whitelist, ItemFilter blacklist,
                                      MechanicLimits limits) {

    public static final Set<String> SLOTS =
        Set.of("mainhand", "offhand", "armor_head", "armor_chest", "armor_legs", "armor_feet");
    public static final Set<String> TARGETS = Set.of("mainhand", "offhand", "both");

    /** Vanilla-Materialien und Nexo-IDs, gegen die ein Item geprüft wird. */
    public record ItemFilter(Set<Material> materials, Set<String> nexoIds) {
        public static final ItemFilter EMPTY = new ItemFilter(Set.of(), Set.of());

        public boolean isEmpty() {
            return materials.isEmpty() && nexoIds.isEmpty();
        }

        public boolean matches(ItemStack item, @Nullable String nexoId) {
            return materials.contains(item.getType()) || (nexoId != null && nexoIds.contains(nexoId));
        }
    }

    /** Resolved talisman for a player: its Nexo id, the slot it sits in, and the mechanic. */
    private record Active(String id, String physicalSlot, DurabilityRegenMechanic mechanic) {
    }

    public static class DurabilityRegenMechanicListener implements Listener {

        private static final Map<UUID, BukkitTask> activeTasks = new ConcurrentHashMap<>();
        private static final Map<UUID, Active> activeData = new ConcurrentHashMap<>();

        // --- Events ----------------------------------------------------------

        @EventHandler
        public void onItemHeld(PlayerItemHeldEvent event) {
            scheduleRefresh(event.getPlayer());
        }

        @EventHandler
        public void onSwapHands(PlayerSwapHandItemsEvent event) {
            scheduleRefresh(event.getPlayer());
        }

        @EventHandler
        public void onInventoryClick(InventoryClickEvent event) {
            if (event.getWhoClicked() instanceof Player player) {
                scheduleRefresh(player);
            }
        }

        @EventHandler
        public void onInventoryDrag(InventoryDragEvent event) {
            if (event.getWhoClicked() instanceof Player player) {
                scheduleRefresh(player);
            }
        }

        @EventHandler
        public void onJoin(PlayerJoinEvent event) {
            scheduleRefresh(event.getPlayer());
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent event) {
            deactivateFor(event.getPlayer());
        }

        // --- Core ------------------------------------------------------------

        /** Re-evaluate one tick later, so inventory/slot changes have settled. */
        private void scheduleRefresh(Player player) {
            Bukkit.getScheduler().runTaskLater(NexoAddon.getInstance(), () -> refresh(player), 1L);
        }

        private void refresh(Player player) {
            if (!player.isOnline()) {
                return;
            }
            Active found = findActive(player);
            Active current = activeData.get(player.getUniqueId());

            if (found == null) {
                if (current != null) {
                    deactivateFor(player);
                }
                return;
            }

            // Keep the running timer if the same talisman stays in the same slot
            if (current != null && current.id().equals(found.id())
                && current.physicalSlot().equals(found.physicalSlot())) {
                return;
            }
            deactivateFor(player);
            activateFor(player, found);
        }

        private void activateFor(Player player, Active active) {
            UUID id = player.getUniqueId();
            activeData.put(id, active);
            long period = Math.max(1, active.mechanic().intervalSeconds()) * 20L;
            BukkitTask task = Bukkit.getScheduler()
                .runTaskTimer(NexoAddon.getInstance(), () -> tick(player, active), period, period);
            activeTasks.put(id, task);
        }

        private void deactivateFor(Player player) {
            UUID id = player.getUniqueId();
            BukkitTask task = activeTasks.remove(id);
            if (task != null) {
                task.cancel();
            }
            activeData.remove(id);
        }

        private void tick(Player player, Active active) {
            if (!player.isOnline()) {
                deactivateFor(player);
                return;
            }

            // Talisman must still be in its configured slot
            Active now = findActive(player);
            if (now == null || !now.id().equals(active.id()) || !now.physicalSlot().equals(active.physicalSlot())) {
                deactivateFor(player);
                return;
            }

            DurabilityRegenMechanic mechanic = now.mechanic();
            if (!mechanic.limits().isAllowedFor(player)) {
                return;
            }

            PlayerInventory inv = player.getInventory();
            String target = mechanic.target();
            if (!target.equals("offhand")) {
                repairSlot(inv, now, "mainhand");
            }
            if (!target.equals("mainhand")) {
                repairSlot(inv, now, "offhand");
            }
        }

        // --- Slot resolution -------------------------------------------------

        /** First matching talisman wins (same order as passive_effect); multiple talismans never stack. */
        private static Active findActive(Player player) {
            PlayerInventory inv = player.getInventory();
            Active a;
            if ((a = matchSlot(inv.getItemInMainHand(), "mainhand")) != null) return a;
            if ((a = matchSlot(inv.getItemInOffHand(), "offhand")) != null) return a;
            if ((a = matchSlot(inv.getHelmet(), "armor_head")) != null) return a;
            if ((a = matchSlot(inv.getChestplate(), "armor_chest")) != null) return a;
            if ((a = matchSlot(inv.getLeggings(), "armor_legs")) != null) return a;
            if ((a = matchSlot(inv.getBoots(), "armor_feet")) != null) return a;
            return null;
        }

        private static Active matchSlot(ItemStack item, String physicalSlot) {
            String id = NexoItems.idFromItem(item);
            if (id == null) {
                return null;
            }
            Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(id);
            if (mechanics == null || mechanics.getDurabilityRegenMechanic() == null) {
                return null;
            }
            DurabilityRegenMechanic mechanic = mechanics.getDurabilityRegenMechanic();
            return mechanic.slot().equals(physicalSlot) ? new Active(id, physicalSlot, mechanic) : null;
        }

        // --- Repair ----------------------------------------------------------

        /**
         * Same repair path as {@code Repair}: Nexo tools keep their durability in the vanilla
         * {@link Damageable} damage value (max comes from Nexo's max_damage component), so lowering
         * the damage works for vanilla and Nexo items alike.
         */
        private static void repairSlot(PlayerInventory inv, Active active, String physicalSlot) {
            DurabilityRegenMechanic mechanic = active.mechanic();
            if (mechanic.excludeSelf() && physicalSlot.equals(active.physicalSlot())) {
                return;
            }

            ItemStack item = physicalSlot.equals("mainhand") ? inv.getItemInMainHand() : inv.getItemInOffHand();
            if (item.getType().isAir()) {
                return;
            }

            String itemId = NexoItems.idFromItem(item);
            if (mechanic.excludeSelf() && active.id().equals(itemId)) {
                return;
            }
            if (!mechanic.whitelist().isEmpty() && !mechanic.whitelist().matches(item, itemId)) {
                return;
            }
            if (mechanic.blacklist().matches(item, itemId)) {
                return;
            }

            ItemMeta meta = item.getItemMeta();
            if (!(meta instanceof Damageable damageable) || !damageable.hasDamage()) {
                return;
            }
            damageable.setDamage(Math.max(0, damageable.getDamage() - mechanic.amount()));
            item.setItemMeta(damageable);

            if (physicalSlot.equals("mainhand")) {
                inv.setItemInMainHand(item);
            } else {
                inv.setItemInOffHand(item);
            }
        }
    }
}
