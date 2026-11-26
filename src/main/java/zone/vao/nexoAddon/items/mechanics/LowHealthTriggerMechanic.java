package zone.vao.nexoAddon.items.mechanics;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.potion.PotionEffectType;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

public record LowHealthTriggerMechanic(String slot, Ability ability, MechanicLimits limits, List<EquipmentSetCondition> sets) {
    public record Threshold(boolean percent, double value) {
        double points(double maximum) { return percent ? maximum * value / 100 : value; }
        static Threshold parse(Object raw, String path) {
            if (raw instanceof String text && text.endsWith("%")) {
                double value;
                try { value = Double.parseDouble(text.substring(0, text.length() - 1)); }
                catch (NumberFormatException error) { throw new IllegalArgumentException(path + ": expected health points or percentage"); }
                return new Threshold(true, IncomingDamageConfig.number(value, path, Double.MIN_VALUE, 100));
            }
            return new Threshold(false, IncomingDamageConfig.number(raw, path, Double.MIN_VALUE, Double.MAX_VALUE));
        }
    }
    public record Ability(String id, Threshold threshold, Threshold recovery, int cooldownSeconds,
                          List<OnHitMechanic.OnHitEffect> effects, AbsorptionShieldMechanic.Shield shield) {
        public Ability { effects = List.copyOf(effects); }
    }
    public LowHealthTriggerMechanic { sets = List.copyOf(sets); }

    public static LowHealthTriggerMechanic fromSection(ConfigurationSection section, Function<String, PotionEffectType> types) {
        for (String key : section.getKeys(false)) if (!Set.of("id", "slot", "threshold", "recovery", "cooldown", "action", "worlds", "requires", "conditions").contains(key)) {
            throw new IllegalArgumentException(key + ": unknown field");
        }
        Object rawId = section.get("id");
        if (!(rawId instanceof String id) || id.isBlank() || !id.equals(id.trim())) throw new IllegalArgumentException("id: expected non-empty exact ID");
        Object rawSlot = section.get("slot", "mainhand");
        if (!(rawSlot instanceof String slot) || !JobBoostMechanic.SLOTS.contains(slot.toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("slot: expected " + JobBoostMechanic.SLOTS);
        Threshold threshold = Threshold.parse(section.get("threshold"), "threshold");
        Threshold recovery = Threshold.parse(section.get("recovery"), "recovery");
        if (threshold.percent != recovery.percent || recovery.value <= threshold.value) throw new IllegalArgumentException("recovery: must use the same unit and exceed threshold");
        var action = EquippedActions.parse(section.getConfigurationSection("action"), types);
        IncomingDamageConfig.validateLimits(section);
        if (section.contains("conditions") && !section.isConfigurationSection("conditions")) throw new IllegalArgumentException("conditions: expected section");
        if (section.isConfigurationSection("conditions") && !Set.of("sets").containsAll(section.getConfigurationSection("conditions").getKeys(false))) throw new IllegalArgumentException("conditions: only sets supported");
        return new LowHealthTriggerMechanic(slot.toLowerCase(Locale.ROOT), new Ability(id, threshold, recovery,
            IncomingDamageConfig.cooldown(section.get("cooldown", 0)), action.effects(), action.shield()),
            MechanicLimits.fromSection(section), EquipmentSetConfig.conditions(section, "conditions.sets"));
    }

    /** All sources of one ID must describe the same ability; prerequisites may differ. */
    public static void validateDefinitions(Collection<Mechanics> sources, Consumer<String> warning) {
        Map<String, Ability> definitions = new HashMap<>();
        Set<String> conflicts = new HashSet<>();
        for (Mechanics source : sources) {
            var m = source.getLowHealthTriggerMechanic();
            if (m == null) continue;
            var previous = definitions.putIfAbsent(m.ability.id, m.ability);
            if (previous != null && !previous.equals(m.ability)) conflicts.add(m.ability.id);
        }
        for (Mechanics source : sources) {
            var m = source.getLowHealthTriggerMechanic();
            if (m != null && conflicts.contains(m.ability.id)) {
                warning.accept("Conflicting low_health_trigger id '" + m.ability.id + "' on item '" + source.getId() + "' - mechanic not loaded");
                source.setLowHealthTriggerMechanic(null);
            }
        }
    }
}
