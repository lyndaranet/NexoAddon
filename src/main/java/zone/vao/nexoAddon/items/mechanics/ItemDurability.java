package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Haltbarkeit von Items. Maßgeblich ist die eigene Maximalhaltbarkeit des Stacks ({@code max_damage}-Komponente, wie
 * sie Nexo setzt) und erst danach die des Materials.
 */
final class ItemDurability {
    /** Ergebnis von {@link #damage}. */
    enum Outcome { UNCHANGED, DAMAGED, BROKEN }

    private ItemDurability() {
    }

    static int max(final ItemStack item) {
        if (item.getItemMeta() instanceof Damageable meta && meta.hasMaxDamage()) {
            return meta.getMaxDamage();
        }
        return item.getType().getMaxDurability();
    }

    /**
     * Zieht Haltbarkeit ab. Unzerbrechliche und nicht beschädigbare Items bleiben unverändert. Bei {@code BROKEN} wurde
     * nichts geschrieben; der Aufrufer entfernt den Stack.
     */
    static Outcome damage(final ItemStack item, final int amount) {
        final ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof Damageable damageable) || meta.isUnbreakable()) {
            return Outcome.UNCHANGED;
        }
        final int max = max(item);
        if (max <= 0) {
            return Outcome.UNCHANGED;
        }
        final int damage = damageable.getDamage() + amount;
        if (damage >= max) {
            return Outcome.BROKEN;
        }
        damageable.setDamage(damage);
        item.setItemMeta(meta);
        return Outcome.DAMAGED;
    }

    /** Verschleiß am Item in der Haupthand; ein zerbrochenes Item verschwindet mit Bruchgeräusch. */
    static void wearMainHand(final Player player, final ItemStack item, final int amount) {
        if (damage(item, amount) == Outcome.BROKEN) {
            player.getInventory().setItemInMainHand(null);
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 1.0f);
        }
    }
}
