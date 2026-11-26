package zone.vao.nexoAddon.items.mechanics;

import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cooldowns pro Spieler und Nexo-Item.
 *
 * <p>Jede Mechanic hält eine eigene Instanz. Zwei Items derselben Mechanic teilen sich damit keinen Cooldown mehr,
 * die Konfiguration ({@code cooldown_seconds}) bleibt unverändert. Gespeichert wird der Zeitpunkt der letzten
 * Nutzung; abgelaufene Einträge werden beim Abfragen entfernt.
 */
public final class ItemCooldowns {

    private static final String NO_ITEM = "";

    private final Map<UUID, Map<String, Long>> lastUse = new ConcurrentHashMap<>();

    /**
     * Verbleibende Cooldown-Zeit.
     *
     * @return Millisekunden, {@code 0} wenn das Item bereit ist oder kein Cooldown gilt
     */
    public long remainingMillis(
        final UUID player, @Nullable final String itemId, final long cooldownMillis, final long now) {
        if (cooldownMillis <= 0) {
            return 0;
        }
        final Map<String, Long> items = lastUse.get(player);
        if (items == null) {
            return 0;
        }
        final String key = key(itemId);
        final Long last = items.get(key);
        if (last == null) {
            return 0;
        }
        final long remaining = cooldownMillis - (now - last);
        if (remaining <= 0) {
            items.remove(key, last);
            return 0;
        }
        return remaining;
    }

    /** Wie {@link #remainingMillis}, aber mit dem Sekunden-Cooldown aus der Config; das Ergebnis sind Millisekunden. */
    public long remainingMillisFor(
        final UUID player, @Nullable final String itemId, final int cooldownSeconds, final long now) {
        return remainingMillis(player, itemId, cooldownSeconds * 1000L, now);
    }

    /** Startet den Cooldown dieses Items für den Spieler. */
    public void start(final UUID player, @Nullable final String itemId, final long now) {
        lastUse.computeIfAbsent(player, id -> new ConcurrentHashMap<>()).put(key(itemId), now);
    }

    /** Entfernt alle Cooldowns des Spielers, etwa beim Verlassen des Servers. */
    public void clear(final UUID player) {
        lastUse.remove(player);
    }

    /** Entfernt Einträge, die länger als {@code maxAgeMillis} zurückliegen (für periodische Aufräumläufe). */
    public void purgeOlderThan(final long now, final long maxAgeMillis) {
        lastUse.values().forEach(items -> items.values().removeIf(last -> now - last > maxAgeMillis));
        lastUse.values().removeIf(Map::isEmpty);
    }

    private static String key(@Nullable final String itemId) {
        return itemId == null ? NO_ITEM : itemId;
    }
}
