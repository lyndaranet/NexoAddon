package zone.vao.nexoAddon.items.mechanics;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

/** Paper shield parry. One window and one shared cooldown per player, regardless of copies. */
public record ProjectileReflectMechanic(String slot, long windowMillis, double angle, double speedMultiplier,
                                       double maxSpeed, Set<EntityType> projectiles, int cooldownSeconds,
                                       CombatTargets targets, MechanicLimits limits, List<EquipmentSetCondition> sets) {
    public ProjectileReflectMechanic { projectiles = Set.copyOf(projectiles); sets = List.copyOf(sets); }

    public static ProjectileReflectMechanic fromSection(ConfigurationSection section) {
        for (String key : section.getKeys(false)) if (!Set.of("slot", "parry_window", "angle", "speed_multiplier",
            "max_speed", "projectiles", "reflections", "cooldown", "targets", "worlds", "requires", "uses", "conditions").contains(key))
            throw new IllegalArgumentException(key + ": unknown field");
        Object rawSlot = section.get("slot", "offhand");
        if (!(rawSlot instanceof String slot) || !JobBoostMechanic.SLOTS.contains(slot.toLowerCase(Locale.ROOT)))
            throw new IllegalArgumentException("slot: expected equipment slot");
        double window = IncomingDamageConfig.number(section.get("parry_window", 0.5), "parry_window", 0.05, 5);
        double angle = IncomingDamageConfig.number(section.get("angle", 60), "angle", 0, 89.9);
        double multiplier = IncomingDamageConfig.number(section.get("speed_multiplier", 1), "speed_multiplier", 0.01, 10);
        double maxSpeed = IncomingDamageConfig.number(section.get("max_speed", 3), "max_speed", 0.01, 4);
        if (IncomingDamageConfig.number(section.get("reflections", 1), "reflections", 1, 1) != 1)
            throw new IllegalArgumentException("reflections: version 1 requires one");
        if (section.contains("projectiles") && !section.isList("projectiles")) throw new IllegalArgumentException("projectiles: expected list");
        Set<EntityType> types = new HashSet<>();
        for (Object raw : section.getList("projectiles", List.of("ARROW", "SPECTRAL_ARROW"))) {
            if (!(raw instanceof String name)) throw new IllegalArgumentException("projectiles: expected names");
            EntityType type = EntityType.valueOf(name.toUpperCase(Locale.ROOT));
            if (type != EntityType.ARROW && type != EntityType.SPECTRAL_ARROW) throw new IllegalArgumentException("projectiles: unsupported " + name);
            types.add(type);
        }
        if (types.isEmpty()) throw new IllegalArgumentException("projectiles: cannot be empty");
        for (String key : List.of("targets", "conditions")) if (section.contains(key) && !section.isConfigurationSection(key))
            throw new IllegalArgumentException(key + ": expected section");
        if (section.isConfigurationSection("conditions")) for (String key : section.getConfigurationSection("conditions").getKeys(false))
            if (!key.equals("sets")) throw new IllegalArgumentException("conditions." + key + ": unknown field");
        IncomingDamageConfig.validateLimits(section);
        return new ProjectileReflectMechanic(slot.toLowerCase(Locale.ROOT), Math.round(window * 1000), angle, multiplier,
            maxSpeed, types, IncomingDamageConfig.cooldown(section.get("cooldown", 5)),
            CombatTargets.parse(section.getConfigurationSection("targets")), MechanicLimits.fromSection(section),
            EquipmentSetConfig.conditions(section, "conditions.sets"));
    }
}
