package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoBlocks;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

public record BlockLocatorMechanic(int radius, int verticalRange, int positionsPerTick, int cooldownSeconds,
                                  Set<Material> materials, Set<String> nexoIds, MechanicLimits limits) {
    public static final int MAX_RADIUS = 64, MAX_VERTICAL_RANGE = 128, MAX_POSITIONS_PER_TICK = 4096;

    public BlockLocatorMechanic {
        check("radius", radius, 1, MAX_RADIUS);
        check("vertical_range", verticalRange, 0, MAX_VERTICAL_RANGE);
        check("positions_per_tick", positionsPerTick, 1, MAX_POSITIONS_PER_TICK);
        check("cooldown", cooldownSeconds, 0, 86400);
        materials = Set.copyOf(materials);
        nexoIds = Set.copyOf(nexoIds);
        if (materials.isEmpty() && nexoIds.isEmpty()) throw new IllegalArgumentException("targets must not be empty");
    }

    /** Vanilla targets never match a Nexo carrier, even when that carrier is explicitly allowed. */
    public boolean matches(Block block) {
        // Das Nexo-Lookup ist teuer: Nur nötig, wenn Nexo-Ziele existieren oder das Material ein Vanilla-Ziel ist.
        if (nexoIds.isEmpty() && !materials.contains(block.getType())) return false;
        var custom = NexoBlocks.customBlockMechanic(block);
        return matches(block.getType(), custom == null ? null : custom.getItemID());
    }

    boolean matches(Material material, String nexoId) {
        return nexoId == null ? materials.contains(material) : nexoIds.contains(nexoId);
    }

    public static BlockLocatorMechanic fromSection(ConfigurationSection section, Predicate<String> knownNexoBlock) {
        return fromSection(section, knownNexoBlock, m -> m.isBlock() && !m.isAir() && !m.isLegacy());
    }

    // Paper's block registry requires a running server; tests supply its block/non-block classification.
    static BlockLocatorMechanic fromSection(ConfigurationSection section, Predicate<String> knownNexoBlock,
                                            Predicate<Material> validBlock) {
        int radius = integer(section, "radius", 32, 1, MAX_RADIUS);
        int vertical = integer(section, "vertical_range", 16, 0, MAX_VERTICAL_RANGE);
        int budget = integer(section, "positions_per_tick", 512, 1, MAX_POSITIONS_PER_TICK);
        int cooldown = integer(section, "cooldown", 10, 0, 86400);
        var targets = parseTargets(section.get("targets"), knownNexoBlock, validBlock);
        return new BlockLocatorMechanic(radius, vertical, budget, cooldown, targets.materials(), targets.nexoIds(),
            MechanicLimits.fromSection(section));
    }

    static JobBoostMechanic.BlockFilter parseTargets(Object raw, Predicate<String> knownNexoBlock,
                                                    Predicate<Material> validBlock) {
        if (!(raw instanceof List<?> entries) || entries.isEmpty()) {
            throw new IllegalArgumentException("targets must be a non-empty list");
        }
        Set<Material> materials = new HashSet<>();
        Set<String> nexoIds = new HashSet<>();
        for (int i = 0; i < entries.size(); i++) {
            Object entry = entries.get(i);
            String field = "targets[" + i + "]";
            if (!(entry instanceof String text) || text.isBlank() || !text.equals(text.trim())) {
                throw new IllegalArgumentException(field + " must be a block name or exact nexo:<id> reference");
            }
            if (text.startsWith("nexo:")) {
                String id = text.substring(5);
                if (id.isBlank() || !knownNexoBlock.test(id)) {
                    throw new IllegalArgumentException(field + ": unknown Nexo block '" + text + "'");
                }
                nexoIds.add(id);
            } else {
                String name = text.startsWith("minecraft:") ? text.substring(10) : text;
                Material material;
                try { material = Material.valueOf(name.toUpperCase(Locale.ROOT)); }
                catch (IllegalArgumentException error) { material = null; }
                if (material == null || !validBlock.test(material)) {
                    throw new IllegalArgumentException(field + ": unknown/non-block Vanilla material '" + text + "'");
                }
                materials.add(material);
            }
        }
        return new JobBoostMechanic.BlockFilter(Set.copyOf(materials), Set.copyOf(nexoIds));
    }

    private static int integer(ConfigurationSection section, String field, int fallback, int min, int max) {
        Object raw = section.get(field);
        if (raw == null) return fallback;
        if (!(raw instanceof Number number) || !Double.isFinite(number.doubleValue())
            || number.doubleValue() != Math.rint(number.doubleValue())
            || number.doubleValue() < min || number.doubleValue() > max) {
            throw new IllegalArgumentException(field + " must be an integer in [" + min + "," + max + "]");
        }
        return number.intValue();
    }

    private static void check(String field, int value, int min, int max) {
        if (value < min || value > max) throw new IllegalArgumentException(field + " must be in [" + min + "," + max + "]");
    }
}
