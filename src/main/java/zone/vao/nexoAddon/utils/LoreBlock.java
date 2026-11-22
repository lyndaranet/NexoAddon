package zone.vao.nexoAddon.utils;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Status lines NexoAddon adds to item lore (contents, uses). All of them form one block: a blank spacer line precedes
 * and follows the block. Lines are recognized by their text (including entity translation keys), independent of
 * formatting changes during item serialization. Templates also identify stale duplicates from older versions.
 */
public final class LoreBlock {
    public static final NamespacedKey USES = new NamespacedKey("nexoaddon", "limits_lore");
    public static final NamespacedKey CONTENT = new NamespacedKey("nexoaddon", "capture_lore");
    private static final List<NamespacedKey> BLOCK = List.of(CONTENT, USES);
    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(?:uses|max|0)}");
    private static final String VALUE = "NEXOADDONLOREVALUE";

    private LoreBlock() {}

    /** Sets, replaces or (with {@code line == null}) removes the block line stored under {@code key}. */
    public static void set(ItemMeta meta, NamespacedKey key, Component line, String... templates) {
        var pdc = meta.getPersistentDataContainer();
        List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
        String previous = pdc.get(key, PersistentDataType.STRING);
        List<Pattern> patterns = new ArrayList<>();
        for (String template : templates) {
            if (template == null || template.isBlank()) continue;
            String text = PLAIN.serialize(MINI.deserialize(PLACEHOLDER.matcher(template).replaceAll(VALUE)));
            String[] parts = text.split(VALUE, -1);
            StringBuilder regex = new StringBuilder(Pattern.quote(parts[0]));
            // Uses are numeric; capture labels may be text or an entity translation key.
            String value = key.equals(USES) ? "[0-9]+" : ".+";
            for (int i = 1; i < parts.length; i++) regex.append(value).append(Pattern.quote(parts[i]));
            patterns.add(Pattern.compile(regex.toString()));
        }
        int index = -1;
        for (int i = lore.size() - 1; i >= 0; i--) {
            Component existing = lore.get(i);
            String text = PLAIN.serialize(existing);
            if (!matches(existing, previous) && (line == null || !text.equals(PLAIN.serialize(line)))
                && patterns.stream().noneMatch(pattern -> pattern.matcher(text).matches())) continue;
            index = i;
            lore.remove(i);
            // Remove spacers left between duplicate blocks, without changing the item's description.
            while (i > 0 && i < lore.size() && blank(lore.get(i - 1)) && blank(lore.get(i))) lore.remove(i);
        }
        if (line == null) {
            pdc.remove(key);
        } else {
            if (index >= 0) {
                lore.add(index, line);
            } else {
                int after = -1;
                for (NamespacedKey other : BLOCK) {
                    if (!other.equals(key)) after = Math.max(after, find(lore, pdc.get(other, PersistentDataType.STRING)));
                }
                if (after >= 0) {
                    lore.add(key.equals(CONTENT) ? after : after + 1, line);
                } else {
                    if (!lore.isEmpty() && !PLAIN.serialize(lore.get(lore.size() - 1)).isBlank()) lore.add(Component.empty());
                    lore.add(line);
                }
            }
            pdc.set(key, PersistentDataType.STRING, MINI.serialize(line));
        }
        int last = -1;
        for (NamespacedKey member : BLOCK) last = Math.max(last, find(lore, pdc.get(member, PersistentDataType.STRING)));
        if (last >= 0 && last == lore.size() - 1) lore.add(Component.empty());
        meta.lore(lore.isEmpty() ? null : lore);
    }

    private static int find(List<Component> lore, String previous) {
        if (previous == null) return -1;
        for (int i = 0; i < lore.size(); i++) {
            if (matches(lore.get(i), previous)) return i;
        }
        return -1;
    }

    private static boolean matches(Component line, String previous) {
        if (previous == null) return false;
        String plain = PLAIN.serialize(line);
        // PDC values used to be plain text, then MiniMessage. Support both formats.
        return MINI.serialize(line).equals(previous) || (!plain.isEmpty()
            && (plain.equals(previous) || plain.equals(PLAIN.serialize(MINI.deserialize(previous)))));
    }

    private static boolean blank(Component line) {
        return PLAIN.serialize(line).isBlank();
    }
}
