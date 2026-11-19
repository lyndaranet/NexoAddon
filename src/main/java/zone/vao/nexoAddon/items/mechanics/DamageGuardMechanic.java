package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/** One independently configured incoming-damage protection. */
public record DamageGuardMechanic(String slot, Set<DamageCause> causes, double chance,
                                   double multiplier, int cooldownSeconds, MechanicLimits limits) {
    private static final String PATH = "Mechanics.damage_guard";
    private static final Set<String> SLOTS = Set.of("mainhand", "offhand", "armor_head", "armor_chest",
        "armor_legs", "armor_feet", "any");

    public static DamageGuardMechanic load(ConfigurationSection item, String itemId, Consumer<String> warning) {
        if (!item.contains(PATH)) return null;
        try {
            ConfigurationSection section = item.getConfigurationSection(PATH);
            if (section == null) throw invalid("", "must be a section");
            for (String field : section.getKeys(false)) {
                if (!Set.of("slot", "causes", "chance", "multiplier", "cooldown", "uses", "worlds", "requires").contains(field)) {
                    throw invalid(field, "unknown field");
                }
            }
            Object rawSlot = section.get("slot");
            if (!(rawSlot instanceof String name) || !SLOTS.contains(name.toLowerCase(Locale.ROOT))) {
                throw invalid("slot", "required: " + SLOTS);
            }
            Set<DamageCause> causes = new HashSet<>();
            if (section.contains("causes") && !section.isList("causes")) throw invalid("causes", "must be a list");
            List<?> entries = section.getList("causes", List.of());
            for (int i = 0; i < entries.size(); i++) {
                try {
                    if (!(entries.get(i) instanceof String cause)) throw new IllegalArgumentException();
                    causes.add(DamageCause.valueOf(cause.toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException error) {
                    throw invalid("causes[" + i + "]", "unknown DamageCause: " + entries.get(i));
                }
            }
            double chance = IncomingDamageConfig.number(section.get("chance", 1), "chance", 0, 1);
            double multiplier = IncomingDamageConfig.number(section.get("multiplier"), "multiplier", 0, 1);
            int cooldown = IncomingDamageConfig.cooldown(section.get("cooldown", 0));
            IncomingDamageConfig.validateLimits(section);
            validateKeys(section, "uses", Set.of("max", "on_empty", "lore"));
            validateKeys(section, "worlds", Set.of("allow", "deny"));
            validateKeys(section, "requires", Set.of("job", "min_level", "min_prestige", "message"));
            return new DamageGuardMechanic(((String) rawSlot).toLowerCase(Locale.ROOT), Set.copyOf(causes),
                chance, multiplier, cooldown, MechanicLimits.fromSection(section));
        } catch (IllegalArgumentException error) {
            warning.accept("Invalid damage_guard for item '" + itemId + "': " + PATH + error.getMessage()
                + " - damage_guard not loaded");
            return null;
        }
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
