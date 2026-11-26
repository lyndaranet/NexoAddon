package zone.vao.nexoAddon.items.mechanics;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.PlacementSupport;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

/**
 * Automatische Bewegungsanbindung an {@link TemporaryBlocks}: ersetzt Lavaquellen unter/vor dem Träger durch
 * eine kurzlebige Plattform. Die Plattform ist ein gewöhnlicher {@code temporary_blocks}-Eintrag (persistente
 * Wiederherstellung, Ressourcensperre); diese Mechanic vergibt weder Feuer- noch Lavaimmunität.
 */
public record LavaWalkMechanic(String slot, Material material, int radius, int blockLimit, int durationSeconds,
                               MechanicLimits limits, List<EquipmentSetCondition> sets) {
    public static final int MAX_RADIUS = 3, MAX_DURATION_SECONDS = 60;
    private static final Set<String> KEYS = Set.of("slot", "material", "radius", "block_limit", "duration",
        "worlds", "requires", "conditions");

    public LavaWalkMechanic {
        sets = List.copyOf(sets);
        if (radius < 0 || radius > MAX_RADIUS || blockLimit < 1 || blockLimit > cells(radius)
            || durationSeconds < 1 || durationSeconds > MAX_DURATION_SECONDS) throw new IllegalArgumentException("radius/block_limit/duration out of range");
    }

    static int cells(int radius) { return (2 * radius + 1) * (2 * radius + 1); }

    /** The shared temporary_blocks definition; only lava sources are replaceable, never solid blocks. */
    public TemporaryBlocksMechanic platform() {
        return new TemporaryBlocksMechanic(TemporaryBlocksMechanic.Mode.REPLACE, material, Set.of(Material.LAVA),
            TemporaryBlocksMechanic.Shape.PLATFORM, 2 * radius + 1, blockLimit, durationSeconds, 0, limits);
    }

    public static LavaWalkMechanic fromSection(ConfigurationSection section) {
        return fromSection(section, PlacementSupport::simpleMaterial);
    }

    static LavaWalkMechanic fromSection(ConfigurationSection section, Predicate<Material> platformMaterial) {
        if (section == null) throw new IllegalArgumentException("lava_walk must be a section");
        for (String key : section.getKeys(false)) if (!KEYS.contains(key)) throw new IllegalArgumentException(key + ": unknown field");
        Object rawSlot = section.get("slot", "armor_feet");
        if (!(rawSlot instanceof String slot) || !JobBoostMechanic.SLOTS.contains(slot.toLowerCase(Locale.ROOT)))
            throw new IllegalArgumentException("slot: expected " + JobBoostMechanic.SLOTS);
        Material material;
        try { material = Material.valueOf(String.valueOf(section.get("material", "OBSIDIAN")).trim().toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException error) { throw new IllegalArgumentException("material: unknown material " + section.get("material")); }
        if (!platformMaterial.test(material)) throw new IllegalArgumentException("material " + material + " is not a simple Vanilla block");
        int radius = integer(section, "radius", 1, 0, MAX_RADIUS);
        int blockLimit = integer(section, "block_limit", cells(radius), 1, cells(radius));
        int duration = integer(section, "duration", 4, 1, MAX_DURATION_SECONDS);
        for (String key : List.of("conditions")) if (section.contains(key) && !section.isConfigurationSection(key))
            throw new IllegalArgumentException(key + ": expected section");
        if (section.isConfigurationSection("conditions") && !Set.of("sets").containsAll(section.getConfigurationSection("conditions").getKeys(false)))
            throw new IllegalArgumentException("conditions: only sets supported");
        IncomingDamageConfig.validateLimits(section);
        return new LavaWalkMechanic(slot.toLowerCase(Locale.ROOT), material, radius, blockLimit, duration,
            MechanicLimits.fromSection(section), EquipmentSetConfig.conditions(section, "conditions.sets"));
    }

    private static int integer(ConfigurationSection section, String key, int fallback, int min, int max) {
        Object raw = section.get(key, fallback);
        if (!(raw instanceof Number number) || !Double.isFinite(number.doubleValue()) || number.doubleValue() != Math.rint(number.doubleValue())
            || number.doubleValue() < min || number.doubleValue() > max) throw new IllegalArgumentException(key + ": expected integer in [" + min + ", " + max + "]");
        return number.intValue();
    }
}
