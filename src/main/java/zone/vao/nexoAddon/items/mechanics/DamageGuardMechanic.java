package zone.vao.nexoAddon.items.mechanics;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

/** One independently configured incoming-damage protection. */
public record DamageGuardMechanic(String slot, Set<DamageCause> causes, double chance,
                                   double multiplier, int cooldownSeconds, MechanicLimits limits,
                                   Window window, List<EquipmentSetCondition> sets) {
    public record Window(Set<DamageCause> triggerCauses, Set<DamageCause> protectedCauses,
                         int durationSeconds, boolean protectTrigger) {
        public Window {
            triggerCauses = Set.copyOf(triggerCauses);
            protectedCauses = Set.copyOf(protectedCauses);
        }
    }

    public DamageGuardMechanic {
        causes = Set.copyOf(causes);
        sets = List.copyOf(sets);
    }

    public DamageGuardMechanic(String slot, Set<DamageCause> causes, double chance,
                               double multiplier, int cooldownSeconds, MechanicLimits limits) {
        this(slot, causes, chance, multiplier, cooldownSeconds, limits, null, List.of());
    }
    private static final String PATH = "Mechanics.damage_guard";
    private static final Set<String> SLOTS = Set.of("mainhand", "offhand", "armor_head", "armor_chest",
        "armor_legs", "armor_feet", "any");

    public static DamageGuardMechanic load(ConfigurationSection item, String itemId, Consumer<String> warning) {
        if (!item.contains(PATH)) return null;
        try {
            ConfigurationSection section = item.getConfigurationSection(PATH);
            if (section == null) throw invalid("", "must be a section");
            for (String field : section.getKeys(false)) {
                if (!Set.of("slot", "causes", "chance", "multiplier", "cooldown", "uses", "worlds", "requires", "window", "conditions").contains(field)) {
                    throw invalid(field, "unknown field");
                }
            }
            Object rawSlot = section.get("slot");
            if (!(rawSlot instanceof String name) || !SLOTS.contains(name.toLowerCase(Locale.ROOT))) {
                throw invalid("slot", "required: " + SLOTS);
            }
            Window window = null;
            double multiplier;
            Set<DamageCause> causes;
            if (section.contains("window")) {
                if (!section.isConfigurationSection("window")) throw invalid("window", "must be a section");
                validateKeys(section, "window", Set.of("trigger_causes", "protected_causes", "duration", "reduction_percent", "protect_trigger"));
                if (section.contains("causes") || section.contains("multiplier")) {
                    throw invalid("window", "use window trigger_causes/protected_causes/reduction_percent instead of causes/multiplier");
                }
                int duration = IncomingDamageConfig.duration(section.get("window.duration"), "window.duration");
                if (duration < 1) throw invalid("window.duration", "must round to at least one second");
                multiplier = 1 - IncomingDamageConfig.number(section.get("window.reduction_percent"), "window.reduction_percent", 0, 100) / 100;
                if (section.contains("window.protect_trigger") && !section.isBoolean("window.protect_trigger")) {
                    throw invalid("window.protect_trigger", "must be a boolean");
                }
                window = new Window(causes(section, "window.trigger_causes", true), causes(section, "window.protected_causes", true),
                    duration, section.getBoolean("window.protect_trigger", false));
                causes = Set.of();
            } else {
                causes = causes(section, "causes", false);
                multiplier = IncomingDamageConfig.number(section.get("multiplier"), "multiplier", 0, 1);
            }
            double chance = IncomingDamageConfig.number(section.get("chance", 1), "chance", 0, 1);
            int cooldown = IncomingDamageConfig.cooldown(section.get("cooldown", 0));
            IncomingDamageConfig.validateLimits(section);
            validateKeys(section, "uses", Set.of("max", "on_empty", "lore"));
            validateKeys(section, "worlds", Set.of("allow", "deny", "allow_everywhere"));
            validateKeys(section, "requires", Set.of("job", "min_level", "min_prestige", "message"));
            if (section.contains("conditions") && !section.isConfigurationSection("conditions")) throw invalid("conditions", "must be a section");
            validateKeys(section, "conditions", Set.of("sets"));
            List<EquipmentSetCondition> sets;
            try {
                sets = EquipmentSetConfig.conditions(section, "conditions.sets");
            } catch (IllegalArgumentException error) {
                throw invalid("conditions.sets", error.getMessage());
            }
            return new DamageGuardMechanic(((String) rawSlot).toLowerCase(Locale.ROOT), Set.copyOf(causes),
                chance, multiplier, cooldown, MechanicLimits.fromSection(section), window, sets);
        } catch (IllegalArgumentException error) {
            warning.accept("Invalid damage_guard for item '" + itemId + "': " + PATH + error.getMessage()
                + " - damage_guard not loaded");
            return null;
        }
    }

    private static Set<DamageCause> causes(ConfigurationSection section, String path, boolean required) {
        if ((required || section.contains(path)) && !section.isList(path)) throw invalid(path, "must be a list");
        List<?> entries = section.getList(path, List.of());
        if (required && entries.isEmpty()) throw invalid(path, "must be a non-empty list");
        Set<DamageCause> causes = new HashSet<>();
        for (int i = 0; i < entries.size(); i++) {
            try {
                if (!(entries.get(i) instanceof String cause)) throw new IllegalArgumentException();
                causes.add(DamageCause.valueOf(cause.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException error) {
                throw invalid(path + "[" + i + "]", "unknown DamageCause: " + entries.get(i));
            }
        }
        return Set.copyOf(causes);
    }

    private static void validateKeys(ConfigurationSection section, String path, Set<String> allowed) {
        ConfigurationSection child = section.getConfigurationSection(path);
        if (child == null) return;
        for (String field : child.getKeys(false)) {
            if (!allowed.contains(field)) throw invalid(path + "." + field, "unknown field");
        }
    }

    private static IllegalArgumentException invalid(String field, String message) {
        return new IllegalArgumentException((field.isEmpty() ? "" : "." + field) + ": " + message);
    }
}
