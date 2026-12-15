package zone.vao.nexoAddon.items.storage;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Das einzige Datenformat des Item-Speichers. Der Inhalt liegt im PDC des Items:
 *
 * <ul>
 *   <li>{@code nexoaddon:storage_v} ({@code INTEGER}): Formatversion, aktuell {@value #VERSION}</li>
 *   <li>{@code nexoaddon:storage} ({@code BYTE_ARRAY}): {@code ItemStack.serializeItemsAsBytes}, eine Position pro
 *       Slot, leere Slots als leeres Item</li>
 * </ul>
 *
 * <p>Ein leerer Speicher trägt keine der beiden Keys. Daten mit unbekannter oder fehlender Version und kaputte
 * Bytes werden nie geöffnet und nie überschrieben ({@link Read.Unreadable}), damit ein Fehler keinen Inhalt zerstört.
 * Eine neue Version braucht hier nur einen weiteren {@code case} in {@link #read}.
 */
public final class ItemStorageCodec {

    public static final int VERSION = 1;

    private static final NamespacedKey VERSION_KEY = new NamespacedKey("nexoaddon", "storage_v");
    private static final NamespacedKey DATA_KEY = new NamespacedKey("nexoaddon", "storage");

    private ItemStorageCodec() {}

    /** Wandelt Items in Bytes und zurück; in Tests ersetzbar, weil Paper dafür einen laufenden Server braucht. */
    public interface ItemBytes {
        byte[] write(ItemStack[] items);

        ItemStack[] read(byte[] bytes);
    }

    /** Die Paper-Serialisierung. */
    public static final ItemBytes PAPER = new ItemBytes() {
        @Override
        public byte[] write(final ItemStack[] items) {
            final ItemStack[] copy = new ItemStack[items.length];
            for (int i = 0; i < items.length; i++) {
                copy[i] = items[i] == null ? ItemStack.empty() : items[i];
            }
            return ItemStack.serializeItemsAsBytes(copy);
        }

        @Override
        public ItemStack[] read(final byte[] bytes) {
            return ItemStack.deserializeItemsFromBytes(bytes);
        }
    };

    public sealed interface Read {
        /** Kein gespeicherter Inhalt. */
        record Empty() implements Read {}

        record Contents(ItemStack[] items) implements Read {}

        /** Vorhandene Daten, die diese Version nicht lesen darf; das Item bleibt unberührt. */
        record Unreadable(String reason) implements Read {}
    }

    public static Read read(final PersistentDataContainer pdc, final ItemBytes bytes, final int maxSlots) {
        final byte[] data = pdc.get(DATA_KEY, PersistentDataType.BYTE_ARRAY);
        final Integer version = pdc.get(VERSION_KEY, PersistentDataType.INTEGER);
        if (data == null && version == null) {
            return new Read.Empty();
        }
        if (version == null) {
            return new Read.Unreadable("content without a format version");
        }
        if (data == null) {
            return new Read.Empty();
        }
        return switch (version) {
            case VERSION -> {
                try {
                    final ItemStack[] items = bytes.read(data);
                    yield items.length > maxSlots
                        ? new Read.Unreadable("content has " + items.length + " slots, at most " + maxSlots + " allowed")
                        : new Read.Contents(items);
                } catch (RuntimeException e) {
                    yield new Read.Unreadable("corrupt content: " + e.getMessage());
                }
            }
            default -> new Read.Unreadable("format version " + version + " is not supported (current: " + VERSION + ")");
        };
    }

    /** Schreibt den Inhalt; ein vollständig leerer Inhalt entfernt beide Keys. */
    public static void write(final PersistentDataContainer pdc, final ItemStack[] contents, final ItemBytes bytes) {
        boolean empty = true;
        for (final ItemStack stack : contents) {
            if (stack != null && !stack.isEmpty()) {
                empty = false;
                break;
            }
        }
        if (empty) {
            pdc.remove(DATA_KEY);
            pdc.remove(VERSION_KEY);
            return;
        }
        pdc.set(DATA_KEY, PersistentDataType.BYTE_ARRAY, bytes.write(contents));
        pdc.set(VERSION_KEY, PersistentDataType.INTEGER, VERSION);
    }
}
