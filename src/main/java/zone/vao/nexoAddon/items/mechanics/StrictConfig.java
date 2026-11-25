package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.ConfigParsers;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Strikte Config-Leser der Welle-2-Mechanics. Jeder Fehler wirft eine {@link IllegalArgumentException} mit dem Pfad
 * relativ zum Mechanic-Abschnitt (z. B. {@code targets.allow[2]: ...}); der Loader setzt {@code Mechanics.<name>.} davor.
 */
final class StrictConfig {
    private StrictConfig() {}

    static void keys(ConfigurationSection section, Set<String> allowed) {
        if (section == null) throw new IllegalArgumentException("expected a section");
        for (String key : section.getKeys(false)) if (!allowed.contains(key)) throw new IllegalArgumentException(key + ": unknown field");
    }

    static ConfigurationSection section(ConfigurationSection parent, String key) {
        if (!parent.contains(key)) return null;
        ConfigurationSection child = parent.getConfigurationSection(key);
        if (child == null) throw new IllegalArgumentException(key + ": expected a section");
        return child;
    }

    static boolean bool(ConfigurationSection section, String key, boolean fallback) {
        if (!section.contains(key)) return fallback;
        if (!(section.get(key) instanceof Boolean value)) throw new IllegalArgumentException(key + ": expected true or false");
        return value;
    }

    static int integer(ConfigurationSection section, String key, int fallback, int min, int max) {
        Object raw = section.contains(key) ? section.get(key) : fallback;
        double value;
        try { value = IncomingDamageConfig.number(raw, key, min, max); }
        catch (IllegalArgumentException error) { throw new IllegalArgumentException(clean(error)); }
        if (value != Math.rint(value)) throw new IllegalArgumentException(key + ": expected a whole number");
        return (int) value;
    }

    static String string(ConfigurationSection section, String key, String fallback) {
        if (!section.contains(key)) return fallback;
        if (!(section.get(key) instanceof String text)) throw new IllegalArgumentException(key + ": expected text");
        return text;
    }

    static String lower(ConfigurationSection section, String key, String fallback, Set<String> allowed) {
        String value = string(section, key, fallback);
        if (value == null) return null;
        value = value.trim().toLowerCase(Locale.ROOT);
        if (!allowed.contains(value)) throw new IllegalArgumentException(key + ": expected one of " + new java.util.TreeSet<>(allowed) + ", got " + value);
        return value;
    }

    /** Seconds from a number or {@code 5s}/{@code 2min}; reuses the shared duration parser. */
    static int duration(ConfigurationSection section, String key, int fallback) {
        if (!section.contains(key)) return fallback;
        try { return IncomingDamageConfig.duration(section.get(key), key); }
        catch (IllegalArgumentException error) { throw new IllegalArgumentException(clean(error)); }
    }

    /** The shared parsers prefix their messages with a dot; the path is relative here. */
    private static String clean(IllegalArgumentException error) {
        String text = String.valueOf(error.getMessage());
        return text.startsWith(".") ? text.substring(1) : text;
    }

    static Sound sound(ConfigurationSection section, String key) {
        if (!section.contains(key)) return null;
        if (!(section.get(key) instanceof String name) || name.isBlank()) throw new IllegalArgumentException(key + ": expected a sound name");
        Sound sound = ConfigParsers.resolveSound(name.trim(), key);
        if (sound == null) throw new IllegalArgumentException(key + ": unknown sound " + name);
        return sound;
    }

    /** Particle without extra data, or DUST with an optional {@code <key>_color} (#RRGGBB). */
    static ParticleSpec particle(ConfigurationSection section, String key, ParticleSpec fallback) {
        if (!section.contains(key)) return fallback;
        if (!(section.get(key) instanceof String name) || name.isBlank()) throw new IllegalArgumentException(key + ": expected a particle name");
        Particle particle = ConfigParsers.resolveParticle(name.trim(), key);
        if (particle == null) throw new IllegalArgumentException(key + ": unknown particle " + name);
        if (particle == Particle.DUST) {
            Color color = Color.RED;
            String colorKey = key + "_color";
            if (section.contains(colorKey)) {
                String hex = string(section, colorKey, "#FF0000").trim();
                if (!hex.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException(colorKey + ": expected #RRGGBB");
                color = Color.fromRGB(Integer.parseInt(hex.substring(1), 16));
            }
            return new ParticleSpec(particle, color);
        }
        if (particle.getDataType() != Void.class) throw new IllegalArgumentException(key + ": particle needs extra data (only DUST is supported)");
        return new ParticleSpec(particle, null);
    }

    static MechanicLimits limits(ConfigurationSection section) {
        IncomingDamageConfig.validateLimits(section);
        return MechanicLimits.fromSection(section);
    }

    static List<EquipmentSetCondition> sets(ConfigurationSection section) {
        if (section.contains("conditions")) {
            ConfigurationSection conditions = section.getConfigurationSection("conditions");
            if (conditions == null || !Set.of("sets").containsAll(conditions.getKeys(false)))
                throw new IllegalArgumentException("conditions: only 'sets' is supported");
        }
        return EquipmentSetConfig.conditions(section, "conditions.sets");
    }

    static Material material(String raw) {
        String name = raw.startsWith("minecraft:") ? raw.substring(10) : raw;
        try { return Material.valueOf(name.trim().toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException error) { return null; }
    }
}
