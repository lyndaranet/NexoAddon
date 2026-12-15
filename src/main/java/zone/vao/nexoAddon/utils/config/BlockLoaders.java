package zone.vao.nexoAddon.utils.config;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoItems;
import com.nexomc.nexo.mechanics.custom_block.noteblock.NoteBlockMechanic;
import com.nexomc.nexo.mechanics.custom_block.stringblock.StringBlockMechanic;
import com.nexomc.nexo.mechanics.storage.StorageType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.BlockLocatorMechanic;
import zone.vao.nexoAddon.items.mechanics.BlockStateMechanic;
import zone.vao.nexoAddon.items.mechanics.BlockTransformMechanic;
import zone.vao.nexoAddon.items.mechanics.GrowthMechanic;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;
import zone.vao.nexoAddon.items.mechanics.TemporaryBlocksMechanic;

import static zone.vao.nexoAddon.utils.config.ConfigParsers.parseCooldownSeconds;
import static zone.vao.nexoAddon.utils.config.ConfigParsers.resolveParticle;
import static zone.vao.nexoAddon.utils.config.ConfigParsers.resolveSound;

/** Config-Loader für Block-Mechaniken. */
public final class BlockLoaders {
    private BlockLoaders() {}

    public static void loadAutoReplantMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.auto_replant")) return;
        try {
            validateAutoReplantOwnership(section);
            mechanic.setAutoReplantMechanic(zone.vao.nexoAddon.items.mechanics.AutoReplantMechanic.fromSection(
                section.getConfigurationSection("Mechanics.auto_replant")));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid auto_replant for item '" + section.getName()
                + "': " + error.getMessage() + " - auto_replant not loaded");
        }
    }

    public static void validateAutoReplantOwnership(ConfigurationSection section) {
        if (section.contains("Mechanics.harvesting")) throw new IllegalArgumentException(
            "auto_replant cannot be combined with Nexo harvesting; remove harvesting");
    }

    public static void loadAreaHarvestMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.area_harvest")) return;
        try {
            validateAreaHarvestOwnership(section);
            mechanic.setAreaHarvestMechanic(zone.vao.nexoAddon.items.mechanics.AreaHarvestMechanic.fromSection(
                section.getConfigurationSection("Mechanics.area_harvest")));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid area_harvest for item '" + section.getName()
                + "': " + error.getMessage() + " - area_harvest not loaded");
        }
    }

    public static void validateAreaHarvestOwnership(ConfigurationSection section) {
        for (String other : List.of("harvesting", "growth", "block_transform", "block_state", "temporary_blocks", "builder_wand", "random_place"))
            if (section.contains("Mechanics." + other)) throw new IllegalArgumentException(
                "area_harvest cannot share right-click ownership with Mechanics." + other + "; remove one mechanic");
    }

    public static void loadTemporaryBlocksMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.temporary_blocks")) return;
        try {
            mechanic.setTemporaryBlocksMechanic(TemporaryBlocksMechanic.fromSection(
                section.getConfigurationSection("Mechanics.temporary_blocks")));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid temporary_blocks for item '" + section.getName()
                + "' at Mechanics.temporary_blocks: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadLavaWalkMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.lava_walk")) return;
        try {
            mechanic.setLavaWalkMechanic(zone.vao.nexoAddon.items.mechanics.LavaWalkMechanic.fromSection(
                section.getConfigurationSection("Mechanics.lava_walk")));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid lava_walk for item '" + section.getName()
                + "' at Mechanics.lava_walk: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadSpecialSpongeMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.special_sponge")) return;
        try {
            validateSpongeOwnership(section);
            mechanic.setSpecialSpongeMechanic(zone.vao.nexoAddon.items.mechanics.SpecialSpongeMechanic.fromSection(
                section.getConfigurationSection("Mechanics.special_sponge")));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid special_sponge for item '" + section.getName()
                + "' at Mechanics.special_sponge: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    static void validateSpongeOwnership(ConfigurationSection section) {
        for (String other : List.of("infinite", "infinite_bucket", "infinite_fluid_bucket", "temporary_blocks",
            "block_state", "block_transform", "area_harvest", "harvesting", "growth", "consumable",
            "inventory_transform", "container_sort", "mob_capture", "builder_wand", "random_place", "area_plant")) {
            if (section.contains("Mechanics." + other)) throw new IllegalArgumentException(
                "special_sponge cannot share right-click ownership with Mechanics." + other);
        }
    }

    public static void loadBlockStateMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.block_state")) return;
        try {
            mechanic.setBlockStateMechanic(BlockStateMechanic.fromSection(
                section.getConfigurationSection("Mechanics.block_state")));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid block_state for item '" + section.getName()
                + "' at Mechanics.block_state: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadBlockTransformMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.block_transform")) {
            return;
        }
        String base = "Mechanics.block_transform.";
        int cooldownSeconds = parseCooldownSeconds(section, base + "cooldown", 0);
        int radius = Math.max(0, Math.min(BlockTransformMechanic.MAX_RADIUS, section.getInt(base + "radius", 0)));
        int plane = (2 * radius + 1) * (2 * radius + 1);
        int maxBlocks = Math.max(1, Math.min(plane, section.getInt(base + "max_blocks", plane)));

        String itemName = section.getName();
        List<BlockTransformMechanic.Transform> transforms = new ArrayList<>();
        int index = 0;
        for (Map<?, ?> entry : section.getMapList(base + "transforms")) {
            index++;
            String where = "block_transform of '" + itemName + "', transforms entry #" + index;
            BlockTransformMechanic.Target from = parseBlockTarget(entry.get("from"));
            BlockTransformMechanic.Target to = parseBlockTarget(entry.get("to"));
            if (from == null || to == null) {
                if (from == null) {
                    NexoAddon.getInstance().getLogger().warning(where + ": invalid 'from' ("
                        + blockTargetProblem(entry.get("from")) + ") - entry skipped");
                }
                if (to == null) {
                    NexoAddon.getInstance().getLogger().warning(where + ": invalid 'to' ("
                        + blockTargetProblem(entry.get("to")) + ") - entry skipped");
                }
                continue;
            }
            if (from.equals(to)) {
                NexoAddon.getInstance().getLogger().warning(where + ": 'from' and 'to' are identical ("
                    + entry.get("from") + ") - entry skipped");
                continue;
            }
            if (from.material() != null && from.material().isAir()) {
                NexoAddon.getInstance().getLogger().warning(where + ": 'from' must not be air - entry skipped");
                continue;
            }
            String unsupported = unsupportedNexoSource(from, to);
            if (unsupported != null) {
                NexoAddon.getInstance().getLogger().warning(where + ": " + unsupported + " - entry skipped");
                continue;
            }
            transforms.add(new BlockTransformMechanic.Transform(from, to));
        }
        if (transforms.isEmpty()) {
            NexoAddon.getInstance().getLogger().warning("block_transform of '" + itemName
                + "' has no valid transforms - mechanic not loaded");
            return;
        }

        Sound sound = resolveSound(section.getString(base + "sound"), "block_transform");
        Particle particle = resolveParticle(section.getString(base + "particle"), "block_transform");
        if (particle != null && particle.getDataType() != Void.class) {
            NexoAddon.getInstance().getLogger().warning("block_transform particle " + particle
                + " needs extra data and is not supported - particle disabled");
            particle = null;
        }
        MechanicLimits limits = MechanicLimits.fromSection(section.getConfigurationSection("Mechanics.block_transform"));

        mechanic.setBlockTransformMechanic(cooldownSeconds, radius, maxBlocks, transforms, sound, particle, limits);
    }

    public static void loadBlockLocatorMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.block_locator")) return;
        try {
            ConfigurationSection base = section.getConfigurationSection("Mechanics.block_locator");
            if (base == null) throw new IllegalArgumentException("block_locator must be a section");
            Set<String> blockIds = new HashSet<>(Arrays.asList(NexoBlocks.blockIDs()));
            mechanic.setBlockLocatorMechanic(BlockLocatorMechanic.fromSection(base, blockIds::contains));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid block_locator for item '" + section.getName()
                + "' at Mechanics.block_locator: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadBiomeLocatorMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.biome_locator")) return;
        try {
            ConfigurationSection base = section.getConfigurationSection("Mechanics.biome_locator");
            if (base == null) throw new IllegalArgumentException("biome_locator must be a section");
            mechanic.setBiomeLocatorMechanic(zone.vao.nexoAddon.items.biomes.BiomeLocatorMechanic.fromSection(base, key -> {
                org.bukkit.NamespacedKey parsed = org.bukkit.NamespacedKey.fromString(key);
                return parsed != null && org.bukkit.Registry.BIOME.get(parsed) != null;
            }));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid biome_locator for item '" + section.getName()
                + "' at Mechanics.biome_locator: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadGrowthMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.growth")) {
            return;
        }
        String base = "Mechanics.growth.";
        int cooldownSeconds = parseCooldownSeconds(section, base + "cooldown", 0);
        int radius = Math.max(0, Math.min(GrowthMechanic.MAX_RADIUS, section.getInt(base + "radius", 1)));
        int area = (2 * radius + 1) * (2 * radius + 1);
        int maxBlocks = Math.max(1, Math.min(GrowthMechanic.MAX_BLOCKS, section.getInt(base + "max_blocks", area)));
        double chance = Math.max(0.0, Math.min(1.0, section.getDouble(base + "chance", 1.0)));
        int stages = Math.max(1, Math.min(GrowthMechanic.MAX_STAGES, section.getInt(base + "stages", 1)));

        Set<Material> targets = EnumSet.noneOf(Material.class);
        for (String raw : section.getStringList(base + "targets")) {
            Material material = Material.matchMaterial(raw);
            if (material == null || !material.isBlock()) {
                NexoAddon.getInstance().getLogger().warning("Invalid growth target '" + raw + "' - skipped");
                continue;
            }
            targets.add(material);
        }
        if (!section.getStringList(base + "targets").isEmpty() && targets.isEmpty()) {
            NexoAddon.getInstance().getLogger().warning("growth has no valid targets - mechanic not loaded");
            return;
        }

        Sound sound = resolveSound(section.getString(base + "sound"), "growth");
        Particle particle = resolveParticle(section.getString(base + "particle"), "growth");
        if (particle != null && particle.getDataType() != Void.class) {
            NexoAddon.getInstance().getLogger().warning("growth particle " + particle
                + " needs extra data and is not supported - particle disabled");
            particle = null;
        }
        MechanicLimits limits = MechanicLimits.fromSection(section.getConfigurationSection("Mechanics.growth"));

        mechanic.setGrowthMechanic(cooldownSeconds, radius, maxBlocks, chance, stages, targets, sound, particle, limits);
    }

    /** Vanilla-Material (auch {@code minecraft:}-Präfix) hat Vorrang, sonst Nexo-ID; {@code nexo:<id>} erzwingt Nexo. */
    static BlockTransformMechanic.Target parseBlockTarget(Object raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.toString().trim();
        boolean forceNexo = text.toLowerCase().startsWith("nexo:");
        if (forceNexo) {
            text = text.substring(5);
        } else {
            Material material = Material.matchMaterial(text);
            if (material != null && material.isBlock()) {
                return new BlockTransformMechanic.Target(material, null);
            }
        }
        return NexoBlocks.isCustomBlock(text) ? new BlockTransformMechanic.Target(null, text) : null;
    }

    /**
     * Nexo-Quellblöcke, die sich nicht sicher ersetzen lassen, mit Begründung; sonst {@code null}.
     * Storage-Blöcke würden ihren Inhalt droppen/verlieren. Stringblöcke räumt Nexo erst einen Tick später fertig
     * auf (Block darüber), ein sofort gesetzter Nexo-Zielblock würde dabei beschädigt - dafür wäre ein
     * Tick-Abstand mit Zwischenzustand nötig.
     */
    static String unsupportedNexoSource(BlockTransformMechanic.Target from, BlockTransformMechanic.Target to) {
        if (from.nexoId() == null) {
            return null;
        }
        Object mechanic = NexoBlocks.customBlockMechanic(from.nexoId());
        if (mechanic instanceof NoteBlockMechanic note && note.storage() != null
            && note.storage().getStorageType() == StorageType.STORAGE) {
            return "'from' " + from.nexoId() + " is a storage block (contents would be lost)";
        }
        if (mechanic instanceof StringBlockMechanic && to.nexoId() != null) {
            return "'from' " + from.nexoId() + " is a string block; replacing it with another Nexo block is not supported";
        }
        return null;
    }

    /** Begründung, warum {@link #parseBlockTarget} für den Wert {@code null} liefert (für die Config-Meldung). */
    static String blockTargetProblem(Object raw) {
        if (raw == null) {
            return "missing";
        }
        String text = raw.toString().trim();
        boolean forceNexo = text.toLowerCase().startsWith("nexo:");
        if (forceNexo) {
            text = text.substring(5);
        } else {
            Material material = Material.matchMaterial(text);
            if (material != null && !material.isBlock()) {
                return "'" + text + "' is an item, not a placeable block";
            }
        }
        if (NexoItems.exists(text)) {
            return "Nexo item '" + text + "' is not a custom block";
        }
        return "'" + text + "' is neither a vanilla block material nor a Nexo block id";
    }
}
