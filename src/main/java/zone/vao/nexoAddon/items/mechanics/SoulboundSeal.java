package zone.vao.nexoAddon.items.mechanics;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * {@code soulbound}: on death the item leaves the drops and is handed back after respawn (original slot, else a free
 * slot, else dropped at the feet). The items are stored serialized in the player's PDC between death and delivery, so
 * a crash or relog does not lose them. keepInventory, worlds blocked by the seal and totems cost nothing.
 */
public final class SoulboundSeal implements SealType, Listener {
    public static final String ID = "soulbound";
    private static final NamespacedKey PENDING_ITEMS = new NamespacedKey("nexoaddon", "soulbound_pending_items");
    private static final NamespacedKey PENDING_SLOTS = new NamespacedKey("nexoaddon", "soulbound_pending_slots");

    @Override public String id() { return ID; }
    @Override public boolean canTarget(ItemStack target) { return true; }
    @Override public String loreKey() { return "item_seal.lore_soulbound"; }
    @Override public String triggeredKey() { return "item_seal.triggered_soulbound"; }
    @Override public Listener listener() { return this; }

    /** HIGHEST: death-chest style plugins that run earlier have already taken their drops, so nothing is doubled. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        if (event.getKeepInventory()) return;
        Player player = event.getEntity();
        ItemStack[] contents = player.getInventory().getContents();
        boolean[] used = new boolean[contents.length];
        List<ItemStack> kept = new ArrayList<>();
        List<Integer> slots = new ArrayList<>();
        Iterator<ItemStack> drops = event.getDrops().iterator();
        while (drops.hasNext()) {
            ItemStack drop = drops.next();
            if (SealData.charges(drop, ID) <= 0) continue;
            ItemSealMechanic rules = SealData.rules(SealData.source(drop, ID), ID);
            if (rules != null && !rules.limits().isAllowed(player.getWorld())) continue;
            ItemStack copy = drop.clone();
            SealData.consume(copy, ID);
            kept.add(copy);
            slots.add(slotOf(contents, used, drop));
            drops.remove();
        }
        if (kept.isEmpty()) return;
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        // Items of an earlier, still undelivered death stay in front.
        List<ItemStack> all = new ArrayList<>(pending(pdc));
        List<Integer> allSlots = new ArrayList<>(pendingSlots(pdc, all.size()));
        all.addAll(kept);
        allSlots.addAll(slots);
        pdc.set(PENDING_ITEMS, PersistentDataType.BYTE_ARRAY, ItemStack.serializeItemsAsBytes(all));
        pdc.set(PENDING_SLOTS, PersistentDataType.INTEGER_ARRAY, allSlots.stream().mapToInt(Integer::intValue).toArray());
    }

    /** Another plugin may turn keepInventory on later: then the inventory survives and nothing may be returned. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeathFinal(PlayerDeathEvent event) {
        if (!event.getKeepInventory()) return;
        PersistentDataContainer pdc = event.getEntity().getPersistentDataContainer();
        pdc.remove(PENDING_ITEMS);
        pdc.remove(PENDING_SLOTS);
    }

    @EventHandler
    public void onRespawn(PlayerPostRespawnEvent event) { deliver(event.getPlayer()); }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) { if (!event.getPlayer().isDead()) deliver(event.getPlayer()); }

    static void deliver(Player player) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        List<ItemStack> items = pending(pdc);
        if (items.isEmpty()) return;
        List<Integer> slots = pendingSlots(pdc, items.size());
        var inventory = player.getInventory();
        for (int i = 0; i < items.size(); i++) {
            ItemStack item = items.get(i);
            int slot = slots.get(i);
            ItemStack at = slot >= 0 ? inventory.getItem(slot) : null;
            if (slot >= 0 && (at == null || at.getType().isAir())) inventory.setItem(slot, item);
            else for (ItemStack rest : inventory.addItem(item).values()) player.getWorld().dropItem(player.getLocation(), rest);
            ItemSealMechanic rules = SealData.rules(SealData.source(item, ID), ID);
            MessageOverrides messages = rules == null ? MessageOverrides.NONE : rules.messages();
            messages.send(player, "triggered", "item_seal.triggered_soulbound", SealData.charges(item, ID));
            Sound sound = rules == null ? null : rules.triggerSound();
            if (sound != null) player.playSound(player.getLocation(), sound, 1f, 1f);
        }
        pdc.remove(PENDING_ITEMS);
        pdc.remove(PENDING_SLOTS);
    }

    private static List<ItemStack> pending(PersistentDataContainer pdc) {
        byte[] bytes = pdc.get(PENDING_ITEMS, PersistentDataType.BYTE_ARRAY);
        return bytes == null ? List.of() : List.of(ItemStack.deserializeItemsFromBytes(bytes));
    }

    private static List<Integer> pendingSlots(PersistentDataContainer pdc, int size) {
        int[] raw = pdc.get(PENDING_SLOTS, PersistentDataType.INTEGER_ARRAY);
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < size; i++) result.add(raw != null && i < raw.length ? raw[i] : -1);
        return result;
    }

    private static int slotOf(ItemStack[] contents, boolean[] used, ItemStack drop) {
        for (int i = 0; i < contents.length; i++) {
            if (!used[i] && contents[i] != null && contents[i].equals(drop)) { used[i] = true; return i; }
        }
        return -1;
    }
}
