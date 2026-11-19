package zone.vao.nexoAddon.capture;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;

/** Fixed namespace on every backend. SQL generation and uses always override stale inventory snapshots. */
public final class CaptureItems {
    public static final NamespacedKey BALL = key("capture_ball");
    public static final NamespacedKey CAPTURE = key("capture_id");
    public static final NamespacedKey GENERATION = key("capture_generation");
    public static final NamespacedKey PROFILE = key("capture_profile");
    public static final NamespacedKey OPERATION = key("capture_operation");
    public static final NamespacedKey FROZEN = key("capture_frozen");
    private CaptureItems() {}
    private static NamespacedKey key(String name) { return new NamespacedKey("nexoaddon",name); }
    public static String ball(ItemStack item) { return string(item,BALL); }
    public static String capture(ItemStack item) { return string(item,CAPTURE); }
    private static String string(ItemStack item,NamespacedKey key) {
        return item == null || !item.hasItemMeta() ? null : item.getItemMeta().getPersistentDataContainer().get(key,PersistentDataType.STRING);
    }
    public static int generation(ItemStack item) {
        return item.getItemMeta().getPersistentDataContainer().getOrDefault(GENERATION,PersistentDataType.INTEGER,0);
    }

    public static ItemStack reconcile(ItemStack original,CaptureStore.Ball ball,MechanicLimits limits) {
        ItemStack item = original.clone();
        if (item.getAmount() != 1) throw new IllegalStateException("Capture balls must have amount 1");
        ItemMeta meta = item.getItemMeta();
        var pdc = meta.getPersistentDataContainer();
        pdc.set(BALL,PersistentDataType.STRING,ball.id());
        pdc.set(PROFILE,PersistentDataType.STRING,ball.profile());
        pdc.set(GENERATION,PersistentDataType.INTEGER,ball.generation());
        if (ball.capture() == null) pdc.remove(CAPTURE); else pdc.set(CAPTURE,PersistentDataType.STRING,ball.capture());
        pdc.set(new NamespacedKey("nexoaddon","limits_uses"),PersistentDataType.INTEGER,ball.remaining());
        pdc.set(new NamespacedKey("nexoaddon","limits_max"),PersistentDataType.INTEGER,ball.maximum());
        meta.setMaxStackSize(1);
        item.setItemMeta(meta);
        limits.refreshLore(item);
        // A filled ball is retained even if configuration was changed to an exhausted profile.
        if (ball.capture() == null && ball.remaining() == 0 && !ball.onEmpty().equals("KEEP")) item.setAmount(0);
        return item;
    }
}
