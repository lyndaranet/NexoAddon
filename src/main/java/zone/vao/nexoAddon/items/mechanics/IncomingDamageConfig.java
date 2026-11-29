package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.utils.hooks.JobSystemHook;

/** Strict, fail-closed loading for the optional event_trigger.on_damage section. */
public final class IncomingDamageConfig {
    private static final String PATH = "Mechanics.event_trigger.on_damage";
    private static final Set<String> SLOTS = Set.of("any", "mainhand", "offhand", "armor_head", "armor_chest", "armor_legs", "armor_feet");
    private static final Pattern TIME = Pattern.compile("^(\\d+(?:\\.\\d+)?)([a-z]*)$");

    private IncomingDamageConfig() {}

    @Nullable
    public static EventTriggerMechanic.OnDamage load(ConfigurationSection item, String itemId,
                                                     Function<String, PotionEffectType> effectType,
                                                     Consumer<String> warning) {
        if (!item.contains(PATH)) return null;
        try {
            ConfigurationSection section = item.getConfigurationSection(PATH);
            if (section == null) throw invalid("", "must be a section");
            for (String field : section.getKeys(false)) {
                if (!Set.of("slot", "causes", "min_damage", "chance", "cooldown", "effects", "uses", "worlds", "requires").contains(field)) {
                    throw invalid(field, "unknown field");
                }
            }
            Object rawSlot = section.get("slot");
            if (!(rawSlot instanceof String value) || !SLOTS.contains(value.toLowerCase(Locale.ROOT))) {
                throw invalid("slot", "required: " + SLOTS);
            }
            String slot = ((String) rawSlot).toLowerCase(Locale.ROOT);
            Set<DamageCause> causes = new HashSet<>();
            if (section.contains("causes") && !section.isList("causes")) throw invalid("causes", "must be a list");
            List<?> rawCauses = section.getList("causes", List.of());
            for (int i = 0; i < rawCauses.size(); i++) {
                Object raw = rawCauses.get(i);
                try {
                    if (!(raw instanceof String name)) throw new IllegalArgumentException();
                    causes.add(DamageCause.valueOf(name.toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException error) {
                    throw invalid("causes[" + i + "]", "unknown DamageCause: " + raw);
                }
            }
            double minimum = number(section.get("min_damage", 0), "min_damage", 0, Double.MAX_VALUE);
            double chance = number(section.get("chance", 1), "chance", 0, 1);
            int cooldown = cooldown(section.get("cooldown", 0));
            List<OnHitMechanic.OnHitEffect> effects = effects(section, effectType);
            validateLimits(section);
            return new EventTriggerMechanic.OnDamage(slot, Set.copyOf(causes), minimum, chance, cooldown,
                effects, MechanicLimits.fromSection(section));
        } catch (IllegalArgumentException error) {
            warning.accept("Invalid event_trigger for item '" + itemId + "': " + PATH + error.getMessage()
                + " - on_damage not loaded");
            return null;
        }
    }

    static List<OnHitMechanic.OnHitEffect> effects(ConfigurationSection section, Function<String, PotionEffectType> effectType) {
        if (!section.isList("effects") || section.getList("effects").isEmpty()) {
            throw invalid("effects", "must be a non-empty list");
        }
        List<OnHitMechanic.OnHitEffect> effects = new ArrayList<>();
        List<?> rawEffects = section.getList("effects");
        for (int i = 0; i < rawEffects.size(); i++) {
            String field = "effects[" + i + "]";
            if (!(rawEffects.get(i) instanceof Map<?, ?> entry)) throw invalid(field, "must be a map");
            for (Object key : entry.keySet()) {
                if (!Set.of("type", "amplifier", "duration").contains(key)) throw invalid(field + "." + key, "unknown effect field");
            }
            Object rawType = entry.get("type");
            PotionEffectType type;
            try {
                type = rawType instanceof String name ? effectType.apply(name) : null;
            } catch (IllegalArgumentException error) {
                throw invalid(field + ".type", "invalid PotionEffectType: " + rawType);
            }
            if (type == null) throw invalid(field + ".type", "unknown PotionEffectType: " + rawType);
            int amplifier = integer(entry.containsKey("amplifier") ? entry.get("amplifier") : 0, field + ".amplifier", 0, 255);
            int duration = integer(entry.containsKey("duration") ? entry.get("duration") : 1, field + ".duration", 1, Integer.MAX_VALUE / 20);
            effects.add(new OnHitMechanic.OnHitEffect(type, amplifier, duration));
        }
        return List.copyOf(effects);
    }

    static void validateLimits(ConfigurationSection section) {
        for (String field : List.of("uses", "worlds", "requires")) {
            if (section.contains(field) && !section.isConfigurationSection(field)) throw invalid(field, "must be a section");
        }
        if (section.contains("uses")) {
            integer(section.get("uses.max"), "uses.max", 1, Integer.MAX_VALUE);
            Object mode = section.get("uses.on_empty", "destroy");
            if (!(mode instanceof String name) || !Set.of("destroy", "keep", "consume").contains(name.toLowerCase(Locale.ROOT))) {
                throw invalid("uses.on_empty", "expected destroy|keep|consume");
            }
            if (section.contains("uses.lore") && !section.isString("uses.lore")) throw invalid("uses.lore", "must be text");
        }
        for (String field : List.of("worlds.allow", "worlds.deny")) {
            if (section.contains(field) && (!section.isList(field)
                || section.getList(field).stream().anyMatch(value -> !(value instanceof String)))) {
                throw invalid(field, "must be a list of world names");
            }
        }
        if (section.contains("requires")) {
            if (!section.isString("requires.job") || section.getString("requires.job").isBlank()) throw invalid("requires.job", "required job name");
            String job = JobSystemHook.normalize(section.getString("requires.job"));
            if (Boolean.FALSE.equals(JobSystemHook.isKnownJob(job))) throw invalid("requires.job", "unknown job: " + job);
            if (section.contains("requires.min_level")) integer(section.get("requires.min_level"), "requires.min_level", 1, Integer.MAX_VALUE);
            if (section.contains("requires.min_prestige")) integer(section.get("requires.min_prestige"), "requires.min_prestige", 0, Integer.MAX_VALUE);
            if (section.contains("requires.message") && !section.isString("requires.message")) throw invalid("requires.message", "must be text");
        }
        try {
            WorldFilter.fromSection(section);
        } catch (IllegalArgumentException failure) {
            throw new IllegalArgumentException("." + failure.getMessage(), failure);
        }
    }

    static int cooldown(Object raw) {
        return duration(raw, "cooldown");
    }

    static int duration(Object raw, String field) {
        double seconds;
        if (raw instanceof Number) {
            seconds = number(raw, field, 0, Integer.MAX_VALUE);
        } else if (raw instanceof String text) {
            Matcher match = TIME.matcher(text.trim().toLowerCase(Locale.ROOT).replace(" ", ""));
            if (!match.matches()) throw invalid(field, "expected seconds or e.g. 10s, 5min, 2h, 500ms");
            double amount = Double.parseDouble(match.group(1));
            seconds = amount * switch (match.group(2)) {
                case "", "s", "sec", "secs", "second", "seconds" -> 1;
                case "ms", "milli", "millis", "millisecond", "milliseconds" -> .001;
                case "m", "min", "mins", "minute", "minutes" -> 60;
                case "h", "hr", "hrs", "hour", "hours" -> 3600;
                case "d", "day", "days" -> 86400;
                default -> throw invalid(field, "unknown time unit: " + match.group(2));
            };
            number(seconds, field, 0, Integer.MAX_VALUE);
        } else {
            throw invalid(field, "must be a number or duration");
        }
        return (int) Math.round(seconds);
    }

    private static int integer(Object raw, String field, int minimum, int maximum) {
        double value = number(raw, field, minimum, maximum);
        if (value != Math.rint(value)) throw invalid(field, "must be an integer");
        return (int) value;
    }

    static double number(Object raw, String field, double minimum, double maximum) {
        if (!(raw instanceof Number value) || !Double.isFinite(value.doubleValue())
            || value.doubleValue() < minimum || value.doubleValue() > maximum) {
            throw invalid(field, "expected finite number in [" + minimum + ", " + maximum + "]: " + raw);
        }
        return value.doubleValue();
    }

    private static IllegalArgumentException invalid(String field, String problem) {
        return new IllegalArgumentException((field.isEmpty() ? "" : "." + field) + ": " + problem);
    }
}
