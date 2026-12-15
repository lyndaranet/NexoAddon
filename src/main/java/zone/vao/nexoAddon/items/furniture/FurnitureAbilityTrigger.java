package zone.vao.nexoAddon.items.furniture;

import java.util.function.Function;
import org.bukkit.configuration.ConfigurationSection;
import org.jspecify.annotations.Nullable;
import zone.vao.nexoAddon.items.mechanics.BeamMechanic;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;
import zone.vao.nexoAddon.utils.config.ConfigParsers;

/**
 * Konfiguration von {@code Mechanics.furniture.ability_trigger}: Ein Furniture löst bei Klick eine Fähigkeit aus.
 * Aktuell gibt es {@link Ability#BEAM}; weitere Fähigkeiten nutzen dieselbe Auslösung (Klick, Cooldown pro Spieler
 * und Furniture-Instanz, Startpunkt, Obergrenzen), indem sie hier und in {@link FurnitureAbilityListener} ergänzt
 * werden.
 *
 * @param maxRange     Obergrenze der Strahl-Reichweite, unabhängig vom {@code range} des Beams
 * @param maxParticles Obergrenze der Partikel pro Auslösung
 * @param offset       Startpunkt relativ zum Furniture; rotiert mit dessen Yaw
 */
public record FurnitureAbilityTrigger(Ability ability, Click click, int cooldownSeconds, Origin from, Offset offset,
                                      double maxRange, int maxParticles, @Nullable String permission,
                                      MechanicLimits limits, BeamMechanic beam) {

    public static final double DEFAULT_MAX_RANGE = 32;
    public static final double ABSOLUTE_MAX_RANGE = 64;
    public static final int DEFAULT_MAX_PARTICLES = 400;
    public static final int ABSOLUTE_MAX_PARTICLES = 2000;
    private static final double MAX_OFFSET = 16;

    public enum Ability { BEAM }

    public enum Click { RIGHT_CLICK, SHIFT_RIGHT_CLICK }

    /** {@code FURNITURE_FRONT}: Blickrichtung des Furnitures, {@code EYE_OF_PLAYER}: Blickrichtung des Spielers. */
    public enum Origin { FURNITURE_FRONT, EYE_OF_PLAYER }

    public record Offset(double right, double up, double forward) {
        public static final Offset NONE = new Offset(0, 0, 0);
    }

    /**
     * Liest und prüft den Abschnitt. Der Beam kommt aus dem Unterabschnitt {@code beam}; {@code beamParser} liest
     * ihn (in Produktion {@code ItemConfigUtil.parseBeam}).
     *
     * @throws IllegalArgumentException mit Pfad-Hinweis und erwartetem Wert; die Mechanic lädt dann nicht
     */
    public static FurnitureAbilityTrigger fromSection(final ConfigurationSection section,
                                                      final Function<ConfigurationSection, BeamMechanic> beamParser) {
        final Ability ability = enumValue(Ability.class, section, "ability", "beam", "beam");
        final Click click = enumValue(Click.class, section, "trigger", "right_click", "right_click or shift_right_click");
        final Origin from = enumValue(Origin.class, section, "from", "furniture_front",
            "furniture_front or eye_of_player");
        if (section.contains("uses")) {
            throw new IllegalArgumentException("uses: not supported for furniture (there is no item to carry the counter)");
        }
        final double maxRange = number(section, "max_range", DEFAULT_MAX_RANGE, 1, ABSOLUTE_MAX_RANGE);
        final int maxParticles = (int) number(section, "max_particles_per_trigger", DEFAULT_MAX_PARTICLES, 1,
            ABSOLUTE_MAX_PARTICLES);
        final String permission = section.getString("permission");
        final Offset offset = offset(section.getConfigurationSection("offset"));
        final ConfigurationSection beamSection = section.getConfigurationSection("beam");
        if (beamSection == null) {
            throw new IllegalArgumentException("beam: expected a section with the beam settings");
        }
        return new FurnitureAbilityTrigger(ability, click, ConfigParsers.parseCooldownSeconds(section, "cooldown", 0),
            from, offset, maxRange, maxParticles, permission == null || permission.isBlank() ? null : permission,
            MechanicLimits.fromSection(section), beamParser.apply(section));
    }

    private static Offset offset(@Nullable final ConfigurationSection section) {
        if (section == null) {
            return Offset.NONE;
        }
        return new Offset(number(section, "x", 0, -MAX_OFFSET, MAX_OFFSET),
            number(section, "y", 0, -MAX_OFFSET, MAX_OFFSET), number(section, "z", 0, -MAX_OFFSET, MAX_OFFSET));
    }

    private static double number(final ConfigurationSection section, final String key, final double fallback,
                                 final double min, final double max) {
        final Object raw = section.get(key);
        if (raw == null) {
            return fallback;
        }
        if (!(raw instanceof Number number) || !Double.isFinite(number.doubleValue())
            || number.doubleValue() < min || number.doubleValue() > max) {
            throw new IllegalArgumentException(key + ": expected a number in [" + min + ", " + max + "], got '" + raw + "'");
        }
        return number.doubleValue();
    }

    private static <E extends Enum<E>> E enumValue(final Class<E> type, final ConfigurationSection section,
                                                   final String key, final String fallback, final String expected) {
        final Object raw = section.get(key);
        final String text = raw == null ? fallback : raw.toString().trim();
        try {
            return Enum.valueOf(type, text.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(key + ": invalid value '" + raw + "' (expected " + expected + ")");
        }
    }
}
