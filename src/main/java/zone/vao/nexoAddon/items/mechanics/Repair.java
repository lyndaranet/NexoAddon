package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.Messages;

public record Repair(double ratio, int fixedAmount, List<Material> materials, List<String> nexoIds,
                                          List<Material> materialsBlacklist, List<String> nexoIdsBlacklist,
                                          int xpCost, int cooldownSeconds, MechanicLimits limits) {

    /** Compatibility for callers without optional costs/limits. */
    public Repair(double ratio, int fixedAmount, List<Material> materials, List<String> nexoIds,
                                List<Material> materialsBlacklist, List<String> nexoIdsBlacklist) {
        this(ratio, fixedAmount, materials, nexoIds, materialsBlacklist, nexoIdsBlacklist, 0, 0, MechanicLimits.NONE);
    }

    public static class RepairListener implements Listener {
        private record CooldownKey(UUID player, String itemId) {}
        private static final Map<CooldownKey, Long> cooldowns = new ConcurrentHashMap<>();

        @EventHandler
        public static void onInventoryClick(InventoryClickEvent event) {
            if (!isValidClick(event)) return;

            Player player = (Player) event.getWhoClicked();
            ItemStack cursorItem = event.getCursor().clone();
            ItemStack currentItem = event.getCurrentItem().clone();

            String repairItemId = NexoItems.idFromItem(cursorItem);
            if (!canRepair(repairItemId, currentItem)) return;

            event.setCancelled(true);

            Repair repair = NexoAddon.getInstance().getMechanics().get(repairItemId).getRepair();
            Attempt attempt = activate(player, cursorItem, currentItem, repairItemId, repair, event, System.currentTimeMillis());
            if (attempt.result() != Result.SUCCESS) {
                if (attempt.result() == Result.INSUFFICIENT_XP) {
                    Messages.send(player, "repair.not_enough_xp", repair.xpCost());
                } else if (attempt.result() == Result.EMPTY) {
                    Messages.send(player, "repair.empty");
                } else if (attempt.result() == Result.COOLDOWN) {
                    Messages.send(player, "repair.cooldown", attempt.remainingSeconds());
                }
                return;
            }
        }

        static Attempt activate(Player player, ItemStack source, ItemStack target, String repairItemId,
                                                        Repair repair, InventoryClickEvent event, long now) {
            Attempt attempt = prepare(player, source, target, repairItemId, repair, now);
            if (attempt.result() != Result.SUCCESS) return attempt;
            updatePlayerInventory(player, attempt.target(), attempt.source(), event);
            // All preparation succeeded; inventory, XP, uses and cooldown share this success path.
            if (repair.xpCost() > 0) player.giveExp(-repair.xpCost(), false);
            if (repair.cooldownSeconds() > 0) {
                cooldowns.put(new CooldownKey(player.getUniqueId(), repairItemId), now);
            }
            return attempt;
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent event) {
            cooldowns.keySet().removeIf(key -> key.player().equals(event.getPlayer().getUniqueId()));
        }

        private static boolean isValidClick(InventoryClickEvent event) {
            return event.getWhoClicked() instanceof Player &&
                    event.isLeftClick() &&
                    event.getClickedInventory() != null &&
                    event.getCursor() != null &&
                    event.getCurrentItem() != null;
        }

        private static boolean canRepair(String repairItemId, ItemStack currentItem) {
            if (repairItemId == null) return false;

            if (!isDamagedEquipment(currentItem)) return false;

            Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(repairItemId);
            if (mechanics == null || mechanics.getRepair() == null) return false;

            Repair repair = mechanics.getRepair();
            String currentItemId = NexoItems.idFromItem(currentItem);
            if (!isItemAllowed(currentItem, repair, currentItemId)) {
                return false;
            }

            if (currentItemId != null) {
                Mechanics currentMechanics = NexoAddon.getInstance().getMechanics().get(currentItemId);
                if (currentMechanics != null && currentMechanics.getRepair() != null) return false;
            }

            return true;
        }

        enum Result { SUCCESS, NO_REPAIR, DENIED, EMPTY, COOLDOWN, INSUFFICIENT_XP }
        record Attempt(Result result, ItemStack source, ItemStack target, long remainingSeconds) {
            static Attempt failed(Result result) { return new Attempt(result, null, null, 0); }
        }

        /** Prepare on copies only. Failed attempts never write equipment, XP, uses or cooldown. */
        private static Attempt prepare(Player player, ItemStack source, ItemStack target, String itemId, Repair repair, long now) {
            if (!isDamagedEquipment(target)) return Attempt.failed(Result.NO_REPAIR);
            Damageable originalMeta = (Damageable) target.getItemMeta();
            int damage = originalMeta.getDamage();
            int amount = repair.ratio() > 0 && Double.isFinite(repair.ratio())
                    ? (int) Math.ceil(damage * repair.ratio()) : Math.max(0, repair.fixedAmount());
            if (amount <= 0) return Attempt.failed(Result.NO_REPAIR);
            if (!repair.limits().isAllowedFor(player)) return Attempt.failed(Result.DENIED);
            Long last = cooldowns.get(new CooldownKey(player.getUniqueId(), itemId));
            long remaining = last == null ? 0 : repair.cooldownSeconds() * 1000L - (now - last);
            if (remaining > 0) return new Attempt(Result.COOLDOWN, null, null, (remaining + 999) / 1000);
            if (repair.xpCost() > 0 && player.calculateTotalExperiencePoints() < repair.xpCost()) {
                return Attempt.failed(Result.INSUFFICIENT_XP);
            }

            ItemStack repaired = target.clone();
            Damageable meta = (Damageable) repaired.getItemMeta();
            meta.setDamage(Math.max(0, damage - amount));
            if (!repaired.setItemMeta(meta)) return Attempt.failed(Result.NO_REPAIR);
            ItemStack used = source.clone();
            if (repair.limits().hasUses()) {
                if (repair.limits().tryUse(used) == MechanicLimits.UseResult.EMPTY) return Attempt.failed(Result.EMPTY);
            } else {
                // Explicit uses replace the legacy one durability point / one item charge.
                int maxDurability = ItemDurability.max(used);
                if (maxDurability > 0) updateCursorItemWithDurability(used, maxDurability);
                else reduceCursorItemAmount(used);
            }
            return new Attempt(Result.SUCCESS, used, repaired, 0);
        }

        private static boolean isDamagedEquipment(ItemStack item) {
            return item != null && item.getType() != Material.AIR && item.getAmount() > 0
                    && item.getItemMeta() instanceof Damageable meta && meta.getDamage() > 0 && ItemDurability.max(item) > 0;
        }

        private static void updateCursorItemWithDurability(ItemStack cursorItem, int maxDurability) {
            Damageable cursorMeta = (Damageable) cursorItem.getItemMeta();
            int currentDamage = cursorMeta.getDamage();
            int newDamage = currentDamage + 1;

            if (newDamage >= maxDurability) {
                cursorItem.setAmount(cursorItem.getAmount() - 1);
                if (cursorItem.getAmount() <= 0) {
                    cursorItem.setType(Material.AIR);
                } else {
                    cursorMeta.setDamage(0);
                    cursorItem.setItemMeta(cursorMeta);
                }
            } else {
                cursorMeta.setDamage(newDamage);
                cursorItem.setItemMeta(cursorMeta);
            }
        }

        private static void reduceCursorItemAmount(ItemStack cursorItem) {
            if (cursorItem.getAmount() > 1) {
                cursorItem.setAmount(cursorItem.getAmount() - 1);
            } else {
                cursorItem.setType(Material.AIR);
            }
        }

        private static void updatePlayerInventory(Player player, ItemStack currentItem, ItemStack cursorItem, InventoryClickEvent event) {
            event.getClickedInventory().setItem(event.getSlot(), currentItem);
            player.setItemOnCursor(cursorItem == null ? new ItemStack(Material.AIR) : cursorItem);
            player.updateInventory();
        }

        static boolean isItemAllowed(ItemStack item, Repair repair, String itemId) {
            if (item == null || item.getType() == Material.AIR) {
                return false;
            }
            boolean whitelistDefined = !repair.materials().isEmpty() || !repair.nexoIds().isEmpty();
            boolean blacklistDefined = !repair.materialsBlacklist().isEmpty() || !repair.nexoIdsBlacklist().isEmpty();
            if (blacklistDefined) {
                if (repair.materialsBlacklist().contains(item.getType())) {
                    return false;
                }
                if (itemId != null && repair.nexoIdsBlacklist().contains(itemId)) {
                    return false;
                }
            }
            if (whitelistDefined) {
                boolean whitelisted = repair.materials().contains(item.getType());
                if (!whitelisted) {
                    whitelisted = itemId != null && repair.nexoIds().contains(itemId);
                }
                if (!whitelisted) {
                    return false;
                }
            }
            return true;
        }
    }
}
