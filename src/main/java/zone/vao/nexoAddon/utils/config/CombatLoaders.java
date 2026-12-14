package zone.vao.nexoAddon.utils.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Biome;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.potion.PotionEffectType;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.DamageGuardMechanic;
import zone.vao.nexoAddon.items.mechanics.EffectResistanceMechanic;
import zone.vao.nexoAddon.items.mechanics.EventTriggerMechanic;
import zone.vao.nexoAddon.items.mechanics.IncomingDamageConfig;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;
import zone.vao.nexoAddon.items.mechanics.MobPullMechanic;
import zone.vao.nexoAddon.items.mechanics.TotemMechanic;

import static zone.vao.nexoAddon.utils.config.ConfigParsers.parseCooldownSeconds;
import static zone.vao.nexoAddon.utils.config.ConfigParsers.resolveBiome;
import static zone.vao.nexoAddon.utils.config.ConfigParsers.resolveParticle;
import static zone.vao.nexoAddon.utils.config.ConfigParsers.resolvePotionEffectType;
import static zone.vao.nexoAddon.utils.config.ConfigParsers.resolveSound;

/** Config-Loader für Kampf- und Mob-Mechaniken. */
public final class CombatLoaders {
    private CombatLoaders() {}

    public static void loadProjectileReflectMechanic(ConfigurationSection item, Mechanics mechanic) {
        if (!item.contains("Mechanics.projectile_reflect")) return;
        try {
            var section = item.getConfigurationSection("Mechanics.projectile_reflect");
            if (section == null) throw new IllegalArgumentException("expected section");
            mechanic.setProjectileReflectMechanic(zone.vao.nexoAddon.items.mechanics.ProjectileReflectMechanic.fromSection(section));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid projectile_reflect for item '" + mechanic.getId()
                + "' at Mechanics.projectile_reflect: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadHitComboMechanic(ConfigurationSection item, Mechanics mechanic) {
        if (!item.contains("Mechanics.hit_combo")) return;
        try {
            var section = item.getConfigurationSection("Mechanics.hit_combo");
            if (section == null) throw new IllegalArgumentException("expected section");
            mechanic.setHitComboMechanic(zone.vao.nexoAddon.items.mechanics.HitComboMechanic.fromSection(
                section, ConfigParsers::resolvePotionEffectType));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid hit_combo for item '" + mechanic.getId()
                + "' at Mechanics.hit_combo: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadBleedingMechanic(ConfigurationSection item, Mechanics mechanic) {
        if (!item.contains("Mechanics.bleeding")) return;
        try {
            var section = item.getConfigurationSection("Mechanics.bleeding");
            if (section == null) throw new IllegalArgumentException("expected section");
            mechanic.setBleedingMechanic(zone.vao.nexoAddon.items.mechanics.BleedingMechanic.fromSection(section));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid bleeding for item '" + mechanic.getId()
                + "' at Mechanics.bleeding: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadDoubleStrikeMechanic(ConfigurationSection item, Mechanics mechanic) {
        if (!item.contains("Mechanics.double_strike")) return;
        try {
            var section = item.getConfigurationSection("Mechanics.double_strike");
            if (section == null) throw new IllegalArgumentException("expected section");
            mechanic.setDoubleStrikeMechanic(zone.vao.nexoAddon.items.mechanics.DoubleStrikeMechanic.fromSection(section));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid double_strike for item '" + mechanic.getId()
                + "' at Mechanics.double_strike: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadCombatRecoveryMechanic(ConfigurationSection item, Mechanics mechanic) {
        if (!item.contains("Mechanics.combat_recovery")) return;
        try {
            var section = item.getConfigurationSection("Mechanics.combat_recovery");
            if (section == null) throw new IllegalArgumentException("expected section");
            mechanic.setCombatRecoveryMechanic(zone.vao.nexoAddon.items.mechanics.CombatRecoveryMechanic.fromSection(section));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid combat_recovery for item '" + mechanic.getId()
                + "' at Mechanics.combat_recovery: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadHungerEfficiencyMechanic(ConfigurationSection item, Mechanics mechanic) {
        if (!item.contains("Mechanics.hunger_efficiency")) return;
        try {
            var section = item.getConfigurationSection("Mechanics.hunger_efficiency");
            if (section == null) throw new IllegalArgumentException("expected section");
            mechanic.setHungerEfficiencyMechanic(zone.vao.nexoAddon.items.mechanics.HungerEfficiencyMechanic.fromSection(section));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid hunger_efficiency for item '" + mechanic.getId()
                + "' at Mechanics.hunger_efficiency: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadFoodRegenMechanic(final ConfigurationSection item, final Mechanics mechanic) {
        if (!item.contains("Mechanics.food_regen")) return;
        try {
            mechanic.setFoodRegenMechanic(zone.vao.nexoAddon.items.mechanics.FoodRegenMechanic.fromSection(
                item.getConfigurationSection("Mechanics.food_regen")));
        } catch (final IllegalArgumentException error) {
            final String reason = String.valueOf(error.getMessage());
            NexoAddon.getInstance().getLogger().warning("Invalid food_regen for item '" + mechanic.getId()
                + "' at Mechanics.food_regen" + (reason.startsWith(".") ? reason : ": " + reason)
                + " - mechanic not loaded");
        }
    }

    public static void loadPeriodicBoonMechanic(final ConfigurationSection item, final Mechanics mechanic) {
        if (!item.contains("Mechanics.periodic_boon")) return;
        try {
            mechanic.setPeriodicBoonMechanic(zone.vao.nexoAddon.items.mechanics.PeriodicBoonMechanic.fromSection(
                item.getConfigurationSection("Mechanics.periodic_boon"), ConfigParsers::resolvePotionEffectType));
        } catch (final IllegalArgumentException error) {
            final String reason = String.valueOf(error.getMessage());
            NexoAddon.getInstance().getLogger().warning("Invalid periodic_boon for item '" + mechanic.getId()
                + "' at Mechanics.periodic_boon" + (reason.startsWith(".") ? reason : ": " + reason)
                + " - mechanic not loaded");
        }
    }

    public static void loadPiercingStrikeMechanic(final ConfigurationSection item, final Mechanics mechanic) {
        if (!item.contains("Mechanics.piercing_strike")) return;
        try {
            mechanic.setPiercingStrikeMechanic(zone.vao.nexoAddon.items.mechanics.PiercingStrikeMechanic.fromSection(
                item.getConfigurationSection("Mechanics.piercing_strike")));
        } catch (final IllegalArgumentException error) {
            final String reason = String.valueOf(error.getMessage());
            NexoAddon.getInstance().getLogger().warning("Invalid piercing_strike for item '" + mechanic.getId()
                + "' at Mechanics.piercing_strike" + (reason.startsWith(".") ? reason : ": " + reason)
                + " - mechanic not loaded");
        }
    }

    public static void loadFishingBoostMechanic(final ConfigurationSection item, final Mechanics mechanic) {
        if (!item.contains("Mechanics.fishing_boost")) return;
        try {
            mechanic.setFishingBoostMechanic(zone.vao.nexoAddon.items.mechanics.FishingBoostMechanic.fromSection(
                item.getConfigurationSection("Mechanics.fishing_boost")));
        } catch (final IllegalArgumentException error) {
            final String reason = String.valueOf(error.getMessage());
            NexoAddon.getInstance().getLogger().warning("Invalid fishing_boost for item '" + mechanic.getId()
                + "' at Mechanics.fishing_boost" + (reason.startsWith(".") ? reason : ": " + reason)
                + " - mechanic not loaded");
        }
    }

    public static void loadMobWardMechanic(final ConfigurationSection item, final Mechanics mechanic) {
        if (!item.contains("Mechanics.mob_ward")) return;
        try {
            final var section = item.getConfigurationSection("Mechanics.mob_ward");
            if (section == null) throw new IllegalArgumentException("expected section");
            mechanic.setMobWardMechanic(zone.vao.nexoAddon.items.mechanics.MobWardMechanic.fromSection(section));
        } catch (final IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid mob_ward for item '" + mechanic.getId()
                + "' at Mechanics.mob_ward: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadAirSupplyMechanic(ConfigurationSection item, Mechanics mechanic) {
        if (!item.contains("Mechanics.air_supply")) return;
        try {
            var section = item.getConfigurationSection("Mechanics.air_supply");
            if (section == null) throw new IllegalArgumentException("expected section");
            mechanic.setAirSupplyMechanic(zone.vao.nexoAddon.items.mechanics.AirSupplyMechanic.fromSection(section));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid air_supply for item '" + mechanic.getId()
                + "' at Mechanics.air_supply: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadReactiveEffectMechanic(ConfigurationSection item, Mechanics mechanic) {
        if (!item.contains("Mechanics.reactive_effect")) return;
        try {
            var section = item.getConfigurationSection("Mechanics.reactive_effect");
            if (section == null) throw new IllegalArgumentException("expected section");
            mechanic.setReactiveEffectMechanic(zone.vao.nexoAddon.items.mechanics.ReactiveEffectMechanic.fromSection(
                section, ConfigParsers::resolvePotionEffectType));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid reactive_effect for item '" + mechanic.getId()
                + "' at Mechanics.reactive_effect: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadRetaliationPulseMechanic(ConfigurationSection item, Mechanics mechanic) {
        if (!item.contains("Mechanics.retaliation_pulse")) return;
        try {
            var section = item.getConfigurationSection("Mechanics.retaliation_pulse");
            if (section == null) throw new IllegalArgumentException("expected section");
            mechanic.setRetaliationPulseMechanic(zone.vao.nexoAddon.items.mechanics.RetaliationPulseMechanic.fromSection(
                section, ConfigParsers::resolvePotionEffectType));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid retaliation_pulse for item '" + mechanic.getId()
                + "' at Mechanics.retaliation_pulse: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadAbsorptionShieldMechanic(ConfigurationSection item, Mechanics mechanic) {
        if (!item.contains("Mechanics.absorption_shield")) return;
        try {
            ConfigurationSection section = item.getConfigurationSection("Mechanics.absorption_shield");
            if (section == null) throw new IllegalArgumentException("expected section");
            mechanic.setAbsorptionShieldMechanic(zone.vao.nexoAddon.items.mechanics.AbsorptionShieldMechanic.fromSection(section, mechanic.getId()));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid absorption_shield for item '" + mechanic.getId()
                + "' at Mechanics.absorption_shield: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadLowHealthTriggerMechanic(ConfigurationSection item, Mechanics mechanic) {
        if (!item.contains("Mechanics.low_health_trigger")) return;
        try {
            ConfigurationSection section = item.getConfigurationSection("Mechanics.low_health_trigger");
            if (section == null) throw new IllegalArgumentException("expected section");
            mechanic.setLowHealthTriggerMechanic(zone.vao.nexoAddon.items.mechanics.LowHealthTriggerMechanic.fromSection(
                section, ConfigParsers::resolvePotionEffectType));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid low_health_trigger for item '" + mechanic.getId()
                + "' at Mechanics.low_health_trigger: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadChargedAbilityMechanic(ConfigurationSection item, Mechanics mechanic) {
        if (!item.contains("Mechanics.charged_ability")) return;
        try {
            ConfigurationSection section = item.getConfigurationSection("Mechanics.charged_ability");
            if (section == null) throw new IllegalArgumentException("expected section");
            Set<String> blockIds = new HashSet<>(Arrays.asList(com.nexomc.nexo.api.NexoBlocks.blockIDs()));
            mechanic.setChargedAbilityMechanic(zone.vao.nexoAddon.items.mechanics.ChargedAbilityMechanic.fromSection(
                section, blockIds::contains, ConfigParsers::resolvePotionEffectType));
        } catch (IllegalArgumentException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid charged_ability for item '" + mechanic.getId()
                + "' at Mechanics.charged_ability: " + error.getMessage() + " - mechanic not loaded");
        }
    }

    public static void loadMobPullMechanic(ConfigurationSection section, Mechanics mechanic) {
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

    public static void loadDamageGuardMechanic(ConfigurationSection section, Mechanics mechanic) {
        mechanic.setDamageGuardMechanic(DamageGuardMechanic.load(section, mechanic.getId(),
            message -> NexoAddon.getInstance().getLogger().warning(message)));
    }

    public static void loadEffectResistanceMechanic(ConfigurationSection section, Mechanics mechanic) {
        mechanic.setEffectResistanceMechanic(EffectResistanceMechanic.load(section, mechanic.getId(),
            ConfigParsers::resolvePotionEffectType, message -> NexoAddon.getInstance().getLogger().warning(message)));
    }

    public static void loadEventTriggerMechanic(ConfigurationSection section, Mechanics mechanic) {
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
            ConfigParsers::resolvePotionEffectType, message -> NexoAddon.getInstance().getLogger().warning(message));
        if (onKill == null && damageModifier == null && onDamage == null) {
            return;
        }
        mechanic.setEventTriggerMechanic(onKill, damageModifier, onDamage);
    }

    public static void loadTotemMechanic(ConfigurationSection section, Mechanics mechanic) {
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

    static Set<EntityType> parseEntityTypes(List<String> raw) {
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
}
