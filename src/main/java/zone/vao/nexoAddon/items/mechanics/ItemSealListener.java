package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;

/**
 * Applies a seal: seal on the cursor, left click (also shift + left click) on a target item in any inventory,
 * event cancelled, charges written into the target. Everything is prepared on copies; a refusal costs nothing.
 */
public final class ItemSealListener implements Listener {

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !event.isLeftClick() || event.getClickedInventory() == null
            || event.getSlotType() == InventoryType.SlotType.RESULT) return;
        ItemStack cursor = event.getCursor();
        ItemStack current = event.getCurrentItem();
        if (cursor == null || cursor.getType().isAir() || current == null || current.getType().isAir()) return;
        String sealId = NexoItems.idFromItem(cursor);
        ItemSealMechanic seal = sealId == null ? null : sealOf(sealId);
        if (seal == null) return;
        String targetId = NexoItems.idFromItem(current);
        if (targetId != null && sealOf(targetId) != null) return; // a seal is never sealed itself
        SealType type = SealTypes.get(seal.type());
        if (type == null || !type.canTarget(current) || !seal.targets().matches(current, targetId)) return; // ordinary click
        event.setCancelled(true);
        apply(event, player, cursor, current, sealId, seal, type);
    }

    private static ItemSealMechanic sealOf(String id) {
        Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(id);
        return mechanics == null ? null : mechanics.getItemSealMechanic();
    }

    private void apply(InventoryClickEvent event, Player player, ItemStack cursor, ItemStack target, String sealId,
                       ItemSealMechanic seal, SealType type) {
        MessageOverrides messages = seal.messages();
        if (target.getAmount() != 1) { messages.send(player, "single_item_only", "item_seal.single_item_only"); return; }
        if (!seal.limits().isAllowedFor(player)) { messages.send(player, "denied", "item_seal.denied"); return; }
        int have = SealData.charges(target, type.id());
        if (have >= seal.maxCharges()) { messages.send(player, "full", "item_seal.full", have); return; }
        if (seal.xpCost() > 0 && player.calculateTotalExperiencePoints() < seal.xpCost()) {
            messages.send(player, "not_enough_xp", "item_seal.not_enough_xp", seal.xpCost());
            return;
        }
        ItemStack used = cursor.clone();
        if (seal.limits().hasUses()) {
            var result = seal.limits().tryUse(used);
            if (result == MechanicLimits.UseResult.EMPTY) { messages.send(player, "empty", "item_seal.empty"); return; }
            if (!seal.limits().isPreparedUse(cursor, used, result)) return;
        } else {
            used.setAmount(used.getAmount() - 1);
        }
        if (used.getAmount() <= 0) used = new ItemStack(Material.AIR);
        int total = Math.min(seal.maxCharges(), have + seal.charges());
        ItemStack sealed = target.clone();
        ItemMeta meta = sealed.getItemMeta();
        SealData.write(meta, type.id(), total, sealId);
        sealed.setItemMeta(meta);
        event.getClickedInventory().setItem(event.getSlot(), sealed);
        player.setItemOnCursor(used);
        if (seal.xpCost() > 0) player.giveExp(-seal.xpCost(), false);
        player.updateInventory();
        if (seal.applySound() != null) player.playSound(player.getLocation(), seal.applySound(), 1f, 1f);
        messages.send(player, "applied", "item_seal.applied", total);
    }

    /** Nexo rebuilds drop lore lines; the PDC stays, so the seal lines are restored when a player joins. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            if (contents[i] != null && SealData.refreshLore(contents[i])) player.getInventory().setItem(i, contents[i]);
        }
    }
}
