package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.items.mechanics.InventoryTransformMechanic.ItemRef;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Wiederverwendbarer Drop-Filter ({@code drop_filter}) für Magnet und Telekinese; später auch für andere
 * Aufnahme-Mechanics nutzbar ({@link #allows(ItemStack)}).
 *
 * <ul>
 *   <li>Nexo-Items werden ausschließlich über ihre ID zugeordnet ({@code nexo:<id>}); ihr Trägermaterial zählt nie.</li>
 *   <li>Alle anderen Items werden über den Materialtyp zugeordnet. Name, Lore und Plugin-Daten sind egal, denn der
 *       Filter steuert nur die Aufnahme (anders als die Zutaten-Regel von {@code inventory_transform}).</li>
 *   <li>Allowlist: nur gelistete Items. Denylist: alle außer den gelisteten. Leere Allowlist lässt nichts durch,
 *       leere Denylist alles.</li>
 * </ul>
 */
public record DropFilter(Mode mode, Set<Material> materials, Set<String> nexoIds) {

    public enum Mode { ALLOWLIST, DENYLIST }

    /** Ergebnis einer Verteilung: nicht aufgenommene Drops und Reste, die nicht ins Inventar passten. */
    public record Routed<T>(List<T> rejected, List<T> overflow) {}

    /** Reine Entscheidung ohne Bukkit-Items; {@code nexoId != null} heißt: Nexo-Item. */
    public boolean allows(@Nullable String nexoId, Material material) {
        boolean listed = nexoId != null ? nexoIds.contains(nexoId) : materials.contains(material);
        return mode == Mode.ALLOWLIST ? listed : !listed;
    }

    public boolean allows(@Nullable ItemStack stack) {
        if (stack == null) {
            return false;
        }
        return allows(NexoItems.idFromItem(stack), stack.getType());
    }

    /** Hilfsmethode für Mechanics mit optionalem Filter: kein Filter = alles erlaubt. */
    public static boolean allows(@Nullable DropFilter filter, @Nullable ItemStack stack) {
        return filter == null || filter.allows(stack);
    }

    /**
     * Teilt Drops auf: gefilterte Drops gehen an {@code insert} (Inventar), das nicht Aufgenommene zurückgibt.
     * Abgewiesene Drops und Reste bleiben vollständig erhalten; nichts wird dupliziert oder verworfen.
     * Ohne Filter ({@code null}) werden alle Drops eingefügt.
     */
    public static <T> Routed<T> route(Collection<T> drops, @Nullable Predicate<T> accepted,
                                      Function<List<T>, ? extends Collection<T>> insert) {
        List<T> take = new ArrayList<>();
        List<T> rejected = new ArrayList<>();
        for (T drop : drops) {
            if (accepted == null || accepted.test(drop)) {
                take.add(drop);
            } else {
                rejected.add(drop);
            }
        }
        List<T> overflow = take.isEmpty() ? List.of() : new ArrayList<>(insert.apply(take));
        return new Routed<>(rejected, overflow);
    }

    /**
     * Liest einen Filter. {@code rawMode}/{@code rawItems} sind die YAML-Werte; {@code resolver} löst einen Eintrag
     * auf (in Produktion {@link ItemRef#parse}).
     *
     * @throws IllegalArgumentException mit dem Grund, warum der Filter ungültig ist
     */
    public static DropFilter parse(@Nullable Object rawMode, @Nullable Object rawItems,
                                   Function<Object, ItemRef> resolver) {
        if (rawMode == null || rawMode.toString().isBlank()) {
            throw new IllegalArgumentException("'mode' is missing (allowlist or denylist)");
        }
        Mode mode;
        try {
            mode = Mode.valueOf(rawMode.toString().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid mode '" + rawMode + "' (expected allowlist or denylist)");
        }
        if (!(rawItems instanceof List<?> list)) {
            throw new IllegalArgumentException("'items' must be a list (use [] for an empty list)");
        }
        Set<Material> materials = EnumSet.noneOf(Material.class);
        Set<String> nexoIds = new LinkedHashSet<>();
        int position = 0;
        for (Object element : list) {
            position++;
            String text = element == null ? "" : element.toString().trim();
            ItemRef ref;
            try {
                ref = resolver.apply(element);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("items entry #" + position + ": " + e.getMessage());
            }
            if (ref.nexoId() != null) {
                if (!text.toLowerCase(Locale.ROOT).startsWith("nexo:")) {
                    throw new IllegalArgumentException("items entry #" + position + ": '" + text
                        + "' is not a Vanilla material - reference Nexo items as 'nexo:<id>'");
                }
                nexoIds.add(ref.nexoId());
            } else {
                materials.add(ref.material());
            }
        }
        return new DropFilter(mode, materials, nexoIds);
    }
}
