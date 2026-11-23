package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Extra MAXIMUM air in ticks (capacity only; never consumption, never refill). The player's air tag is a short,
 * so a single bonus stays well below {@link Short#MAX_VALUE}; the listener additionally caps the total.
 */
public record AirSupplyMechanic(String slot, int ticks, MechanicLimits limits, List<EquipmentSetCondition> sets) {
    public static final int MAX_TICKS = 30_000;

    public AirSupplyMechanic {
        if (!JobBoostMechanic.SLOTS.contains(slot) || ticks < 1 || ticks > MAX_TICKS) throw new IllegalArgumentException("Invalid air_supply settings");
        sets = List.copyOf(sets);
    }

    public static AirSupplyMechanic fromSection(ConfigurationSection section) {
        for (String key : section.getKeys(false)) if (!Set.of("slot", "ticks", "worlds", "requires", "conditions").contains(key))
            throw new IllegalArgumentException(key + ": unknown field");
        Object rawSlot = section.get("slot", "armor_head");
        if (!(rawSlot instanceof String slot) || !JobBoostMechanic.SLOTS.contains(slot.toLowerCase(Locale.ROOT)))
            throw new IllegalArgumentException("slot: expected " + JobBoostMechanic.SLOTS);
        if (!section.contains("ticks")) throw new IllegalArgumentException("ticks: required");
        if (!(section.get("ticks") instanceof Number number) || number.doubleValue() != Math.rint(number.doubleValue())
            || number.doubleValue() < 1 || number.doubleValue() > MAX_TICKS)
            throw new IllegalArgumentException("ticks: expected whole number 1-" + MAX_TICKS + ": " + section.get("ticks"));
        IncomingDamageConfig.validateLimits(section);
        if (section.contains("conditions") && (!section.isConfigurationSection("conditions")
            || !Set.of("sets").containsAll(section.getConfigurationSection("conditions").getKeys(false))))
            throw new IllegalArgumentException("conditions: only sets supported");
        return new AirSupplyMechanic(slot.toLowerCase(Locale.ROOT), number.intValue(),
            MechanicLimits.fromSection(section), EquipmentSetConfig.conditions(section, "conditions.sets"));
    }
}
