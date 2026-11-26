package zone.vao.nexoAddon.items.mechanics;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

public record CombatRecoveryMechanic(String slot, Ability ability, MechanicLimits limits, List<EquipmentSetCondition> sets) {
    public record Ability(String id, int waitSeconds, double amount, int intervalSeconds, double budget, int maxDurationSeconds) {}
    public CombatRecoveryMechanic { sets = List.copyOf(sets); }

    public static CombatRecoveryMechanic fromSection(ConfigurationSection section) {
        for (String key : section.getKeys(false)) if (!Set.of("id", "slot", "wait", "amount", "interval", "budget", "max_duration", "worlds", "requires", "conditions").contains(key))
            throw new IllegalArgumentException(key + ": unknown field");
        Object rawId = section.get("id");
        if (!(rawId instanceof String id) || id.isBlank() || !id.equals(id.trim())) throw new IllegalArgumentException("id: expected non-empty exact ID");
        Object rawSlot = section.get("slot", "armor_chest");
        if (!(rawSlot instanceof String slot) || !JobBoostMechanic.SLOTS.contains(slot.toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("slot: expected " + JobBoostMechanic.SLOTS);
        int wait = IncomingDamageConfig.duration(section.get("wait", "8s"), "wait");
        int interval = IncomingDamageConfig.duration(section.get("interval", "2s"), "interval");
        int duration = IncomingDamageConfig.duration(section.get("max_duration", "30s"), "max_duration");
        if (interval <= 0 || duration <= 0) throw new IllegalArgumentException("interval/max_duration: must round to at least one second");
        double amount = IncomingDamageConfig.number(section.get("amount", 1), "amount", Double.MIN_VALUE, Double.MAX_VALUE);
        double budget = IncomingDamageConfig.number(section.get("budget", 6), "budget", Double.MIN_VALUE, Double.MAX_VALUE);
        IncomingDamageConfig.validateLimits(section);
        if (section.contains("conditions") && !section.isConfigurationSection("conditions")) throw new IllegalArgumentException("conditions: expected section");
        if (section.isConfigurationSection("conditions") && !Set.of("sets").containsAll(section.getConfigurationSection("conditions").getKeys(false))) throw new IllegalArgumentException("conditions: only sets supported");
        return new CombatRecoveryMechanic(slot.toLowerCase(Locale.ROOT), new Ability(id, wait, amount, interval, budget, duration),
            MechanicLimits.fromSection(section), EquipmentSetConfig.conditions(section, "conditions.sets"));
    }

    public static void validateDefinitions(Collection<Mechanics> sources, Consumer<String> warning) {
        Map<String, Ability> definitions = new HashMap<>(); Set<String> conflicts = new HashSet<>();
        for (var source : sources) {
            var m = source.getCombatRecoveryMechanic(); if (m == null) continue;
            var previous = definitions.putIfAbsent(m.ability.id, m.ability);
            if (previous != null && !previous.equals(m.ability)) conflicts.add(m.ability.id);
        }
        for (var source : sources) {
            var m = source.getCombatRecoveryMechanic();
            if (m != null && conflicts.contains(m.ability.id)) {
                warning.accept("Conflicting combat_recovery id '" + m.ability.id + "' on item '" + source.getId() + "' - mechanic not loaded");
                source.setCombatRecoveryMechanic(null);
            }
        }
    }
}
