package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.items.mechanics.PaletteSource.Candidate;
import zone.vao.nexoAddon.items.mechanics.PaletteSource.Palette;
import zone.vao.nexoAddon.utils.placement.BlockFilter;
import zone.vao.nexoAddon.utils.placement.BlockRef;

/** {@code Mechanics.random_place}: right click places a random block of a palette next to the clicked face. */
public record RandomPlaceMechanic(Palette palette, boolean orientPlayer, boolean randomRotation, BlockFilter blocks,
                                  boolean avoidRepeat, int cooldownSeconds, Sound sound, MechanicLimits limits,
                                  List<EquipmentSetCondition> sets, MessageOverrides messages) {
    static final Set<String> KEYS = Set.of("palette", "orientation", "random_rotation", "blocks", "allow_nexo_blocks",
        "avoid_repeat", "cooldown", "sound", "messages", "uses", "worlds", "requires", "conditions");
    static final Set<String> MESSAGES = Set.of("chosen", "empty_palette", "cooldown", "nothing_placed", "empty");

    public RandomPlaceMechanic { sets = List.copyOf(sets); }

    public static RandomPlaceMechanic fromSection(ConfigurationSection section) {
        return fromSection(section, BlockFilter.nexoBlockExists());
    }

    static RandomPlaceMechanic fromSection(ConfigurationSection section, Predicate<String> knownNexoBlock) {
        StrictConfig.keys(section, KEYS);
        ConfigurationSection paletteSection = StrictConfig.section(section, "palette");
        String sourceId = paletteSection == null ? "hotbar" : StrictConfig.lower(paletteSection, "source", "hotbar", PaletteSources.ids());
        PaletteSource source = PaletteSources.get(sourceId);
        int row = 1;
        boolean byAmount = false;
        List<Candidate> entries = new ArrayList<>();
        if (paletteSection != null) {
            Set<String> allowed = new HashSet<>(source.keys());
            allowed.add("source");
            try { StrictConfig.keys(paletteSection, allowed); }
            catch (IllegalArgumentException error) { throw new IllegalArgumentException("palette." + error.getMessage()); }
            try {
                row = StrictConfig.integer(paletteSection, "row", 1, 1, 3);
                byAmount = "amount".equals(StrictConfig.lower(paletteSection, "weight", "equal", Set.of("equal", "amount")));
                source.validate(paletteSection, knownNexoBlock);
                if (paletteSection.contains("entries")) entries = fixedEntries(paletteSection, knownNexoBlock);
            } catch (IllegalArgumentException error) { throw new IllegalArgumentException("palette." + error.getMessage()); }
        } else if (!source.keys().isEmpty() && "fixed".equals(sourceId)) {
            throw new IllegalArgumentException("palette.entries: required for source fixed");
        }
        String orientation = StrictConfig.lower(section, "orientation", "player", Set.of("player", "none"));
        MechanicLimits limits = StrictConfig.limits(section);
        return new RandomPlaceMechanic(new Palette(sourceId, row, byAmount, entries), "player".equals(orientation),
            StrictConfig.bool(section, "random_rotation", false),
            BlockFilter.parse(section, StrictConfig.bool(section, "allow_nexo_blocks", true), knownNexoBlock),
            StrictConfig.bool(section, "avoid_repeat", false), StrictConfig.duration(section, "cooldown", 0),
            StrictConfig.sound(section, "sound"), limits, StrictConfig.sets(section), MessageOverrides.parse(section, MESSAGES));
    }

    private static List<Candidate> fixedEntries(ConfigurationSection palette, Predicate<String> known) {
        if (!(palette.get("entries") instanceof List<?> list) || list.isEmpty()) throw new IllegalArgumentException("entries: expected a non-empty list of { block, weight }");
        List<Candidate> result = new ArrayList<>();
        Set<BlockRef> seen = new HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            String where = "entries[" + i + "]";
            if (!(list.get(i) instanceof Map<?, ?> map)) throw new IllegalArgumentException(where + ": expected { block: ..., weight: ... }");
            for (Object key : map.keySet()) if (!Set.of("block", "weight").contains(String.valueOf(key))) throw new IllegalArgumentException(where + "." + key + ": unknown field");
            BlockRef ref = map.get("block") instanceof String text ? BlockRef.parse(text, known) : null;
            if (ref == null) throw new IllegalArgumentException(where + ".block: expected a Vanilla block item or nexo:<exact id>, got " + map.get("block"));
            if (!ref.isNexo() && !ref.material().isBlock()) throw new IllegalArgumentException(where + ".block: " + ref + " is not a block");
            Object weight = map.containsKey("weight") ? map.get("weight") : 1;
            if (!(weight instanceof Number n) || n.doubleValue() != Math.rint(n.doubleValue()) || n.intValue() < 1 || n.intValue() > 1000)
                throw new IllegalArgumentException(where + ".weight: expected a whole number 1-1000, got " + weight);
            if (!seen.add(ref)) throw new IllegalArgumentException(where + ".block: duplicate entry " + ref);
            result.add(new Candidate(ref, n.intValue()));
        }
        return result;
    }
}
