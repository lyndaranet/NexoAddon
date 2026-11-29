package zone.vao.nexoAddon.items.mechanics;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.entity.EntityPotionEffectEvent.Cause;
import org.bukkit.potion.PotionEffectType;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

/** Permanent equipment resistance against new applications, never a cleanup of running effects. */
public record EffectResistanceMechanic(String slot, Map<PotionEffectType, Resistance> effects, Set<Cause> ignoreCauses,
                                       MechanicLimits limits, List<EquipmentSetCondition> sets) {
    public record Resistance(boolean immune, double durationFactor, int minDurationTicks) {
        /** Infinite durations remain infinite unless explicitly immune. The minimum never lengthens an input. */
        public int duration(int incoming) {
            if (immune) return 0;
            if (incoming < 0) return incoming;
            // Decimal multiplication avoids 90 * 0.7 becoming 62.999... and losing an extra tick.
            int scaled = BigDecimal.valueOf(incoming).multiply(BigDecimal.valueOf(durationFactor)).intValue();
            return Math.min(incoming, Math.max(minDurationTicks, scaled));
        }
    }

    public EffectResistanceMechanic {
        effects = Map.copyOf(effects); ignoreCauses = Set.copyOf(ignoreCauses); sets = List.copyOf(sets);
    }

    private static final String PATH = "Mechanics.effect_resistance";
    private static final Set<String> SLOTS = Set.of("mainhand", "offhand", "armor_head", "armor_chest", "armor_legs", "armor_feet", "any");

    public static EffectResistanceMechanic load(ConfigurationSection item, String itemId,
                                                 Function<String, PotionEffectType> resolve, Consumer<String> warning) {
        if (!item.contains(PATH)) return null;
        try {
            ConfigurationSection section = item.getConfigurationSection(PATH);
            if (section == null) throw invalid("", "must be a section");
            keys(section, "", Set.of("slot", "effects", "ignore_causes", "worlds", "requires", "conditions"));
            Object rawSlot = section.get("slot");
            if (!(rawSlot instanceof String slot) || !SLOTS.contains(slot.toLowerCase(Locale.ROOT))) throw invalid("slot", "required: " + SLOTS);
            if (!section.isList("effects") || section.getList("effects").isEmpty()) throw invalid("effects", "must be a non-empty list");
            Map<PotionEffectType, Resistance> effects = new LinkedHashMap<>();
            List<?> entries = section.getList("effects");
            for (int i = 0; i < entries.size(); i++) {
                String path = "effects[" + i + "]";
                if (!(entries.get(i) instanceof Map<?, ?> entry)) throw invalid(path, "must be a map");
                for (Object key : entry.keySet()) {
                    if (!(key instanceof String) || !Set.of("type", "immune", "duration_factor", "min_duration_ticks").contains(key)) throw invalid(path + "." + key, "unknown field");
                }
                PotionEffectType type = entry.get("type") instanceof String name ? resolve.apply(name) : null;
                if (type == null) throw invalid(path + ".type", "unknown PotionEffectType: " + entry.get("type"));
                if (effects.containsKey(type)) throw invalid(path + ".type", "duplicate effect type");
                Object rawImmune = entry.containsKey("immune") ? entry.get("immune") : false;
                if (!(rawImmune instanceof Boolean immune)) throw invalid(path + ".immune", "must be boolean");
                if (immune && (entry.containsKey("duration_factor") || entry.containsKey("min_duration_ticks"))) throw invalid(path, "immune cannot be combined with duration fields");
                double factor = immune ? 0 : IncomingDamageConfig.number(entry.get("duration_factor"), path + ".duration_factor", 0, 1);
                double minimum = IncomingDamageConfig.number(entry.containsKey("min_duration_ticks") ? entry.get("min_duration_ticks") : 0,
                    path + ".min_duration_ticks", 0, Integer.MAX_VALUE);
                if (minimum != Math.rint(minimum)) throw invalid(path + ".min_duration_ticks", "must be a whole number of ticks");
                effects.put(type, new Resistance(immune, factor, (int) minimum));
            }
            Set<Cause> ignored = EnumSet.noneOf(Cause.class);
            if (section.contains("ignore_causes") && !section.isList("ignore_causes")) throw invalid("ignore_causes", "must be a list");
            for (Object value : section.getList("ignore_causes", List.of())) {
                try {
                    if (!(value instanceof String name)) throw new IllegalArgumentException();
                    ignored.add(Cause.valueOf(name.toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException error) { throw invalid("ignore_causes", "unknown event cause: " + value); }
            }
            IncomingDamageConfig.validateLimits(section);
            keys(section, "worlds", Set.of("allow", "deny", "allow_everywhere"));
            keys(section, "requires", Set.of("job", "min_level", "min_prestige", "message"));
            if (section.contains("conditions") && !section.isConfigurationSection("conditions")) throw invalid("conditions", "must be a section");
            keys(section, "conditions", Set.of("sets"));
            List<EquipmentSetCondition> sets;
            try { sets = EquipmentSetConfig.conditions(section, "conditions.sets"); }
            catch (IllegalArgumentException error) { throw invalid("conditions.sets", error.getMessage()); }
            return new EffectResistanceMechanic(slot.toLowerCase(Locale.ROOT), effects, ignored, MechanicLimits.fromSection(section), sets);
        } catch (IllegalArgumentException error) {
            warning.accept("Invalid effect_resistance for item '" + itemId + "': " + PATH + error.getMessage() + " - effect_resistance not loaded");
            return null;
        }
    }

    private static void keys(ConfigurationSection section, String path, Set<String> allowed) {
        ConfigurationSection child = path.isEmpty() ? section : section.getConfigurationSection(path);
        if (child == null) return;
        for (String field : child.getKeys(false)) if (!allowed.contains(field)) throw invalid(path.isEmpty() ? field : path + "." + field, "unknown field");
    }

    private static IllegalArgumentException invalid(String path, String message) {
        return new IllegalArgumentException((path.isEmpty() ? "" : "." + path) + ": " + message);
    }
}
