package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Plans on copies only. The adapter preserves the complete item, rather than rebuilding it from a type key.
 *
 * <p>Sorting keys (type, category, amount) are computed once per stack before the sort; the comparators are stateless
 * constants, so a comparison neither allocates nor asks Bukkit/Nexo anything. A finished plan is only returned when
 * the per-item totals before and after are identical.
 */
public final class ContainerSortPlanner {
    private ContainerSortPlanner() {}

    /** {@code CATEGORY} sorts by category rank first and then by the secondary mode ({@code TYPE} or {@code AMOUNT}). */
    public enum Mode { TYPE, AMOUNT, CATEGORY }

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

        /** Category rank (0 = first); only asked for {@link Mode#CATEGORY}, once per stack and plan. */
        default int category(T stack) {
            return 0;
        }
    }

    /** A packed stack with every sort key resolved up front. */
    private record Keyed<T>(T stack, TypeKey type, int category, int amount) {}

    private static final Comparator<Keyed<?>> BY_TYPE = (a, b) -> a.type().compareTo(b.type());
    private static final Comparator<Keyed<?>> BY_AMOUNT =
        Comparator.<Keyed<?>>comparingInt(Keyed::amount).reversed().thenComparing(BY_TYPE);
    private static final Comparator<Keyed<?>> BY_CATEGORY = Comparator.comparingInt(Keyed::category);
    private static final Comparator<Keyed<?>> BY_CATEGORY_TYPE = BY_CATEGORY.thenComparing(BY_TYPE);
    private static final Comparator<Keyed<?>> BY_CATEGORY_AMOUNT = BY_CATEGORY.thenComparing(BY_AMOUNT);

    public static <T> Optional<List<T>> plan(List<T> before, Stacks<T> stacks, Mode mode, int inventoryMax) {
        return plan(before, stacks, mode, Mode.TYPE, inventoryMax);
    }

    /**
     * Empty slots are represented by null. A malformed/overfull inventory that cannot fit is rejected, as is any
     * result whose per-item totals differ from the input.
     *
     * @param then secondary order inside a category, only used for {@link Mode#CATEGORY} ({@code TYPE} or {@code AMOUNT})
     */
    public static <T> Optional<List<T>> plan(List<T> before, Stacks<T> stacks, Mode mode, Mode then, int inventoryMax) {
        if (inventoryMax <= 0 || then == Mode.CATEGORY) return Optional.empty();
        List<T> packed = new ArrayList<>();
        List<TypeKey> packedTypes = new ArrayList<>();
        for (T source : before) {
            if (stacks.empty(source)) continue;
            int limit = Math.min(inventoryMax, stacks.maxStack(source));
            if (limit <= 0) return Optional.empty();
            int remaining = stacks.amount(source);
            TypeKey type = stacks.type(source);
            for (int i = 0; i < packed.size() && remaining > 0; i++) {
                T target = packed.get(i);
                // Exact Nexo identity is required even if a plugin's similarity implementation is broader.
                if (!type.equals(packedTypes.get(i)) || !stacks.similar(target, source)) continue;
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
                packedTypes.add(type);
                remaining -= put;
            }
        }
        List<Keyed<T>> keyed = new ArrayList<>(packed.size());
        for (int i = 0; i < packed.size(); i++) {
            T stack = packed.get(i);
            keyed.add(new Keyed<>(stack, packedTypes.get(i), mode == Mode.CATEGORY ? stacks.category(stack) : 0,
                stacks.amount(stack)));
        }
        keyed.sort(comparator(mode, then)); // List.sort is stable: no metadata/slot tie-breaker changes equal keys.
        List<T> result = new ArrayList<>(before.size());
        for (Keyed<T> entry : keyed) result.add(entry.stack());
        while (result.size() < before.size()) result.add(null);
        return sameTotals(before, result, stacks) ? Optional.of(result) : Optional.empty();
    }

    /**
     * Plans only {@code [from, to)} of {@code contents}; every slot outside the range is returned as the identical
     * reference, so hotbar/armor/offhand-style slots can never be touched by a writer that applies only the range.
     */
    public static <T> Optional<List<T>> planRange(List<T> contents, int from, int to, Stacks<T> stacks, Mode mode,
                                                  Mode then, int inventoryMax) {
        if (from < 0 || to > contents.size() || from >= to) return Optional.empty();
        Optional<List<T>> range = plan(new ArrayList<>(contents.subList(from, to)), stacks, mode, then, inventoryMax);
        if (range.isEmpty()) return Optional.empty();
        List<T> result = new ArrayList<>(contents);
        for (int i = from; i < to; i++) result.set(i, range.get().get(i - from));
        return Optional.of(result);
    }

    private static Comparator<Keyed<?>> comparator(Mode mode, Mode then) {
        return switch (mode) {
            case TYPE -> BY_TYPE;
            case AMOUNT -> BY_AMOUNT;
            case CATEGORY -> then == Mode.AMOUNT ? BY_CATEGORY_AMOUNT : BY_CATEGORY_TYPE;
        };
    }

    /** Per-item totals (similar stacks of the same type) must be identical, otherwise the plan would lose or add items. */
    private static <T> boolean sameTotals(List<T> before, List<T> after, Stacks<T> stacks) {
        List<T> representatives = new ArrayList<>();
        List<TypeKey> types = new ArrayList<>();
        List<long[]> sums = new ArrayList<>(); // [before, after]
        for (int side = 0; side < 2; side++) {
            for (T stack : side == 0 ? before : after) {
                if (stacks.empty(stack)) continue;
                TypeKey type = stacks.type(stack);
                int index = -1;
                for (int i = 0; i < representatives.size() && index < 0; i++) {
                    if (type.equals(types.get(i)) && stacks.similar(representatives.get(i), stack)) index = i;
                }
                if (index < 0) {
                    index = representatives.size();
                    representatives.add(stack);
                    types.add(type);
                    sums.add(new long[2]);
                }
                sums.get(index)[side] += stacks.amount(stack);
            }
        }
        return sums.stream().allMatch(sum -> sum[0] == sum[1]);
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
