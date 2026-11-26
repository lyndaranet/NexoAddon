package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.potion.PotionEffectType;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

/** Equipment prerequisites belong to a source; the immutable definition belongs to a stable ability ID. */
public record ChargedAbilityMechanic(String slot, Ability ability, MechanicLimits limits, List<EquipmentSetCondition> sets) {
    public enum Kind { BLOCK_BREAK, HIT, DAMAGE }

    public record Trigger(Kind on, JobBoostMechanic.BlockFilter blocks, Set<EntityType> targets,
                          Set<DamageCause> causes, double minDamage) {
        public Trigger { targets = Set.copyOf(targets); causes = Set.copyOf(causes); }
        boolean matches(Kind kind, Material material, String nexoId, EntityType target, DamageCause cause, double damage) {
            if (kind != on) return false;
            if (kind == Kind.BLOCK_BREAK) return blocks.isEmpty() || blocks.matches(material, nexoId);
            return damage >= minDamage && (targets.isEmpty() || (target != null && targets.contains(target)))
                && (causes.isEmpty() || (cause != null && causes.contains(cause)));
        }
    }

    public record Ability(String id, List<Trigger> triggers, int threshold, int cooldownSeconds,
                          boolean chargeDuringCooldown, List<OnHitMechanic.OnHitEffect> effects,
                          AbsorptionShieldMechanic.Shield shield) {
        public Ability { triggers = List.copyOf(triggers); effects = List.copyOf(effects); }
        public Ability(String id, List<Trigger> triggers, int threshold, int cooldownSeconds,
                       boolean chargeDuringCooldown, List<OnHitMechanic.OnHitEffect> effects) {
            this(id, triggers, threshold, cooldownSeconds, chargeDuringCooldown, effects, null);
        }
    }

    public ChargedAbilityMechanic { sets = List.copyOf(sets); }

    public static ChargedAbilityMechanic fromSection(ConfigurationSection section, Predicate<String> knownBlock,
                                                     Function<String, PotionEffectType> effectType) {
        return fromSection(section, knownBlock, effectType, m -> m.isBlock() && !m.isAir() && !m.isLegacy());
    }

    static ChargedAbilityMechanic fromSection(ConfigurationSection section, Predicate<String> knownBlock,
                                               Function<String, PotionEffectType> effectType, Predicate<Material> validBlock) {
        keys(section, Set.of("id", "slot", "threshold", "cooldown", "charge_during_cooldown", "triggers", "action", "worlds", "requires", "conditions"));
        String id = text(section, "id", null);
        String slot = text(section, "slot", "mainhand").toLowerCase(Locale.ROOT);
        if (!JobBoostMechanic.SLOTS.contains(slot)) throw new IllegalArgumentException("slot: expected " + JobBoostMechanic.SLOTS);
        double rawThreshold = IncomingDamageConfig.number(section.get("threshold"), "threshold", 1, Integer.MAX_VALUE);
        if (rawThreshold != Math.rint(rawThreshold)) throw new IllegalArgumentException("threshold: expected integer");
        int cooldown = IncomingDamageConfig.cooldown(section.get("cooldown", 0));
        Object charge = section.get("charge_during_cooldown", false);
        if (!(charge instanceof Boolean charging)) throw new IllegalArgumentException("charge_during_cooldown: expected boolean");
        if (!(section.get("triggers") instanceof List<?> entries) || entries.isEmpty()) throw new IllegalArgumentException("triggers: expected non-empty list");
        List<Trigger> triggers = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            String path = "triggers[" + i + "]";
            if (!(entries.get(i) instanceof Map<?, ?> entry)) throw new IllegalArgumentException(path + ": expected map");
            Kind kind;
            try { kind = Kind.valueOf(String.valueOf(entry.get("event")).toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException error) { throw new IllegalArgumentException(path + ".event: expected block_break|hit|damage"); }
            Set<String> allowed = kind == Kind.BLOCK_BREAK ? Set.of("event", "blocks") : Set.of("event", "targets", "causes", "min_damage");
            for (Object key : entry.keySet()) if (!allowed.contains(key)) throw new IllegalArgumentException(path + "." + key + ": unknown field");
            var blocks = JobBoostMechanic.BlockFilter.EMPTY;
            if (entry.containsKey("blocks")) {
                try { blocks = BlockLocatorMechanic.parseTargets(entry.get("blocks"), knownBlock, validBlock); }
                catch (IllegalArgumentException error) { throw new IllegalArgumentException(path + ".blocks: " + error.getMessage()); }
            }
            Set<EntityType> targets = enums(entry, "targets", EntityType.class, path);
            for (EntityType target : targets) {
                if (target.getEntityClass() == null || !org.bukkit.entity.LivingEntity.class.isAssignableFrom(target.getEntityClass())) {
                    throw new IllegalArgumentException(path + ".targets: expected living entity type: " + target);
                }
            }
            Set<DamageCause> causes = enums(entry, "causes", DamageCause.class, path);
            double minimum = IncomingDamageConfig.number(entry.containsKey("min_damage") ? entry.get("min_damage") : 0, path + ".min_damage", 0, Double.MAX_VALUE);
            triggers.add(new Trigger(kind, blocks, targets, causes, minimum));
        }
        var action = EquippedActions.parse(section.getConfigurationSection("action"), effectType);
        var effects = action.effects();
        var shield = action.shield();
        IncomingDamageConfig.validateLimits(section);
        if (section.contains("conditions") && !section.isConfigurationSection("conditions")) throw new IllegalArgumentException("conditions: expected section");
        if (section.isConfigurationSection("conditions")) keys(section.getConfigurationSection("conditions"), Set.of("sets"));
        return new ChargedAbilityMechanic(slot, new Ability(id, triggers, (int) rawThreshold, cooldown, charging, effects, shield),
            MechanicLimits.fromSection(section), EquipmentSetConfig.conditions(section, "conditions.sets"));
    }

    /** Conflicting shared definitions fail closed for every source; slots and prerequisites may differ. */
    public static void validateDefinitions(Collection<Mechanics> sources, Consumer<String> warning) {
        Map<String, Ability> definitions = new HashMap<>();
        Set<String> conflicts = new HashSet<>();
        for (Mechanics source : sources) {
            ChargedAbilityMechanic m = source.getChargedAbilityMechanic();
            if (m == null) continue;
            Ability previous = definitions.putIfAbsent(m.ability.id, m.ability);
            if (previous != null && !previous.equals(m.ability)) conflicts.add(m.ability.id);
        }
        for (Mechanics source : sources) {
            ChargedAbilityMechanic m = source.getChargedAbilityMechanic();
            if (m != null && conflicts.contains(m.ability.id)) {
                warning.accept("Conflicting charged_ability id '" + m.ability.id + "' on item '" + source.getId() + "' - charged_ability not loaded");
                source.setChargedAbilityMechanic(null);
            }
        }
    }

    private static <E extends Enum<E>> Set<E> enums(Map<?, ?> entry, String key, Class<E> type, String path) {
        if (!entry.containsKey(key)) return Set.of();
        if (!(entry.get(key) instanceof List<?> list) || list.isEmpty()) throw new IllegalArgumentException(path + "." + key + ": expected non-empty list");
        Set<E> result = EnumSet.noneOf(type);
        for (Object raw : list) {
            try {
                if (!(raw instanceof String value)) throw new IllegalArgumentException();
                result.add(Enum.valueOf(type, value.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException error) { throw new IllegalArgumentException(path + "." + key + ": unknown value " + raw); }
        }
        return result;
    }

    private static void keys(ConfigurationSection section, Set<String> allowed) {
        for (String key : section.getKeys(false)) if (!allowed.contains(key)) throw new IllegalArgumentException(section.getCurrentPath() + "." + key + ": unknown field");
    }

    private static String text(ConfigurationSection section, String key, String fallback) {
        Object raw = section.get(key, fallback);
        if (!(raw instanceof String value) || value.isBlank() || !value.equals(value.trim())) throw new IllegalArgumentException(key + ": expected non-empty text");
        return value;
    }
}
