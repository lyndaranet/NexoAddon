package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/** A landing grants a finite player budget, never one budget per equipped item. */
public record ExtraJumpMechanic(String slot, int count, double verticalStrength, double horizontalImpulse,
                                int cooldownSeconds, MechanicLimits limits, List<EquipmentSetCondition> sets) {
    public ExtraJumpMechanic {
        if (!JobBoostMechanic.SLOTS.contains(slot) || count < 1 || count > 8
            || !Double.isFinite(verticalStrength) || verticalStrength <= 0 || verticalStrength > 2
            || !Double.isFinite(horizontalImpulse) || horizontalImpulse < 0 || horizontalImpulse > 2
            || cooldownSeconds < 0) throw new IllegalArgumentException("Invalid extra_jump settings");
        sets = List.copyOf(sets);
    }

    public static ExtraJumpMechanic fromSection(ConfigurationSection section) {
        for (String key : section.getKeys(false)) if (!Set.of("slot", "count", "vertical_strength",
            "horizontal_impulse", "cooldown", "worlds", "requires", "conditions").contains(key))
            throw new IllegalArgumentException(key + ": unknown field");
        Object rawSlot = section.get("slot", "armor_feet");
        if (!(rawSlot instanceof String slot)) throw new IllegalArgumentException("slot: expected equipment slot");
        double count = IncomingDamageConfig.number(section.get("count", 1), "count", 1, 8);
        if (count != Math.rint(count)) throw new IllegalArgumentException("count: expected integer");
        IncomingDamageConfig.validateLimits(section);
        if (section.contains("conditions") && (!section.isConfigurationSection("conditions")
            || !Set.of("sets").containsAll(section.getConfigurationSection("conditions").getKeys(false))))
            throw new IllegalArgumentException("conditions: only sets supported");
        return new ExtraJumpMechanic(slot.toLowerCase(Locale.ROOT), (int) count,
            IncomingDamageConfig.number(section.get("vertical_strength", .6), "vertical_strength", Double.MIN_VALUE, 2),
            IncomingDamageConfig.number(section.get("horizontal_impulse", .25), "horizontal_impulse", 0, 2),
            IncomingDamageConfig.cooldown(section.get("cooldown", 0)), MechanicLimits.fromSection(section),
            EquipmentSetConfig.conditions(section, "conditions.sets"));
    }
}
