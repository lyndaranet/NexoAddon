package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Explicit activation, never an automatically renewed equipment effect. Amounts are damage points. */
public record AbsorptionShieldMechanic(String id, String slot, Shield shield, int cooldownSeconds,
                                      MechanicLimits limits, List<EquipmentSetCondition> sets) {
    public record Shield(double points, int durationSeconds) {
        public Shield {
            if (!Double.isFinite(points) || points <= 0 || points > Float.MAX_VALUE) throw new IllegalArgumentException("points: expected finite positive float-range amount (2 points = 1 heart)");
            if (durationSeconds < 1) throw new IllegalArgumentException("duration: expected at least one second");
        }

        static Shield parse(ConfigurationSection section) {
            double points = IncomingDamageConfig.number(section.get("points"), "points", Double.MIN_VALUE, Float.MAX_VALUE);
            int duration = IncomingDamageConfig.duration(section.get("duration"), "duration");
            return new Shield(points, duration);
        }
    }

    public AbsorptionShieldMechanic { sets = List.copyOf(sets); }

    public static AbsorptionShieldMechanic fromSection(ConfigurationSection section, String itemId) {
        for (String key : section.getKeys(false)) {
            if (!Set.of("id", "slot", "points", "duration", "cooldown", "worlds", "requires", "conditions").contains(key)) throw new IllegalArgumentException(key + ": unknown field");
        }
        Object rawId = section.get("id", itemId);
        if (!(rawId instanceof String id) || id.isBlank() || !id.equals(id.trim())) throw new IllegalArgumentException("id: expected non-empty exact ID");
        Object rawSlot = section.get("slot", "mainhand");
        if (!(rawSlot instanceof String slot) || !JobBoostMechanic.SLOTS.contains(slot.toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("slot: expected " + JobBoostMechanic.SLOTS);
        IncomingDamageConfig.validateLimits(section);
        if (section.contains("conditions") && !section.isConfigurationSection("conditions")) throw new IllegalArgumentException("conditions: expected section");
        if (section.isConfigurationSection("conditions") && !Set.of("sets").containsAll(section.getConfigurationSection("conditions").getKeys(false))) throw new IllegalArgumentException("conditions: only sets supported");
        return new AbsorptionShieldMechanic(id, slot.toLowerCase(Locale.ROOT), Shield.parse(section),
            IncomingDamageConfig.cooldown(section.get("cooldown", 0)), MechanicLimits.fromSection(section), EquipmentSetConfig.conditions(section, "conditions.sets"));
    }
}
