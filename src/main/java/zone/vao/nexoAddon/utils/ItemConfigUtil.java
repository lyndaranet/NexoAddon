package zone.vao.nexoAddon.utils;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.mechanics.custom_block.noteblock.NoteBlockMechanic;
import com.nexomc.nexo.mechanics.custom_block.stringblock.StringBlockMechanic;
import com.nexomc.nexo.mechanics.storage.StorageType;
import com.nexomc.nexo.api.NexoItems;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Biome;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.potion.PotionEffectType;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Components;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.AreaAbilityMechanic;
import zone.vao.nexoAddon.items.mechanics.AreaMiningMechanic;
import zone.vao.nexoAddon.items.mechanics.AreaMiningPlanner;
import zone.vao.nexoAddon.items.mechanics.BetterMineMechanic;
import zone.vao.nexoAddon.items.mechanics.BlockTransformMechanic;
import zone.vao.nexoAddon.items.mechanics.BlockStateMechanic;
import zone.vao.nexoAddon.items.mechanics.TemporaryBlocksMechanic;
import zone.vao.nexoAddon.items.mechanics.BlockLocatorMechanic;
import zone.vao.nexoAddon.items.mechanics.BlockTriggerLaunchMechanic;
import zone.vao.nexoAddon.items.mechanics.InventoryTransformMechanic;
import zone.vao.nexoAddon.items.mechanics.ContainerSortMechanic;
import zone.vao.nexoAddon.items.mechanics.ContainerSortPlanner;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;
import zone.vao.nexoAddon.items.mechanics.MobPullMechanic;
import zone.vao.nexoAddon.items.mechanics.BeamMechanic;
import zone.vao.nexoAddon.items.mechanics.BowMechanic;
import zone.vao.nexoAddon.items.mechanics.ConsumableMechanic;
import zone.vao.nexoAddon.items.mechanics.DashMechanic;
import zone.vao.nexoAddon.items.mechanics.DropFilter;
import zone.vao.nexoAddon.items.mechanics.DurabilityRegenMechanic;
import zone.vao.nexoAddon.items.mechanics.JobBoostMechanic;
import zone.vao.nexoAddon.items.mechanics.JobTriggerMechanic;
import zone.vao.nexoAddon.utils.hooks.JobSystemHook;
import zone.vao.nexoAddon.items.mechanics.EventTriggerMechanic;
import zone.vao.nexoAddon.items.mechanics.IncomingDamageConfig;
import zone.vao.nexoAddon.items.mechanics.DamageGuardMechanic;
import zone.vao.nexoAddon.items.mechanics.GrowthMechanic;
import zone.vao.nexoAddon.items.mechanics.ModeSwitchMechanic;
import zone.vao.nexoAddon.items.mechanics.TotemMechanic;
import zone.vao.nexoAddon.items.mechanics.OnHitMechanic;
import zone.vao.nexoAddon.items.mechanics.ParticleAuraMechanic;
import zone.vao.nexoAddon.items.mechanics.ProjectileMechanic;
import zone.vao.nexoAddon.items.mechanics.ShapeWaveMechanic;
import zone.vao.nexoAddon.items.mechanics.TeleportMechanic;
import zone.vao.nexoAddon.items.mechanics.PassiveEffectMechanic;

import java.io.File;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ItemConfigUtil {

    private static final Set<File> itemFiles = new HashSet<>();

    // Matches a flexible cooldown value: a number with an optional time-unit suffix (e.g. 10, 10s, 5min, 2h, 500ms).
    private static final Pattern COOLDOWN_PATTERN = Pattern.compile("^(\\d+(?:\\.\\d+)?)([a-z]*)$");

    public static Set<File> getItemFiles() {
        itemFiles.clear();
        itemFiles.addAll(NexoItems.itemMap().keySet());
        return itemFiles;
    }

    public static void loadComponents() {
        NexoAddon.getInstance().getComponents().clear();

        for (File itemFile : getItemFiles()) {
            YamlConfiguration config = YamlConfiguration.loadConfiguration(itemFile);

            config.getKeys(false).forEach(itemId -> {
                ConfigurationSection itemSection = config.getConfigurationSection(itemId);
                if (itemSection == null || !itemSection.contains("Components")) {
                    return;
                }

                Components component = NexoAddon.getInstance().getComponents()
                    .computeIfAbsent(itemId, Components::new);

                loadEquippableComponent(itemSection, component);
                loadFertilizerComponent(itemSection, component);
                loadSkullValueComponent(itemSection, component);
                loadNoteBlockSoundComponent(itemSection, component);
            });
        }
    }

    private static void loadEquippableComponent(ConfigurationSection section, Components component) {
        if (section.contains("Components.equippable")) {
            try {
                EquipmentSlot slot = EquipmentSlot.valueOf(
                    section.getString("Components.equippable.slot", "HEAD").toUpperCase()
                );
                component.setEquippable(slot);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private static void loadFertilizerComponent(ConfigurationSection section, Components component) {
        if (section.contains("Components.fertilizer.growth_speedup") && section.contains(
            "Components.fertilizer.usable_on")) {
            int growthSpeedup = section.getInt("Components.fertilizer.growth_speedup", 1000);
            List<String> usableOn = section.getStringList("Components.fertilizer.usable_on");
            component.setFertilizer(growthSpeedup, usableOn,
                parseCooldownSeconds(section, "Components.fertilizer.cooldown", 0));
        }
    }

    private static void loadSkullValueComponent(ConfigurationSection section, Components component) {
        if (section.contains("Components.skull_value")) {
            String value = section.getString("Components.skull_value", SkullUtil.NEXOADDON_HEAD_BASE64);
            component.setSkullValue(value);
        }
    }

    private static void loadNoteBlockSoundComponent(ConfigurationSection section, Components component) {
        if (section.contains("Components.note_block_sound")) {
            String soundId = section.getString("Components.note_block_sound");
            component.setNoteBlockSound(soundId);
        }
    }


    public static void loadMechanics() {
        NexoAddon.getInstance().getMechanics().clear();

        for (File itemFile : getItemFiles()) {
            YamlConfiguration config = YamlConfiguration.loadConfiguration(itemFile);

            config.getKeys(false).forEach(itemId -> {
                ConfigurationSection itemSection = config.getConfigurationSection(itemId);
                if (itemSection == null || !itemSection.contains("Mechanics")) {
                    return;
                }

                Mechanics mechanic = NexoAddon.getInstance().getMechanics()
                    .computeIfAbsent(itemId, Mechanics::new);

                loadRepairMechanic(itemSection, mechanic);
                loadBigMiningMechanic(itemSection, mechanic);
                loadVeinMinerMechanic(itemSection, mechanic);
                loadTimberMechanic(itemSection, mechanic);
                loadBedrockBreakMechanic(itemSection, mechanic);
                loadAuraMechanic(itemSection, mechanic);
                loadSpawnerBreak(itemSection, mechanic);
                loadMiningToolsMechanic(itemSection, mechanic);
                loadDropExperienceMechanic(itemSection, mechanic);
                loadInfested(itemSection, mechanic);
                loadKillMessage(itemSection, mechanic);
                loadStackableMechanic(itemSection, mechanic);
                loadDecayMechanic(itemSection, mechanic);
                loadShiftBlockMechanic(itemSection, mechanic);
                loadBottledExpMechanic(itemSection, mechanic);
                loadUnstackableMechanic(itemSection, mechanic);
                loadBlockAuraMechanic(itemSection, mechanic);
                loadSignalMechanic(itemSection, mechanic);
                loadRememberMechanic(itemSection, mechanic);
                loadEnchantifyMechanic(itemSection, mechanic);
                loadAutoCatchMechanic(itemSection, mechanic);
                loadUniqueIdMechanic(itemSection, mechanic);
                loadInventoryType(itemSection, mechanic);
                loadTelekinessMechanic(itemSection, mechanic);
                loadLifeStealMechanic(itemSection, mechanic);
                loadDashMechanic(itemSection, mechanic);
                loadGlassBreakerMechanic(itemSection, mechanic);
                loadSandSmeltMechanic(itemSection, mechanic);
                loadInfiniteBucketMechanic(itemSection, mechanic);
                loadInfiniteFoodMechanic(itemSection, mechanic);
                loadInfiniteShearsMechanic(itemSection, mechanic);
                loadInfiniteFluidBucketMechanic(itemSection, mechanic);
                loadWideHoeMechanic(itemSection, mechanic);
                loadMagnetMechanic(itemSection, mechanic);
                loadGrapplingHookMechanic(itemSection, mechanic);
                loadMobPullMechanic(itemSection, mechanic);
                ConfigurationSection capture = itemSection.getConfigurationSection("Mechanics.mob_capture");
                if (capture != null) {
                    try {
                        mechanic.setMobCaptureMechanic(zone.vao.nexoAddon.items.mechanics.MobCaptureMechanic.parse(itemId,capture));
                        var builder = NexoItems.itemFromId(itemId);
                        if (builder != null) builder.maxStackSize(1).regenerateItem();
                    }
                    catch (IllegalArgumentException error) { NexoAddon.getInstance().getLogger().warning(error.getMessage()); }
                }
                loadBlockLocatorMechanic(itemSection, mechanic);
                loadSpiderManMechanic(itemSection, mechanic);
                loadOnHitMechanic(itemSection, mechanic);
                loadAreaMiningMechanic(itemSection, mechanic);
                loadPassiveEffectMechanic(itemSection, mechanic);
                loadConsumableMechanic(itemSection, mechanic);
                loadAreaAbilityMechanic(itemSection, mechanic);
                loadTeleportMechanic(itemSection, mechanic);
                loadBeamMechanic(itemSection, mechanic);
                loadParticleAuraMechanic(itemSection, mechanic);
                loadProjectileMechanic(itemSection, mechanic);
                loadShapeWaveMechanic(itemSection, mechanic);
                loadBowMechanic(itemSection, mechanic);
                loadDashAbilityMechanic(itemSection, mechanic);
                loadBlockTriggerLaunchMechanic(itemSection, mechanic);
                loadWitherSkullMechanic(itemSection, mechanic);
                loadThorMechanic(itemSection, mechanic);
                loadBetterMineMechanic(itemSection, mechanic);
                loadBlockTransformMechanic(itemSection, mechanic);
                loadBlockStateMechanic(itemSection, mechanic);
                loadTemporaryBlocksMechanic(itemSection, mechanic);
                loadInventoryTransformMechanic(itemSection, mechanic);
                loadContainerSortMechanic(itemSection, mechanic);
                loadDurabilityRegenMechanic(itemSection, mechanic);
                loadEventTriggerMechanic(itemSection, mechanic);
                loadDamageGuardMechanic(itemSection, mechanic);
                loadTotemMechanic(itemSection, mechanic);
                loadGrowthMechanic(itemSection, mechanic);
                loadModeSwitchMechanic(itemSection, mechanic);
                loadPortableInventoryMechanic(itemSection, mechanic);
                loadJobBoostMechanic(itemSection, mechanic);
                loadJobTriggerMechanic(itemSection, mechanic);
            });
        }
    }

    private static void loadRepairMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.repair.ratio") || section.contains("Mechanics.repair.fixed_amount")) {
            double ratio = section.getDouble("Mechanics.repair.ratio");
            int fixedAmount = section.getInt("Mechanics.repair.fixed_amount");
            List<String> rawItems = section.getStringList("Mechanics.repair.whitelist");
            List<String> rawItemsBlacklist = section.getStringList("Mechanics.repair.blacklist");
            List<Material> materials = new ArrayList<>();
            List<String> nexoIds = new ArrayList<>();
            List<Material> materialsBlacklist = new ArrayList<>();
            List<String> nexoIdsBlacklist = new ArrayList<>();
            if (!rawItems.isEmpty()) {
                for (String rawItem : rawItems) {
                    if (Material.matchMaterial(rawItem) != null) {
                        materials.add(Material.matchMaterial(rawItem));
                        continue;
                    }
                    if (NexoItems.itemFromId(rawItem) != null) {
                        nexoIds.add(rawItem);
                    }
                }
            }
            if (!rawItemsBlacklist.isEmpty()) {
                for (String rawItem : rawItemsBlacklist) {
                    if (Material.matchMaterial(rawItem) != null) {
                        materialsBlacklist.add(Material.matchMaterial(rawItem));
                        continue;
                    }
                    if (NexoItems.itemFromId(rawItem) != null) {
                        nexoIdsBlacklist.add(rawItem);
                    }
                }
            }

            int xpCost = Math.max(0, section.getInt("Mechanics.repair.xp_cost", 0));
            int cooldown = Math.max(0, section.getInt("Mechanics.repair.cooldown_seconds", 0));
            MechanicLimits limits = MechanicLimits.fromSection(section.getConfigurationSection("Mechanics.repair"));
            mechanic.setRepair(ratio, fixedAmount, materials, nexoIds, materialsBlacklist, nexoIdsBlacklist,
                xpCost, cooldown, limits);
        }
    }

    private static void loadBigMiningMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.bigmining.radius") && section.contains("Mechanics.bigmining.depth")) {
            int radius = section.getInt("Mechanics.bigmining.radius", 1);
            int depth = section.getInt("Mechanics.bigmining.depth", 1);
            boolean switchable = section.getBoolean("Mechanics.bigmining.switchable", false);
            String soundRaw = section.getString("Mechanics.bigmining.sound", "block.stone.break");
            List<Material> materials = new ArrayList<>();
            for (String s : section.getStringList("Mechanics.bigmining.materials")) {
                Material material = Material.matchMaterial(s);
                if (material != null) {
                    materials.add(material);
                }
            }

            Sound sound = Registry.SOUNDS.get(soundRaw.contains(":") ? NamespacedKey.fromString(soundRaw) : NamespacedKey.minecraft(soundRaw));

            mechanic.setBigMining(radius, depth, switchable, materials, sound);
        }
    }

    private static void loadVeinMinerMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.veinminer.distance")) {
            int distance = section.getInt("Mechanics.veinminer.distance", 10);
            boolean toggleable = section.getBoolean("Mechanics.veinminer.toggleable", false);
            boolean sameMaterial = section.getBoolean("Mechanics.veinminer.same_material", true);
            int limit = section.getInt("Mechanics.veinminer.limit", 10);

            List<Material> materials = new ArrayList<>();
            List<String> nexoIds = new ArrayList<>();

            for (String s : section.getStringList("Mechanics.veinminer.whitelist")) {
                Material material = Material.matchMaterial(s);
                if (material != null) {
                    materials.add(material);
                } else if (NexoItems.itemFromId(s) != null) {
                    nexoIds.add(s);
                }
            }

            mechanic.setVeinMiner(distance, toggleable, sameMaterial, limit, materials, nexoIds);
        }
    }

    private static void loadTimberMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.timber.limit")) {
            int limit = section.getInt("Mechanics.timber.limit", 100);
            int maxHeight = section.getInt("Mechanics.timber.max_height", 32);
            boolean toggleable = section.getBoolean("Mechanics.timber.toggleable", false);
            boolean breakLeaves = section.getBoolean("Mechanics.timber.break_leaves", false);

            List<Material> logs = new ArrayList<>();
            List<String> nexoLogs = new ArrayList<>();

            for (String s : section.getStringList("Mechanics.timber.whitelist")) {
                Material material = Material.matchMaterial(s);
                if (material != null) {
                    logs.add(material);
                } else if (NexoItems.itemFromId(s) != null) {
                    nexoLogs.add(s);
                }
            }

            mechanic.setTimber(limit, maxHeight, toggleable, breakLeaves, logs, nexoLogs);
        }
    }

    private static void loadBedrockBreakMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.bedrockbreak.hardness") && section.contains(
            "Mechanics.bedrockbreak.probability")) {
            int hardness = section.getInt("Mechanics.bedrockbreak.hardness");
            double probability = section.getDouble("Mechanics.bedrockbreak.probability");
            int durabilityCost = section.getInt("Mechanics.bedrockbreak.durability_cost", 1);
            boolean disableOnFirstLayer = section.getBoolean("Mechanics.bedrockbreak.disable_on_first_layer", true);
            String soundRaw = section.getString("Mechanics.bedrockbreak.sound", "block.stone.break");
            Sound sound = Registry.SOUNDS.get(soundRaw.contains(":") ? NamespacedKey.fromString(soundRaw) : NamespacedKey.minecraft(soundRaw));
            mechanic.setBedrockBreak(hardness, probability, durabilityCost, disableOnFirstLayer, sound);
        }
    }

    private static void loadAuraMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.aura.type") && section.contains("Mechanics.aura.particle")) {
            Particle particle = Particle.valueOf(section.getString("Mechanics.aura.particle", "FLAME").toUpperCase());
            String type = section.getString("Mechanics.aura.type");
            String customFormula = section.getString("Mechanics.aura.custom", null);
            mechanic.setAura(particle, type, customFormula);
        }
    }

    private static void loadSpawnerBreak(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.spawnerbreak.probability")) {
            double probability = section.getDouble("Mechanics.spawnerbreak.probability");
            boolean dropExperience = section.getBoolean("Mechanics.spawnerbreak.dropExperience", false);
            mechanic.setSpawnerBreak(probability, dropExperience);
        }
    }

    private static void loadMiningToolsMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.custom_block.miningtools.items")) {
            List<String> values = section.getStringList("Mechanics.custom_block.miningtools.items");
            List<Material> materials = new ArrayList<>();
            List<String> nexoIds = new ArrayList<>();

            for (String value : values) {
                Material material = Material.matchMaterial(value);
                if (material != null) {
                    materials.add(material);
                }
                if (NexoItems.itemFromId(value) != null) {
                    nexoIds.add(value);
                }
            }

            mechanic.setMiningTools(materials, nexoIds,
                section.getString("Mechanics.custom_block.miningtools.type", "CANCEL_EVENT"));
        }
    }

    private static void loadDropExperienceMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.custom_block.drop.experience")) {
            double experience = section.getDouble("Mechanics.custom_block.drop.experience", 0.0);
            mechanic.setDropExperience(experience);
        }
    }

    private static void loadInfested(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.custom_block.infested.entities") || section.contains(
            "Mechanics.custom_block.infested.mythic-mobs")) {
            List<String> values = section.getStringList("Mechanics.custom_block.infested.entities");
            List<EntityType> entities = new ArrayList<>();
            for (String value : values) {
                try {
                    EntityType entityType = EntityType.valueOf(value.toUpperCase());
                    entities.add(entityType);
                } catch (IllegalArgumentException e) {
                    NexoAddon.getInstance().getLogger().info("Invalid EntityType: " + value);
                }
            }

            List<String> mythicMobs = List.of();
            if (NexoAddon.getInstance().isMythicMobsLoaded() && section.contains(
                "Mechanics.custom_block.infested.mythic-mobs")) {
                mythicMobs = section.getStringList("Mechanics.custom_block.infested.mythic-mobs");
            } else if (!NexoAddon.getInstance().isMythicMobsLoaded() && section.contains(
                "Mechanics.custom_block.infested.mythic-mobs")) {
                NexoAddon.getInstance().getLogger()
                    .warning("MythicMobs is not loaded! Skipping `infested.mythic-mobs`");
            }

            double probability = section.getDouble("Mechanics.custom_block.infested.probability", 1.0);
            String selector = section.getString("Mechanics.custom_block.infested.selector", "all");
            boolean particles = section.getBoolean("Mechanics.custom_block.infested.particles", false);
            boolean drop = section.getBoolean("Mechanics.custom_block.infested.drop-loot", true);
            boolean safeSpawn = section.getBoolean("Mechanics.custom_block.infested.safe-spawn", false);

            mechanic.setInfested(entities, mythicMobs, probability, selector, particles, drop, safeSpawn);
        }
    }

    private static void loadKillMessage(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.kill_message")) {
            String deathMessage = section.getString("Mechanics.kill_message", null);
            mechanic.setKillMessage(deathMessage);
        }
    }

    private static void loadStackableMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.stackable.next")
            && section.contains("Mechanics.stackable.group")
        ) {
            mechanic.setStackable(section.getString("Mechanics.stackable.next"),
                section.getString("Mechanics.stackable.group"));
        }
    }

    private static void loadDecayMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.custom_block.decay.base")
            && section.contains("Mechanics.custom_block.decay.time")
            && section.contains("Mechanics.custom_block.decay.chance")
            && section.contains("Mechanics.custom_block.decay.radius")
        ) {
            int time = section.getInt("Mechanics.custom_block.decay.time", 5);
            double chance = section.getDouble("Mechanics.custom_block.decay.chance", 0.3);
            List<String> base = section.getStringList("Mechanics.custom_block.decay.base");
            int radius = section.getInt("Mechanics.custom_block.decay.radius", 5);

            List<String> nexoBaseFinal = new ArrayList<>();
            List<Material> baseFinal = new ArrayList<>();
            for (String s : base) {
                if (NexoItems.itemFromId(s) != null) {
                    nexoBaseFinal.add(s);
                } else if (Material.matchMaterial(s) != null) {
                    baseFinal.add(Material.matchMaterial(s));
                }
            }
            mechanic.setDecay(time, chance, baseFinal, nexoBaseFinal, radius);
            NexoAddon.getInstance().setIsDecay(true);
        }
    }

    private static void loadShiftBlockMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.shiftblock.time")
            && section.contains("Mechanics.shiftblock.replace_to")
        ) {
            List<Material> materials = new ArrayList<>();
            List<String> nexoIds = new ArrayList<>();
            if (section.contains("Mechanics.shiftblock.items")) {
                for (String s : section.getStringList("Mechanics.shiftblock.items")) {
                    if (NexoItems.itemFromId(s) != null) {
                        nexoIds.add(s);
                    } else if (Material.matchMaterial(s) != null) {
                        materials.add(Material.matchMaterial(s));
                    }
                }
            }

            mechanic.setShiftBlock(section.getString("Mechanics.shiftblock.replace_to"),
                section.getInt("Mechanics.shiftblock.time", 200), materials, nexoIds,
                section.getBoolean("Mechanics.shiftblock.on_interact", true),
                section.getBoolean("Mechanics.shiftblock.on_break", false),
                section.getBoolean("Mechanics.shiftblock.on_place", false));
        }
    }

    private static void loadBottledExpMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.bottledexp.ratio")) {
            mechanic.setBottledExp((Double) section.getDouble("Mechanics.bottledexp.ratio", 0.5),
                section.getInt("Mechanics.bottledexp.cost", 1));
        }
    }

    private static void loadUnstackableMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.unstackable.next")
            && section.contains("Mechanics.unstackable.give")
        ) {
            List<String> rawItems = section.getStringList("Mechanics.unstackable.items");
            List<Material> materials = new ArrayList<>();
            List<String> nexoIds = new ArrayList<>();

            for (String rawItem : rawItems) {
                if (Material.matchMaterial(rawItem) != null) {
                    materials.add(Material.matchMaterial(rawItem));
                    continue;
                }
                if (NexoItems.itemFromId(rawItem) != null) {
                    nexoIds.add(rawItem);
                }
            }

            mechanic.setUnstackable(section.getString("Mechanics.unstackable.next"),
                section.getString("Mechanics.unstackable.give"), materials, nexoIds);
        }
    }

    private static void loadBlockAuraMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.block_aura.particle")) {
            Particle particle = Particle.valueOf(
                section.getString("Mechanics.block_aura.particle", "FLAME").toUpperCase());
            String xOffset = section.getString("Mechanics.block_aura.xOffset", "0.5");
            String yOffset = section.getString("Mechanics.block_aura.yOffset", "0.5");
            String zOffset = section.getString("Mechanics.block_aura.zOffset", "0.5");
            int amount = section.getInt("Mechanics.block_aura.amount", 10);
            double deltaX = section.getDouble("Mechanics.block_aura.deltaX", 0.6);
            double deltaY = section.getDouble("Mechanics.block_aura.deltaY", 0.6);
            double deltaZ = section.getDouble("Mechanics.block_aura.deltaZ", 0.6);
            double speed = section.getDouble("Mechanics.block_aura.speed", 0.05);
            boolean force = section.getBoolean("Mechanics.block_aura.force", true);
            mechanic.setBlockAura(particle, xOffset, yOffset, zOffset, amount, deltaX, deltaY, deltaZ, speed, force);
        }
    }

    private static void loadSignalMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.furniture.signal.role")
            && section.contains("Mechanics.furniture.signal.channel")
        ) {
            int radius = section.getInt("Mechanics.furniture.signal.radius", 16);
            double channel = section.getDouble("Mechanics.furniture.signal.channel");
            String role = section.getString("Mechanics.furniture.signal.role");
            mechanic.setSignal(radius, channel, role);
        }
    }

    private static void loadRememberMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (section.contains("Mechanics.furniture.remember")) {

            mechanic.setRemember(section.getBoolean("Mechanics.furniture.remember", true));
        }
    }

    private static void loadEnchantifyMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.enchantify.enchants")) {
            return;
        }

        Map<Enchantment, Integer> enchants = new HashMap<>();
        Map<Enchantment, Integer> limits = new HashMap<>();
        parseEnchantments(section.getMapList("Mechanics.enchantify.enchants"), enchants, limits);

        List<Material> materials = new ArrayList<>();
        List<String> nexoIds = new ArrayList<>();
        parseItemList(section.getStringList("Mechanics.enchantify.whitelist"), materials, nexoIds);

        List<Material> materialsBlacklist = new ArrayList<>();
        List<String> nexoIdsBlacklist = new ArrayList<>();
        parseItemList(section.getStringList("Mechanics.enchantify.blacklist"), materialsBlacklist, nexoIdsBlacklist);

        mechanic.setEnchantify(enchants, limits, materials, nexoIds, materialsBlacklist, nexoIdsBlacklist);
    }

    private static void loadAutoCatchMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.autocatch")) {
            return;
        }

        mechanic.setAutoCatch(section.getBoolean("Mechanics.autocatch.toggable", false),
            section.getBoolean("Mechanics.autocatch.recast", true));
    }

    private static void loadUniqueIdMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.uniqueid")) {
            return;
        }

        mechanic.setUniqueId(section.getBoolean("Mechanics.uniqueid.enabled", true));
    }

    private static void parseEnchantments(List<Map<?, ?>> enchantList, Map<Enchantment, Integer> enchants,
        Map<Enchantment, Integer> limits) {
        for (Map<?, ?> map : enchantList) {
            String enchantName = String.valueOf(map.get("enchant")).toLowerCase();
            if (enchantName == null || enchantName.isEmpty()) {
                continue;
            }

            if (!enchantName.contains(":")) {
                enchantName = "minecraft:" + enchantName;
            }

            int level = (map.get("level") instanceof Number number) ? number.intValue() : 0;
            int limit = (map.get("limit") instanceof Number l) ? l.intValue() : 0;

            Enchantment enchantment = Registry.ENCHANTMENT.get(NamespacedKey.fromString(enchantName));
            if (enchantment != null && level > 0) {
                enchants.put(enchantment, Integer.valueOf(level));
                if (limit > 0) {
                    limits.put(enchantment, Integer.valueOf(limit));
                }
            }
        }
    }

    private static void loadInventoryType(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.inventoryType")) {
            return;
        }

        InventoryType type = null;
        try {
            type = InventoryType.valueOf(section.getString("Mechanics.inventoryType.type", "WORKBENCH").toUpperCase());
        } catch (IllegalArgumentException e) {
            NexoAddon.getInstance().getLogger()
                .warning("Invalid InventoryType: " + section.getString("Mechanics.inventoryType.type"));
        }

        if (type == null) {
            NexoAddon.getInstance().getLogger()
                .warning("Invalid InventoryType: " + section.getString("Mechanics.inventoryType.type"));
            return;
        }

        String titleRaw = section.getString("Mechanics.inventoryType.title");
        Component title = null;
        if (titleRaw == null || titleRaw.isEmpty()) {
            title = type.defaultTitle();
        } else {
            title = MiniMessage.miniMessage().deserialize(titleRaw);
        }

        mechanic.setInventoryType(type, title);
    }

    private static void loadTelekinessMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.telekinesis")) {
            return;
        }

        boolean enabled = section.getBoolean("Mechanics.telekinesis.enabled", true);

        List<Material> materials = section.getStringList("Mechanics.telekinesis.materials")
            .stream()
            .map(s -> Material.matchMaterial(s.toUpperCase()))
            .filter(java.util.Objects::nonNull)
            .collect(java.util.stream.Collectors.toList());

        List<String> nexoIds = section.getStringList("Mechanics.telekinesis.nexo_ids");

        DropFilter dropFilter;
        try {
            dropFilter = parseDropFilter(section, "Mechanics.telekinesis.drop_filter");
        } catch (IllegalArgumentException e) {
            NexoAddon.getInstance().getLogger().warning("telekinesis of '" + section.getName() + "': " + e.getMessage()
                + " - mechanic not loaded");
            return;
        }

        mechanic.setTelekinesis(enabled, materials, nexoIds, dropFilter);
    }

    /**
     * Liest den optionalen {@code drop_filter}-Abschnitt. {@code null} = kein Filter (altes Verhalten).
     *
     * @throws IllegalArgumentException mit Config-Pfad und Grund (ohne Item-ID; die ergänzt der Aufrufer)
     */
    private static DropFilter parseDropFilter(ConfigurationSection section, String path) {
        if (!section.contains(path)) {
            return null;
        }
        ConfigurationSection filter = section.getConfigurationSection(path);
        if (filter == null) {
            throw new IllegalArgumentException("invalid drop_filter at '" + section.getCurrentPath() + "." + path
                + "': must be a section with 'mode' and 'items'");
        }
        try {
            return DropFilter.parse(filter.get("mode"), filter.get("items"),
                InventoryTransformMechanic.ItemRef::parse);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid drop_filter at '" + section.getCurrentPath() + "." + path
                + "': " + e.getMessage());
        }
    }

    private static void loadLifeStealMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.lifesteal.percentage")) {
            return;
        }

        double percentage = section.getDouble("Mechanics.lifesteal.percentage", 10.0);
        double minHeal = section.getDouble("Mechanics.lifesteal.min_heal", 0.0);
        double maxHeal = section.getDouble("Mechanics.lifesteal.max_heal", 0.0);
        boolean affectUndead = section.getBoolean("Mechanics.lifesteal.affect_undead", false);

        mechanic.setLifeSteal(percentage, minHeal, maxHeal, affectUndead);
    }

    private static void loadDashMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.dash.power")) {
            return;
        }

        double power = section.getDouble("Mechanics.dash.power", 2.0);
        double verticalBoost = section.getDouble("Mechanics.dash.vertical_boost", 0.5);
        int cooldown = parseCooldownSeconds(section, "Mechanics.dash.cooldown", 5);
        boolean requireSneaking = section.getBoolean("Mechanics.dash.require_sneaking", false);
        String particleType = section.getString("Mechanics.dash.particle.type", "CLOUD");
        int particleAmount = section.getInt("Mechanics.dash.particle.amount", 20);
        String soundType = section.getString("Mechanics.dash.sound.type", "ENTITY_ENDER_DRAGON_FLAP");
        float soundVolume = (float) section.getDouble("Mechanics.dash.sound.volume", 1.0);
        float soundPitch = (float) section.getDouble("Mechanics.dash.sound.pitch", 1.5);
        String cooldownMessage = section.getString("Mechanics.dash.cooldown_message",
            "<red>Dash is on cooldown! Wait {time} seconds.");
        int durabilityCost = section.getInt("Mechanics.dash.durability_cost", 0);

        mechanic.setDash(power, verticalBoost, cooldown, requireSneaking, particleType, particleAmount,
            soundType, soundVolume, soundPitch, cooldownMessage, durabilityCost);
    }

    private static void loadGlassBreakerMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.glassbreaker")) {
            return;
        }

        boolean enabled = section.getBoolean("Mechanics.glassbreaker.enabled", true);
        int durabilityCost = section.getInt("Mechanics.glassbreaker.durability_cost", 1);

        List<Material> glassTypes = new ArrayList<>();
        List<String> nexoGlassTypes = new ArrayList<>();

        if (section.contains("Mechanics.glassbreaker.glass_types")) {
            parseItemList(section.getStringList("Mechanics.glassbreaker.glass_types"), glassTypes, nexoGlassTypes);
        }

        mechanic.setGlassBreaker(glassTypes, nexoGlassTypes, enabled, durabilityCost);
    }

    private static void loadSandSmeltMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.sandsmelt")) {
            return;
        }

        boolean enabled = section.getBoolean("Mechanics.sandsmelt.enabled", true);
        double probability = section.getDouble("Mechanics.sandsmelt.probability", 1.0);

        List<Material> sandTypes = new ArrayList<>();

        if (section.contains("Mechanics.sandsmelt.sand_types")) {
            for (String raw : section.getStringList("Mechanics.sandsmelt.sand_types")) {
                Material mat = Material.matchMaterial(raw);
                if (mat != null) {
                    sandTypes.add(mat);
                }
            }
        }

        if (sandTypes.isEmpty()) {
            sandTypes.add(Material.SAND);
            sandTypes.add(Material.RED_SAND);
        }

        mechanic.setSandSmelt(sandTypes, enabled, probability);
    }

    private static void loadInfiniteBucketMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.infinite_bucket")) {
            return;
        }

        boolean enabled = section.getBoolean("Mechanics.infinite_bucket.enabled", true);
        int uses = section.getInt("Mechanics.infinite_bucket.uses", -1);
        mechanic.setInfiniteBucket(enabled, uses);
    }

    private static void loadInfiniteFoodMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.infinite_food")) {
            return;
        }

        boolean enabled = section.getBoolean("Mechanics.infinite_food.enabled", true);
        int uses = section.getInt("Mechanics.infinite_food.uses", -1);
        mechanic.setInfiniteFood(enabled, uses);
    }

    private static void loadInfiniteShearsMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.infinite_shears")) {
            return;
        }

        boolean enabled = section.getBoolean("Mechanics.infinite_shears.enabled", true);
        int uses = section.getInt("Mechanics.infinite_shears.uses", -1);
        mechanic.setInfiniteShears(enabled, uses);
    }

    private static void loadInfiniteFluidBucketMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.infinite_fluid_bucket")) {
            return;
        }

        boolean enabled = section.getBoolean("Mechanics.infinite_fluid_bucket.enabled", true);
        int uses = section.getInt("Mechanics.infinite_fluid_bucket.uses", -1);
        String waterLore = section.getString("Mechanics.infinite_fluid_bucket.water_lore", "<aqua>Modus: Wasser");
        String lavaLore = section.getString("Mechanics.infinite_fluid_bucket.lava_lore", "<red>Modus: Lava");
        mechanic.setInfiniteFluidBucket(enabled, uses, waterLore, lavaLore);
    }

    private static void loadWideHoeMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.widehoe")) {
            return;
        }

        int radius = section.getInt("Mechanics.widehoe.radius", 3);
        // Ensure radius is always odd so it forms a centred square
        if (radius % 2 == 0) {
            radius += 1;
        }
        boolean switchable = section.getBoolean("Mechanics.widehoe.switchable", false);
        boolean tillGrass = section.getBoolean("Mechanics.widehoe.till_grass", true);
        int durabilityCost = section.getInt("Mechanics.widehoe.durability_cost", 1);

        mechanic.setWideHoe(radius, switchable, tillGrass, durabilityCost);
    }

    private static void loadMagnetMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.magnet")) {
            return;
        }

        boolean enabled = section.getBoolean("Mechanics.magnet.enabled", true);
        int radius = section.getInt("Mechanics.magnet.radius", 5);
        double pullSpeed = section.getDouble("Mechanics.magnet.pull_speed", 0.3);
        String particleType = section.getString("Mechanics.magnet.particle.type", "");
        int particleAmount = section.getInt("Mechanics.magnet.particle.amount", 3);
        String soundType = section.getString("Mechanics.magnet.sound.type", "");
        float soundVolume = (float) section.getDouble("Mechanics.magnet.sound.volume", 0.3);
        float soundPitch = (float) section.getDouble("Mechanics.magnet.sound.pitch", 1.5);
        String activeLore = section.getString("Mechanics.magnet.active_lore", "<green>Magnet: AN");
        String inactiveLore = section.getString("Mechanics.magnet.inactive_lore", "<red>Magnet: AUS");
        boolean plotOnly = section.getBoolean("Mechanics.magnet.plot_only", false);
        boolean trustedPlots = section.getBoolean("Mechanics.magnet.trusted_plots", false);
        boolean wildernessOnly = section.getBoolean("Mechanics.magnet.wilderness_only", false);

        DropFilter dropFilter;
        try {
            dropFilter = parseDropFilter(section, "Mechanics.magnet.drop_filter");
        } catch (IllegalArgumentException e) {
            NexoAddon.getInstance().getLogger().warning("magnet of '" + section.getName() + "': " + e.getMessage()
                + " - mechanic not loaded");
            return;
        }

        mechanic.setMagnet(enabled, radius, pullSpeed, particleType, particleAmount,
            soundType, soundVolume, soundPitch, activeLore, inactiveLore, plotOnly, trustedPlots, wildernessOnly,
            dropFilter);
    }

    private static void loadGrapplingHookMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.grappling_hook")) return;

        boolean enabled = section.getBoolean("Mechanics.grappling_hook.enabled", true);
        int maxDistance = section.getInt("Mechanics.grappling_hook.max_distance", 30);
        double pullSpeed = section.getDouble("Mechanics.grappling_hook.pull_speed", 0.8);
        int cooldown = parseCooldownSeconds(section, "Mechanics.grappling_hook.cooldown", 3);
        String particleType = section.getString("Mechanics.grappling_hook.particle.type", "CRIT");
        int particleAmount = section.getInt("Mechanics.grappling_hook.particle.amount", 3);
        String soundType = section.getString("Mechanics.grappling_hook.sound.type", "ENTITY_FISHING_BOBBER_THROW");
        float soundVolume = (float) section.getDouble("Mechanics.grappling_hook.sound.volume", 1.0);
        float soundPitch = (float) section.getDouble("Mechanics.grappling_hook.sound.pitch", 1.2);
        String cooldownMessage = section.getString("Mechanics.grappling_hook.cooldown_message", "<red>Noch {time}s Abklingzeit!");
        int durabilityCost = section.getInt("Mechanics.grappling_hook.durability_cost", 1);
        String ropeColor = section.getString("Mechanics.grappling_hook.rope.color", "139,90,43");
        float ropeSize = (float) section.getDouble("Mechanics.grappling_hook.rope.size", 0.5);
        double ropeSpacing = section.getDouble("Mechanics.grappling_hook.rope.spacing", 0.35);

        mechanic.setGrapplingHook(enabled, maxDistance, pullSpeed, cooldown,
            particleType, particleAmount, soundType, soundVolume, soundPitch, cooldownMessage, durabilityCost,
            ropeColor, ropeSize, ropeSpacing);
    }

    private static void loadSpiderManMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.spiderman")) return;

        boolean enabled = section.getBoolean("Mechanics.spiderman.enabled", true);
        boolean wallClimbEnabled = section.getBoolean("Mechanics.spiderman.wall_climb.enabled", true);
        double climbSpeed = section.getDouble("Mechanics.spiderman.wall_climb.climb_speed", 0.25);
        String checkSlot = section.getString("Mechanics.spiderman.wall_climb.check_slot", "ANY");
        boolean webShotEnabled = section.getBoolean("Mechanics.spiderman.web_shot.enabled", true);
        int webMaxDistance = section.getInt("Mechanics.spiderman.web_shot.max_distance", 20);
        double webPullSpeed = section.getDouble("Mechanics.spiderman.web_shot.pull_speed", 1.0);
        double arcBoost = section.getDouble("Mechanics.spiderman.web_shot.arc_boost", 0.4);
        int webCooldown = parseCooldownSeconds(section, "Mechanics.spiderman.web_shot.cooldown", 2);
        String particleType = section.getString("Mechanics.spiderman.particle.type", "CLOUD");
        int particleAmount = section.getInt("Mechanics.spiderman.particle.amount", 3);
        String soundType = section.getString("Mechanics.spiderman.sound.type", "ENTITY_FISHING_BOBBER_THROW");
        float soundVolume = (float) section.getDouble("Mechanics.spiderman.sound.volume", 1.0);
        float soundPitch = (float) section.getDouble("Mechanics.spiderman.sound.pitch", 1.5);
        String cooldownMessage = section.getString("Mechanics.spiderman.cooldown_message", "<red>Noch {time}s Abklingzeit!");
        int durabilityCost = section.getInt("Mechanics.spiderman.durability_cost", 0);

        mechanic.setSpiderMan(enabled, wallClimbEnabled, climbSpeed, checkSlot,
            webShotEnabled, webMaxDistance, webPullSpeed, arcBoost, webCooldown,
            particleType, particleAmount, soundType, soundVolume, soundPitch, cooldownMessage, durabilityCost);
    }

    private static void loadOnHitMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.on_hit.effects")) {
            return;
        }

        int cooldownSeconds = parseCooldownSeconds(section, "Mechanics.on_hit.cooldown", 0);

        Particle particles = null;
        String particleRaw = section.getString("Mechanics.on_hit.particles");
        if (particleRaw != null && !particleRaw.isEmpty()) {
            try {
                particles = Particle.valueOf(particleRaw.toUpperCase());
            } catch (IllegalArgumentException e) {
                NexoAddon.getInstance().getLogger().warning("Invalid Particle for on_hit mechanic: " + particleRaw);
            }
        }

        List<OnHitMechanic.OnHitEffect> effects = new ArrayList<>();
        for (Map<?, ?> entry : section.getMapList("Mechanics.on_hit.effects")) {
            Object typeRaw = entry.get("type");
            if (typeRaw == null) {
                continue;
            }

            PotionEffectType type = resolvePotionEffectType(String.valueOf(typeRaw));
            if (type == null) {
                NexoAddon.getInstance().getLogger()
                    .warning("Invalid PotionEffectType for on_hit mechanic: " + typeRaw);
                continue;
            }

            int amplifier = (entry.get("amplifier") instanceof Number a) ? a.intValue() : 0;
            int duration = (entry.get("duration") instanceof Number d) ? d.intValue() : 1;

            effects.add(new OnHitMechanic.OnHitEffect(type, amplifier, duration));
        }

        if (effects.isEmpty()) {
            return;
        }

        mechanic.setOnHitMechanic(effects, cooldownSeconds, particles);
    }

    private static void loadAreaMiningMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.area_mining")) {
            return;
        }

        AreaMiningMechanic.Shape shape;
        try {
            shape = AreaMiningMechanic.Shape.valueOf(
                section.getString("Mechanics.area_mining.shape", "LINE").toUpperCase());
        } catch (IllegalArgumentException e) {
            NexoAddon.getInstance().getLogger().warning(
                "Invalid area_mining shape: " + section.getString("Mechanics.area_mining.shape"));
            return;
        }

        boolean consumeDurability = section.getBoolean("Mechanics.area_mining.consume_durability", false);
        int length = section.getInt("Mechanics.area_mining.length", 1);
        int maxBlocks = section.getInt("Mechanics.area_mining.max_blocks", 64);
        int radius = section.getInt("Mechanics.area_mining.radius", 1);
        int depth = section.getInt("Mechanics.area_mining.depth", 1);

        List<String> toolTypes = null;
        if (section.contains("Mechanics.area_mining.tool_types")) {
            toolTypes = section.getStringList("Mechanics.area_mining.tool_types");
        }

        Set<Material> deniedBlocks = null;
        if (section.contains("Mechanics.area_mining.denied_blocks")) {
            deniedBlocks = new HashSet<>();
            for (String raw : section.getStringList("Mechanics.area_mining.denied_blocks")) {
                Material material = Material.matchMaterial(raw);
                if (material != null) {
                    deniedBlocks.add(material);
                } else {
                    NexoAddon.getInstance().getLogger()
                        .warning("Invalid denied_blocks material for area_mining: " + raw);
                }
            }
        }

        // Neue optionale Schlüssel; ohne sie bleibt das bisherige Verhalten unverändert.
        // Ungültige Werte laden die Mechanic nicht (fail-closed), damit nichts stillschweigend aufgeweitet wird.
        String base = "Mechanics.area_mining.";
        Set<Material> allowedBlocks = null;
        if (section.contains(base + "materials")) {
            try {
                allowedBlocks = AreaMiningPlanner.parseMaterials(section.get(base + "materials"),
                    Material::matchMaterial);
            } catch (IllegalArgumentException e) {
                NexoAddon.getInstance().getLogger().warning(
                    "area_mining of '" + section.getName() + "' not loaded (materials): " + e.getMessage());
                return;
            }
        }
        int radiusWidth = section.getInt(base + "radius_width", radius);
        int radiusHeight = section.getInt(base + "radius_height", radius);
        int maxExtraBlocks = 0;
        if (section.contains(base + "max_extra_blocks")) {
            maxExtraBlocks = section.getInt(base + "max_extra_blocks", 0);
            if (maxExtraBlocks < 1) {
                NexoAddon.getInstance().getLogger().warning("area_mining of '" + section.getName()
                    + "' not loaded: max_extra_blocks must be a whole number >= 1");
                return;
            }
        }

        mechanic.setAreaMiningMechanic(shape, consumeDurability, length, maxBlocks, radius, depth, toolTypes,
            deniedBlocks, allowedBlocks, radiusWidth, radiusHeight, maxExtraBlocks);
    }

    private static void loadPassiveEffectMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.passive_effect")) {
            return;
        }

        String base = "Mechanics.passive_effect.";
        String slot = section.getString(base + "slot", "mainhand").toLowerCase();
        int reapplyTicks = section.getInt(base + "reapply_ticks", 40);

        List<PassiveEffectMechanic.PassivePotionEffect> potionEffects = new ArrayList<>();
        for (Map<?, ?> entry : section.getMapList(base + "potion_effects")) {
            Object typeRaw = entry.get("type");
            if (typeRaw == null) {
                continue;
            }
            PotionEffectType type = PotionEffectType.getByName(String.valueOf(typeRaw));
            if (type == null) {
                NexoAddon.getInstance().getLogger()
                    .warning("Invalid PotionEffectType for passive_effect: " + typeRaw);
                continue;
            }
            int amplifier = (entry.get("amplifier") instanceof Number n) ? n.intValue() : 0;
            potionEffects.add(new PassiveEffectMechanic.PassivePotionEffect(type, amplifier));
        }

        List<PassiveEffectMechanic.PassiveAttributeModifier> attributeModifiers = new ArrayList<>();
        for (Map<?, ?> entry : section.getMapList(base + "attribute_modifiers")) {
            Object attrRaw = entry.get("attribute");
            if (attrRaw == null) {
                continue;
            }
            Attribute attribute = resolveAttribute(String.valueOf(attrRaw));
            if (attribute == null) {
                NexoAddon.getInstance().getLogger()
                    .warning("Invalid Attribute for passive_effect: " + attrRaw);
                continue;
            }
            Object operationRaw = entry.get("operation");
            String operationName = operationRaw == null ? "ADD_NUMBER" : String.valueOf(operationRaw);
            AttributeModifier.Operation operation;
            try {
                operation = AttributeModifier.Operation.valueOf(operationName.toUpperCase());
            } catch (IllegalArgumentException e) {
                NexoAddon.getInstance().getLogger()
                    .warning("Invalid attribute operation for passive_effect: " + entry.get("operation"));
                continue;
            }
            double amount = (entry.get("amount") instanceof Number n) ? n.doubleValue() : 0.0;
            attributeModifiers.add(new PassiveEffectMechanic.PassiveAttributeModifier(attribute, operation, amount));
        }

        boolean onSneak = false;
        boolean onSprint = false;
        int healthBelow = 100;
        Set<Biome> biomes = new HashSet<>();
        String worldTime = "any";
        if (section.contains(base + "conditions")) {
            String cond = base + "conditions.";
            onSneak = section.getBoolean(cond + "on_sneak", false);
            onSprint = section.getBoolean(cond + "on_sprint", false);
            healthBelow = section.getInt(cond + "health_below", 100);
            worldTime = section.getString(cond + "world_time", "any").toLowerCase();
            for (String raw : section.getStringList(cond + "biomes")) {
                Biome biome = resolveBiome(raw);
                if (biome != null) {
                    biomes.add(biome);
                } else {
                    NexoAddon.getInstance().getLogger().warning("Invalid Biome for passive_effect: " + raw);
                }
            }
        }
        PassiveEffectMechanic.PassiveConditions conditions =
            new PassiveEffectMechanic.PassiveConditions(onSneak, onSprint, healthBelow, biomes, worldTime);

        Particle ambientParticle = resolveParticle(section.getString(base + "ambient_particle"), "passive_effect");
        Sound activateSound = resolveSound(section.getString(base + "activate_sound"), "passive_effect");
        Sound deactivateSound = resolveSound(section.getString(base + "deactivate_sound"), "passive_effect");

        mechanic.setPassiveEffectMechanic(slot, reapplyTicks, potionEffects, attributeModifiers, conditions,
            ambientParticle, activateSound, deactivateSound);
    }

    private static void loadConsumableMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.consumable")) {
            return;
        }

        String base = "Mechanics.consumable.";
        String trigger = section.getString(base + "trigger", "right_click").toLowerCase();
        int cooldownSeconds = parseCooldownSeconds(section, base + "cooldown", 0);
        boolean consumeItem = section.getBoolean(base + "consume_item", false);
        double instantHeal = section.getDouble(base + "instant_heal", 0.0);
        double instantDamage = section.getDouble(base + "instant_damage", 0.0);

        List<ConsumableMechanic.ConsumableEffect> effects = new ArrayList<>();
        for (Map<?, ?> entry : section.getMapList(base + "effects")) {
            Object typeRaw = entry.get("type");
            if (typeRaw == null) {
                continue;
            }
            PotionEffectType type = resolvePotionEffectType(String.valueOf(typeRaw));
            if (type == null) {
                NexoAddon.getInstance().getLogger()
                    .warning("Invalid PotionEffectType for consumable mechanic: " + typeRaw);
                continue;
            }
            int amplifier = (entry.get("amplifier") instanceof Number n) ? n.intValue() : 0;
            int duration = (entry.get("duration") instanceof Number n) ? n.intValue() : 1;
            double chance = (entry.get("chance") instanceof Number n) ? n.doubleValue() : 1.0;
            effects.add(new ConsumableMechanic.ConsumableEffect(type, amplifier, duration, chance));
        }

        List<String> commands = section.getStringList(base + "commands");

        // Conditions may live under a `conditions:` sub-section or directly on the consumable block.
        boolean requireSneaking = readBoolean(section, base, "conditions.require_sneaking", "require_sneaking", false);
        int requireHealthBelow = readInt(section, base, "conditions.require_health_below", "require_health_below", 100);
        String requirePermission = readString(section, base, "conditions.require_permission", "require_permission", "");
        ConsumableMechanic.ConsumableConditions conditions =
            new ConsumableMechanic.ConsumableConditions(requireSneaking, requireHealthBelow, requirePermission);

        Sound sound = resolveSound(section.getString(base + "sound"), "consumable");
        Particle particle = resolveParticle(section.getString(base + "particle"), "consumable");
        String messageSelf = section.getString(base + "message_self", "");
        String messageBroadcast = section.getString(base + "message_broadcast", "");

        mechanic.setConsumableMechanic(trigger, cooldownSeconds, consumeItem, instantHeal, instantDamage, effects,
            commands, conditions, sound, particle, messageSelf, messageBroadcast);
    }

    private static boolean readBoolean(ConfigurationSection section, String base, String nested, String flat,
        boolean def) {
        if (section.contains(base + nested)) {
            return section.getBoolean(base + nested, def);
        }
        return section.getBoolean(base + flat, def);
    }

    private static int readInt(ConfigurationSection section, String base, String nested, String flat, int def) {
        if (section.contains(base + nested)) {
            return section.getInt(base + nested, def);
        }
        return section.getInt(base + flat, def);
    }

    private static String readString(ConfigurationSection section, String base, String nested, String flat,
        String def) {
        if (section.contains(base + nested)) {
            return section.getString(base + nested, def);
        }
        return section.getString(base + flat, def);
    }

    private static void loadAreaAbilityMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.area_ability")) {
            return;
        }

        String base = "Mechanics.area_ability.";
        String trigger = section.getString(base + "trigger", "right_click").toLowerCase();
        int cooldownSeconds = parseCooldownSeconds(section, base + "cooldown", 0);
        double radius = section.getDouble(base + "radius", 5.0);
        String targets = section.getString(base + "targets", "players").toLowerCase();
        boolean includeSelf = section.getBoolean(base + "include_self", true);
        int maxTargets = section.getInt(base + "max_targets", 0);

        double healAmount = section.getDouble(base + "heal_amount", 0.0);
        double damageAmount = section.getDouble(base + "damage_amount", 0.0);
        double launchVelocity = section.getDouble(base + "launch_velocity", 0.0);

        List<AreaAbilityMechanic.AbilityEffect> effects = parseAbilityEffects(section, base + "effects");
        List<String> commands = section.getStringList(base + "commands");

        double selfHeal = section.getDouble(base + "self_heal", 0.0);
        double selfDamage = section.getDouble(base + "self_damage", 0.0);
        List<AreaAbilityMechanic.AbilityEffect> selfEffects = parseAbilityEffects(section, base + "self_effects");

        String cond = base + "conditions.";
        boolean requireSneaking = section.getBoolean(cond + "require_sneaking", false);
        int requireHealthBelow = section.getInt(cond + "require_health_below", 100);
        String requirePermission = section.getString(cond + "require_permission", "");
        int minTargetsRequired = section.getInt(cond + "min_targets_required", 0);
        AreaAbilityMechanic.AbilityConditions conditions = new AreaAbilityMechanic.AbilityConditions(
            requireSneaking, requireHealthBelow, requirePermission, minTargetsRequired);

        Particle particle = resolveParticle(section.getString(base + "particle"), "area_ability");
        Particle waveParticle = resolveParticle(section.getString(base + "wave_particle"), "area_ability");
        Sound sound = resolveSound(section.getString(base + "sound"), "area_ability");
        Sound soundTarget = resolveSound(section.getString(base + "sound_target"), "area_ability");

        mechanic.setAreaAbilityMechanic(trigger, cooldownSeconds, radius, targets, includeSelf, maxTargets,
            healAmount, damageAmount, launchVelocity, effects, commands, selfHeal, selfDamage, selfEffects,
            conditions, particle, waveParticle, sound, soundTarget);
    }

    private static List<AreaAbilityMechanic.AbilityEffect> parseAbilityEffects(ConfigurationSection section,
        String path) {
        List<AreaAbilityMechanic.AbilityEffect> list = new ArrayList<>();
        for (Map<?, ?> entry : section.getMapList(path)) {
            Object typeRaw = entry.get("type");
            if (typeRaw == null) {
                continue;
            }
            PotionEffectType type = resolvePotionEffectType(String.valueOf(typeRaw));
            if (type == null) {
                NexoAddon.getInstance().getLogger()
                    .warning("Invalid PotionEffectType for area_ability: " + typeRaw);
                continue;
            }
            int amplifier = (entry.get("amplifier") instanceof Number n) ? n.intValue() : 0;
            int duration = (entry.get("duration") instanceof Number n) ? n.intValue() : 1;
            double chance = (entry.get("chance") instanceof Number n) ? n.doubleValue() : 1.0;
            list.add(new AreaAbilityMechanic.AbilityEffect(type, amplifier, duration, chance));
        }
        return list;
    }

    private static void loadTeleportMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.teleport")) {
            return;
        }

        String base = "Mechanics.teleport.";
        String trigger = section.getString(base + "trigger", "right_click").toLowerCase();
        String mode = section.getString(base + "mode", "look_direction").toLowerCase();
        int cooldownSeconds = parseCooldownSeconds(section, base + "cooldown", 0);
        double distance = section.getDouble(base + "distance", 15.0);
        boolean behindTarget = section.getBoolean(base + "behind_target", false);

        double arriveDamageRadius = section.getDouble(base + "arrive_damage_radius", 0.0);
        double arriveDamage = section.getDouble(base + "arrive_damage", 0.0);
        double launchVelocity = section.getDouble(base + "launch_velocity", 0.0);

        List<AreaAbilityMechanic.AbilityEffect> effects = parseAbilityEffects(section, base + "effects");
        List<String> commands = section.getStringList(base + "commands");

        String cond = base + "conditions.";
        boolean requireSneaking = section.getBoolean(cond + "require_sneaking", false);
        int requireHealthBelow = section.getInt(cond + "require_health_below", 100);
        String requirePermission = section.getString(cond + "require_permission", "");
        boolean requireLineOfSight = section.getBoolean(cond + "require_line_of_sight", false);
        TeleportMechanic.TeleportConditions conditions = new TeleportMechanic.TeleportConditions(
            requireSneaking, requireHealthBelow, requirePermission, requireLineOfSight);

        List<TeleportMechanic.ParticleEntry> originParticles =
            parseParticleEntries(section, base + "origin_particles");
        List<TeleportMechanic.ParticleEntry> destinationParticles =
            parseParticleEntries(section, base + "destination_particles");
        Particle trailParticle = resolveParticle(section.getString(base + "trail_particle"), "teleport");
        Sound soundOrigin = resolveSound(section.getString(base + "sound_origin"), "teleport");
        Sound soundDestination = resolveSound(section.getString(base + "sound_destination"), "teleport");

        mechanic.setTeleportMechanic(trigger, mode, cooldownSeconds, distance, behindTarget, arriveDamageRadius,
            arriveDamage, launchVelocity, effects, commands, conditions, originParticles, destinationParticles,
            trailParticle, soundOrigin, soundDestination);
    }

    private static List<TeleportMechanic.ParticleEntry> parseParticleEntries(ConfigurationSection section,
        String path) {
        List<TeleportMechanic.ParticleEntry> list = new ArrayList<>();
        for (Map<?, ?> entry : section.getMapList(path)) {
            Object particleRaw = entry.get("particle");
            if (particleRaw == null) {
                continue;
            }
            Particle particle = resolveParticle(String.valueOf(particleRaw), "teleport");
            if (particle == null) {
                continue;
            }
            int count = (entry.get("count") instanceof Number n) ? n.intValue() : 1;
            list.add(new TeleportMechanic.ParticleEntry(particle, count));
        }
        return list;
    }

    private static void loadBeamMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.beam")) {
            return;
        }

        String base = "Mechanics.beam.";
        String trigger = section.getString(base + "trigger", "right_click").toLowerCase();
        int cooldownSeconds = parseCooldownSeconds(section, base + "cooldown", 0);
        double range = section.getDouble(base + "range", 10.0);
        double width = section.getDouble(base + "width", 0.4);
        double height = section.getDouble(base + "height", 0.4);
        boolean pierce = section.getBoolean(base + "pierce", true);
        boolean pierceBlocks = section.getBoolean(base + "pierce_blocks", false);

        double damage = section.getDouble(base + "damage", 0.0);
        double knockback = section.getDouble(base + "knockback", 0.0);
        List<AreaAbilityMechanic.AbilityEffect> effects = parseAbilityEffects(section, base + "effects");
        List<String> commands = section.getStringList(base + "commands");

        List<AreaAbilityMechanic.AbilityEffect> selfEffects = parseAbilityEffects(section, base + "self_effects");
        double selfDamage = section.getDouble(base + "self_damage", 0.0);

        String cond = base + "conditions.";
        boolean requireSneaking = section.getBoolean(cond + "require_sneaking", false);
        int requireHealthBelow = section.getInt(cond + "require_health_below", 100);
        String requirePermission = section.getString(cond + "require_permission", "");
        BeamMechanic.BeamConditions conditions = new BeamMechanic.BeamConditions(
            requireSneaking, requireHealthBelow, requirePermission);

        List<BeamMechanic.BeamSegment> beamSegments = parseBeamSegments(section, base + "beam_segments");
        Particle hitParticle = resolveParticle(section.getString(base + "hit_particle"), "beam");
        Sound sound = resolveSound(section.getString(base + "sound"), "beam");
        Sound soundHit = resolveSound(section.getString(base + "sound_hit"), "beam");

        mechanic.setBeamMechanic(trigger, cooldownSeconds, range, width, height, pierce, pierceBlocks, damage,
            knockback, effects, commands, selfEffects, selfDamage, conditions, beamSegments, hitParticle, sound,
            soundHit);
    }

    private static List<BeamMechanic.BeamSegment> parseBeamSegments(ConfigurationSection section, String path) {
        List<BeamMechanic.BeamSegment> list = new ArrayList<>();
        for (Map<?, ?> entry : section.getMapList(path)) {
            Object particleRaw = entry.get("particle");
            Particle particle = particleRaw == null
                ? null : resolveParticle(String.valueOf(particleRaw), "beam");
            if (particle == null) {
                continue;
            }
            int fromPct = (entry.get("from_pct") instanceof Number n) ? n.intValue() : 0;
            int toPct = (entry.get("to_pct") instanceof Number n) ? n.intValue() : 100;
            int count = (entry.get("count") instanceof Number n) ? n.intValue() : 1;
            list.add(new BeamMechanic.BeamSegment(fromPct, toPct, particle, count));
        }
        if (list.isEmpty()) {
            // Default: single CRIT segment spanning the full beam.
            list.add(new BeamMechanic.BeamSegment(0, 100, Particle.CRIT, 1));
        }
        return list;
    }

    private static void loadProjectileMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.projectile")) {
            return;
        }
        mechanic.setProjectileMechanic(parseProjectile(section, "Mechanics.projectile."));
    }

    /** Parses a {@link ProjectileMechanic} record from the given config base path. */
    private static ProjectileMechanic parseProjectile(ConfigurationSection section, String base) {
        String trigger = section.getString(base + "trigger", "right_click").toLowerCase();
        int cooldownSeconds = parseCooldownSeconds(section, base + "cooldown", 0);
        double range = section.getDouble(base + "range", 20.0);
        double speed = section.getDouble(base + "speed", 1.5);
        double hitRadius = section.getDouble(base + "hit_radius", 0.5);
        int maxActive = section.getInt(base + "max_active", 1);

        double gravity = section.getDouble(base + "gravity", 0.0);
        int bounces = section.getInt(base + "bounces", 0);
        int pierce = section.getInt(base + "pierce", 0);
        boolean homing = section.getBoolean(base + "homing", false);
        double homingRadius = section.getDouble(base + "homing_radius", 8.0);
        double homingStrength = section.getDouble(base + "homing_strength", 0.08);

        double damage = section.getDouble(base + "damage", 0.0);
        double knockback = section.getDouble(base + "knockback", 0.0);
        List<AreaAbilityMechanic.AbilityEffect> effects = parseAbilityEffects(section, base + "effects");
        List<String> commands = section.getStringList(base + "commands");
        List<String> blockCommands = section.getStringList(base + "block_commands");

        double explosionRadius = section.getDouble(base + "explosion_radius", 0.0);
        double explosionDamage = section.getDouble(base + "explosion_damage", 0.0);
        List<AreaAbilityMechanic.AbilityEffect> explosionEffects =
            parseAbilityEffects(section, base + "explosion_effects");
        Particle explosionParticle = resolveParticle(section.getString(base + "explosion_particle"), "projectile");

        String cond = base + "conditions.";
        boolean requireSneaking = section.getBoolean(cond + "require_sneaking", false);
        int requireHealthBelow = section.getInt(cond + "require_health_below", 100);
        String requirePermission = section.getString(cond + "require_permission", "");
        ProjectileMechanic.ProjectileConditions conditions = new ProjectileMechanic.ProjectileConditions(
            requireSneaking, requireHealthBelow, requirePermission);

        List<ProjectileMechanic.TrailEntry> trail = parseTrailEntries(section, base + "trail");
        List<TeleportMechanic.ParticleEntry> impactParticles =
            parseParticleEntries(section, base + "impact_particles");
        Sound soundLaunch = resolveSound(section.getString(base + "sound_launch"), "projectile");
        Sound soundImpact = resolveSound(section.getString(base + "sound_impact"), "projectile");

        return new ProjectileMechanic(trigger, cooldownSeconds, range, speed, hitRadius, maxActive, gravity,
            bounces, pierce, homing, homingRadius, homingStrength, damage, knockback, effects, commands,
            blockCommands, explosionRadius, explosionDamage, explosionEffects, explosionParticle, conditions,
            trail, impactParticles, soundLaunch, soundImpact);
    }

    private static List<ProjectileMechanic.TrailEntry> parseTrailEntries(ConfigurationSection section, String path) {
        List<ProjectileMechanic.TrailEntry> list = new ArrayList<>();
        for (Map<?, ?> entry : section.getMapList(path)) {
            Object particleRaw = entry.get("particle");
            if (particleRaw == null) {
                continue;
            }
            Particle particle = resolveParticle(String.valueOf(particleRaw), "projectile");
            if (particle == null) {
                continue;
            }
            int count = (entry.get("count") instanceof Number n) ? n.intValue() : 1;
            double offset = (entry.get("offset") instanceof Number n) ? n.doubleValue() : 0.0;
            list.add(new ProjectileMechanic.TrailEntry(particle, count, offset));
        }
        return list;
    }

    private static void loadShapeWaveMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.shape_wave")) {
            return;
        }

        String base = "Mechanics.shape_wave.";
        String trigger = section.getString(base + "trigger", "right_click").toLowerCase();
        int cooldownSeconds = parseCooldownSeconds(section, base + "cooldown", 0);
        String shape = section.getString(base + "shape", "cone").toLowerCase();
        int maxTargets = section.getInt(base + "max_targets", 0);

        double range = section.getDouble(base + "range", 8.0);
        double angle = section.getDouble(base + "angle", 30.0);
        // A line is a very narrow cylinder, so it defaults to a much smaller radius.
        double defaultRadius = shape.equals("line") ? 0.3 : 3.0;
        double radius = section.getDouble(base + "radius", defaultRadius);
        double height = section.getDouble(base + "height", 1.0);
        double minRadius = section.getDouble(base + "min_radius", 0.0);
        int rays = section.getInt(base + "rays", 3);
        double arcDegrees = section.getDouble(base + "arc_degrees", 90.0);

        double damage = section.getDouble(base + "damage", 0.0);
        int fireDurationSeconds = section.getInt(base + "fire_duration", 0);
        double knockback = section.getDouble(base + "knockback", 0.0);
        List<AreaAbilityMechanic.AbilityEffect> effects = parseAbilityEffects(section, base + "effects");
        List<String> commands = section.getStringList(base + "commands");

        List<AreaAbilityMechanic.AbilityEffect> selfEffects = parseAbilityEffects(section, base + "self_effects");
        double selfDamage = section.getDouble(base + "self_damage", 0.0);
        double selfHeal = section.getDouble(base + "self_heal", 0.0);

        String cond = base + "conditions.";
        boolean requireSneaking = section.getBoolean(cond + "require_sneaking", false);
        int requireHealthBelow = section.getInt(cond + "require_health_below", 100);
        String requirePermission = section.getString(cond + "require_permission", "");
        int minTargetsRequired = section.getInt(cond + "min_targets_required", 0);
        ShapeWaveMechanic.ShapeConditions conditions = new ShapeWaveMechanic.ShapeConditions(
            requireSneaking, requireHealthBelow, requirePermission, minTargetsRequired);

        double particleDensity = section.getDouble(base + "particle_density", 3.0);
        boolean animate = section.getBoolean(base + "animate", false);
        int animateTicks = section.getInt(base + "animate_ticks", 6);
        List<ProjectileMechanic.TrailEntry> fillParticles = parseTrailEntries(section, base + "fill_particles");
        Sound sound = resolveSound(section.getString(base + "sound"), "shape_wave");
        Sound soundHit = resolveSound(section.getString(base + "sound_hit"), "shape_wave");

        mechanic.setShapeWaveMechanic(trigger, cooldownSeconds, shape, maxTargets, range, angle, radius, height,
            minRadius, rays, arcDegrees, damage, fireDurationSeconds, knockback, effects, commands, selfEffects,
            selfDamage, selfHeal, conditions, particleDensity, animate, animateTicks, fillParticles, sound,
            soundHit);
    }

    private static void loadBowMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.bow")) {
            return;
        }

        String base = "Mechanics.bow.";

        BowMechanic.ArrowPassive arrowPassive = null;
        if (section.contains(base + "arrow_passive")) {
            String ap = base + "arrow_passive.";
            int fireTicks = section.getInt(ap + "fire_ticks", 0);
            double damageMultiplier = section.getDouble(ap + "damage_multiplier", 1.0);
            double velocityMultiplier = section.getDouble(ap + "velocity_multiplier", 1.0);
            int knockback = section.getInt(ap + "knockback", 0);
            int piercing = section.getInt(ap + "piercing", 0);
            boolean critical = section.getBoolean(ap + "critical", false);
            boolean glowing = section.getBoolean(ap + "glowing", false);
            List<AreaAbilityMechanic.AbilityEffect> hitEffects = parseAbilityEffects(section, ap + "hit_effects");
            double hitDamageBonus = section.getDouble(ap + "hit_damage_bonus", 0.0);
            int hitFireDuration = section.getInt(ap + "hit_fire_duration", 0);
            double hitExplosionRadius = section.getDouble(ap + "hit_explosion_radius", 0.0);
            double hitExplosionDamage = section.getDouble(ap + "hit_explosion_damage", 0.0);
            List<String> hitCommands = section.getStringList(ap + "hit_commands");
            List<ProjectileMechanic.TrailEntry> hitParticles = parseTrailEntries(section, ap + "hit_particles");
            Sound hitSound = resolveSound(section.getString(ap + "hit_sound"), "bow");
            List<ProjectileMechanic.TrailEntry> launchParticles = parseTrailEntries(section, ap + "launch_particles");
            Sound launchSound = resolveSound(section.getString(ap + "launch_sound"), "bow");

            arrowPassive = new BowMechanic.ArrowPassive(fireTicks, damageMultiplier, velocityMultiplier, knockback,
                piercing, critical, glowing, hitEffects, hitDamageBonus, hitFireDuration, hitExplosionRadius,
                hitExplosionDamage, hitCommands, hitParticles, hitSound, launchParticles, launchSound);
        }

        BowMechanic.SpecialShot specialShot = null;
        if (section.contains(base + "special_shot")) {
            String ss = base + "special_shot.";
            int cooldownSeconds = parseCooldownSeconds(section, ss + "cooldown", 0);
            String type = section.getString(ss + "type", "fireball").toLowerCase();
            double yield = section.getDouble(ss + "yield", 2.0);
            boolean incendiary = section.getBoolean(ss + "incendiary", false);
            double speed = section.getDouble(ss + "speed", 1.5);
            double range = section.getDouble(ss + "range", 30.0);
            double damageLightning = section.getDouble(ss + "damage_lightning", 1.0);
            int count = section.getInt(ss + "count", 5);
            double spreadAngle = section.getDouble(ss + "spread_angle", 15.0);

            ProjectileMechanic projectileConfig = null;
            if (section.contains(ss + "projectile_config")) {
                projectileConfig = parseProjectile(section, ss + "projectile_config.");
            }

            String cond = ss + "conditions.";
            String requirePermission = section.getString(cond + "require_permission", "");
            boolean requireArrows = section.getBoolean(cond + "require_arrows", false);
            int requireHealthBelow = section.getInt(cond + "require_health_below", 100);
            BowMechanic.SpecialConditions conditions =
                new BowMechanic.SpecialConditions(requirePermission, requireArrows, requireHealthBelow);

            List<ProjectileMechanic.TrailEntry> launchParticles =
                parseTrailEntries(section, ss + "special_launch_particles");
            Sound launchSound = resolveSound(section.getString(ss + "special_launch_sound"), "bow");
            String cooldownMessage = section.getString(ss + "special_cooldown_message",
                "<red>Noch <bold>{remaining}s</bold> Cooldown!");

            specialShot = new BowMechanic.SpecialShot(cooldownSeconds, type, yield, incendiary, speed, range,
                damageLightning, count, spreadAngle, projectileConfig, conditions, launchParticles, launchSound,
                cooldownMessage);
        }

        if (arrowPassive == null && specialShot == null) {
            return;
        }
        mechanic.setBowMechanic(new BowMechanic(arrowPassive, specialShot));
    }

    /**
     * Loads the MMO-style {@link DashMechanic}. Keyed on {@code Mechanics.dash.mode} so it does not
     * collide with the legacy {@code Mechanics.dash.power} mechanic ({@link #loadDashMechanic}).
     */
    private static void loadDashAbilityMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.dash.mode")) {
            return;
        }

        String base = "Mechanics.dash.";
        String trigger = section.getString(base + "trigger", "right_click").toLowerCase();
        String mode = section.getString(base + "mode", "flight").toLowerCase();
        String direction = section.getString(base + "direction", "look").toLowerCase();
        int cooldownSeconds = parseCooldownSeconds(section, base + "cooldown", 0);
        int durationTicks = section.getInt(base + "duration", 40);
        double speed = section.getDouble(base + "speed", 2.5);

        int charges = Math.max(1, section.getInt(base + "charges", 1));
        int chargeRechargeSeconds = section.getInt(base + "charge_recharge_seconds", 8);

        List<DashMechanic.PhaseEffect> phaseEffects = parsePhaseEffects(section, base + "phase_effects");
        int phaseInvincibilityTicks = section.getInt(base + "phase_invincibility_ticks", 0);
        boolean glowDuringDash = section.getBoolean(base + "glow_during_dash", false);

        List<ProjectileMechanic.TrailEntry> phaseParticles = parseTrailEntries(section, base + "phase_particles");
        int trailIntervalTicks = section.getInt(base + "trail_interval_ticks", 1);

        List<AreaAbilityMechanic.AbilityEffect> activateEffects =
            parseAbilityEffects(section, base + "activate_effects");
        double activateSelfDamage = section.getDouble(base + "activate_self_damage", 0.0);

        double impactRadius = section.getDouble(base + "impact_radius", 0.0);
        double impactDamage = section.getDouble(base + "impact_damage", 0.0);
        int impactDelayTicks = section.getInt(base + "impact_delay_ticks", 10);
        List<AreaAbilityMechanic.AbilityEffect> impactEffects =
            parseAbilityEffects(section, base + "impact_effects");
        List<TeleportMechanic.ParticleEntry> impactParticles =
            parseParticleEntries(section, base + "impact_particles");
        Sound impactSound = resolveSound(section.getString(base + "impact_sound"), "dash");

        String cond = base + "conditions.";
        boolean requireSneaking = section.getBoolean(cond + "require_sneaking", false);
        boolean requireSprinting = section.getBoolean(cond + "require_sprinting", false);
        int requireHealthBelow = section.getInt(cond + "require_health_below", 100);
        String requirePermission = section.getString(cond + "require_permission", "");
        boolean requireOnGround = section.getBoolean(cond + "require_on_ground", false);
        boolean requireInAir = section.getBoolean(cond + "require_in_air", false);
        DashMechanic.DashConditions conditions = new DashMechanic.DashConditions(requireSneaking, requireSprinting,
            requireHealthBelow, requirePermission, requireOnGround, requireInAir);

        List<ProjectileMechanic.TrailEntry> activateParticles =
            parseTrailEntries(section, base + "activate_particles");
        Sound activateSound = resolveSound(section.getString(base + "activate_sound"), "dash");

        mechanic.setDashMechanic(new DashMechanic(trigger, mode, direction, cooldownSeconds, durationTicks, speed,
            charges, chargeRechargeSeconds, phaseEffects, phaseInvincibilityTicks, glowDuringDash, phaseParticles,
            trailIntervalTicks, activateEffects, activateSelfDamage, impactRadius, impactDamage, impactDelayTicks,
            impactEffects, impactParticles, impactSound, conditions, activateParticles, activateSound));
    }

    /** Parses a phase-effect list whose durations are given in ticks (key {@code duration_ticks}). */
    private static List<DashMechanic.PhaseEffect> parsePhaseEffects(ConfigurationSection section, String path) {
        List<DashMechanic.PhaseEffect> list = new ArrayList<>();
        for (Map<?, ?> entry : section.getMapList(path)) {
            Object typeRaw = entry.get("type");
            if (typeRaw == null) {
                continue;
            }
            PotionEffectType type = resolvePotionEffectType(String.valueOf(typeRaw));
            if (type == null) {
                NexoAddon.getInstance().getLogger().warning("Invalid PotionEffectType for dash: " + typeRaw);
                continue;
            }
            int amplifier = (entry.get("amplifier") instanceof Number n) ? n.intValue() : 0;
            int durationTicks = (entry.get("duration_ticks") instanceof Number n) ? n.intValue() : 20;
            list.add(new DashMechanic.PhaseEffect(type, amplifier, durationTicks));
        }
        return list;
    }

    private static void loadParticleAuraMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.particle_aura")) {
            return;
        }

        String base = "Mechanics.particle_aura.";
        String slot = section.getString(base + "slot", "offhand").toLowerCase();
        int intervalTicks = section.getInt(base + "interval_ticks", 2);

        String cond = base + "conditions.";
        boolean requireSneaking = section.getBoolean(cond + "require_sneaking", false);
        boolean requireSprinting = section.getBoolean(cond + "require_sprinting", false);
        Set<String> worlds = new HashSet<>(section.getStringList(cond + "worlds"));
        ParticleAuraMechanic.AuraConditions conditions =
            new ParticleAuraMechanic.AuraConditions(requireSneaking, requireSprinting, worlds);

        List<ParticleAuraMechanic.AuraLayer> layers = parseAuraLayers(section, base + "layers", "particle_aura");

        if (layers.isEmpty()) {
            return;
        }

        mechanic.setParticleAuraMechanic(slot, intervalTicks, conditions, layers);
    }

    private static List<ParticleAuraMechanic.AuraLayer> parseAuraLayers(ConfigurationSection section, String path,
        String context) {
        List<ParticleAuraMechanic.AuraLayer> layers = new ArrayList<>();
        for (Map<?, ?> entry : section.getMapList(path)) {
            Object shapeRaw = entry.get("shape");
            String shape = shapeRaw == null ? "ring" : String.valueOf(shapeRaw).toLowerCase();
            Object particleRaw = entry.get("particle");
            Particle particle = particleRaw == null ? null : resolveParticle(String.valueOf(particleRaw), context);
            if (particle == null) {
                NexoAddon.getInstance().getLogger()
                    .warning("Invalid or missing Particle for " + context + " layer: " + particleRaw);
                continue;
            }
            double radius = numberOr(entry.get("radius"), 1.0);
            int count = (int) numberOr(entry.get("count"), 1);
            double rotationSpeed = numberOr(entry.get("rotation_speed"), 0.1);
            double yOffset = numberOr(entry.get("y_offset"), 0.0);
            double height = numberOr(entry.get("height"), 2.0);
            int orbCount = (int) numberOr(entry.get("orb_count"), 3);
            boolean onlyOnSprint = entry.get("only_on_sprint") instanceof Boolean b && b;
            boolean onlyOnSneak = entry.get("only_on_sneak") instanceof Boolean b && b;
            boolean onlyOnDamage = entry.get("only_on_damage") instanceof Boolean b && b;
            double countSprintMultiplier = numberOr(entry.get("count_sprint_multiplier"), 1.0);
            Object dustColorRaw = entry.get("dust_color");
            Color dustColor = dustColorRaw != null ? parseColor(String.valueOf(dustColorRaw)) : null;
            Object dustColorToRaw = entry.get("dust_color_to");
            Color dustColorTo = dustColorToRaw != null ? parseColor(String.valueOf(dustColorToRaw)) : null;
            float dustSize = (float) numberOr(entry.get("dust_size"), 1.0);
            double topRadius = numberOr(entry.get("top_radius"), -1.0);
            double turns = numberOr(entry.get("turns"), 2.0);
            boolean clockwise = entry.get("clockwise") instanceof Boolean b && b;
            double scatter = numberOr(entry.get("scatter"), 0.0);
            int scatterCount = (int) numberOr(entry.get("scatter_count"), 0);

            layers.add(new ParticleAuraMechanic.AuraLayer(shape, particle, radius, count, rotationSpeed, yOffset,
                height, orbCount, onlyOnSprint, onlyOnSneak, onlyOnDamage, countSprintMultiplier,
                dustColor, dustColorTo, dustSize, topRadius, turns, clockwise, scatter, scatterCount));
        }
        return layers;
    }

    private static void loadBlockTriggerLaunchMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.block_trigger_launch")) {
            return;
        }

        String base = "Mechanics.block_trigger_launch.";
        int activationCooldown = (int) Math.round(section.getDouble(base + "activation_cooldown", 0));
        int duration = (int) Math.round(section.getDouble(base + "duration", 8));
        double perLaunchCooldown = section.getDouble(base + "per_launch_cooldown", 0.3);

        Set<Material> triggerBlocks = new HashSet<>();
        for (String raw : section.getStringList(base + "trigger_blocks")) {
            try {
                triggerBlocks.add(Material.valueOf(raw.toUpperCase()));
            } catch (IllegalArgumentException e) {
                NexoAddon.getInstance().getLogger()
                    .warning("Invalid Material for block_trigger_launch trigger_blocks: " + raw);
            }
        }

        int checkBlockOffset = section.getInt(base + "check_block_offset", 0);
        double launchPower = section.getDouble(base + "launch_power", 1.0);
        double horizontalPower = section.getDouble(base + "horizontal_power", 0.0);
        String horizontalSource = section.getString(base + "horizontal_source", "movement").toLowerCase();

        List<AreaAbilityMechanic.AbilityEffect> activeEffects = parseAbilityEffects(section, base + "active_effects");
        List<AreaAbilityMechanic.AbilityEffect> launchEffects = parseAbilityEffects(section, base + "launch_effects");
        int noFallDamageTicks = section.getInt(base + "no_fall_damage_ticks", 0);

        List<ParticleAuraMechanic.AuraLayer> auraLayers =
            parseAuraLayers(section, base + "aura_layers", "block_trigger_launch");
        List<BlockTriggerLaunchMechanic.LaunchParticle> launchParticles =
            parseLaunchParticles(section, base + "launch_particles");
        List<BlockTriggerLaunchMechanic.LaunchParticle> activateParticles =
            parseLaunchParticles(section, base + "activate_particles");

        Sound launchSound = resolveSound(section.getString(base + "launch_sound"), "block_trigger_launch");
        Sound activateSound = resolveSound(section.getString(base + "activate_sound"), "block_trigger_launch");
        boolean showActionBar = section.getBoolean(base + "action_bar", true);

        mechanic.setBlockTriggerLaunchMechanic(activationCooldown, duration, perLaunchCooldown, triggerBlocks,
            checkBlockOffset, launchPower, horizontalPower, horizontalSource, activeEffects, launchEffects,
            noFallDamageTicks, auraLayers, launchParticles, launchSound, activateParticles, activateSound,
            showActionBar);
    }

    private static List<BlockTriggerLaunchMechanic.LaunchParticle> parseLaunchParticles(ConfigurationSection section,
        String path) {
        List<BlockTriggerLaunchMechanic.LaunchParticle> list = new ArrayList<>();
        for (Map<?, ?> entry : section.getMapList(path)) {
            Object particleRaw = entry.get("particle");
            if (particleRaw == null) {
                continue;
            }
            Particle particle = resolveParticle(String.valueOf(particleRaw), "block_trigger_launch");
            if (particle == null) {
                continue;
            }
            int count = (entry.get("count") instanceof Number n) ? n.intValue() : 1;
            double offset = (entry.get("offset") instanceof Number n) ? n.doubleValue() : 0.0;
            list.add(new BlockTriggerLaunchMechanic.LaunchParticle(particle, count, offset));
        }
        return list;
    }

    private static void loadWitherSkullMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.witherskull")) {
            return;
        }
        String base = "Mechanics.witherskull.";
        String trigger = section.getString(base + "trigger", "right_click").toLowerCase();
        boolean charged = section.getBoolean(base + "charged", false);
        int cooldownSeconds = parseCooldownSeconds(section, base + "cooldown", 0);
        double velocity = section.getDouble(base + "velocity", 1.5);
        Sound sound = resolveSound(section.getString(base + "sound"), "witherskull");

        mechanic.setWitherSkullMechanic(trigger, charged, cooldownSeconds, velocity, sound);
    }

    private static void loadThorMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.thor")) {
            return;
        }
        String base = "Mechanics.thor.";
        String trigger = section.getString(base + "trigger", "right_click").toLowerCase();
        int lightningBoltsAmount = section.getInt(base + "lightning_bolts_amount", 1);
        double randomLocationVariation = section.getDouble(base + "random_location_variation", 0.0);
        double range = section.getDouble(base + "range", 40.0);
        int cooldownSeconds = parseCooldownSeconds(section, base + "cooldown", 0);
        boolean visualOnly = section.getBoolean(base + "visual_only", false);
        Sound sound = resolveSound(section.getString(base + "sound"), "thor");

        mechanic.setThorMechanic(trigger, lightningBoltsAmount, randomLocationVariation, range, cooldownSeconds,
            visualOnly, sound);
    }

    private static void loadBetterMineMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.better_mine")) {
            return;
        }
        String base = "Mechanics.better_mine.";
        boolean enabled = section.getBoolean(base + "enabled", true);

        BetterMineMechanic.FasterMining fasterMining = null;
        if (section.contains(base + "faster_mining")) {
            boolean fasterMiningEnabled = section.getBoolean(base + "faster_mining.enabled", true);
            double percentage = section.getDouble(base + "faster_mining.percentage", 0.0);
            List<Material> blocks = new ArrayList<>();
            for (String s : section.getStringList(base + "faster_mining.blocks")) {
                Material material = Material.matchMaterial(s);
                if (material != null) {
                    blocks.add(material);
                }
            }
            fasterMining = new BetterMineMechanic.FasterMining(fasterMiningEnabled, percentage, blocks);
        }

        BetterMineMechanic.BonusDrops bonusDrops = null;
        if (section.contains(base + "bonus_drops")) {
            boolean bonusDropsEnabled = section.getBoolean(base + "bonus_drops.enabled", true);
            double chance = section.getDouble(base + "bonus_drops.chance", 0.0);
            double multiplier = section.getDouble(base + "bonus_drops.multiplier", 2.0);
            List<Material> blocks = new ArrayList<>();
            for (String s : section.getStringList(base + "bonus_drops.blocks")) {
                Material material = Material.matchMaterial(s);
                if (material != null) {
                    blocks.add(material);
                }
            }
            bonusDrops = new BetterMineMechanic.BonusDrops(bonusDropsEnabled, chance, multiplier, blocks);
        }

        mechanic.setBetterMineMechanic(enabled, fasterMining, bonusDrops);
    }

    private static void loadTemporaryBlocksMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.temporary_blocks")) return;
        try {
            mechanic.setTemporaryBlocksMechanic(TemporaryBlocksMechanic.fromSection(
                section.getConfigurationSection("Mechanics.temporary_blocks")));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid temporary_blocks for item '" + section.getName()
                + "' at Mechanics.temporary_blocks: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    private static void loadBlockStateMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.block_state")) return;
        try {
            mechanic.setBlockStateMechanic(BlockStateMechanic.fromSection(
                section.getConfigurationSection("Mechanics.block_state")));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid block_state for item '" + section.getName()
                + "' at Mechanics.block_state: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    private static void loadBlockTransformMechanic(ConfigurationSection section, Mechanics mechanic) {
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

    private static void loadInventoryTransformMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.inventory_transform")) {
            return;
        }
        String itemName = section.getName();
        ConfigurationSection base = section.getConfigurationSection("Mechanics.inventory_transform");
        if (base == null) {
            NexoAddon.getInstance().getLogger().warning("inventory_transform of '" + itemName
                + "' must be a section with 'recipes' - mechanic not loaded");
            return;
        }

        List<InventoryTransformMechanic.Recipe> recipes = new ArrayList<>();
        int index = 0;
        for (Map<?, ?> entry : base.getMapList("recipes")) {
            index++;
            String name = entry.get("name") != null ? entry.get("name").toString() : "#" + index;
            String where = "inventory_transform of '" + itemName + "', recipe '" + name + "'";
            List<InventoryTransformMechanic.Entry> inputs = parseInventoryEntries(entry.get("inputs"), "inputs", where);
            List<InventoryTransformMechanic.Entry> outputs = parseInventoryEntries(entry.get("outputs"), "outputs", where);
            if (inputs == null || outputs == null) {
                NexoAddon.getInstance().getLogger().warning(where + " skipped");
                continue;
            }
            recipes.add(new InventoryTransformMechanic.Recipe(name, inputs, outputs));
        }
        if (recipes.isEmpty()) {
            NexoAddon.getInstance().getLogger().warning("inventory_transform of '" + itemName
                + "' has no valid recipes - mechanic not loaded");
            return;
        }

        int cooldownSeconds = parseCooldownSeconds(section, "Mechanics.inventory_transform.cooldown", 0);
        Sound sound = resolveSound(base.getString("sound"), "inventory_transform");
        MechanicLimits limits = MechanicLimits.fromSection(base);
        mechanic.setInventoryTransformMechanic(cooldownSeconds, recipes, sound,
            inventoryMessage(base, "success", InventoryTransformMechanic.DEFAULT_SUCCESS),
            inventoryMessage(base, "missing", InventoryTransformMechanic.DEFAULT_MISSING),
            inventoryMessage(base, "no_space", InventoryTransformMechanic.DEFAULT_NO_SPACE), limits);
    }

    /** {@code messages.<key>}: fehlt der Key, gilt der Default; ein leerer Text schaltet die Meldung ab. */
    private static String inventoryMessage(ConfigurationSection base, String key, String defaultText) {
        String text = base.getString("messages." + key, defaultText);
        return text == null || text.isBlank() ? null : text;
    }

    /**
     * Liest {@code inputs}/{@code outputs} eines Rezepts. Ein einziger ungültiger Eintrag macht das ganze Rezept
     * ungültig ({@code null}) - ein verworfener Eintrag würde sonst Zutaten gratis machen oder Ausgaben verschlucken.
     * Gleiche Items innerhalb einer Liste werden zusammengezählt.
     */
    private static List<InventoryTransformMechanic.Entry> parseInventoryEntries(Object raw, String key, String where) {
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            NexoAddon.getInstance().getLogger().warning(where + ": '" + key + "' must be a non-empty list");
            return null;
        }
        Map<String, InventoryTransformMechanic.Entry> merged = new LinkedHashMap<>();
        int position = 0;
        for (Object element : list) {
            position++;
            String entryWhere = where + ", " + key + " entry #" + position;
            if (!(element instanceof Map<?, ?> map)) {
                NexoAddon.getInstance().getLogger().warning(entryWhere + ": expected 'item' and 'amount'");
                return null;
            }
            InventoryTransformMechanic.ItemRef item;
            try {
                item = InventoryTransformMechanic.ItemRef.parse(map.get("item"));
            } catch (IllegalArgumentException e) {
                NexoAddon.getInstance().getLogger().warning(entryWhere + ": " + e.getMessage());
                return null;
            }
            Integer amount = parsePositiveAmount(map.get("amount"));
            if (amount == null) {
                NexoAddon.getInstance().getLogger().warning(entryWhere + ": 'amount' must be a positive whole number"
                    + " (got " + map.get("amount") + ")");
                return null;
            }
            String id = item.toString();
            InventoryTransformMechanic.Entry previous = merged.get(id);
            long total = previous != null ? (long) previous.amount() + amount : amount;
            if (total > 100_000) {
                NexoAddon.getInstance().getLogger().warning(entryWhere + ": total amount of " + id + " exceeds 100000");
                return null;
            }
            merged.put(id, new InventoryTransformMechanic.Entry(item, (int) total));
        }
        return new ArrayList<>(merged.values());
    }

    private static Integer parsePositiveAmount(Object raw) {
        int value;
        if (raw instanceof Number number) {
            if (number.doubleValue() != Math.rint(number.doubleValue())) {
                return null;
            }
            value = number.intValue();
        } else if (raw instanceof String text) {
            try {
                value = Integer.parseInt(text.trim());
            } catch (NumberFormatException e) {
                return null;
            }
        } else {
            return null;
        }
        return value > 0 ? value : null;
    }

    private static void loadModeSwitchMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.mode_switch")) {
            return;
        }
        String base = "Mechanics.mode_switch.";
        String trigger = section.getString(base + "trigger", ModeSwitchMechanic.TRIGGER_SHIFT_RIGHT_CLICK).toLowerCase();
        if (!trigger.equals(ModeSwitchMechanic.TRIGGER_RIGHT_CLICK)
            && !trigger.equals(ModeSwitchMechanic.TRIGGER_SHIFT_RIGHT_CLICK)) {
            NexoAddon.getInstance().getLogger().warning("Invalid mode_switch trigger '" + trigger
                + "' (right_click|shift_right_click) - mechanic not loaded");
            return;
        }
        int cooldownSeconds = parseCooldownSeconds(section, base + "cooldown", 1);

        List<ModeSwitchMechanic.Mode> modes = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (Map<?, ?> entry : section.getMapList(base + "modes")) {
            Object rawName = entry.get("name");
            String name = rawName == null ? "" : String.valueOf(rawName);
            if (name.isBlank() || !names.add(name)) {
                NexoAddon.getInstance().getLogger().warning("mode_switch mode without unique name ('" + name
                    + "') - skipped");
                continue;
            }

            Map<Enchantment, Integer> enchantments = new LinkedHashMap<>();
            if (entry.get("enchantments") instanceof Map<?, ?> rawEnchants) {
                for (Map.Entry<?, ?> e : rawEnchants.entrySet()) {
                    String key = String.valueOf(e.getKey()).toLowerCase();
                    NamespacedKey namespacedKey = NamespacedKey.fromString(key.contains(":") ? key : "minecraft:" + key);
                    Enchantment enchantment = namespacedKey == null ? null : Registry.ENCHANTMENT.get(namespacedKey);
                    int level = e.getValue() instanceof Number number ? number.intValue() : 0;
                    if (enchantment == null || level <= 0) {
                        NexoAddon.getInstance().getLogger().warning("Invalid mode_switch enchantment '" + e.getKey()
                            + ": " + e.getValue() + "' in mode '" + name + "' - skipped");
                        continue;
                    }
                    enchantments.put(enchantment, level);
                }
            }

            Object rawLore = entry.get("lore");
            String lore = rawLore == null || String.valueOf(rawLore).isBlank() ? null : String.valueOf(rawLore);
            Sound sound = resolveSound(entry.get("sound") == null ? null : String.valueOf(entry.get("sound")),
                "mode_switch");
            modes.add(new ModeSwitchMechanic.Mode(name, enchantments, lore, sound));
        }
        if (modes.size() < 2) {
            NexoAddon.getInstance().getLogger().warning("mode_switch needs at least 2 valid modes - mechanic not loaded");
            return;
        }

        mechanic.setModeSwitchMechanic(trigger, cooldownSeconds, modes);
    }

    private static void loadContainerSortMechanic(ConfigurationSection section, Mechanics mechanic) {
        ConfigurationSection base = section.getConfigurationSection("Mechanics.container_sort");
        if (base == null) return;
        ContainerSortPlanner.Mode mode;
        try {
            mode = ContainerSortPlanner.Mode.valueOf(base.getString("mode", "type").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            NexoAddon.getInstance().getLogger().warning("Invalid container_sort.mode for '" + section.getName()
                + "' (expected type or amount) - mechanic not loaded");
            return;
        }
        Map<String, String> messages = new HashMap<>();
        for (String key : ContainerSortMechanic.DEFAULT_MESSAGES.keySet()) {
            if (base.isString("messages." + key)) messages.put(key, base.getString("messages." + key));
        }
        String permission = base.getString("permission");
        mechanic.setContainerSortMechanic(new ContainerSortMechanic(mode,
            parseCooldownSeconds(base, "cooldown", 0), permission == null || permission.isBlank() ? null : permission,
            resolveSound(base.getString("sound"), "container_sort"), Map.copyOf(messages), MechanicLimits.fromSection(base)));
    }

    private static void loadBlockLocatorMechanic(ConfigurationSection section, Mechanics mechanic) {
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

    private static void loadMobPullMechanic(ConfigurationSection section, Mechanics mechanic) {
        ConfigurationSection base = section.getConfigurationSection("Mechanics.mob_pull");
        if (base == null) return;
        try {
            Set<EntityType> entities = new HashSet<>();
            if (base.contains("entities") && !base.isList("entities")) throw new IllegalArgumentException("entities must be a list");
            for (Object entry : base.getList("entities", List.of())) {
                if (!(entry instanceof String name)) throw new IllegalArgumentException("entities entries must be entity names");
                EntityType type = EntityType.valueOf(name.toUpperCase(Locale.ROOT));
                if (type.getEntityClass() == null || !org.bukkit.entity.Mob.class.isAssignableFrom(type.getEntityClass())) {
                    throw new IllegalArgumentException("Not a Mob entity type: " + name);
                }
                entities.add(type);
            }
            for (String key : List.of("range", "strength", "min_distance", "max_velocity")) {
                if (base.contains(key) && !(base.get(key) instanceof Number)) throw new IllegalArgumentException(key + " must be numeric");
            }
            mechanic.setMobPullMechanic(new MobPullMechanic(base.getDouble("range", 16), base.getDouble("strength", 1),
                base.getDouble("min_distance", 2), base.getDouble("max_velocity", 2), entities,
                parseCooldownSeconds(base, "cooldown", 5), MechanicLimits.fromSection(base)));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid mob_pull for '" + section.getName()
                + "' - mechanic not loaded: " + error.getMessage());
        }
    }

    private static void loadPortableInventoryMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.portable_inventory")) {
            return;
        }
        String base = "Mechanics.portable_inventory.";
        String typeRaw = section.getString(base + "type", "WORKBENCH");
        InventoryType type;
        try {
            type = InventoryType.valueOf(typeRaw.toUpperCase());
        } catch (IllegalArgumentException e) {
            NexoAddon.getInstance().getLogger().warning("Invalid portable_inventory type '" + typeRaw
                + "' - mechanic not loaded");
            return;
        }

        String titleRaw = section.getString(base + "title");
        Component title = titleRaw == null || titleRaw.isEmpty()
            ? type.defaultTitle() : MiniMessage.miniMessage().deserialize(titleRaw);

        if (section.contains(base + "require_not_in_combat")) {
            NexoAddon.getInstance().getLogger().warning("portable_inventory.require_not_in_combat is not supported "
                + "(no combat tag in NexoAddon) - ignored");
        }

        int cooldownSeconds = parseCooldownSeconds(section, base + "cooldown", 0);
        boolean cancelBlockInteraction = section.getBoolean(base + "cancel_block_interaction", false);
        String permission = section.getString(base + "permission", section.getString(base + "require_permission", ""));
        MechanicLimits limits = MechanicLimits.fromSection(section.getConfigurationSection("Mechanics.portable_inventory"));

        mechanic.setPortableInventoryMechanic(
            new zone.vao.nexoAddon.items.mechanics.InventoryType(type, title), cooldownSeconds,
            cancelBlockInteraction, permission == null || permission.isBlank() ? null : permission, limits);
    }

    private static void loadDurabilityRegenMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.durability_regen")) {
            return;
        }
        String base = "Mechanics.durability_regen.";
        String slot = section.getString(base + "slot", "offhand").toLowerCase();
        if (!DurabilityRegenMechanic.SLOTS.contains(slot)) {
            NexoAddon.getInstance().getLogger().warning("Invalid durability_regen slot '" + slot
                + "' (mainhand|offhand|armor_head|armor_chest|armor_legs|armor_feet) - mechanic not loaded");
            return;
        }
        String target = section.getString(base + "target", "mainhand").toLowerCase();
        if (!DurabilityRegenMechanic.TARGETS.contains(target)) {
            NexoAddon.getInstance().getLogger().warning("Invalid durability_regen target '" + target
                + "' (mainhand|offhand|both) - mechanic not loaded");
            return;
        }
        int intervalSeconds = Math.max(1, section.getInt(base + "interval_seconds", 10));
        int amount = Math.max(1, section.getInt(base + "amount", 1));
        boolean excludeSelf = section.getBoolean(base + "exclude_self", true);

        DurabilityRegenMechanic.ItemFilter whitelist = parseItemFilter(section.getStringList(base + "whitelist"), "whitelist");
        DurabilityRegenMechanic.ItemFilter blacklist = parseItemFilter(section.getStringList(base + "blacklist"), "blacklist");
        MechanicLimits limits = MechanicLimits.fromSection(section.getConfigurationSection("Mechanics.durability_regen"));

        mechanic.setDurabilityRegenMechanic(slot, target, intervalSeconds, amount, excludeSelf, whitelist, blacklist, limits);
    }

    private static void loadDamageGuardMechanic(ConfigurationSection section, Mechanics mechanic) {
        mechanic.setDamageGuardMechanic(DamageGuardMechanic.load(section, mechanic.getId(),
            message -> NexoAddon.getInstance().getLogger().warning(message)));
    }

    private static void loadEventTriggerMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.event_trigger")) {
            return;
        }
        String base = "Mechanics.event_trigger.";

        EventTriggerMechanic.OnKill onKill = null;
        if (section.contains(base + "on_kill")) {
            String kill = base + "on_kill.";
            List<EventTriggerMechanic.KillEffect> effects = new ArrayList<>();
            for (Map<?, ?> entry : section.getMapList(kill + "effects")) {
                Object typeRaw = entry.get("type");
                if (typeRaw == null) {
                    continue;
                }
                PotionEffectType type = resolvePotionEffectType(String.valueOf(typeRaw));
                if (type == null) {
                    NexoAddon.getInstance().getLogger().warning("Invalid PotionEffectType for event_trigger: " + typeRaw);
                    continue;
                }
                int amplifier = (entry.get("amplifier") instanceof Number n) ? n.intValue() : 0;
                int duration = (entry.get("duration") instanceof Number n) ? n.intValue() : 1;
                double chance = (entry.get("chance") instanceof Number n) ? n.doubleValue() : 1.0;
                effects.add(new EventTriggerMechanic.KillEffect(type, amplifier, duration, chance));
            }
            List<String> commands = section.getStringList(kill + "commands");
            List<String> rawFilter = section.getStringList(kill + "mob_filter");
            Set<EntityType> filter = parseEntityTypes(rawFilter);
            if (effects.isEmpty() && commands.isEmpty()) {
                NexoAddon.getInstance().getLogger()
                    .warning("event_trigger.on_kill has no valid effects or commands - on_kill not loaded");
            } else if (!rawFilter.isEmpty() && filter.isEmpty()) {
                // An all-invalid filter must not silently become "all mobs".
                NexoAddon.getInstance().getLogger()
                    .warning("event_trigger.on_kill.mob_filter has no valid entity types - on_kill not loaded");
            } else {
                onKill = new EventTriggerMechanic.OnKill(filter,
                    section.getBoolean(kill + "include_players", false),
                    parseCooldownSeconds(section, kill + "cooldown", 0), effects, commands);
            }
        }

        EventTriggerMechanic.DamageModifier damageModifier = null;
        if (section.contains(base + "damage_modifier")) {
            String mod = base + "damage_modifier.";
            String worldTime = section.getString(mod + "world_time", EventTriggerMechanic.TIME_ANY).toLowerCase();
            double factor = section.getDouble(mod + "factor", 1.0);
            List<String> rawModFilter = section.getStringList(mod + "mob_filter");
            Set<EntityType> modFilter = parseEntityTypes(rawModFilter);
            if (!Set.of(EventTriggerMechanic.TIME_ANY, EventTriggerMechanic.TIME_DAY, EventTriggerMechanic.TIME_NIGHT)
                .contains(worldTime)) {
                NexoAddon.getInstance().getLogger().warning("Invalid event_trigger world_time '" + worldTime
                    + "' (day|night|any) - damage_modifier not loaded");
            } else if (factor < 0) {
                NexoAddon.getInstance().getLogger()
                    .warning("event_trigger.damage_modifier.factor must be >= 0 - damage_modifier not loaded");
            } else if (!rawModFilter.isEmpty() && modFilter.isEmpty()) {
                NexoAddon.getInstance().getLogger()
                    .warning("event_trigger.damage_modifier.mob_filter has no valid entity types - damage_modifier not loaded");
            } else {
                Set<Biome> biomes = new HashSet<>();
                for (String raw : section.getStringList(mod + "biomes")) {
                    Biome biome = resolveBiome(raw);
                    if (biome != null) {
                        biomes.add(biome);
                    } else {
                        NexoAddon.getInstance().getLogger().warning("Invalid Biome for event_trigger: " + raw);
                    }
                }
                damageModifier = new EventTriggerMechanic.DamageModifier(worldTime, factor, modFilter, biomes);
            }
        }

        EventTriggerMechanic.OnDamage onDamage = IncomingDamageConfig.load(section, mechanic.getId(),
            ItemConfigUtil::resolvePotionEffectType, message -> NexoAddon.getInstance().getLogger().warning(message));
        if (onKill == null && damageModifier == null && onDamage == null) {
            return;
        }
        mechanic.setEventTriggerMechanic(onKill, damageModifier, onDamage);
    }

    private static void loadGrowthMechanic(ConfigurationSection section, Mechanics mechanic) {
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

    private static void loadTotemMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.totem")) {
            return;
        }
        String base = "Mechanics.totem.";
        String slot = section.getString(base + "slot", TotemMechanic.SLOT_OFFHAND).toLowerCase();
        if (!TotemMechanic.SLOTS.contains(slot)) {
            NexoAddon.getInstance().getLogger().warning("Invalid totem slot '" + slot
                + "' (offhand|mainhand|any|inventory) - mechanic not loaded");
            return;
        }
        double healTo = section.getDouble(base + "heal_to", 1.0);
        int invulnerableTicks = Math.max(0, section.getInt(base + "invulnerable_ticks", 0));
        int cooldownSeconds = parseCooldownSeconds(section, base + "cooldown", 0);
        boolean preferOverVanilla = section.getBoolean(base + "prefer_over_vanilla", false);

        List<TotemMechanic.TotemEffect> effects = new ArrayList<>();
        for (Map<?, ?> entry : section.getMapList(base + "effects")) {
            Object typeRaw = entry.get("type");
            if (typeRaw == null) {
                continue;
            }
            PotionEffectType type = resolvePotionEffectType(String.valueOf(typeRaw));
            if (type == null) {
                NexoAddon.getInstance().getLogger().warning("Invalid PotionEffectType for totem: " + typeRaw);
                continue;
            }
            int amplifier = (entry.get("amplifier") instanceof Number n) ? n.intValue() : 0;
            int duration = (entry.get("duration") instanceof Number n) ? n.intValue() : 1;
            effects.add(new TotemMechanic.TotemEffect(type, amplifier, duration));
        }

        Sound sound = resolveSound(section.getString(base + "sound"), "totem");
        Particle particle = resolveParticle(section.getString(base + "particle"), "totem");
        MechanicLimits limits = MechanicLimits.fromSection(section.getConfigurationSection("Mechanics.totem"));

        mechanic.setTotemMechanic(slot, healTo, invulnerableTicks, cooldownSeconds, preferOverVanilla, effects,
            sound, particle, limits);
    }

    private static void loadJobBoostMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.job_boost")) {
            return;
        }
        var log = NexoAddon.getInstance().getLogger();
        String base = "Mechanics.job_boost.";

        String slot = section.getString(base + "slot", "mainhand").toLowerCase();
        if (!JobBoostMechanic.SLOTS.contains(slot)) {
            log.warning("Invalid job_boost slot '" + slot
                + "' (mainhand|offhand|armor_head|armor_chest|armor_legs|armor_feet|any) - mechanic not loaded");
            return;
        }

        Set<String> jobs = parseJobKeys(section, base + "job", "job_boost");
        if (jobs == null) {
            return;
        }

        double xpMultiplier = section.getDouble(base + "xp_multiplier", 1.0);
        double moneyMultiplier = section.getDouble(base + "money_multiplier", 1.0);
        double perkChanceMultiplier = section.getDouble(base + "perk_chance_multiplier", 1.0);
        if (!Double.isFinite(xpMultiplier) || !Double.isFinite(moneyMultiplier)
            || !Double.isFinite(perkChanceMultiplier)
            || xpMultiplier < 1.0 || moneyMultiplier < 1.0 || perkChanceMultiplier < 1.0) {
            log.warning("job_boost xp_multiplier/money_multiplier/perk_chance_multiplier must be >= 1.0 - mechanic not loaded");
            return;
        }
        if (xpMultiplier == 1.0 && moneyMultiplier == 1.0 && perkChanceMultiplier == 1.0) {
            log.warning("job_boost has no multiplier above 1.0 - mechanic not loaded");
            return;
        }
        int minLevel = Math.max(1, section.getInt(base + "min_level", 1));
        int minPrestige = Math.max(0, section.getInt(base + "min_prestige", 0));

        JobBoostMechanic.StackMode stackMode = JobBoostMechanic.StackMode.parse(
            section.getString(base + "stack_mode", "highest"));
        if (stackMode == null) {
            log.warning("Invalid job_boost stack_mode (highest|sum) - mechanic not loaded");
            return;
        }
        double cap = section.getDouble(base + "cap", JobBoostMechanic.DEFAULT_CAP);
        cap = Double.isFinite(cap) ? Math.max(1.0, cap) : JobBoostMechanic.DEFAULT_CAP;

        List<String> rawBlocks = section.getStringList(base + "block_filter");
        JobBoostMechanic.BlockFilter blockFilter = parseJobBoostBlockFilter(rawBlocks);
        if (blockFilter == null) {
            log.warning("job_boost block_filter has no valid entry - mechanic not loaded");
            return;
        }

        Set<String> actionFilter = new HashSet<>();
        for (String action : section.getStringList(base + "action_filter")) {
            if (!action.isBlank()) {
                actionFilter.add(action.trim().toUpperCase());
            }
        }

        MechanicLimits limits = MechanicLimits.fromSection(section.getConfigurationSection("Mechanics.job_boost"));
        mechanic.setJobBoostMechanic(slot, jobs, xpMultiplier, moneyMultiplier, perkChanceMultiplier, minLevel,
            minPrestige, blockFilter, Set.copyOf(actionFilter), stackMode, cap, limits);
    }

    /**
     * Liest einen oder mehrere Jobnamen (String oder Liste). {@code any}/{@code all} oder fehlender Key = jeder Job
     * (leere Menge). {@code null} = es wurden Jobs angegeben, aber keiner ist gültig (Mechanic soll nicht laden).
     */
    private static Set<String> parseJobKeys(ConfigurationSection section, String path, String mechanicName) {
        var log = NexoAddon.getInstance().getLogger();
        List<String> rawJobs = section.isList(path)
            ? section.getStringList(path) : List.of(section.getString(path, "any"));
        boolean anyJob = false;
        Set<String> jobs = new HashSet<>();
        for (String raw : rawJobs) {
            String key = JobSystemHook.normalize(raw);
            if (key.isEmpty()) {
                continue;
            }
            if (key.equals("any") || key.equals("all")) {
                anyJob = true;
            } else if (Boolean.FALSE.equals(JobSystemHook.isKnownJob(key))) {
                log.warning("Unknown job '" + raw + "' in " + mechanicName + " - ignored");
            } else {
                jobs.add(key);
            }
        }
        if (!anyJob && jobs.isEmpty()) {
            log.warning(mechanicName + " has no valid 'job' (use a job id or 'any') - not loaded");
            return null;
        }
        return anyJob ? Set.of() : Set.copyOf(jobs);
    }

    private static void loadJobTriggerMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.job_trigger")) {
            return;
        }
        var log = NexoAddon.getInstance().getLogger();
        String base = "Mechanics.job_trigger.";
        String slot = section.getString(base + "slot", "any").toLowerCase();
        if (!JobBoostMechanic.SLOTS.contains(slot)) {
            log.warning("Invalid job_trigger slot '" + slot
                + "' (mainhand|offhand|armor_head|armor_chest|armor_legs|armor_feet|any) - mechanic not loaded");
            return;
        }

        List<JobTriggerMechanic.Trigger> triggers = new ArrayList<>();
        int index = 0;
        for (Map<?, ?> entry : section.getMapList(base + "triggers")) {
            index++;
            String where = "job_trigger trigger #" + index;
            JobSystemHook.Kind kind = JobSystemHook.Kind.parse(String.valueOf(entry.get("on")));
            if (kind == null) {
                log.warning(where + ": 'on' must be level_up, prestige or order_complete - skipped");
                continue;
            }
            // Job: eigene Section-Kopie, damit dieselbe Parser-Logik wie bei job_boost gilt
            org.bukkit.configuration.MemoryConfiguration holder = new org.bukkit.configuration.MemoryConfiguration();
            holder.set("job", entry.get("job"));
            Set<String> jobs = parseJobKeys(holder, "job", where);
            if (jobs == null) {
                continue;
            }
            List<String> commands = new ArrayList<>();
            if (entry.get("commands") instanceof List<?> rawCommands) {
                for (Object command : rawCommands) {
                    if (command != null && !command.toString().isBlank()) {
                        commands.add(command.toString().trim());
                    }
                }
            }
            String message = entry.get("message") == null ? null : entry.get("message").toString();
            Sound sound = entry.get("sound") == null ? null : resolveSound(entry.get("sound").toString(), "job_trigger");
            if (commands.isEmpty() && (message == null || message.isBlank()) && sound == null) {
                log.warning(where + " has no commands, message or sound - skipped");
                continue;
            }
            triggers.add(new JobTriggerMechanic.Trigger(kind, jobs, parseIntSet(entry.get("levels")),
                parseIntSet(entry.get("prestiges")), List.copyOf(commands), message, sound));
        }
        if (triggers.isEmpty()) {
            log.warning("job_trigger has no valid trigger - mechanic not loaded");
            return;
        }
        MechanicLimits limits = MechanicLimits.fromSection(section.getConfigurationSection("Mechanics.job_trigger"));
        mechanic.setJobTriggerMechanic(slot, List.copyOf(triggers), limits);
    }

    private static Set<Integer> parseIntSet(Object raw) {
        Set<Integer> values = new HashSet<>();
        if (raw instanceof List<?> list) {
            for (Object value : list) {
                if (value instanceof Number number) {
                    values.add(number.intValue());
                }
            }
        } else if (raw instanceof Number number) {
            values.add(number.intValue());
        }
        return Set.copyOf(values);
    }

    /** Vanilla-Block hat Vorrang, sonst Nexo-ID; {@code nexo:<id>} erzwingt Nexo. {@code null} = Liste ohne gültigen Eintrag. */
    private static JobBoostMechanic.BlockFilter parseJobBoostBlockFilter(List<String> raw) {
        if (raw.isEmpty()) {
            return JobBoostMechanic.BlockFilter.EMPTY;
        }
        Set<Material> materials = new HashSet<>();
        Set<String> nexoIds = new HashSet<>();
        for (String entry : raw) {
            String text = entry.trim();
            if (text.toLowerCase().startsWith("nexo:")) {
                text = text.substring(5);
            } else {
                Material material = Material.matchMaterial(text);
                if (material != null && material.isBlock()) {
                    materials.add(material);
                    continue;
                }
            }
            if (NexoItems.exists(text)) {
                nexoIds.add(text);
            } else {
                NexoAddon.getInstance().getLogger()
                    .warning("Unknown block '" + entry + "' in job_boost block_filter - ignored");
            }
        }
        if (materials.isEmpty() && nexoIds.isEmpty()) {
            return null;
        }
        return new JobBoostMechanic.BlockFilter(Set.copyOf(materials), Set.copyOf(nexoIds));
    }

    private static Set<EntityType> parseEntityTypes(List<String> raw) {
        Set<EntityType> types = new HashSet<>();
        for (String value : raw) {
            try {
                types.add(EntityType.valueOf(value.trim().toUpperCase()));
            } catch (IllegalArgumentException e) {
                NexoAddon.getInstance().getLogger().warning("Invalid EntityType for event_trigger: " + value);
            }
        }
        return types;
    }

    /** Vanilla-Material hat Vorrang, sonst Nexo-ID; {@code nexo:<id>} erzwingt Nexo. */
    private static DurabilityRegenMechanic.ItemFilter parseItemFilter(List<String> raw, String name) {
        if (raw.isEmpty()) {
            return DurabilityRegenMechanic.ItemFilter.EMPTY;
        }
        Set<Material> materials = new HashSet<>();
        Set<String> nexoIds = new HashSet<>();
        for (String entry : raw) {
            String text = entry.trim();
            boolean forceNexo = text.toLowerCase().startsWith("nexo:");
            if (forceNexo) {
                text = text.substring(5);
            } else {
                Material material = Material.matchMaterial(text);
                if (material != null) {
                    materials.add(material);
                    continue;
                }
            }
            if (NexoItems.exists(text)) {
                nexoIds.add(text);
            } else {
                NexoAddon.getInstance().getLogger()
                    .warning("Unknown item '" + entry + "' in durability_regen " + name + " - ignored");
            }
        }
        return new DurabilityRegenMechanic.ItemFilter(Set.copyOf(materials), Set.copyOf(nexoIds));
    }

    /** Vanilla-Material (auch {@code minecraft:}-Präfix) hat Vorrang, sonst Nexo-ID; {@code nexo:<id>} erzwingt Nexo. */
    private static BlockTransformMechanic.Target parseBlockTarget(Object raw) {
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
    private static String unsupportedNexoSource(BlockTransformMechanic.Target from, BlockTransformMechanic.Target to) {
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
    private static String blockTargetProblem(Object raw) {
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

    private static double numberOr(Object raw, double def) {
        return (raw instanceof Number n) ? n.doubleValue() : def;
    }

    private static Color parseColor(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        if (raw.startsWith("#")) {
            try {
                int hex = Integer.parseInt(raw.substring(1), 16);
                return Color.fromRGB((hex >> 16) & 0xFF, (hex >> 8) & 0xFF, hex & 0xFF);
            } catch (NumberFormatException ignored) {}
        }
        return switch (raw.toUpperCase()) {
            case "RED" -> Color.RED;
            case "BLUE" -> Color.BLUE;
            case "GREEN" -> Color.GREEN;
            case "WHITE" -> Color.WHITE;
            case "BLACK" -> Color.BLACK;
            case "YELLOW" -> Color.YELLOW;
            case "ORANGE" -> Color.ORANGE;
            case "PURPLE" -> Color.PURPLE;
            case "AQUA" -> Color.AQUA;
            case "FUCHSIA" -> Color.FUCHSIA;
            case "LIME" -> Color.LIME;
            case "MAROON" -> Color.MAROON;
            case "NAVY" -> Color.NAVY;
            case "OLIVE" -> Color.OLIVE;
            case "SILVER" -> Color.SILVER;
            case "TEAL" -> Color.TEAL;
            default -> {
                NexoAddon.getInstance().getLogger().warning("Unknown dust color: " + raw);
                yield null;
            }
        };
    }

    private static Attribute resolveAttribute(String raw) {
        // Accept legacy enum names (e.g. GENERIC_MAX_HEALTH) as well as registry keys (max_health)
        String name = raw.toLowerCase().replaceFirst("^(generic|player|zombie|horse)[._]", "");
        NamespacedKey key = NamespacedKey.fromString(name.contains(":") ? name : "minecraft:" + name);
        Attribute attribute = key == null ? null : Registry.ATTRIBUTE.get(key);
        if (attribute != null) {
            return attribute;
        }
        try {
            return Attribute.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Biome resolveBiome(String raw) {
        String name = raw.toLowerCase();
        NamespacedKey key = NamespacedKey.fromString(name.contains(":") ? name : "minecraft:" + name);
        Biome biome = key == null ? null : Registry.BIOME.get(key);
        if (biome != null) {
            return biome;
        }
        try {
            return Biome.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Particle resolveParticle(String raw, String context) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        // 1. Bukkit enum name (FLAME, CRIT, ENCHANTMENT_TABLE, …)
        try {
            return Particle.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException ignored) {}
        // 2. Minecraft namespaced key as on the wiki (flame, enchanted_hit, minecraft:flame, …)
        String key = raw.toLowerCase().startsWith("minecraft:") ? raw.substring(10).toLowerCase() : raw.toLowerCase();
        for (Particle p : Particle.values()) {
            if (p.getKey().getKey().equals(key)) {
                return p;
            }
        }
        NexoAddon.getInstance().getLogger().warning("Invalid Particle for " + context + ": " + raw);
        return null;
    }

    /**
     * Parses a flexible cooldown value into whole seconds. Accepts a bare number (interpreted as
     * seconds, e.g. {@code 10}) or a number with a time-unit suffix: {@code ms}, {@code s},
     * {@code m}/{@code min}, {@code h}, {@code d} (e.g. {@code 10s}, {@code 5min}, {@code 2h},
     * {@code 500ms}). Sub-second values are rounded to the nearest second. Falls back to
     * {@code defaultSeconds} when the key is unset or the value cannot be parsed.
     */
    private static int parseCooldownSeconds(ConfigurationSection section, String path, int defaultSeconds) {
        Object raw = section.get(path);
        if (raw == null) {
            return defaultSeconds;
        }
        if (raw instanceof Number number) {
            // Bare number = seconds (backward compatible with all existing configs).
            return Math.max(0, (int) Math.round(number.doubleValue()));
        }
        String text = raw.toString().trim().toLowerCase().replace(" ", "");
        if (text.isEmpty()) {
            return defaultSeconds;
        }
        Matcher matcher = COOLDOWN_PATTERN.matcher(text);
        if (!matcher.matches()) {
            NexoAddon.getInstance().getLogger().warning("Invalid cooldown value at " + path + ": " + raw
                + " (expected e.g. 10, 10s, 5min, 2h, 500ms) — using " + defaultSeconds + "s");
            return defaultSeconds;
        }
        double amount = Double.parseDouble(matcher.group(1));
        String unit = matcher.group(2);
        double seconds = switch (unit) {
            case "", "s", "sec", "secs", "second", "seconds" -> amount;
            case "ms", "milli", "millis", "millisecond", "milliseconds" -> amount / 1000.0;
            case "m", "min", "mins", "minute", "minutes" -> amount * 60.0;
            case "h", "hr", "hrs", "hour", "hours" -> amount * 3600.0;
            case "d", "day", "days" -> amount * 86400.0;
            default -> {
                NexoAddon.getInstance().getLogger().warning("Unknown cooldown unit at " + path + ": '" + unit
                    + "' — treating " + amount + " as seconds");
                yield amount;
            }
        };
        return Math.max(0, (int) Math.round(seconds));
    }

    private static Sound resolveSound(String raw, String context) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            return Sound.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            NexoAddon.getInstance().getLogger().warning("Invalid Sound for " + context + ": " + raw);
            return null;
        }
    }

    private static PotionEffectType resolvePotionEffectType(String raw) {
        String name = raw.toLowerCase();
        if (!name.contains(":")) {
            name = "minecraft:" + name;
        }
        NamespacedKey key = NamespacedKey.fromString(name);
        PotionEffectType type = key == null ? null : Registry.EFFECT.get(key);
        if (type != null) {
            return type;
        }
        // Legacy field names (e.g. SLOW, INCREASE_DAMAGE) don't match registry keys.
        return PotionEffectType.getByName(raw);
    }

    private static void parseItemList(List<String> rawItems, List<Material> materials, List<String> nexoIds) {
        for (String rawItem : rawItems) {
            Material material = Material.matchMaterial(rawItem);
            if (material != null) {
                materials.add(material);
                continue;
            }
            if (NexoItems.itemFromId(rawItem) != null) {
                nexoIds.add(rawItem);
            }
        }
    }

}
