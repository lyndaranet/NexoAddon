package zone.vao.nexoAddon.items.mechanics;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.entity.EntityExhaustionEvent.ExhaustionReason;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

/** Reduces exhaustion gain in percent. Food and saturation are never touched. Per-cause values override the global one. */
public record HungerEfficiencyMechanic(String slot, double reduction, Map<ExhaustionReason, Double> causes,
                                       MechanicLimits limits, List<EquipmentSetCondition> sets) {
    public HungerEfficiencyMechanic {
        if (!JobBoostMechanic.SLOTS.contains(slot) || !valid(reduction)) throw new IllegalArgumentException("Invalid hunger_efficiency settings");
        causes.values().forEach(value -> { if (!valid(value)) throw new IllegalArgumentException("Invalid hunger_efficiency cause value"); });
        causes = causes.isEmpty() ? Map.of() : Collections.unmodifiableMap(new EnumMap<>(causes));
        sets = List.copyOf(sets);
    }

    private static boolean valid(double percent) { return Double.isFinite(percent) && percent >= 0 && percent <= 100; }

    /** Percent that applies to this cause: explicit cause value, otherwise the global reduction. */
    public double percentFor(ExhaustionReason reason) { return causes.getOrDefault(reason, reduction); }

    public static HungerEfficiencyMechanic fromSection(ConfigurationSection section) {
        for (String key : section.getKeys(false)) if (!Set.of("slot", "reduction", "causes", "worlds", "requires", "conditions").contains(key))
            throw new IllegalArgumentException(key + ": unknown field");
        Object rawSlot = section.get("slot", "armor_feet");
        if (!(rawSlot instanceof String slot) || !JobBoostMechanic.SLOTS.contains(slot.toLowerCase(Locale.ROOT)))
            throw new IllegalArgumentException("slot: expected " + JobBoostMechanic.SLOTS);
        double reduction = percent(section.get("reduction", 0), "reduction");
        Map<ExhaustionReason, Double> causes = new EnumMap<>(ExhaustionReason.class);
        if (section.contains("causes")) {
            var raw = section.getConfigurationSection("causes");
            if (raw == null) throw new IllegalArgumentException("causes: expected section");
            for (String key : raw.getKeys(false)) {
                ExhaustionReason reason;
                try { reason = ExhaustionReason.valueOf(key.toUpperCase(Locale.ROOT)); }
                catch (IllegalArgumentException error) { throw new IllegalArgumentException("causes." + key + ": unknown cause, expected " + names()); }
                if (!key.equals(key.toLowerCase(Locale.ROOT)) && !key.equals(reason.name())) throw new IllegalArgumentException("causes." + key + ": unknown cause");
                if (causes.put(reason, percent(raw.get(key), "causes." + key)) != null) throw new IllegalArgumentException("causes." + key + ": duplicate cause");
            }
        }
        IncomingDamageConfig.validateLimits(section);
        if (section.contains("conditions") && (!section.isConfigurationSection("conditions")
            || !Set.of("sets").containsAll(section.getConfigurationSection("conditions").getKeys(false))))
            throw new IllegalArgumentException("conditions: only sets supported");
        return new HungerEfficiencyMechanic(slot.toLowerCase(Locale.ROOT), reduction, causes,
            MechanicLimits.fromSection(section), EquipmentSetConfig.conditions(section, "conditions.sets"));
    }

    /** Accepts 30, 30.5 or "30%" (0-100). Anything else disables the mechanic instead of guessing. */
    static double percent(Object raw, String field) {
        Object value = raw;
        if (raw instanceof String text && text.strip().endsWith("%")) {
            try { value = Double.parseDouble(text.strip().substring(0, text.strip().length() - 1).strip()); }
            catch (NumberFormatException error) { throw new IllegalArgumentException(field + ": expected percent 0-100: " + raw); }
        }
        return IncomingDamageConfig.number(value, field, 0, 100);
    }

    private static String names() {
        return Arrays.stream(ExhaustionReason.values()).map(r -> r.name().toLowerCase(Locale.ROOT)).toList().toString();
    }
}
