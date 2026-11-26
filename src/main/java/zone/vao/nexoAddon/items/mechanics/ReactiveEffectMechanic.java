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

public record ReactiveEffectMechanic(String slot, Ability ability, MechanicLimits limits, List<EquipmentSetCondition> sets) {
    public record Ability(String id, OnHitMechanic.OnHitEffect effect, double chance, int cooldownSeconds, CombatTargets targets) {}
    public ReactiveEffectMechanic { sets = List.copyOf(sets); }

    public static ReactiveEffectMechanic fromSection(ConfigurationSection section, Function<String, PotionEffectType> types) {
        for (String key : section.getKeys(false)) if (!Set.of("id", "slot", "effect", "chance", "cooldown", "targets", "worlds", "requires", "conditions").contains(key))
            throw new IllegalArgumentException(key + ": unknown field");
        Object rawId = section.get("id");
        if (!(rawId instanceof String id) || id.isBlank() || !id.equals(id.trim())) throw new IllegalArgumentException("id: expected non-empty exact ID");
        Object rawSlot = section.get("slot", "armor_chest");
        if (!(rawSlot instanceof String slot) || !JobBoostMechanic.SLOTS.contains(slot.toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("slot: expected " + JobBoostMechanic.SLOTS);
        ConfigurationSection effect = section.getConfigurationSection("effect");
        if (effect == null) throw new IllegalArgumentException("effect: expected section");
        // Reuse strict type/amplifier/duration validation, without changing beneficial action rules.
        var wrapper = new org.bukkit.configuration.MemoryConfiguration();
        wrapper.set("effects", List.of(effect.getValues(false)));
        var parsed = IncomingDamageConfig.effects(wrapper, types).getFirst();
        IncomingDamageConfig.validateLimits(section);
        for (String key : List.of("targets", "conditions")) if (section.contains(key) && !section.isConfigurationSection(key)) throw new IllegalArgumentException(key + ": expected section");
        if (section.isConfigurationSection("conditions") && !Set.of("sets").containsAll(section.getConfigurationSection("conditions").getKeys(false))) throw new IllegalArgumentException("conditions: only sets supported");
        return new ReactiveEffectMechanic(slot.toLowerCase(Locale.ROOT), new Ability(id, parsed,
            IncomingDamageConfig.number(section.get("chance", 1), "chance", 0, 1), IncomingDamageConfig.cooldown(section.get("cooldown", 0)),
            CombatTargets.parse(section.getConfigurationSection("targets"))), MechanicLimits.fromSection(section), EquipmentSetConfig.conditions(section, "conditions.sets"));
    }

    public static void validateDefinitions(Collection<Mechanics> sources, Consumer<String> warning) {
        Map<String, Ability> definitions = new HashMap<>(); Set<String> conflicts = new HashSet<>();
        for (var source : sources) {
            var m = source.getReactiveEffectMechanic();
            if (m == null) continue;
            var previous = definitions.putIfAbsent(m.ability.id, m.ability);
            if (previous != null && !previous.equals(m.ability)) conflicts.add(m.ability.id);
        }
        for (var source : sources) {
            var m = source.getReactiveEffectMechanic();
            if (m != null && conflicts.contains(m.ability.id)) {
                warning.accept("Conflicting reactive_effect id '" + m.ability.id + "' on item '" + source.getId() + "' - mechanic not loaded");
                source.setReactiveEffectMechanic(null);
            }
        }
    }
}
