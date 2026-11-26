package zone.vao.nexoAddon.items.mechanics;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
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
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.potion.PotionEffectType;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

/** Area wave of harmful potion effects around a carrier that has confirmably lost health. */
public record RetaliationPulseMechanic(String slot, Ability ability, MechanicLimits limits, List<EquipmentSetCondition> sets) {
    public static final double MAX_RADIUS = 16;
    public static final int MAX_TARGETS = 64;
    private static final Set<DamageCause> DEFAULT_CAUSES = Collections.unmodifiableSet(EnumSet.of(
        DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK, DamageCause.PROJECTILE));

    public record Ability(String id, List<OnHitMechanic.OnHitEffect> effects, double radius, int maxTargets, double chance,
                          int cooldownSeconds, Set<DamageCause> causes, boolean lineOfSight, boolean hostileOnly,
                          CombatTargets targets) {
        public Ability { effects = List.copyOf(effects); causes = Set.copyOf(causes); }

        /** Shared combat filter plus the default "enemy mobs only" rule; players need an explicit pvp opt-in. */
        public boolean accepts(Player owner, LivingEntity target) {
            return !(target instanceof ArmorStand) && targets.accepts(owner, target)
                && (!hostileOnly || target instanceof Enemy || (target instanceof Player && targets.pvp()));
        }
    }

    public RetaliationPulseMechanic { sets = List.copyOf(sets); }

    public static RetaliationPulseMechanic fromSection(ConfigurationSection section, Function<String, PotionEffectType> types) {
        for (String key : section.getKeys(false)) if (!Set.of("id", "slot", "causes", "radius", "max_targets", "chance", "cooldown",
            "line_of_sight", "effects", "targets", "worlds", "requires", "conditions").contains(key))
            throw new IllegalArgumentException(key + ": unknown field");
        Object rawId = section.get("id");
        if (!(rawId instanceof String id) || id.isBlank() || !id.equals(id.trim())) throw new IllegalArgumentException("id: expected non-empty exact ID");
        Object rawSlot = section.get("slot", "armor_chest");
        if (!(rawSlot instanceof String slot) || !JobBoostMechanic.SLOTS.contains(slot.toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("slot: expected " + JobBoostMechanic.SLOTS);
        var effects = IncomingDamageConfig.effects(section, types);
        for (var effect : effects) if (effect.type().getEffectCategory() != PotionEffectType.Category.HARMFUL)
            throw new IllegalArgumentException("effects: only harmful effects are supported: " + effect.type());
        IncomingDamageConfig.validateLimits(section);
        for (String key : List.of("targets", "conditions")) if (section.contains(key) && !section.isConfigurationSection(key)) throw new IllegalArgumentException(key + ": expected section");
        if (section.isConfigurationSection("conditions") && !Set.of("sets").containsAll(section.getConfigurationSection("conditions").getKeys(false))) throw new IllegalArgumentException("conditions: only sets supported");
        if (section.contains("line_of_sight") && !section.isBoolean("line_of_sight")) throw new IllegalArgumentException("line_of_sight: expected boolean");
        double radius = IncomingDamageConfig.number(section.get("radius", 3), "radius", 0.5, MAX_RADIUS);
        double maxTargets = IncomingDamageConfig.number(section.get("max_targets", 5), "max_targets", 1, MAX_TARGETS);
        if (maxTargets != Math.rint(maxTargets)) throw new IllegalArgumentException("max_targets: must be an integer");
        var targets = section.getConfigurationSection("targets");
        boolean hostileOnly = true;
        if (targets != null) {
            if (targets.contains("hostile_only") && !targets.isBoolean("hostile_only")) throw new IllegalArgumentException("targets.hostile_only: expected boolean");
            hostileOnly = targets.getBoolean("hostile_only", true);
            var shared = new MemoryConfiguration();
            for (String key : targets.getKeys(false)) if (!key.equals("hostile_only")) shared.set(key, targets.get(key));
            targets = shared;
        }
        return new RetaliationPulseMechanic(slot.toLowerCase(Locale.ROOT), new Ability(id, effects, radius, (int) maxTargets,
            IncomingDamageConfig.number(section.get("chance", 1), "chance", 0, 1), IncomingDamageConfig.cooldown(section.get("cooldown", 0)),
            causes(section), section.getBoolean("line_of_sight", true), hostileOnly, CombatTargets.parse(targets)),
            MechanicLimits.fromSection(section), EquipmentSetConfig.conditions(section, "conditions.sets"));
    }

    private static Set<DamageCause> causes(ConfigurationSection section) {
        if (!section.contains("causes")) return DEFAULT_CAUSES;
        if (!section.isList("causes")) throw new IllegalArgumentException("causes: expected list");
        Set<DamageCause> result = EnumSet.noneOf(DamageCause.class);
        List<?> raw = section.getList("causes", List.of());
        for (int i = 0; i < raw.size(); i++) {
            try {
                if (!(raw.get(i) instanceof String name)) throw new IllegalArgumentException();
                result.add(DamageCause.valueOf(name.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException error) { throw new IllegalArgumentException("causes[" + i + "]: unknown DamageCause: " + raw.get(i)); }
        }
        if (result.isEmpty()) throw new IllegalArgumentException("causes: expected at least one DamageCause");
        return result;
    }

    public static void validateDefinitions(Collection<Mechanics> sources, Consumer<String> warning) {
        Map<String, Ability> definitions = new HashMap<>(); Set<String> conflicts = new HashSet<>();
        for (var source : sources) {
            var m = source.getRetaliationPulseMechanic();
            if (m == null) continue;
            var previous = definitions.putIfAbsent(m.ability.id, m.ability);
            if (previous != null && !previous.equals(m.ability)) conflicts.add(m.ability.id);
        }
        for (var source : sources) {
            var m = source.getRetaliationPulseMechanic();
            if (m != null && conflicts.contains(m.ability.id)) {
                warning.accept("Conflicting retaliation_pulse id '" + m.ability.id + "' on item '" + source.getId() + "' - mechanic not loaded");
                source.setRetaliationPulseMechanic(null);
            }
        }
    }
}
