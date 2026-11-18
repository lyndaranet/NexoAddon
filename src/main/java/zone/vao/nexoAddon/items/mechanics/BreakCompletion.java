package zone.vao.nexoAddon.items.mechanics;

import java.util.function.BooleanSupplier;

/** Reihenfolge beim Abschluss eines Zusatzblocks: erst entfernen, dann gutschreiben. */
public final class BreakCompletion {

    private BreakCompletion() {
    }

    /**
     * Entfernt den Block und schreibt nur bei Erfolg gut. Scheitert die Entfernung, bleibt das Inventar unverändert.
     *
     * @return ob der Block entfernt wurde
     */
    public static boolean removeThenCredit(BooleanSupplier removeBlock, Runnable credit) {
        if (!removeBlock.getAsBoolean()) {
            return false;
        }
        credit.run();
        return true;
    }
}
