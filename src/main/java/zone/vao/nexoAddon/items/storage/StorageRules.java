package zone.vao.nexoAddon.items.storage;

import java.util.function.Predicate;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.jspecify.annotations.Nullable;

/**
 * Entscheidet ohne Bukkit-Items, ob ein Klick oder Drag in der geöffneten Speicher-Ansicht erlaubt ist. Die Regeln
 * sind bewusst konservativ: Das Speicher-Item selbst darf in keiner Rolle (angeklickt, am Cursor, per Zahlentaste,
 * per Offhand-Tausch, per Drag) bewegt werden, und ins Speicher-Inventar kommt nur, was akzeptiert wird.
 */
public final class StorageRules {

    private StorageRules() {}

    /**
     * Ein Klick in der Ansicht.
     *
     * @param topClicked  der Klick traf das Speicher-Inventar (oben)
     * @param current     das angeklickte Item
     * @param cursor      das Item am Cursor
     * @param hotbar      das Item des per Zahlentaste gewählten Hotbar-Slots, sonst {@code null}
     * @param offhand     das Item der Nebenhand, sonst {@code null}
     */
    public record Click<T>(boolean topClicked, ClickType type, InventoryAction action, @Nullable T current,
                           @Nullable T cursor, @Nullable T hotbar, @Nullable T offhand) {}

    /**
     * @param isStorage  ist das irgendein Speicher-Item (nie bewegen, nie verschachteln)
     * @param acceptable darf das Item ins Speicher-Inventar (kein Speicher-Item, Filter, nicht leer-sicher)
     */
    public static <T> boolean allowed(final Click<T> click, final Predicate<T> isStorage,
                                      final Predicate<T> acceptable) {
        if (click.action() == InventoryAction.UNKNOWN) {
            return false;
        }
        final boolean numberKey = click.type() == ClickType.NUMBER_KEY;
        final boolean offhandSwap = click.type() == ClickType.SWAP_OFFHAND;
        if (is(click.current(), isStorage) || is(click.cursor(), isStorage)
            || (numberKey && is(click.hotbar(), isStorage)) || (offhandSwap && is(click.offhand(), isStorage))) {
            return false;
        }
        if (click.topClicked()) {
            return fits(click.cursor(), acceptable)
                && (!numberKey || fits(click.hotbar(), acceptable))
                && (!offhandSwap || fits(click.offhand(), acceptable));
        }
        // A shift-click in the player's own inventory moves the stack into the storage.
        return click.type() != ClickType.SHIFT_LEFT && click.type() != ClickType.SHIFT_RIGHT
            || fits(click.current(), acceptable);
    }

    /** Ein Drag mit {@code oldCursor}; {@code touchesTop}: mindestens ein Ziel-Slot liegt im Speicher-Inventar. */
    public static <T> boolean dragAllowed(final @Nullable T oldCursor, final boolean touchesTop,
                                          final Predicate<T> isStorage, final Predicate<T> acceptable) {
        if (is(oldCursor, isStorage)) {
            return false;
        }
        return !touchesTop || fits(oldCursor, acceptable);
    }

    private static <T> boolean is(final @Nullable T item, final Predicate<T> test) {
        return item != null && test.test(item);
    }

    private static <T> boolean fits(final @Nullable T item, final Predicate<T> acceptable) {
        return item == null || acceptable.test(item);
    }
}
