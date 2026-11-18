package zone.vao.nexoAddon.items.mechanics;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

/**
 * Reine Planungslogik von {@code inventory_transform} ohne Bukkit-Abhängigkeit (deshalb ohne Server testbar).
 * Sie arbeitet ausschließlich auf einer Kopie der Slots und verändert die übergebenen {@link Cell}s nie;
 * der Aufrufer übernimmt den {@link Plan} erst, wenn er vollständig aufgeht.
 *
 * <ul>
 *   <li><b>kind</b> bestimmt, ob ein Stack als Zutat zählt ({@code mc:COAL} oder {@code nexo:<id>}).</li>
 *   <li><b>variant</b> bestimmt, ob zwei Stacks zusammengelegt werden dürfen (gleiche Metadaten).</li>
 * </ul>
 */
public final class InventoryTransformPlanner {

    private InventoryTransformPlanner() {
    }

    /** Kennung eines frischen Vanilla-Items bzw. einer Nexo-ID; nur diese Kennungen passen auf Zutaten. */
    public static String kindOf(@Nullable String nexoId, String materialName) {
        return kindOf(nexoId, materialName, true);
    }

    /**
     * Zutaten-Kennung eines Stacks. {@code mc:<MATERIAL>} bekommt nur ein Nicht-Nexo-Item, das bis auf die Menge
     * einem frischen Stack desselben Materials entspricht ({@code pristineVanilla}). Umbenannte Items, Items mit
     * Lore oder Plugin-Daten und Nexo-Items (Trägermaterial!) bekommen eine Kennung, die keine Zutat trifft.
     */
    public static String kindOf(@Nullable String nexoId, String materialName, boolean pristineVanilla) {
        if (nexoId != null) {
            return "nexo:" + nexoId;
        }
        return pristineVanilla ? "mc:" + materialName : "custom:" + materialName;
    }

    /** Ein Slot. {@code amount == 0} bedeutet leer ({@code kind}/{@code variant} dann beliebig). */
    public record Cell(@Nullable String kind, @Nullable String variant, int amount, int maxStack) {
        public static Cell empty() {
            return new Cell(null, null, 0, 0);
        }
    }

    /** Benötigte Zutat. */
    public record Input(String kind, int amount) {}

    /** Auszugebendes Item; {@code variant}/{@code maxStack} stammen vom gebauten Item. */
    public record Output(String kind, String variant, int amount, int maxStack) {}

    public record Recipe(String name, List<Input> inputs, List<Output> outputs) {}

    public enum Failure {
        /** Zutaten fehlen. */
        MISSING,
        /** Zutaten sind da, aber nicht alle Ausgaben passen. */
        NO_SPACE
    }

    /**
     * Zielzustand aller Slots. {@code source[i] == -1}: der Slot behält sein ursprüngliches Item (nur die Menge
     * ändert sich); {@code source[i] >= 0}: der Slot enthält einen neuen Stack aus der Ausgabe mit diesem Index.
     */
    public record Plan(List<Cell> after, int[] source, boolean[] changed) {}

    /** Entweder ein Plan oder der Grund, warum es nicht ging. */
    public record Result(@Nullable Plan plan, @Nullable Failure failure, int recipeIndex) {
        public boolean success() {
            return plan != null;
        }
    }

    /**
     * Wählt das erste vollständig ausführbare Rezept in der gegebenen Reihenfolge. Scheitert jedes Rezept, wird
     * {@link Failure#NO_SPACE} gemeldet, sobald mindestens eines genug Zutaten hatte, sonst {@link Failure#MISSING}.
     *
     * @param locked Slots, die weder Zutat noch Ausgabeziel sein dürfen (z. B. das auslösende Item)
     */
    public static Result choose(List<Cell> cells, boolean[] locked, int recipeCount, IntFunction<Recipe> recipeAt) {
        boolean sawNoSpace = false;
        for (int r = 0; r < recipeCount; r++) {
            Recipe recipe = recipeAt.apply(r);
            Result result = plan(cells, locked, recipe);
            if (result.success()) {
                return new Result(result.plan(), null, r);
            }
            sawNoSpace |= result.failure() == Failure.NO_SPACE;
        }
        return new Result(null, sawNoSpace ? Failure.NO_SPACE : Failure.MISSING, -1);
    }

    /** Plant ein einzelnes Rezept: erst alle Zutaten abziehen, dann alle Ausgaben einsortieren. */
    public static Result plan(List<Cell> cells, boolean[] locked, Recipe recipe) {
        int size = cells.size();
        String[] kind = new String[size];
        String[] variant = new String[size];
        int[] amount = new int[size];
        int[] max = new int[size];
        int[] source = new int[size];
        for (int i = 0; i < size; i++) {
            Cell cell = cells.get(i);
            amount[i] = cell.amount();
            if (cell.amount() > 0) {
                kind[i] = cell.kind();
                variant[i] = cell.variant();
                max[i] = cell.maxStack();
            }
            source[i] = -1;
        }

        // 1) Zutaten aus allen passenden Stacks abziehen (Slot-Reihenfolge, gesperrte Slots ausgenommen)
        for (Input input : recipe.inputs()) {
            long remaining = input.amount();
            for (int i = 0; i < size && remaining > 0; i++) {
                if (locked[i] || amount[i] <= 0 || !input.kind().equals(kind[i])) continue;
                int take = (int) Math.min(remaining, amount[i]);
                amount[i] -= take;
                remaining -= take;
                if (amount[i] == 0) {
                    kind[i] = null;
                    variant[i] = null;
                    max[i] = 0;
                }
            }
            if (remaining > 0) {
                return new Result(null, Failure.MISSING, -1);
            }
        }

        // 2) Ausgaben: zuerst vorhandene gleichartige Stacks auffüllen, dann leere (auch frisch geleerte) Slots
        List<Output> outputs = recipe.outputs();
        for (int o = 0; o < outputs.size(); o++) {
            Output output = outputs.get(o);
            long remaining = output.amount();
            for (int i = 0; i < size && remaining > 0; i++) {
                if (locked[i] || amount[i] <= 0 || amount[i] >= max[i]
                    || !output.variant().equals(variant[i])) continue;
                int add = (int) Math.min(remaining, max[i] - amount[i]);
                amount[i] += add;
                remaining -= add;
            }
            for (int i = 0; i < size && remaining > 0; i++) {
                if (locked[i] || amount[i] > 0) continue;
                int put = (int) Math.min(remaining, output.maxStack());
                if (put <= 0) continue;
                kind[i] = output.kind();
                variant[i] = output.variant();
                max[i] = output.maxStack();
                amount[i] = put;
                source[i] = o;
                remaining -= put;
            }
            if (remaining > 0) {
                return new Result(null, Failure.NO_SPACE, -1);
            }
        }

        List<Cell> after = new ArrayList<>(size);
        boolean[] changed = new boolean[size];
        for (int i = 0; i < size; i++) {
            after.add(amount[i] > 0 ? new Cell(kind[i], variant[i], amount[i], max[i]) : Cell.empty());
            changed[i] = amount[i] != cells.get(i).amount() || source[i] >= 0;
        }
        return new Result(new Plan(after, source, changed), null, -1);
    }
}
