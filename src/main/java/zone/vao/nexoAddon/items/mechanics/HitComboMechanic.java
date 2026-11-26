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
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.potion.PotionEffectType;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

/** A stable ability definition, independent of the equipment that grants it. */
public record HitComboMechanic(String slot, Ability ability, MechanicLimits limits, List<EquipmentSetCondition> sets) {
    /** Optional damage bonus armed for the player's next confirmed qualifying hit. */
    public record NextHit(double factor, int windowSeconds, boolean melee, boolean projectiles) {}
    public record Action(boolean self, List<OnHitMechanic.OnHitEffect> effects, NextHit nextHit) {
        public Action { effects = List.copyOf(effects); }
        public Action(boolean self, List<OnHitMechanic.OnHitEffect> effects) { this(self, effects, null); }
    }
    public record Ability(String id, int hits, int maxIntervalSeconds, boolean resetOnTargetChange,
                          boolean melee, boolean projectiles, int cooldownSeconds, CombatTargets targets, Action action) {}
    public HitComboMechanic { sets = List.copyOf(sets); }

    public static HitComboMechanic fromSection(ConfigurationSection section, Function<String, PotionEffectType> types) {
        keys(section, Set.of("id", "slot", "hits", "max_interval", "reset_on_target_change", "melee", "projectiles",
            "cooldown", "targets", "action", "worlds", "requires", "conditions"));
        Object rawId = section.get("id");
        if (!(rawId instanceof String id) || id.isBlank() || !id.equals(id.trim())) throw new IllegalArgumentException("id: expected non-empty exact ID");
        Object rawSlot = section.get("slot", "mainhand");
        if (!(rawSlot instanceof String slot) || !JobBoostMechanic.SLOTS.contains(slot.toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("slot: expected " + JobBoostMechanic.SLOTS);
        double hits = IncomingDamageConfig.number(section.get("hits"), "hits", 1, Integer.MAX_VALUE);
        if (hits != Math.rint(hits)) throw new IllegalArgumentException("hits: expected integer");
        int interval = IncomingDamageConfig.duration(section.get("max_interval"), "max_interval");
        if (interval < 1) throw new IllegalArgumentException("max_interval: expected positive duration in whole seconds");
        boolean melee = flag(section, "melee", true), projectiles = flag(section, "projectiles", true);
        if (!melee && !projectiles) throw new IllegalArgumentException("melee/projectiles: enable at least one");
        var action = section.getConfigurationSection("action");
        if (action == null) throw new IllegalArgumentException("action: expected section");
        keys(action, Set.of("type", "target", "effects", "next_hit"));
        if (!"effects".equals(action.get("type", "effects"))) throw new IllegalArgumentException("action.type: expected effects");
        Object target = action.get("target", "self");
        if (!Set.of("self", "target").contains(target)) throw new IllegalArgumentException("action.target: expected self|target");
        boolean self = "self".equals(target);
        NextHit nextHit = nextHit(action);
        List<OnHitMechanic.OnHitEffect> effects = List.of();
        if (nextHit == null || action.contains("effects")) {
            var copy = new MemoryConfiguration();
            copy.set("type", "effects"); copy.set("effects", action.get("effects"));
            effects = self ? EquippedActions.parse(copy, types).effects() : IncomingDamageConfig.effects(copy, types);
        }
        if (!self && effects.stream().anyMatch(e -> e.type().getEffectCategory() != PotionEffectType.Category.HARMFUL))
            throw new IllegalArgumentException("action.effects: target actions require harmful effects");
        IncomingDamageConfig.validateLimits(section);
        for (String key : List.of("targets", "conditions")) if (section.contains(key) && !section.isConfigurationSection(key)) throw new IllegalArgumentException(key + ": expected section");
        if (section.isConfigurationSection("conditions")) keys(section.getConfigurationSection("conditions"), Set.of("sets"));
        return new HitComboMechanic(slot.toLowerCase(Locale.ROOT), new Ability(id, (int) hits, interval,
            flag(section, "reset_on_target_change", true), melee, projectiles, IncomingDamageConfig.cooldown(section.get("cooldown", 0)),
            CombatTargets.parse(section.getConfigurationSection("targets")), new Action(self, effects, nextHit)),
            MechanicLimits.fromSection(section), EquipmentSetConfig.conditions(section, "conditions.sets"));
    }
    private static NextHit nextHit(ConfigurationSection action) {
        if (!action.contains("next_hit")) return null;
        var section = action.getConfigurationSection("next_hit");
        if (section == null) throw new IllegalArgumentException("action.next_hit: expected section");
        keys(section, Set.of("factor", "window", "melee", "projectiles"));
        double factor = IncomingDamageConfig.number(section.get("factor"), "action.next_hit.factor", 0.1, 5);
        int window = IncomingDamageConfig.duration(section.get("window", 5), "action.next_hit.window");
        if (window < 1 || window > 60) throw new IllegalArgumentException("action.next_hit.window: expected 1-60 whole seconds");
        boolean melee = flag(section, "melee", true), projectiles = flag(section, "projectiles", true);
        if (!melee && !projectiles) throw new IllegalArgumentException("action.next_hit: enable melee or projectiles");
        return new NextHit(factor, window, melee, projectiles);
    }
    private static boolean flag(ConfigurationSection section, String key, boolean fallback) {
        if (!(section.get(key, fallback) instanceof Boolean value)) throw new IllegalArgumentException(key + ": expected boolean");
        return value;
    }
    private static void keys(ConfigurationSection section, Set<String> allowed) {
        for (String key : section.getKeys(false)) if (!allowed.contains(key)) throw new IllegalArgumentException(key + ": unknown field");
    }
    public static void validateDefinitions(Collection<Mechanics> sources, Consumer<String> warning) {
        Map<String, Ability> definitions = new HashMap<>(); Set<String> conflicts = new HashSet<>();
        for (var source : sources) {
            var m = source.getHitComboMechanic(); if (m == null) continue;
            var previous = definitions.putIfAbsent(m.ability.id, m.ability);
            if (previous != null && !previous.equals(m.ability)) conflicts.add(m.ability.id);
        }
        for (var source : sources) {
            var m = source.getHitComboMechanic();
            if (m != null && conflicts.contains(m.ability.id)) {
                warning.accept("Conflicting hit_combo id '" + m.ability.id + "' on item '" + source.getId() + "' - mechanic not loaded");
                source.setHitComboMechanic(null);
            }
        }
    }
}
