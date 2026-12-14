package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;

/**
 * Einstellungen von {@code Mechanics.periodic_boon}: gibt in festen Intervallen zufällige positive Effekte.
 *
 * @param slot            Slot, in dem das Item liegen muss
 * @param intervalSeconds Sekunden mit erfüllten Bedingungen zwischen zwei Gaben
 * @param effects         gewichteter Effekt-Pool
 * @param pickCount       verschiedene Effekte je Gabe
 * @param noRepeat        Effekte der letzten Gabe nach Möglichkeit nicht erneut wählen
 * @param message         MiniMessage mit {@code {effect}}, {@code null} = keine
 * @param sound           Sound bei einer Gabe, {@code null} = keiner
 * @param immediate       erste Gabe sofort statt nach einem vollen Intervall
 * @param limits          Welt- und Job-Bedingungen
 * @param sets            Set-Bedingungen
 */
public record PeriodicBoonMechanic(String slot, int intervalSeconds, List<Boon> effects, int pickCount,
    boolean noRepeat, @Nullable String message, @Nullable Sound sound, boolean immediate, MechanicLimits limits,
    List<EquipmentSetCondition> sets) {

    /**
     * Ein Pool-Eintrag.
     *
     * @param type            positiver Potion-Effekt
     * @param amplifier       Stufe, 0 = Stufe I
     * @param durationSeconds Laufzeit
     * @param weight          Gewicht bei der Ziehung
     */
    public record Boon(PotionEffectType type, int amplifier, int durationSeconds, int weight) {}

    private static final Set<String> KEYS = Set.of("slot", "interval_seconds", "effects", "pick_count", "no_repeat",
        "message", "sound", "start_delay", "worlds", "requires", "conditions");
    private static final Set<String> ENTRY_KEYS = Set.of("effect", "amplifier", "duration_seconds", "weight");

    public PeriodicBoonMechanic {
        effects = List.copyOf(effects);
        sets = List.copyOf(sets);
    }

    /** Liest die Sektion; jeder Fehler wirft, damit ein Tippfehler die Mechanic nicht still verändert. */
    public static PeriodicBoonMechanic fromSection(final ConfigurationSection section,
        final Function<String, PotionEffectType> types) {
        StrictConfig.keys(section, KEYS);
        final String message = StrictConfig.string(section, "message", null);
        return new PeriodicBoonMechanic(
            StrictConfig.lower(section, "slot", "any", JobBoostMechanic.SLOTS),
            StrictConfig.integer(section, "interval_seconds", 600, 30, Integer.MAX_VALUE),
            effects(section.get("effects"), types),
            StrictConfig.integer(section, "pick_count", 1, 1, 3),
            StrictConfig.bool(section, "no_repeat", true),
            message == null || message.isBlank() ? null : message,
            StrictConfig.sound(section, "sound"),
            "immediate".equals(StrictConfig.lower(section, "start_delay", "full_interval",
                Set.of("full_interval", "immediate"))),
            StrictConfig.limits(section),
            StrictConfig.sets(section));
    }

    private static List<Boon> effects(final Object raw, final Function<String, PotionEffectType> types) {
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            throw new IllegalArgumentException("effects: expected non-empty list");
        }
        final List<Boon> result = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            try {
                result.add(boon(list.get(i), types));
            } catch (final IllegalArgumentException error) {
                throw new IllegalArgumentException("effects[" + i + "]." + error.getMessage());
            }
        }
        return result;
    }

    private static Boon boon(final Object raw, final Function<String, PotionEffectType> types) {
        if (!(raw instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("effect: expected a map");
        }
        final ConfigurationSection entry = new MemoryConfiguration().createSection("effect", map);
        StrictConfig.keys(entry, ENTRY_KEYS);
        final String name = StrictConfig.string(entry, "effect", "").trim();
        final PotionEffectType type = name.isEmpty() ? null : types.apply(name);
        if (type == null) {
            throw new IllegalArgumentException("effect: unknown potion effect '" + name + "'");
        }
        if (type.getEffectCategory() != PotionEffectType.Category.BENEFICIAL) {
            throw new IllegalArgumentException("effect: only beneficial effects are supported, got " + name);
        }
        return new Boon(type,
            StrictConfig.integer(entry, "amplifier", 0, 0, 4),
            StrictConfig.integer(entry, "duration_seconds", 60, 1, 300),
            StrictConfig.integer(entry, "weight", 1, 1, Integer.MAX_VALUE));
    }
}
