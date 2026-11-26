package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.placement.BlockFilter;
import zone.vao.nexoAddon.utils.placement.PlacementOptions;

/** {@code Mechanics.builder_wand}: right click on a block face places several blocks of the clicked kind from the inventory. */
public record BuilderWandMechanic(List<String> modes, String switchTrigger, String surfaceMatch, int maxBlocks, int length,
                                  String rowAnchor, boolean copyState, BlockFilter blocks, PlacementOptions.Replace replace,
                                  boolean fluids, boolean preview, ParticleSpec previewParticle, int undoSeconds,
                                  String usesPer, int cooldownSeconds, Sound sound, ParticleSpec particle, String modeLore,
                                  MechanicLimits limits, List<EquipmentSetCondition> sets, MessageOverrides messages) {
    static final Set<String> KEYS = Set.of("modes", "switch_trigger", "surface_match", "max_blocks", "length", "row_anchor",
        "copy_state", "blocks", "allow_nexo_blocks", "replace", "fluids", "preview", "preview_particle", "preview_particle_color",
        "undo_seconds", "uses_per", "cooldown", "sound", "particle", "particle_color", "mode_lore", "messages",
        "uses", "worlds", "requires", "conditions");
    static final Set<String> MESSAGES = Set.of("mode_changed", "cooldown", "block_not_allowed", "nothing_placed", "no_material",
        "placed", "partial", "undone", "undo_nothing", "empty");

    public BuilderWandMechanic {
        modes = List.copyOf(modes); sets = List.copyOf(sets);
        if (modes.isEmpty()) throw new IllegalArgumentException("modes: at least one mode required");
    }

    public PlacementOptions options() {
        return new PlacementOptions(replace, fluids, PlacementOptions.SlotScope.STORAGE, true, blocks);
    }

    public static BuilderWandMechanic fromSection(ConfigurationSection section) {
        return fromSection(section, BlockFilter.nexoBlockExists());
    }

    static BuilderWandMechanic fromSection(ConfigurationSection section, Predicate<String> knownNexoBlock) {
        StrictConfig.keys(section, KEYS);
        List<String> modes = new ArrayList<>();
        Object rawModes = section.contains("modes") ? section.get("modes") : List.of("surface");
        if (!(rawModes instanceof List<?> list) || list.isEmpty()) throw new IllegalArgumentException("modes: expected a non-empty list of " + WandModes.ids());
        for (int i = 0; i < list.size(); i++) {
            String id = list.get(i) instanceof String text ? text.trim().toLowerCase(Locale.ROOT) : null;
            if (id == null || WandModes.get(id) == null) throw new IllegalArgumentException("modes[" + i + "]: unknown mode " + list.get(i) + ", expected one of " + WandModes.ids());
            if (modes.contains(id)) throw new IllegalArgumentException("modes[" + i + "]: duplicate mode " + id);
            modes.add(id);
        }
        String trigger = StrictConfig.lower(section, "switch_trigger", "shift_left_click", Set.of("none", "left_click", "shift_left_click"));
        String match = StrictConfig.lower(section, "surface_match", "block", Set.of("block", "state"));
        int max = StrictConfig.integer(section, "max_blocks", 16, 1, 256);
        int length = StrictConfig.integer(section, "length", 8, 1, 64);
        String anchor = StrictConfig.lower(section, "row_anchor", "center", Set.of("center", "right", "left"));
        boolean allowNexo = StrictConfig.bool(section, "allow_nexo_blocks", false);
        String replace = StrictConfig.lower(section, "replace", "air", Set.of("air", "replaceable"));
        String usesPer = StrictConfig.lower(section, "uses_per", "activation", Set.of("activation", "block"));
        MechanicLimits limits = StrictConfig.limits(section);
        if ("block".equals(usesPer) && !limits.hasUses()) throw new IllegalArgumentException("uses_per: block needs uses.max");
        ParticleSpec preview = StrictConfig.particle(section, "preview_particle", new ParticleSpec(Particle.END_ROD, null));
        String modeLore = StrictConfig.string(section, "mode_lore", null);
        return new BuilderWandMechanic(modes, trigger, match, max, length, anchor, StrictConfig.bool(section, "copy_state", true),
            BlockFilter.parse(section, allowNexo, knownNexoBlock), "replaceable".equals(replace) ? PlacementOptions.Replace.REPLACEABLE : PlacementOptions.Replace.AIR,
            StrictConfig.bool(section, "fluids", false), StrictConfig.bool(section, "preview", true), preview,
            StrictConfig.duration(section, "undo_seconds", 0), usesPer, StrictConfig.duration(section, "cooldown", 0),
            StrictConfig.sound(section, "sound"), StrictConfig.particle(section, "particle", null), modeLore, limits,
            StrictConfig.sets(section), MessageOverrides.parse(section, MESSAGES));
    }
}
