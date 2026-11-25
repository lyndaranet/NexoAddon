package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import zone.vao.nexoAddon.utils.placement.BlockRef;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Where {@code random_place} takes its candidate blocks from. Register new sources in {@link PaletteSources}. */
public interface PaletteSource {
    /** A block that may be rolled and its weight (&gt; 0). */
    record Candidate(BlockRef ref, int weight) {}

    /** Parsed {@code palette} section; each source only reads the parts it declares in {@link #keys()}. */
    record Palette(String source, int row, boolean weightByAmount, List<Candidate> entries) {}

    String id();

    /** Config keys of the {@code palette} section this source understands (besides {@code source}). */
    Set<String> keys();

    /** Source-specific validation; throws {@link IllegalArgumentException} with a path relative to {@code palette}. */
    default void validate(ConfigurationSection palette, Predicate<String> knownNexoBlock) {}

    /** Candidates for one roll; {@code heldSlot} is the tool's own slot and never part of the palette. */
    List<Candidate> candidates(Player player, int heldSlot, Palette palette);
}
