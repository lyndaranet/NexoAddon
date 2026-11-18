package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Plans on copies only. The adapter preserves the complete item, rather than rebuilding it from a type key. */
public final class ContainerSortPlanner {
    private ContainerSortPlanner() {}

    public enum Mode { TYPE, AMOUNT }

    public record TypeKey(String material, String nexoId) implements Comparable<TypeKey> {
        public TypeKey {
            nexoId = nexoId == null ? "" : nexoId;
        }

        @Override
        public int compareTo(TypeKey other) {
            int materialOrder = material.compareTo(other.material);
            return materialOrder != 0 ? materialOrder : nexoId.compareTo(other.nexoId);
        }
    }

    public interface Stacks<T> {
        boolean empty(T stack);
        int amount(T stack);
        int maxStack(T stack);
        TypeKey type(T stack);
        boolean similar(T first, T second);
        T copy(T stack, int amount);
    }

    /** Empty slots are represented by null. A malformed/overfull inventory that cannot fit is rejected. */
    public static <T> Optional<List<T>> plan(List<T> before, Stacks<T> stacks, Mode mode, int inventoryMax) {
        if (inventoryMax <= 0) return Optional.empty();
        List<T> packed = new ArrayList<>();
        for (T source : before) {
            if (stacks.empty(source)) continue;
            int limit = Math.min(inventoryMax, stacks.maxStack(source));
            if (limit <= 0) return Optional.empty();
            int remaining = stacks.amount(source);
            TypeKey type = stacks.type(source);
            for (int i = 0; i < packed.size() && remaining > 0; i++) {
                T target = packed.get(i);
                // Exact Nexo identity is required even if a plugin's similarity implementation is broader.
                if (!type.equals(stacks.type(target)) || !stacks.similar(target, source)) continue;
                int room = Math.min(limit, stacks.maxStack(target)) - stacks.amount(target);
                int add = Math.min(remaining, Math.max(0, room));
                if (add > 0) {
                    packed.set(i, stacks.copy(target, stacks.amount(target) + add));
                    remaining -= add;
                }
            }
            while (remaining > 0) {
                if (packed.size() == before.size()) return Optional.empty();
                int put = Math.min(remaining, limit);
                packed.add(stacks.copy(source, put));
                remaining -= put;
            }
        }
        Comparator<T> order = Comparator.comparing(stacks::type);
        if (mode == Mode.AMOUNT) {
            order = Comparator.<T>comparingInt(stacks::amount).reversed().thenComparing(order);
        }
        packed.sort(order); // List.sort is stable: no metadata/slot tie-breaker changes equal keys.
        while (packed.size() < before.size()) packed.add(null);
        return Optional.of(packed);
    }

    /** Exact slot comparison, including amounts, for both no-op detection and the final optimistic check. */
    public static <T> boolean matches(List<T> first, List<T> second, Stacks<T> stacks) {
        if (first.size() != second.size()) return false;
        for (int i = 0; i < first.size(); i++) {
            T a = first.get(i);
            T b = second.get(i);
            if (stacks.empty(a) || stacks.empty(b)) {
                if (stacks.empty(a) != stacks.empty(b)) return false;
            } else if (stacks.amount(a) != stacks.amount(b) || !stacks.similar(a, b)
                || !stacks.type(a).equals(stacks.type(b))) {
                return false;
            }
        }
        return true;
    }

    /** Must run synchronously on the inventory's owning thread; a conflict never calls the writer. */
    public static <T> boolean commitIfUnchanged(List<T> before, List<T> after, Stacks<T> stacks,
                                               Supplier<List<T>> current, Consumer<List<T>> writer) {
        if (!matches(before, current.get(), stacks)) return false;
        writer.accept(after);
        return true;
    }
}
