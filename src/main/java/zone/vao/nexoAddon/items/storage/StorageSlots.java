package zone.vao.nexoAddon.items.storage;

import org.jspecify.annotations.Nullable;
import zone.vao.nexoAddon.items.mechanics.ContainerSortPlanner.Stacks;

/**
 * Fügt einen Stack in einen festen Slot-Bereich ein: erst in vorhandene gleiche Stacks, dann in leere Slots.
 * Der Rest, der nicht mehr passt, geht zurück an den Aufrufer; nichts wird verworfen oder verdoppelt.
 */
public final class StorageSlots {

    private StorageSlots() {}

    /** Lese-/Schreibzugriff auf die Slots, in Produktion ein Bukkit-{@code Inventory}. */
    public interface Slots<T> {
        int size();

        @Nullable T get(int slot);

        void set(int slot, @Nullable T stack);
    }

    /** @return der Rest, der nicht mehr passte, oder {@code null}, wenn alles untergebracht wurde */
    public static <T> @Nullable T insert(final Slots<T> slots, final Stacks<T> stacks, final T stack) {
        int remaining = stacks.amount(stack);
        if (stacks.empty(stack)) {
            return null;
        }
        for (int i = 0; i < slots.size() && remaining > 0; i++) {
            final T present = slots.get(i);
            if (present == null || stacks.empty(present) || !stacks.similar(present, stack)) {
                continue;
            }
            final int room = stacks.maxStack(present) - stacks.amount(present);
            final int add = Math.min(remaining, Math.max(0, room));
            if (add > 0) {
                slots.set(i, stacks.copy(present, stacks.amount(present) + add));
                remaining -= add;
            }
        }
        for (int i = 0; i < slots.size() && remaining > 0; i++) {
            final T present = slots.get(i);
            if (present != null && !stacks.empty(present)) {
                continue;
            }
            final int put = Math.min(remaining, Math.max(1, stacks.maxStack(stack)));
            slots.set(i, stacks.copy(stack, put));
            remaining -= put;
        }
        return remaining > 0 ? stacks.copy(stack, remaining) : null;
    }
}
