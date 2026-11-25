package zone.vao.nexoAddon.utils;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/**
 * A single status line in an item's lore, remembered by its text in the item PDC (not by index): the previous line is
 * found by plain-text comparison, replaced or removed. Independent of {@link LoreBlock}'s fixed line set.
 */
public final class StatusLore {
    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private StatusLore() {}

    /** Sets, replaces or (with {@code line == null}) removes the line stored under {@code key}. */
    public static void set(ItemMeta meta, NamespacedKey key, Component line) {
        var pdc = meta.getPersistentDataContainer();
        String previous = pdc.get(key, PersistentDataType.STRING);
        List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
        int index = -1;
        if (previous != null) {
            String previousPlain = PLAIN.serialize(MINI.deserialize(previous));
            for (int i = lore.size() - 1; i >= 0; i--) {
                String text = PLAIN.serialize(lore.get(i));
                if (MINI.serialize(lore.get(i)).equals(previous) || (!text.isEmpty() && text.equals(previousPlain))) {
                    lore.remove(i);
                    index = i;
                }
            }
        }
        if (line == null) {
            pdc.remove(key);
        } else {
            lore.add(index >= 0 ? Math.min(index, lore.size()) : lore.size(), line);
            pdc.set(key, PersistentDataType.STRING, MINI.serialize(line));
        }
        meta.lore(lore.isEmpty() ? null : lore);
    }

    /** Whether the stored line is still present (false after a Nexo rebuild dropped the lore). */
    public static boolean present(ItemMeta meta, NamespacedKey key) {
        String previous = meta.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (previous == null || meta.lore() == null) return false;
        String plain = PLAIN.serialize(MINI.deserialize(previous));
        return meta.lore().stream().anyMatch(line -> PLAIN.serialize(line).equals(plain));
    }

    public static Component parse(String miniMessage) {
        return MINI.deserialize("<!italic>" + miniMessage);
    }
}
