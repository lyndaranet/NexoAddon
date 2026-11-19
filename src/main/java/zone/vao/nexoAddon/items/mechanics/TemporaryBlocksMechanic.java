package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.utils.PlacementSupport;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

public record TemporaryBlocksMechanic(Mode mode, Material material, Set<Material> replacements, Shape shape,
                                      int size, int blockLimit, int durationSeconds, int cooldownSeconds,
                                      MechanicLimits limits) {
    public enum Mode { REPLACE, PLACE }
    public enum Shape { PLATFORM, LINE }
    public TemporaryBlocksMechanic {
        replacements = Set.copyOf(replacements);
        if (mode == null || material == null || shape == null || limits == null
            || (mode == Mode.REPLACE && replacements.isEmpty())) throw new IllegalArgumentException("mode/material/filter/shape required");
        if (size < 1 || size > (shape == Shape.PLATFORM ? 15 : 64)
            || (shape == Shape.PLATFORM && size % 2 == 0)) throw new IllegalArgumentException("size: platform odd 1..15; line 1..64");
        if (blockLimit < 1 || blockLimit > 256) throw new IllegalArgumentException("block_limit must be 1..256");
        if (durationSeconds < 1 || durationSeconds > 86400 || cooldownSeconds < 0 || cooldownSeconds > 86400) {
            throw new IllegalArgumentException("duration must be 1..86400, cooldown 0..86400 integer seconds");
        }
    }

    /** Reuse the existing oriented area geometry, including its nearest-first order. */
    public List<int[]> offsets(BlockFace facing) {
        List<int[]> result = new ArrayList<>();
        result.add(new int[]{0, 0, 0});
        int radius = shape == Shape.PLATFORM ? (size - 1) / 2 : 0;
        result.addAll(AreaMiningPlanner.areaOffsets(shape == Shape.PLATFORM ? BlockFace.UP : facing.getOppositeFace(),
            facing, radius, radius, shape == Shape.LINE ? size : 1, true));
        return result;
    }

    public static TemporaryBlocksMechanic fromSection(ConfigurationSection section) {
        return fromSection(section, PlacementSupport::simpleMaterial, PlacementSupport::replaceableMaterial);
    }
    static TemporaryBlocksMechanic fromSection(ConfigurationSection section, Predicate<Material> target,
                                               Predicate<Material> source) {
        if (section == null) throw new IllegalArgumentException("temporary_blocks must be a section");
        Mode mode = value(Mode.class, section.get("mode"), "mode: replace | place");
        Shape shape = value(Shape.class, section.get("shape", "platform"), "shape: platform | line");
        Material material = value(Material.class, section.get("material"), "material must be a simple Vanilla block");
        if (!target.test(material)) throw new IllegalArgumentException("material " + material + " is not a simple Vanilla block");
        Set<Material> replacements = new HashSet<>();
        if (section.contains("replace_materials") && !section.isList("replace_materials")) {
            throw new IllegalArgumentException("replace_materials must be a list");
        }
        for (Object raw : section.getList("replace_materials", List.of())) {
            Material entry = value(Material.class, raw, "replace_materials: invalid material " + raw);
            if (!source.test(entry)) throw new IllegalArgumentException("replace_materials: unsupported source " + entry);
            replacements.add(entry);
        }
        if (mode == Mode.PLACE && !replacements.isEmpty()) throw new IllegalArgumentException("replace_materials only applies to mode replace");
        return new TemporaryBlocksMechanic(mode, material, replacements, shape, integer(section, "size", 3),
            integer(section, "block_limit", 64), integer(section, "duration", 10), integer(section, "cooldown", 0),
            MechanicLimits.fromSection(section));
    }
    private static <T extends Enum<T>> T value(Class<T> type, Object raw, String error) {
        try { return Enum.valueOf(type, ((String) raw).trim().toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException | NullPointerException | ClassCastException failure) { throw new IllegalArgumentException(error + " (got " + raw + ")"); }
    }
    private static int integer(ConfigurationSection section, String key, int fallback) {
        Object raw = section.get(key, fallback);
        if (!(raw instanceof Number number) || !Double.isFinite(number.doubleValue())
            || number.doubleValue() != Math.rint(number.doubleValue()) || number.doubleValue() > Integer.MAX_VALUE
            || number.doubleValue() < 0) throw new IllegalArgumentException(key + " must be an integer in seconds/blocks");
        return number.intValue();
    }
}
