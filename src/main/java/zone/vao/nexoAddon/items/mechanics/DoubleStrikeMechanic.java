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

/** Verzögerter Zusatztreffer nach bestätigtem Nahkampftreffer; Basis ist der Basisschaden des auslösenden Treffers. */
public record DoubleStrikeMechanic(String slot, Ability ability, MechanicLimits limits, List<EquipmentSetCondition> sets) {
    /** Unter 10 Ticks läge der Zusatztreffer noch in der halben Unverwundbarkeit (20 Ticks) des Ziels. */
    public static final int MIN_DELAY_TICKS = 10, MAX_DELAY_TICKS = 100;
    public static final double MAX_DAMAGE = 1000, MAX_RANGE = 8;
    private static final Set<String> KEYS = Set.of("id", "slot", "chance", "delay_ticks", "damage_factor", "max_damage",
        "range", "cooldown", "targets", "worlds", "requires", "conditions");

    public record Ability(String id, double chance, int delayTicks, double damageFactor, double maxDamage, double range,
                          int cooldownSeconds, CombatTargets targets) {
        /** Zusatzschaden vor Rüstung: Basisschaden mal Faktor, begrenzt durch {@code max_damage}. */
        public double amount(double baseDamage) {
            if (!Double.isFinite(baseDamage) || baseDamage <= 0) return 0;
            double amount = Math.min(maxDamage, baseDamage * damageFactor);
            return Double.isFinite(amount) && amount > 0 ? amount : 0;
        }
    }

    public DoubleStrikeMechanic { sets = List.copyOf(sets); }

    public static DoubleStrikeMechanic fromSection(ConfigurationSection section) {
        if (section == null) throw new IllegalArgumentException("double_strike must be a section");
        for (String key : section.getKeys(false)) if (!KEYS.contains(key)) throw new IllegalArgumentException(key + ": unknown field");
        Object rawId = section.get("id");
        if (!(rawId instanceof String id) || id.isBlank() || !id.equals(id.trim())) throw new IllegalArgumentException("id: expected non-empty exact ID");
        Object rawSlot = section.get("slot", "mainhand");
        if (!(rawSlot instanceof String slot) || !JobBoostMechanic.SLOTS.contains(slot.toLowerCase(Locale.ROOT)))
            throw new IllegalArgumentException("slot: expected " + JobBoostMechanic.SLOTS);
        double delay = IncomingDamageConfig.number(section.get("delay_ticks", 12), "delay_ticks", MIN_DELAY_TICKS, MAX_DELAY_TICKS);
        if (delay != Math.rint(delay)) throw new IllegalArgumentException("delay_ticks: expected integer");
        for (String key : List.of("targets", "conditions")) if (section.contains(key) && !section.isConfigurationSection(key))
            throw new IllegalArgumentException(key + ": expected section");
        if (section.isConfigurationSection("conditions") && !Set.of("sets").containsAll(section.getConfigurationSection("conditions").getKeys(false)))
            throw new IllegalArgumentException("conditions: only sets supported");
        IncomingDamageConfig.validateLimits(section);
        if (section.contains("uses")) throw new IllegalArgumentException("uses: not supported");
        return new DoubleStrikeMechanic(slot.toLowerCase(Locale.ROOT), new Ability(id,
            IncomingDamageConfig.number(section.get("chance", 1), "chance", 0, 1), (int) delay,
            IncomingDamageConfig.number(section.get("damage_factor", .5), "damage_factor", 0.05, 2),
            IncomingDamageConfig.number(section.get("max_damage", 10), "max_damage", 0.5, MAX_DAMAGE),
            IncomingDamageConfig.number(section.get("range", 4.5), "range", 1, MAX_RANGE),
            IncomingDamageConfig.cooldown(section.get("cooldown", 0)), CombatTargets.parse(section.getConfigurationSection("targets"))),
            MechanicLimits.fromSection(section), EquipmentSetConfig.conditions(section, "conditions.sets"));
    }

    public static void validateDefinitions(Collection<Mechanics> sources, Consumer<String> warning) {
        Map<String, Ability> definitions = new HashMap<>(); Set<String> conflicts = new HashSet<>();
        for (var source : sources) {
            var m = source.getDoubleStrikeMechanic(); if (m == null) continue;
            var previous = definitions.putIfAbsent(m.ability.id, m.ability);
            if (previous != null && !previous.equals(m.ability)) conflicts.add(m.ability.id);
        }
        for (var source : sources) {
            var m = source.getDoubleStrikeMechanic();
            if (m != null && conflicts.contains(m.ability.id)) {
                warning.accept("Conflicting double_strike id '" + m.ability.id + "' on item '" + source.getId() + "' - mechanic not loaded");
                source.setDoubleStrikeMechanic(null);
            }
        }
    }
}
