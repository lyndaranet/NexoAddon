package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;

import java.util.Set;

/**
 * {@code break_guard}: a durability loss that would destroy the item is capped so that {@code leave_durability}
 * points remain; one charge is used per saved hit. Nexo items use the Vanilla durability component, so this event
 * covers them as well.
 */
public final class BreakGuardSeal implements SealType, Listener {
    public static final String ID = "break_guard";

    @Override public String id() { return ID; }
    @Override public Set<String> ownKeys() { return Set.of("leave_durability"); }
    @Override public boolean canTarget(ItemStack target) { return TargetFilter.maxDurability(target) > 0 && target.getItemMeta() instanceof Damageable; }
    @Override public String loreKey() { return "item_seal.lore_break_guard"; }
    @Override public String triggeredKey() { return "item_seal.triggered_break_guard"; }
    @Override public Listener listener() { return this; }

    /** Damage that may really be applied: the incoming damage, or less so that {@code leave} points stay. */
    static int limitDamage(int maxDurability, int currentDamage, int incoming, int leave) {
        int remaining = maxDurability - currentDamage;
        if (remaining - incoming > 0) return incoming;
        return Math.max(0, remaining - Math.min(leave, remaining));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(PlayerItemDamageEvent event) {
        ItemStack item = event.getItem();
        if (SealData.charges(item, ID) <= 0 || !(item.getItemMeta() instanceof Damageable meta)) return;
        int max = TargetFilter.maxDurability(item);
        if (max <= 0) return;
        Player player = event.getPlayer();
        ItemSealMechanic rules = SealData.rules(SealData.source(item, ID), ID);
        if (rules != null && !rules.limits().isAllowed(player.getWorld())) return;
        int leave = rules == null ? ItemSealMechanic.DEFAULT_LEAVE_DURABILITY : rules.leaveDurability();
        int allowed = limitDamage(max, meta.getDamage(), event.getDamage(), leave);
        if (allowed == event.getDamage()) return;
        event.setDamage(allowed);
        int left = SealData.consume(item, ID);
        MessageOverrides messages = rules == null ? MessageOverrides.NONE : rules.messages();
        messages.send(player, "triggered", triggeredKey(), left);
        Sound sound = rules == null ? null : rules.triggerSound();
        if (sound != null) player.playSound(player.getLocation(), sound, 1f, 1f);
    }
}
