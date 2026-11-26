package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.InventoryTransformPlanner.Cell;
import zone.vao.nexoAddon.items.mechanics.InventoryTransformPlanner.Failure;
import zone.vao.nexoAddon.items.mechanics.InventoryTransformPlanner.Input;
import zone.vao.nexoAddon.items.mechanics.InventoryTransformPlanner.Output;
import zone.vao.nexoAddon.items.mechanics.InventoryTransformPlanner.Plan;
import zone.vao.nexoAddon.items.mechanics.InventoryTransformPlanner.Recipe;
import zone.vao.nexoAddon.items.mechanics.InventoryTransformPlanner.Result;

class InventoryTransformPlannerTest {

    private static final String COAL = InventoryTransformPlanner.kindOf(null, "COAL");
    private static final String COAL_BLOCK = InventoryTransformPlanner.kindOf(null, "COAL_BLOCK");
    private static final String PAPER = InventoryTransformPlanner.kindOf(null, "PAPER");
    private static final String RUBY = InventoryTransformPlanner.kindOf("ruby", "PAPER");
    private static final String RUBY_BLOCK = InventoryTransformPlanner.kindOf("ruby_block", "PAPER");

    private static List<Cell> emptyInventory() {
        List<Cell> cells = new ArrayList<>();
        for (int i = 0; i < 36; i++) cells.add(Cell.empty());
        return cells;
    }

    /** Voll belegt mit unterschiedlichem Füllmaterial (Stack 64), nichts davon Zutat oder Ausgabe. */
    private static List<Cell> fullInventory() {
        List<Cell> cells = new ArrayList<>();
        for (int i = 0; i < 36; i++) cells.add(new Cell("mc:DIRT", "dirt", 64, 64));
        return cells;
    }

    private static Cell coal(int amount) {
        return new Cell(COAL, "coal", amount, 64);
    }

    private static Recipe coalToBlock() {
        return new Recipe("coal_to_block", List.of(new Input(COAL, 9)),
            List.of(new Output(COAL_BLOCK, "coal_block", 1, 64)));
    }

    private static boolean[] unlocked() {
        return new boolean[36];
    }

    private static int total(Plan plan, String kind) {
        return plan.after().stream().filter(c -> kind.equals(c.kind())).mapToInt(Cell::amount).sum();
    }

    @Test
    void ingredientsDistributedOverSeveralStacks() {
        List<Cell> cells = emptyInventory();
        cells.set(3, coal(5));
        cells.set(20, coal(4));
        cells.set(30, coal(7)); // übrig bleibt 7
        List<Cell> before = List.copyOf(cells);

        Result result = InventoryTransformPlanner.plan(cells, unlocked(), coalToBlock());

        assertTrue(result.success());
        assertEquals(7, total(result.plan(), COAL));
        assertEquals(1, total(result.plan(), COAL_BLOCK));
        assertEquals(0, result.plan().after().get(3).amount());
        assertEquals(before, cells, "Planung darf die Eingabe nicht verändern");
    }

    @Test
    void ingredientsSpreadOverThreeStacksTakesAllNeeded() {
        List<Cell> cells = emptyInventory();
        cells.set(0, coal(3));
        cells.set(1, coal(3));
        cells.set(2, coal(3));
        Result result = InventoryTransformPlanner.plan(cells, unlocked(), coalToBlock());
        assertTrue(result.success());
        assertEquals(0, total(result.plan(), COAL));
    }

    @Test
    void notEnoughIngredientsLeavesPlanEmpty() {
        List<Cell> cells = emptyInventory();
        cells.set(0, coal(5));
        cells.set(1, coal(3)); // 8 < 9
        Result result = InventoryTransformPlanner.plan(cells, unlocked(), coalToBlock());
        assertFalse(result.success());
        assertEquals(Failure.MISSING, result.failure());
        assertNull(result.plan());
    }

    @Test
    void fullInventoryUsesSlotFreedByConsumption() {
        List<Cell> cells = fullInventory();
        cells.set(10, coal(9)); // wird komplett verbraucht -> Slot frei für den Kohleblock
        Result result = InventoryTransformPlanner.plan(cells, unlocked(), coalToBlock());
        assertTrue(result.success());
        Cell slot = result.plan().after().get(10);
        assertEquals(COAL_BLOCK, slot.kind());
        assertEquals(1, slot.amount());
        assertEquals(0, result.plan().source()[10]);
    }

    @Test
    void fullInventoryWithoutFreedSlotFailsWithNoSpace() {
        List<Cell> cells = fullInventory();
        cells.set(10, coal(12)); // 3 bleiben übrig -> kein Slot wird frei
        List<Cell> before = List.copyOf(cells);
        Result result = InventoryTransformPlanner.plan(cells, unlocked(), coalToBlock());
        assertFalse(result.success());
        assertEquals(Failure.NO_SPACE, result.failure());
        assertEquals(before, cells);
    }

    @Test
    void outputMergesIntoExistingStackOnlyWithSameMetadata() {
        List<Cell> cells = fullInventory();
        cells.set(0, coal(9));
        cells.set(1, new Cell(COAL_BLOCK, "coal_block", 10, 64));
        Result merged = InventoryTransformPlanner.plan(cells, unlocked(), coalToBlock());
        assertTrue(merged.success());
        assertEquals(11, merged.plan().after().get(1).amount());
        assertEquals(-1, merged.plan().source()[1]);

        // Umbenannter Kohleblock (andere Variante) darf nicht aufgefüllt werden; Slot 0 wird frei und genutzt
        cells.set(1, new Cell(COAL_BLOCK, "coal_block_renamed", 10, 64));
        Result separate = InventoryTransformPlanner.plan(cells, unlocked(), coalToBlock());
        assertTrue(separate.success());
        assertEquals(10, separate.plan().after().get(1).amount());
        assertEquals(COAL_BLOCK, separate.plan().after().get(0).kind());
    }

    @Test
    void outputRespectsStackLimitAndNeedsMoreSlots() {
        Recipe recipe = new Recipe("many", List.of(new Input(COAL, 1)),
            List.of(new Output(COAL_BLOCK, "coal_block", 100, 64)));
        List<Cell> cells = fullInventory();
        cells.set(0, coal(1));
        // nur ein freier Slot -> 100 > 64 passt nicht
        assertEquals(Failure.NO_SPACE, InventoryTransformPlanner.plan(cells, unlocked(), recipe).failure());

        cells.set(1, Cell.empty()); // zwei freie Slots -> 64 + 36
        Result ok = InventoryTransformPlanner.plan(cells, unlocked(), recipe);
        assertTrue(ok.success());
        assertEquals(100, total(ok.plan(), COAL_BLOCK));
        assertEquals(64, ok.plan().after().get(0).amount());
        assertEquals(36, ok.plan().after().get(1).amount());
    }

    @Test
    void smallStackLimitIsRespected() {
        Recipe recipe = new Recipe("pearls", List.of(new Input(COAL, 1)),
            List.of(new Output("mc:ENDER_PEARL", "pearl", 20, 16)));
        List<Cell> cells = fullInventory();
        cells.set(0, coal(1));
        cells.set(1, new Cell("mc:ENDER_PEARL", "pearl", 10, 16)); // 6 Platz im Stack, dann 14 in neuen Slot
        // Slot 0 wird durch den Verbrauch frei: 6 füllen den vorhandenen Stack, 14 gehen in den freien Slot
        Result ok = InventoryTransformPlanner.plan(cells, unlocked(), recipe);
        assertTrue(ok.success());
        assertEquals(16, ok.plan().after().get(1).amount());
        assertEquals(14, ok.plan().after().get(0).amount());
    }

    @Test
    void nexoItemIsNotAVanillaIngredientViaCarrierMaterial() {
        Recipe paperRecipe = new Recipe("paper", List.of(new Input(PAPER, 1)),
            List.of(new Output(COAL_BLOCK, "coal_block", 1, 64)));
        List<Cell> cells = emptyInventory();
        cells.set(0, new Cell(RUBY, "ruby", 64, 64)); // Nexo-Item mit Trägermaterial PAPER
        assertEquals(Failure.MISSING, InventoryTransformPlanner.plan(cells, unlocked(), paperRecipe).failure());

        cells.set(1, new Cell(PAPER, "paper", 1, 64));
        assertTrue(InventoryTransformPlanner.plan(cells, unlocked(), paperRecipe).success());
    }

    @Test
    void nexoIdRecipeConsumesExactIdOnly() {
        Recipe recipe = new Recipe("ruby_block", List.of(new Input(RUBY, 4)),
            List.of(new Output(RUBY_BLOCK, "ruby_block", 1, 64)));
        List<Cell> cells = emptyInventory();
        cells.set(0, new Cell(RUBY, "ruby", 2, 64));
        cells.set(5, new Cell(InventoryTransformPlanner.kindOf("sapphire", "PAPER"), "sapphire", 10, 64));
        assertEquals(Failure.MISSING, InventoryTransformPlanner.plan(cells, unlocked(), recipe).failure());

        cells.set(7, new Cell(RUBY, "ruby", 2, 64));
        Result ok = InventoryTransformPlanner.plan(cells, unlocked(), recipe);
        assertTrue(ok.success());
        assertEquals(0, total(ok.plan(), RUBY));
        assertEquals(10, ok.plan().after().get(5).amount(), "andere Nexo-ID bleibt unberührt");
    }

    @Test
    void overlappingRecipesFirstExecutableInOrderWins() {
        Recipe rubyAndCoal = new Recipe("a", List.of(new Input(COAL, 9), new Input(RUBY, 1)),
            List.of(new Output(RUBY_BLOCK, "ruby_block", 1, 64)));
        Recipe coalOnly = coalToBlock();
        List<Recipe> recipes = List.of(rubyAndCoal, coalOnly);

        List<Cell> cells = emptyInventory();
        cells.set(0, coal(9));
        // A scheitert (kein Ruby) -> B
        Result onlyB = InventoryTransformPlanner.choose(cells, unlocked(), 2, recipes::get);
        assertTrue(onlyB.success());
        assertEquals(1, onlyB.recipeIndex());

        // Beide ausführbar -> A (YAML-Reihenfolge), und A verbraucht die Kohle, B käme danach nicht mehr dran
        cells.set(1, new Cell(RUBY, "ruby", 1, 64));
        Result both = InventoryTransformPlanner.choose(cells, unlocked(), 2, recipes::get);
        assertEquals(0, both.recipeIndex());
        assertEquals(0, total(both.plan(), COAL));
        assertEquals(1, total(both.plan(), RUBY_BLOCK));
        assertEquals(0, total(both.plan(), COAL_BLOCK));
    }

    @Test
    void recipeWithoutSpaceFallsThroughToNextRecipe() {
        Recipe bigOutput = new Recipe("big", List.of(new Input(COAL, 1)),
            List.of(new Output(COAL_BLOCK, "coal_block", 64, 64), new Output(RUBY_BLOCK, "ruby_block", 1, 64)));
        Recipe small = new Recipe("small", List.of(new Input(COAL, 1)),
            List.of(new Output(COAL_BLOCK, "coal_block", 1, 64)));
        List<Recipe> recipes = List.of(bigOutput, small);

        List<Cell> cells = fullInventory();
        cells.set(0, coal(2)); // bleibt Rest -> kein freier Slot, "big" braucht zwei, "small" einen
        cells.set(1, new Cell(COAL_BLOCK, "coal_block", 10, 64));
        Result result = InventoryTransformPlanner.choose(cells, unlocked(), 2, recipes::get);
        assertTrue(result.success());
        assertEquals(1, result.recipeIndex());
        assertEquals(11, result.plan().after().get(1).amount());

        // Kein Rezept ausführbar, aber Zutaten da -> NO_SPACE statt MISSING
        cells.set(1, new Cell(COAL_BLOCK, "coal_block", 64, 64));
        Result none = InventoryTransformPlanner.choose(cells, unlocked(), 2, recipes::get);
        assertFalse(none.success());
        assertEquals(Failure.NO_SPACE, none.failure());
    }

    @Test
    void lockedTriggerSlotIsNeitherIngredientNorOutputTarget() {
        // Auslösendes Item ist hier Kohle-Material (Slot 0, gesperrt) und darf nicht als Zutat zählen
        List<Cell> cells = emptyInventory();
        cells.set(0, coal(64));
        cells.set(1, coal(8));
        boolean[] locked = unlocked();
        locked[0] = true;
        assertEquals(Failure.MISSING, InventoryTransformPlanner.plan(cells, locked, coalToBlock()).failure());
        cells.set(1, coal(9));
        Result ok = InventoryTransformPlanner.plan(cells, locked, coalToBlock());
        assertTrue(ok.success());
        assertEquals(64, ok.plan().after().get(0).amount(), "gesperrter Slot bleibt unverändert");
    }

    @Test
    void lastUseFreesTriggerSlotForOutput() {
        // Volles Inventar, Zutaten bleiben teilweise übrig -> nur der Slot des verbrauchten Auslöser-Items hilft
        List<Cell> cells = fullInventory();
        cells.set(10, coal(12));

        boolean[] stillThere = unlocked();
        stillThere[5] = true; // Item bleibt (noch Nutzungen übrig): Slot gesperrt
        assertEquals(Failure.NO_SPACE, InventoryTransformPlanner.plan(cells, stillThere, coalToBlock()).failure());

        List<Cell> withFreedSlot = new ArrayList<>(cells);
        withFreedSlot.set(5, Cell.empty()); // letzte Nutzung: Item verschwindet, Slot ist leer und nicht gesperrt
        Result ok = InventoryTransformPlanner.plan(withFreedSlot, unlocked(), coalToBlock());
        assertTrue(ok.success());
        assertEquals(COAL_BLOCK, ok.plan().after().get(5).kind());
        assertEquals(3, ok.plan().after().get(10).amount());
    }

    @Test
    void inputsOfSameKindAreSummedSequentially() {
        Recipe recipe = new Recipe("dup", List.of(new Input(COAL, 5), new Input(COAL, 5)),
            List.of(new Output(COAL_BLOCK, "coal_block", 1, 64)));
        List<Cell> cells = emptyInventory();
        cells.set(0, coal(9));
        assertEquals(Failure.MISSING, InventoryTransformPlanner.plan(cells, unlocked(), recipe).failure());
        cells.set(1, coal(1));
        assertTrue(InventoryTransformPlanner.plan(cells, unlocked(), recipe).success());
    }

    // Kennung wie im Listener: Nexo-ID, sonst "pristine" nur für unveränderte Vanilla-Items
    private static Cell stack(String nexoId, String material, boolean pristine, String variant, int amount) {
        return new Cell(InventoryTransformPlanner.kindOf(nexoId, material, pristine), variant, amount, 64);
    }

    @Test
    void onlyPristineVanillaItemsCountAsIngredient() {
        List<Cell> cells = emptyInventory();
        cells.set(0, stack(null, "COAL", true, "coal", 4));          // Standard
        cells.set(1, stack(null, "COAL", false, "coal_named", 20));  // umbenannt
        cells.set(2, stack(null, "COAL", false, "coal_lore", 20));   // Lore
        cells.set(3, stack(null, "COAL", false, "coal_pdc", 20));    // Plugin-Daten
        cells.set(4, stack("nexo_coal", "COAL", false, "nexo", 20)); // Nexo-Item mit Trägermaterial COAL
        assertEquals(Failure.MISSING, InventoryTransformPlanner.plan(cells, unlocked(), coalToBlock()).failure(),
            "nur 4 Standard-Kohle, Rest zählt nicht");

        cells.set(5, stack(null, "COAL", true, "coal", 5));
        Result ok = InventoryTransformPlanner.plan(cells, unlocked(), coalToBlock());
        assertTrue(ok.success());
        assertEquals(0, total(ok.plan(), COAL), "nur die 9 Standard-Kohle wurden verbraucht");
        assertEquals(COAL_BLOCK, ok.plan().after().get(0).kind(), "frei gewordener Slot 0 nimmt den Block auf");
        assertEquals(0, ok.plan().after().get(5).amount());
        for (int i = 1; i <= 4; i++) {
            assertEquals(cells.get(i), ok.plan().after().get(i), "Slot " + i + " bleibt unverändert");
        }
    }

    @Test
    void nexoReferenceIsExactIdOnly() {
        Recipe recipe = new Recipe("r", List.of(new Input(InventoryTransformPlanner.kindOf("test_gem", ""), 1)),
            List.of(new Output(COAL_BLOCK, "coal_block", 1, 64)));
        List<Cell> cells = emptyInventory();
        cells.set(0, stack(null, "PAPER", true, "paper", 64));
        cells.set(1, stack("test_gem_block", "PAPER", false, "gb", 64));
        cells.set(2, stack("TEST_GEM", "PAPER", false, "up", 64)); // IDs sind case-sensitiv
        assertEquals(Failure.MISSING, InventoryTransformPlanner.plan(cells, unlocked(), recipe).failure());
        cells.set(3, stack("test_gem", "PAPER", false, "gem", 1));
        assertTrue(InventoryTransformPlanner.plan(cells, unlocked(), recipe).success());
    }
}
