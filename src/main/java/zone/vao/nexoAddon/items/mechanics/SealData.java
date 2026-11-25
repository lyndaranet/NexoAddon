package zone.vao.nexoAddon.items.mechanics;

import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.utils.Messages;
import zone.vao.nexoAddon.utils.StatusLore;

/**
 * Seal charges stored in a target item: per type an int (charges) and the Nexo ID of the seal that set them. Rules are
 * read from the seal's current config at runtime, so config changes also apply to already sealed items.
 */
public final class SealData {
    private SealData() {}

    static NamespacedKey chargesKey(String type) { return new NamespacedKey("nexoaddon", "seal_" + type + "_charges"); }
    static NamespacedKey sourceKey(String type) { return new NamespacedKey("nexoaddon", "seal_" + type + "_source"); }
    static NamespacedKey loreKey(String type) { return new NamespacedKey("nexoaddon", "seal_" + type + "_lore"); }

    public static int charges(@Nullable ItemStack item, String type) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return 0;
        return item.getItemMeta().getPersistentDataContainer().getOrDefault(chargesKey(type), PersistentDataType.INTEGER, 0);
    }

    @Nullable
    public static String source(@Nullable ItemStack item, String type) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(sourceKey(type), PersistentDataType.STRING);
    }

    /** The seal's current config, or null if its ID no longer exists (callers then use the type defaults). */
    @Nullable
    static ItemSealMechanic rules(@Nullable String sourceId, String type) {
        if (sourceId == null || NexoAddon.getInstance() == null) return null;
        var mechanics = NexoAddon.getInstance().getMechanics().get(sourceId);
        var seal = mechanics == null ? null : mechanics.getItemSealMechanic();
        return seal != null && seal.type().equals(type) ? seal : null;
    }

    /** Writes charges, source and lore line; 0 charges removes all three. */
    static void write(ItemMeta meta, String type, int charges, @Nullable String sourceId) {
        var pdc = meta.getPersistentDataContainer();
        SealType sealType = SealTypes.get(type);
        if (charges <= 0 || sealType == null) {
            pdc.remove(chargesKey(type));
            pdc.remove(sourceKey(type));
            StatusLore.set(meta, loreKey(type), null);
            return;
        }
        pdc.set(chargesKey(type), PersistentDataType.INTEGER, charges);
        if (sourceId != null) pdc.set(sourceKey(type), PersistentDataType.STRING, sourceId);
        else pdc.remove(sourceKey(type));
        ItemSealMechanic rules = rules(sourceId, type);
        String template = rules != null && rules.targetLore() != null ? rules.targetLore() : Messages.fallback(sealType.loreKey());
        if (template == null || template.isBlank()) StatusLore.set(meta, loreKey(type), null);
        else {
            Component line = StatusLore.parse(template.replace("{charges}", String.valueOf(charges)));
            StatusLore.set(meta, loreKey(type), line);
        }
    }

    /** Re-creates missing lore lines after a Nexo rebuild; returns true if the item changed. */
    public static boolean refreshLore(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        boolean changed = false;
        for (SealType type : SealTypes.all()) {
            int charges = meta.getPersistentDataContainer().getOrDefault(chargesKey(type.id()), PersistentDataType.INTEGER, 0);
            if (charges <= 0 || StatusLore.present(meta, loreKey(type.id()))) continue;
            write(meta, type.id(), charges, meta.getPersistentDataContainer().get(sourceKey(type.id()), PersistentDataType.STRING));
            changed = true;
        }
        if (changed) item.setItemMeta(meta);
        return changed;
    }

    /** Removes one charge of {@code type}; returns the remaining charges or -1 if none were present. */
    static int consume(ItemStack item, String type) {
        int charges = charges(item, type);
        if (charges <= 0) return -1;
        ItemMeta meta = item.getItemMeta();
        write(meta, type, charges - 1, source(item, type));
        item.setItemMeta(meta);
        return charges - 1;
    }
}
