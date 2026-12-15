package zone.vao.nexoAddon.items.biomes;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;

/**
 * Biom-Locator: sucht ein gewähltes Biom ({@code search}) oder listet alle Biome im Umkreis ({@code scan}).
 * Alle Obergrenzen sind hart, damit eine Config weder den Server noch den Tick beliebig belasten kann.
 */
public record BiomeLocatorMechanic(List<Mode> modes, int radius, int step, int cooldownSeconds, Set<String> allow,
                                   Set<String> deny, int positionsPerTick, int maxMsPerTick, boolean compass,
                                   MechanicLimits limits) {

    public enum Mode { SEARCH, SCAN }

    public static final int MAX_RADIUS = 10_000;
    public static final int MIN_STEP = 8;
    public static final int MAX_STEP = 1_024;
    /** Gemessen: ca. 11 µs je Punkt, 160 000 Punkte sind rund 1,8 s reine Rechenzeit, verteilt über viele Ticks. */
    public static final long MAX_CELLS = 160_000;
    public static final int MAX_POSITIONS_PER_TICK = 4_096;
    public static final int MAX_MS_PER_TICK = 10;

    public BiomeLocatorMechanic {
        modes = List.copyOf(modes);
        allow = Set.copyOf(allow);
        deny = Set.copyOf(deny);
        if (modes.isEmpty()) {
            throw new IllegalArgumentException("modes must not be empty");
        }
        check("radius", radius, 1, MAX_RADIUS);
        check("step", step, MIN_STEP, MAX_STEP);
        check("cooldown", cooldownSeconds, 0, 86_400);
        check("positions_per_tick", positionsPerTick, 1, MAX_POSITIONS_PER_TICK);
        check("max_ms_per_tick", maxMsPerTick, 1, MAX_MS_PER_TICK);
        final long cells = BiomeScan.maxCells(radius, step);
        if (cells > MAX_CELLS) {
            throw new IllegalArgumentException("radius " + radius + " with step " + step + " needs " + cells
                + " samples, at most " + MAX_CELLS + " allowed (raise step or lower radius)");
        }
    }

    /** Darf dieses Biom überhaupt gefunden oder angezeigt werden. */
    public boolean allows(final String biomeKey) {
        return (allow.isEmpty() || allow.contains(biomeKey)) && !deny.contains(biomeKey);
    }

    public Mode defaultMode() {
        return modes.get(0);
    }

    /** Das Folge-Modus beim Umschalten; bei nur einem Modus bleibt es dabei. */
    public Mode next(final Mode current) {
        final int at = modes.indexOf(current);
        return modes.get((at + 1) % modes.size());
    }

    /**
     * @param knownBiome prüft einen Registry-Key (in Produktion die Biom-Registry inklusive Datapacks)
     * @throws IllegalArgumentException mit Pfad-Hinweis; die Mechanic lädt dann nicht
     */
    public static BiomeLocatorMechanic fromSection(final ConfigurationSection section,
                                                   final Predicate<String> knownBiome) {
        final MechanicLimits limits = MechanicLimits.fromSection(section);
        return new BiomeLocatorMechanic(modes(section.get("modes")),
            integer(section, "radius", 2_000, 1, MAX_RADIUS), integer(section, "step", 64, MIN_STEP, MAX_STEP),
            integer(section, "cooldown", 30, 0, 86_400), biomes(section.get("biomes.allow"), "biomes.allow", knownBiome),
            biomes(section.get("biomes.deny"), "biomes.deny", knownBiome),
            integer(section, "positions_per_tick", 256, 1, MAX_POSITIONS_PER_TICK),
            integer(section, "max_ms_per_tick", 2, 1, MAX_MS_PER_TICK), bool(section, "compass"), limits);
    }

    private static List<Mode> modes(final Object raw) {
        if (raw == null) {
            return List.of(Mode.SEARCH, Mode.SCAN);
        }
        if (!(raw instanceof List<?> entries) || entries.isEmpty()) {
            throw new IllegalArgumentException("modes: expected a non-empty list of search/scan");
        }
        final Set<Mode> modes = new LinkedHashSet<>();
        for (int i = 0; i < entries.size(); i++) {
            try {
                modes.add(Mode.valueOf(String.valueOf(entries.get(i)).trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("modes[" + i + "]: invalid value '" + entries.get(i)
                    + "' (expected search or scan)");
            }
        }
        return new ArrayList<>(modes);
    }

    /** Registry-Keys wie {@code minecraft:plains} oder {@code mypack:glacier}; ohne Namespace gilt {@code minecraft}. */
    private static Set<String> biomes(final Object raw, final String path, final Predicate<String> knownBiome) {
        if (raw == null) {
            return Set.of();
        }
        if (!(raw instanceof List<?> entries)) {
            throw new IllegalArgumentException(path + ": expected a list of biome keys");
        }
        final Set<String> keys = new LinkedHashSet<>();
        for (int i = 0; i < entries.size(); i++) {
            if (!(entries.get(i) instanceof String text) || text.isBlank()) {
                throw new IllegalArgumentException(path + "[" + i + "]: expected a biome key like minecraft:plains");
            }
            final String key = (text.contains(":") ? text.trim() : "minecraft:" + text.trim()).toLowerCase(Locale.ROOT);
            if (!knownBiome.test(key)) {
                throw new IllegalArgumentException(path + "[" + i + "]: unknown biome '" + text + "'");
            }
            keys.add(key);
        }
        return keys;
    }

    private static boolean bool(final ConfigurationSection section, final String field) {
        final Object raw = section.get(field);
        if (raw == null) {
            return false;
        }
        if (!(raw instanceof Boolean value)) {
            throw new IllegalArgumentException(field + ": expected true or false");
        }
        return value;
    }

    private static int integer(final ConfigurationSection section, final String field, final int fallback,
                               final int min, final int max) {
        final Object raw = section.get(field);
        if (raw == null) {
            return fallback;
        }
        if (!(raw instanceof Number number) || !Double.isFinite(number.doubleValue())
            || number.doubleValue() != Math.rint(number.doubleValue())
            || number.doubleValue() < min || number.doubleValue() > max) {
            throw new IllegalArgumentException(field + ": expected an integer in [" + min + "," + max + "]");
        }
        return number.intValue();
    }

    private static void check(final String field, final int value, final int min, final int max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(field + " must be in [" + min + "," + max + "]");
        }
    }
}
