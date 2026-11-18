package zone.vao.nexoAddon.items.mechanics;

import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Vormerkungen je konkretem Abbauversuch (Schlüssel = Spieler + Blockposition), bis der Abbau abgeschlossen ist.
 * Jeder Versuch ersetzt die Vormerkung seiner Position (auch durch "keine"), verschiedene Positionen - etwa
 * verschachtelte Zusatzabbauten - berühren sich nie. {@link #release} entfernt nur den Eintrag des eigenen
 * Versuchs, nie einen neueren. Ohne Bukkit-Abhängigkeit, deshalb ohne Server testbar.
 */
public final class PendingBreaks<K, V> {

    private static final class Slot<V> {
        final V value;
        Slot(V value) { this.value = value; }
    }

    private final Map<K, Slot<V>> slots = new ConcurrentHashMap<>();
    private final int limit;

    public PendingBreaks(int limit) {
        this.limit = limit;
    }

    /**
     * Beginnt einen Versuch an {@code key}: eine alte Vormerkung wird verworfen. Mit {@code value == null}
     * (nicht berechtigt) bleibt nichts vorgemerkt.
     *
     * @return Ticket für {@link #release}, oder {@code null} wenn nichts vorgemerkt wurde
     */
    @Nullable
    public Object begin(K key, @Nullable V value) {
        slots.remove(key);
        if (value == null) {
            return null;
        }
        if (slots.size() >= limit) {
            slots.clear(); // Notbremse; Einträge leben normalerweise nur einen Tick
        }
        Slot<V> slot = new Slot<>(value);
        slots.put(key, slot);
        return slot;
    }

    /** Verbraucht die Vormerkung (Abschluss des Abbaus). */
    @Nullable
    public V claim(K key) {
        Slot<V> slot = slots.remove(key);
        return slot != null ? slot.value : null;
    }

    /** Liest die Vormerkung, ohne sie zu verbrauchen. */
    @Nullable
    public V peek(K key) {
        Slot<V> slot = slots.get(key);
        return slot != null ? slot.value : null;
    }

    /** Räumt den eigenen Versuch auf (z. B. am Tickende); eine neuere Vormerkung derselben Position bleibt. */
    public void release(K key, @Nullable Object ticket) {
        if (ticket != null) {
            slots.remove(key, ticket);
        }
    }

    /** Verwirft die Vormerkung dieser Position (z. B. nach abgebrochenem Abbau). */
    public void discard(K key) {
        slots.remove(key);
    }

    public int size() {
        return slots.size();
    }
}
