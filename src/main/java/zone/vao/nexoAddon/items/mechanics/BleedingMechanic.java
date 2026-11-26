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

/** Blutung nach bestätigtem Nahkampftreffer: Schaden über Zeit, ein Zustand je Ziel und Fähigkeit. */
public record BleedingMechanic(String slot, Ability ability, MechanicLimits limits, List<EquipmentSetCondition> sets) {
    public static final int MIN_INTERVAL_TICKS = 10, MAX_INTERVAL_TICKS = 200, MAX_DURATION_SECONDS = 600;
    public static final double MAX_DAMAGE = 20, MAX_TOTAL_DAMAGE = 1000;
    private static final Set<String> KEYS = Set.of("id", "slot", "chance", "duration", "interval_ticks", "damage",
        "max_total_damage", "cooldown", "targets", "worlds", "requires", "conditions");

    /** {@code ticks} = Anzahl der Schadenstakte je Anwendung; {@code budget} = Gesamtschaden je Zustand. */
    public record Ability(String id, double chance, int durationSeconds, int intervalTicks, double damage,
                          double maxTotalDamage, int cooldownSeconds, CombatTargets targets) {
        public int ticks() { return Math.max(1, durationSeconds * 20 / intervalTicks); }
        public double budget() { return Math.min(maxTotalDamage, damage * ticks()); }
    }

    public BleedingMechanic { sets = List.copyOf(sets); }

    public static BleedingMechanic fromSection(ConfigurationSection section) {
        if (section == null) throw new IllegalArgumentException("bleeding must be a section");
        for (String key : section.getKeys(false)) if (!KEYS.contains(key)) throw new IllegalArgumentException(key + ": unknown field");
        Object rawId = section.get("id");
        if (!(rawId instanceof String id) || id.isBlank() || !id.equals(id.trim())) throw new IllegalArgumentException("id: expected non-empty exact ID");
        Object rawSlot = section.get("slot", "mainhand");
        if (!(rawSlot instanceof String slot) || !JobBoostMechanic.SLOTS.contains(slot.toLowerCase(Locale.ROOT)))
            throw new IllegalArgumentException("slot: expected " + JobBoostMechanic.SLOTS);
        int duration = IncomingDamageConfig.duration(section.get("duration", 5), "duration");
        if (duration < 1 || duration > MAX_DURATION_SECONDS) throw new IllegalArgumentException("duration: expected 1.." + MAX_DURATION_SECONDS + " seconds");
        double interval = IncomingDamageConfig.number(section.get("interval_ticks", 20), "interval_ticks", MIN_INTERVAL_TICKS, MAX_INTERVAL_TICKS);
        if (interval != Math.rint(interval)) throw new IllegalArgumentException("interval_ticks: expected integer");
        if (duration * 20 < interval) throw new IllegalArgumentException("interval_ticks: longer than duration");
        double damage = IncomingDamageConfig.number(section.get("damage", 1), "damage", 0.1, MAX_DAMAGE);
        double total = section.contains("max_total_damage")
            ? IncomingDamageConfig.number(section.get("max_total_damage"), "max_total_damage", damage, MAX_TOTAL_DAMAGE) : MAX_TOTAL_DAMAGE;
        for (String key : List.of("targets", "conditions")) if (section.contains(key) && !section.isConfigurationSection(key))
            throw new IllegalArgumentException(key + ": expected section");
        if (section.isConfigurationSection("conditions") && !Set.of("sets").containsAll(section.getConfigurationSection("conditions").getKeys(false)))
            throw new IllegalArgumentException("conditions: only sets supported");
        IncomingDamageConfig.validateLimits(section);
        if (section.contains("uses")) throw new IllegalArgumentException("uses: not supported");
        return new BleedingMechanic(slot.toLowerCase(Locale.ROOT), new Ability(id,
            IncomingDamageConfig.number(section.get("chance", 1), "chance", 0, 1), duration, (int) interval, damage, total,
            IncomingDamageConfig.cooldown(section.get("cooldown", 0)), CombatTargets.parse(section.getConfigurationSection("targets"))),
            MechanicLimits.fromSection(section), EquipmentSetConfig.conditions(section, "conditions.sets"));
    }

    public static void validateDefinitions(Collection<Mechanics> sources, Consumer<String> warning) {
        Map<String, Ability> definitions = new HashMap<>(); Set<String> conflicts = new HashSet<>();
        for (var source : sources) {
            var m = source.getBleedingMechanic(); if (m == null) continue;
            var previous = definitions.putIfAbsent(m.ability.id, m.ability);
            if (previous != null && !previous.equals(m.ability)) conflicts.add(m.ability.id);
        }
        for (var source : sources) {
            var m = source.getBleedingMechanic();
            if (m != null && conflicts.contains(m.ability.id)) {
                warning.accept("Conflicting bleeding id '" + m.ability.id + "' on item '" + source.getId() + "' - mechanic not loaded");
                source.setBleedingMechanic(null);
            }
        }
    }
}
