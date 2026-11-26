package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import org.bukkit.Material;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

/** Horizontal, mature-only harvesting. Bounds are validated before any world access. */
public record AreaHarvestMechanic(String slot, int radius, int maxBlocks, Set<Material> crops,
                                  boolean consumeDurability, int cooldownSeconds, MechanicLimits limits,
                                  List<EquipmentSetCondition> sets) {
    public static final int MAX_RADIUS = 4, MAX_BLOCKS = 81;
    public static final Set<Material> DEFAULT_CROPS = Set.of(Material.WHEAT, Material.CARROTS,
        Material.POTATOES, Material.BEETROOTS);

    public AreaHarvestMechanic {
        if (!Set.of("mainhand", "any").contains(slot)) throw new IllegalArgumentException("slot: mainhand|any (main hand activation only)");
        if (radius < 0 || radius > MAX_RADIUS) throw new IllegalArgumentException("radius: 0.." + MAX_RADIUS);
        if (maxBlocks < 1 || maxBlocks > Math.min(MAX_BLOCKS, (radius * 2 + 1) * (radius * 2 + 1)))
            throw new IllegalArgumentException("max_blocks exceeds horizontal area");
        if (cooldownSeconds < 0 || cooldownSeconds > 86400) throw new IllegalArgumentException("cooldown: 0..86400 seconds");
        crops = Set.copyOf(crops); sets = List.copyOf(sets);
        if (crops.isEmpty()) throw new IllegalArgumentException("crops must not be empty");
    }

    public boolean mature(Material type, BlockData data) {
        return crops.contains(type) && data instanceof Ageable age && age.getAge() == age.getMaximumAge();
    }

    /** Closest first, including origin; no block/chunk lookups here. */
    public List<int[]> offsets() {
        List<int[]> result = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++)
            result.add(new int[]{x, z});
        result.sort(Comparator.comparingInt(p -> p[0] * p[0] + p[1] * p[1]));
        return result;
    }

    public static AreaHarvestMechanic fromSection(ConfigurationSection section) {
        return fromSection(section, Material::createBlockData);
    }

    static AreaHarvestMechanic fromSection(ConfigurationSection section, Function<Material, BlockData> data) {
        if (section == null) throw new IllegalArgumentException("area_harvest must be a section");
        Set<String> keys = Set.of("slot", "radius", "max_blocks", "crops", "consume_durability", "cooldown",
            "uses", "worlds", "requires", "conditions");
        for (String key : section.getKeys(false)) if (!keys.contains(key)) throw new IllegalArgumentException("unknown field: " + key);
        int radius = integer(section, "radius", 1, 0, MAX_RADIUS);
        int area = (radius * 2 + 1) * (radius * 2 + 1);
        int max = integer(section, "max_blocks", area, 1, area);
        int cooldown = integer(section, "cooldown", 0, 0, 86400);
        Set<Material> crops = new HashSet<>(DEFAULT_CROPS);
        if (section.contains("crops")) {
            if (!(section.get("crops") instanceof List<?> list) || list.isEmpty()) throw new IllegalArgumentException("crops: non-empty Vanilla material list required");
            crops.clear();
            for (Object raw : list) {
                Material material;
                try { material = Material.valueOf(((String) raw).toUpperCase(Locale.ROOT)); }
                catch (RuntimeException error) { throw new IllegalArgumentException("invalid crop: " + raw); }
                if (!(data.apply(material) instanceof Ageable)) throw new IllegalArgumentException("crop must have age stages: " + raw);
                crops.add(material);
            }
        }
        Object durability = section.get("consume_durability", true);
        if (!(durability instanceof Boolean consume)) throw new IllegalArgumentException("consume_durability: boolean required");
        if (section.contains("conditions") && !section.isConfigurationSection("conditions")) throw new IllegalArgumentException("conditions: section required");
        if (section.isConfigurationSection("conditions") && !section.getConfigurationSection("conditions").getKeys(false).stream().allMatch("sets"::equals))
            throw new IllegalArgumentException("conditions supports sets only");
        IncomingDamageConfig.validateLimits(section);
        return new AreaHarvestMechanic(section.getString("slot", "mainhand").toLowerCase(Locale.ROOT), radius,
            max, crops, consume, cooldown, MechanicLimits.fromSection(section), EquipmentSetConfig.conditions(section, "conditions.sets"));
    }

    private static int integer(ConfigurationSection section, String path, int fallback, int min, int max) {
        Object raw = section.get(path, fallback);
        if (!(raw instanceof Number n) || !Double.isFinite(n.doubleValue()) || n.doubleValue() != Math.rint(n.doubleValue())
            || n.doubleValue() < min || n.doubleValue() > max) throw new IllegalArgumentException(path + ": integer in " + min + ".." + max + " required");
        return n.intValue();
    }
}
