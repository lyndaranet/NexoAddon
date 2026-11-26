package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.placement.BlockRef;
import zone.vao.nexoAddon.utils.placement.PlacementOptions;

/** {@code Mechanics.area_plant}: right click on soil plants seeds/saplings from the inventory in a square around it. */
public record AreaPlantMechanic(int radius, int maxBlocks, int heightTolerance, int spacing, Map<BlockRef, PlantEntry> plants,
                                String seedSource, boolean till, int tillDurability, String usesPer, int cooldownSeconds,
                                Sound sound, ParticleSpec particle, MechanicLimits limits, List<EquipmentSetCondition> sets,
                                MessageOverrides messages) {
    /** A seed item, the block it grows into and the blocks it may be planted on. */
    public record PlantEntry(BlockRef seed, Material plant, Set<Material> soils) {
        public PlantEntry { soils = Set.copyOf(soils); }
        boolean sapling() { return plant.name().endsWith("_SAPLING"); }
    }

    static final Set<Material> SAPLING_SOILS = Set.of(Material.DIRT, Material.GRASS_BLOCK, Material.PODZOL, Material.COARSE_DIRT,
        Material.ROOTED_DIRT, Material.MOSS_BLOCK, Material.MUD);
    /** What a hoe turns into farmland. */
    static final Set<Material> TILLABLE = Set.of(Material.DIRT, Material.GRASS_BLOCK, Material.DIRT_PATH);
    static final Set<String> KEYS = Set.of("radius", "max_blocks", "height_tolerance", "spacing", "plants", "plants_only",
        "seed_source", "till", "till_durability", "uses_per", "cooldown", "sound", "particle", "particle_color",
        "messages", "uses", "worlds", "requires", "conditions");
    static final Set<String> MESSAGES = Set.of("planted", "partial", "no_soil", "no_seed", "cooldown", "empty");

    public AreaPlantMechanic { plants = Map.copyOf(plants); sets = List.copyOf(sets); }

    /** Seed -> plant table of the default config (crops on farmland, nether wart on soul sand, all saplings on dirt-likes). */
    public static Map<BlockRef, PlantEntry> defaultPlants() {
        Map<BlockRef, PlantEntry> table = new LinkedHashMap<>();
        crop(table, Material.WHEAT_SEEDS, Material.WHEAT, Material.FARMLAND);
        crop(table, Material.CARROT, Material.CARROTS, Material.FARMLAND);
        crop(table, Material.POTATO, Material.POTATOES, Material.FARMLAND);
        crop(table, Material.BEETROOT_SEEDS, Material.BEETROOTS, Material.FARMLAND);
        crop(table, Material.PUMPKIN_SEEDS, Material.PUMPKIN_STEM, Material.FARMLAND);
        crop(table, Material.MELON_SEEDS, Material.MELON_STEM, Material.FARMLAND);
        crop(table, Material.NETHER_WART, Material.NETHER_WART, Material.SOUL_SAND);
        for (Material material : Material.values()) {
            if (material.isLegacy() || !material.name().endsWith("_SAPLING")) continue;
            table.put(BlockRef.vanilla(material), new PlantEntry(BlockRef.vanilla(material), material, SAPLING_SOILS));
        }
        return table;
    }

    private static void crop(Map<BlockRef, PlantEntry> table, Material seed, Material plant, Material soil) {
        table.put(BlockRef.vanilla(seed), new PlantEntry(BlockRef.vanilla(seed), plant, Set.of(soil)));
    }

    public PlacementOptions.SlotScope scope() {
        return switch (seedSource) {
            case "offhand" -> PlacementOptions.SlotScope.OFFHAND;
            case "first_hotbar" -> PlacementOptions.SlotScope.HOTBAR;
            default -> PlacementOptions.SlotScope.STORAGE_AND_OFFHAND;
        };
    }

    public static AreaPlantMechanic fromSection(ConfigurationSection section) {
        return fromSection(section, NexoItems::exists);
    }

    static AreaPlantMechanic fromSection(ConfigurationSection section, Predicate<String> knownNexoItem) {
        StrictConfig.keys(section, KEYS);
        int radius = StrictConfig.integer(section, "radius", 1, 0, 4);
        int area = (2 * radius + 1) * (2 * radius + 1);
        int max = StrictConfig.integer(section, "max_blocks", area, 1, area);
        int tolerance = StrictConfig.integer(section, "height_tolerance", 0, 0, 2);
        int spacing = StrictConfig.integer(section, "spacing", 1, 1, 3);
        String source = StrictConfig.lower(section, "seed_source", "first_hotbar", Set.of("offhand", "first_hotbar", "mixed"));
        String usesPer = StrictConfig.lower(section, "uses_per", "activation", Set.of("activation", "plant"));
        MechanicLimits limits = StrictConfig.limits(section);
        if ("plant".equals(usesPer) && !limits.hasUses()) throw new IllegalArgumentException("uses_per: plant needs uses.max");
        Map<BlockRef, PlantEntry> table = defaultPlants();
        table.putAll(customPlants(section, knownNexoItem));
        table = onlyPlants(section, table, knownNexoItem);
        return new AreaPlantMechanic(radius, max, tolerance, spacing, table, source, StrictConfig.bool(section, "till", false),
            StrictConfig.integer(section, "till_durability", 1, 0, 100), usesPer, StrictConfig.duration(section, "cooldown", 0),
            StrictConfig.sound(section, "sound"), StrictConfig.particle(section, "particle", null), limits,
            StrictConfig.sets(section), MessageOverrides.parse(section, MESSAGES));
    }

    /** {@code plants}: extra or overriding entries {@code <seed>: { plant: BLOCK, soil: [BLOCK...] }}. */
    private static Map<BlockRef, PlantEntry> customPlants(ConfigurationSection section, Predicate<String> knownNexoItem) {
        Map<BlockRef, PlantEntry> result = new LinkedHashMap<>();
        ConfigurationSection plants = StrictConfig.section(section, "plants");
        if (plants == null) return result;
        for (String key : plants.getKeys(false)) {
            String where = "plants." + key;
            BlockRef seed = BlockRef.parse(key, knownNexoItem);
            if (seed == null) throw new IllegalArgumentException(where + ": expected a Vanilla item or nexo:<exact id>");
            ConfigurationSection entry = plants.getConfigurationSection(key);
            if (entry == null) throw new IllegalArgumentException(where + ": expected { plant: ..., soil: [...] }");
            for (String field : entry.getKeys(false)) if (!Set.of("plant", "soil").contains(field)) throw new IllegalArgumentException(where + "." + field + ": unknown field");
            Material plant = entry.get("plant") instanceof String text ? StrictConfig.material(text) : null;
            if (plant == null || plant.isLegacy() || !plant.isBlock()) throw new IllegalArgumentException(where + ".plant: expected a Vanilla block, got " + entry.get("plant"));
            Set<Material> soils = new LinkedHashSet<>();
            if (!entry.contains("soil")) soils.addAll(plant == Material.NETHER_WART ? Set.of(Material.SOUL_SAND)
                : plant.name().endsWith("_SAPLING") ? SAPLING_SOILS : Set.of(Material.FARMLAND));
            else {
                if (!(entry.get("soil") instanceof List<?> list) || list.isEmpty()) throw new IllegalArgumentException(where + ".soil: expected a non-empty list of blocks");
                for (int i = 0; i < list.size(); i++) {
                    Material soil = list.get(i) instanceof String text ? StrictConfig.material(text) : null;
                    if (soil == null || soil.isLegacy() || !soil.isBlock()) throw new IllegalArgumentException(where + ".soil[" + i + "]: expected a Vanilla block, got " + list.get(i));
                    soils.add(soil);
                }
            }
            result.put(seed, new PlantEntry(seed, plant, soils));
        }
        return result;
    }

    /** {@code plants_only}: seed items or the groups {@code saplings} / {@code crops}; everything else is dropped from the table. */
    private static Map<BlockRef, PlantEntry> onlyPlants(ConfigurationSection section, Map<BlockRef, PlantEntry> table, Predicate<String> knownNexoItem) {
        if (!section.contains("plants_only")) return table;
        if (!(section.get("plants_only") instanceof List<?> list) || list.isEmpty()) throw new IllegalArgumentException("plants_only: expected a non-empty list");
        Map<BlockRef, PlantEntry> result = new LinkedHashMap<>();
        for (int i = 0; i < list.size(); i++) {
            String text = list.get(i) instanceof String s ? s.trim() : null;
            if ("saplings".equals(text)) table.forEach((ref, entry) -> { if (entry.sapling()) result.put(ref, entry); });
            else if ("crops".equals(text)) table.forEach((ref, entry) -> { if (!entry.sapling()) result.put(ref, entry); });
            else {
                BlockRef ref = text == null ? null : BlockRef.parse(text, knownNexoItem);
                if (ref == null || !table.containsKey(ref)) throw new IllegalArgumentException("plants_only[" + i + "]: " + list.get(i) + " is not in the plant table (use a seed item, saplings or crops)");
                result.put(ref, table.get(ref));
            }
        }
        if (result.isEmpty()) throw new IllegalArgumentException("plants_only: matches no plant");
        return result;
    }
}
