package zone.vao.nexoAddon.items.biomes;

/** Seitenrechnung der Biom-Menüs (45 Einträge je Seite, untere Reihe für die Steuerung). */
final class BiomePaging {

    static final int PAGE_SIZE = 45;
    static final int PREVIOUS_SLOT = 45;
    static final int INFO_SLOT = 49;
    static final int NEXT_SLOT = 53;

    private BiomePaging() {}

    static int pages(final int entries) {
        return Math.max(1, (entries + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    static int clamp(final int page, final int entries) {
        return Math.max(0, Math.min(page, pages(entries) - 1));
    }

    /** Der Eintrag hinter einem Slot der Seite, oder {@code -1} (Steuerreihe, leerer Platz, außerhalb). */
    static int entryAt(final int slot, final int page, final int entries) {
        if (slot < 0 || slot >= PAGE_SIZE) {
            return -1;
        }
        final int index = page * PAGE_SIZE + slot;
        return index < entries ? index : -1;
    }
}
