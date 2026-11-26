package zone.vao.nexoAddon.items.mechanics;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.items.mechanics.SpongePlanner.Fluid;
import zone.vao.nexoAddon.utils.config.ConfigParsers;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

/** Rechtsklick-Schwamm: saugt zusammenhängendes Wasser und/oder Lava auf. Nichts wird zu Item oder Eimer. */
public record SpecialSpongeMechanic(String slot, Set<Fluid> fluids, int radius, int maxBlocks, boolean sources, boolean flowing,
                                    boolean drainWaterlogged, boolean limited, int cooldownSeconds, MechanicLimits limits,
                                    List<EquipmentSetCondition> sets, Particle particle, int particleCount, Sound sound) {
    public static final int MAX_RADIUS = 12, MAX_BLOCKS = 1024;
    private static final Set<String> KEYS = Set.of("slot", "fluids", "radius", "max_blocks", "sources", "flowing",
        "drain_waterlogged", "mode", "cooldown", "uses", "particle", "particle_count", "sound", "worlds", "requires", "conditions");

    public SpecialSpongeMechanic {
        fluids = Set.copyOf(fluids); sets = List.copyOf(sets);
        if (fluids.isEmpty() || radius < 1 || radius > MAX_RADIUS || maxBlocks < 1 || maxBlocks > MAX_BLOCKS
            || (!sources && !flowing && !drainWaterlogged) || (drainWaterlogged && !fluids.contains(Fluid.WATER))
            || (limited && !limits.hasUses()) || (!limited && limits.hasUses()) || cooldownSeconds < 0)
            throw new IllegalArgumentException("invalid special_sponge definition");
    }

    /** Hard bound on inspected cells (and therefore protection queries) per activation, denied cells included. */
    public int maxChecked() { return Math.min(4096, maxBlocks * 4); }

    public SpongePlanner.Options options() {
        return new SpongePlanner.Options(fluids, radius, maxBlocks, maxChecked(), sources, flowing, drainWaterlogged);
    }

    public static SpecialSpongeMechanic fromSection(ConfigurationSection section) {
        if (section == null) throw new IllegalArgumentException("special_sponge must be a section");
        for (String key : section.getKeys(false)) if (!KEYS.contains(key)) throw new IllegalArgumentException(key + ": unknown field");
        Object rawSlot = section.get("slot", "mainhand");
        if (!(rawSlot instanceof String slot) || !JobBoostMechanic.SLOTS.contains(slot.toLowerCase(Locale.ROOT)))
            throw new IllegalArgumentException("slot: expected " + JobBoostMechanic.SLOTS);
        Set<Fluid> fluids = fluids(section.get("fluids", "water"));
        double radius = IncomingDamageConfig.number(section.get("radius", 6), "radius", 1, MAX_RADIUS);
        double maxBlocks = IncomingDamageConfig.number(section.get("max_blocks", 256), "max_blocks", 1, MAX_BLOCKS);
        if (radius != Math.rint(radius) || maxBlocks != Math.rint(maxBlocks)) throw new IllegalArgumentException("radius/max_blocks: expected integers");
        boolean sources = flag(section, "sources", true), flowing = flag(section, "flowing", true), waterlogged = flag(section, "drain_waterlogged", false);
        Object mode = section.get("mode", "reusable");
        if (!"reusable".equals(mode) && !"limited".equals(mode)) throw new IllegalArgumentException("mode: expected reusable|limited");
        boolean limited = "limited".equals(mode);
        if (limited && !section.contains("uses")) throw new IllegalArgumentException("uses: mode limited needs uses.max");
        if (!limited && section.contains("uses")) throw new IllegalArgumentException("uses: only valid with mode limited");
        if (limited && section.contains("cooldown")) throw new IllegalArgumentException("cooldown: only valid with mode reusable");
        if (!sources && !flowing && !waterlogged) throw new IllegalArgumentException("sources/flowing: absorb at least one kind");
        if (waterlogged && !fluids.contains(Fluid.WATER)) throw new IllegalArgumentException("drain_waterlogged: needs fluid water");
        if (section.contains("conditions") && !section.isConfigurationSection("conditions")) throw new IllegalArgumentException("conditions: expected section");
        if (section.isConfigurationSection("conditions") && !Set.of("sets").containsAll(section.getConfigurationSection("conditions").getKeys(false)))
            throw new IllegalArgumentException("conditions: only sets supported");
        IncomingDamageConfig.validateLimits(section);
        Particle particle = null; Sound sound = null;
        if (section.contains("particle")) {
            particle = ConfigParsers.resolveParticle(String.valueOf(section.get("particle")), "special_sponge");
            if (particle == null) throw new IllegalArgumentException("particle: unknown particle " + section.get("particle"));
            if (particle.getDataType() != Void.class) throw new IllegalArgumentException("particle: requires unsupported extra data");
        }
        if (section.contains("sound")) {
            sound = ConfigParsers.resolveSound(String.valueOf(section.get("sound")), "special_sponge");
            if (sound == null) throw new IllegalArgumentException("sound: unknown sound " + section.get("sound"));
        }
        double count = IncomingDamageConfig.number(section.get("particle_count", 20), "particle_count", 1, 200);
        if (count != Math.rint(count)) throw new IllegalArgumentException("particle_count: expected integer");
        return new SpecialSpongeMechanic(slot.toLowerCase(Locale.ROOT), fluids, (int) radius, (int) maxBlocks, sources, flowing, waterlogged,
            limited, limited ? 0 : IncomingDamageConfig.cooldown(section.get("cooldown", 0)), MechanicLimits.fromSection(section),
            EquipmentSetConfig.conditions(section, "conditions.sets"), particle,
            (int) count, sound);
    }

    private static Set<Fluid> fluids(Object raw) {
        List<?> list = raw instanceof List<?> l ? l : List.of(raw);
        Set<Fluid> result = EnumSet.noneOf(Fluid.class);
        for (Object entry : list) {
            String name = String.valueOf(entry).trim().toLowerCase(Locale.ROOT);
            switch (name) {
                case "water" -> result.add(Fluid.WATER);
                case "lava" -> result.add(Fluid.LAVA);
                case "both", "all" -> result.addAll(EnumSet.allOf(Fluid.class));
                default -> throw new IllegalArgumentException("fluids: expected water|lava|both, got " + entry);
            }
        }
        if (result.isEmpty()) throw new IllegalArgumentException("fluids: expected at least one fluid");
        return result;
    }
    private static boolean flag(ConfigurationSection section, String key, boolean fallback) {
        if (!(section.get(key, fallback) instanceof Boolean value)) throw new IllegalArgumentException(key + ": expected boolean");
        return value;
    }
}
