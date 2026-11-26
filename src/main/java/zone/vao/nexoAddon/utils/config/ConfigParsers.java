package zone.vao.nexoAddon.utils.config;

import com.nexomc.nexo.api.NexoItems;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Biome;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.potion.PotionEffectType;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.mechanics.DropFilter;
import zone.vao.nexoAddon.items.mechanics.InventoryTransformMechanic;

/** Gemeinsame Parser und Resolver für Mechanic-Configs. */
public final class ConfigParsers {
    private ConfigParsers() {}

    // Matches a flexible cooldown value: a number with an optional time-unit suffix (e.g. 10, 10s, 5min, 2h, 500ms).
    public static final Pattern COOLDOWN_PATTERN = Pattern.compile("^(\\d+(?:\\.\\d+)?)([a-z]*)$");

    /**
     * Liest den optionalen {@code drop_filter}-Abschnitt. {@code null} = kein Filter (altes Verhalten).
     *
     * @throws IllegalArgumentException mit Config-Pfad und Grund (ohne Item-ID; die ergänzt der Aufrufer)
     */
    public static DropFilter parseDropFilter(ConfigurationSection section, String path) {
        if (!section.contains(path)) {
            return null;
        }
        ConfigurationSection filter = section.getConfigurationSection(path);
        if (filter == null) {
            throw new IllegalArgumentException("invalid drop_filter at '" + section.getCurrentPath() + "." + path
                + "': must be a section with 'mode' and 'items'");
        }
        try {
            return DropFilter.parse(filter.get("mode"), filter.get("items"),
                InventoryTransformMechanic.ItemRef::parse);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid drop_filter at '" + section.getCurrentPath() + "." + path
                + "': " + e.getMessage());
        }
    }

    public static boolean readBoolean(ConfigurationSection section, String base, String nested, String flat,
        boolean def) {
        if (section.contains(base + nested)) {
            return section.getBoolean(base + nested, def);
        }
        return section.getBoolean(base + flat, def);
    }

    public static int readInt(ConfigurationSection section, String base, String nested, String flat, int def) {
        if (section.contains(base + nested)) {
            return section.getInt(base + nested, def);
        }
        return section.getInt(base + flat, def);
    }

    public static String readString(ConfigurationSection section, String base, String nested, String flat,
        String def) {
        if (section.contains(base + nested)) {
            return section.getString(base + nested, def);
        }
        return section.getString(base + flat, def);
    }

    public static double numberOr(Object raw, double def) {
        return (raw instanceof Number n) ? n.doubleValue() : def;
    }

    public static Color parseColor(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        if (raw.startsWith("#")) {
            try {
                int hex = Integer.parseInt(raw.substring(1), 16);
                return Color.fromRGB((hex >> 16) & 0xFF, (hex >> 8) & 0xFF, hex & 0xFF);
            } catch (NumberFormatException ignored) {}
        }
        return switch (raw.toUpperCase()) {
            case "RED" -> Color.RED;
            case "BLUE" -> Color.BLUE;
            case "GREEN" -> Color.GREEN;
            case "WHITE" -> Color.WHITE;
            case "BLACK" -> Color.BLACK;
            case "YELLOW" -> Color.YELLOW;
            case "ORANGE" -> Color.ORANGE;
            case "PURPLE" -> Color.PURPLE;
            case "AQUA" -> Color.AQUA;
            case "FUCHSIA" -> Color.FUCHSIA;
            case "LIME" -> Color.LIME;
            case "MAROON" -> Color.MAROON;
            case "NAVY" -> Color.NAVY;
            case "OLIVE" -> Color.OLIVE;
            case "SILVER" -> Color.SILVER;
            case "TEAL" -> Color.TEAL;
            default -> {
                NexoAddon.getInstance().getLogger().warning("Unknown dust color: " + raw);
                yield null;
            }
        };
    }

    public static Attribute resolveAttribute(String raw) {
        // Accept legacy enum names (e.g. GENERIC_MAX_HEALTH) as well as registry keys (max_health)
        String name = raw.toLowerCase().replaceFirst("^(generic|player|zombie|horse)[._]", "");
        NamespacedKey key = NamespacedKey.fromString(name.contains(":") ? name : "minecraft:" + name);
        Attribute attribute = key == null ? null : Registry.ATTRIBUTE.get(key);
        if (attribute != null) {
            return attribute;
        }
        try {
            return Attribute.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static Biome resolveBiome(String raw) {
        String name = raw.toLowerCase();
        NamespacedKey key = NamespacedKey.fromString(name.contains(":") ? name : "minecraft:" + name);
        Biome biome = key == null ? null : Registry.BIOME.get(key);
        if (biome != null) {
            return biome;
        }
        try {
            return Biome.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static Particle resolveParticle(String raw, String context) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        // 1. Bukkit enum name (FLAME, CRIT, ENCHANTMENT_TABLE, …)
        try {
            return Particle.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException ignored) {}
        // 2. Minecraft namespaced key as on the wiki (flame, enchanted_hit, minecraft:flame, …)
        String key = raw.toLowerCase().startsWith("minecraft:") ? raw.substring(10).toLowerCase() : raw.toLowerCase();
        for (Particle p : Particle.values()) {
            if (p.getKey().getKey().equals(key)) {
                return p;
            }
        }
        NexoAddon.getInstance().getLogger().warning("Invalid Particle for " + context + ": " + raw);
        return null;
    }

    /**
     * Parses a flexible cooldown value into whole seconds. Accepts a bare number (interpreted as
     * seconds, e.g. {@code 10}) or a number with a time-unit suffix: {@code ms}, {@code s},
     * {@code m}/{@code min}, {@code h}, {@code d} (e.g. {@code 10s}, {@code 5min}, {@code 2h},
     * {@code 500ms}). Sub-second values are rounded to the nearest second. Falls back to
     * {@code defaultSeconds} when the key is unset or the value cannot be parsed.
     */
    public static int parseCooldownSeconds(ConfigurationSection section, String path, int defaultSeconds) {
        Object raw = section.get(path);
        if (raw == null) {
            return defaultSeconds;
        }
        if (raw instanceof Number number) {
            // Bare number = seconds (backward compatible with all existing configs).
            return Math.max(0, (int) Math.round(number.doubleValue()));
        }
        String text = raw.toString().trim().toLowerCase().replace(" ", "");
        if (text.isEmpty()) {
            return defaultSeconds;
        }
        Matcher matcher = COOLDOWN_PATTERN.matcher(text);
        if (!matcher.matches()) {
            NexoAddon.getInstance().getLogger().warning("Invalid cooldown value at " + path + ": " + raw
                + " (expected e.g. 10, 10s, 5min, 2h, 500ms) — using " + defaultSeconds + "s");
            return defaultSeconds;
        }
        double amount = Double.parseDouble(matcher.group(1));
        String unit = matcher.group(2);
        double seconds = switch (unit) {
            case "", "s", "sec", "secs", "second", "seconds" -> amount;
            case "ms", "milli", "millis", "millisecond", "milliseconds" -> amount / 1000.0;
            case "m", "min", "mins", "minute", "minutes" -> amount * 60.0;
            case "h", "hr", "hrs", "hour", "hours" -> amount * 3600.0;
            case "d", "day", "days" -> amount * 86400.0;
            default -> {
                NexoAddon.getInstance().getLogger().warning("Unknown cooldown unit at " + path + ": '" + unit
                    + "' — treating " + amount + " as seconds");
                yield amount;
            }
        };
        return Math.max(0, (int) Math.round(seconds));
    }

    public static Sound resolveSound(String raw, String context) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            return Sound.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            NexoAddon.getInstance().getLogger().warning("Invalid Sound for " + context + ": " + raw);
            return null;
        }
    }

    public static PotionEffectType resolvePotionEffectType(String raw) {
        String name = raw.toLowerCase();
        if (!name.contains(":")) {
            name = "minecraft:" + name;
        }
        NamespacedKey key = NamespacedKey.fromString(name);
        PotionEffectType type = key == null ? null : Registry.EFFECT.get(key);
        if (type != null) {
            return type;
        }
        // Legacy field names (e.g. SLOW, INCREASE_DAMAGE) don't match registry keys.
        return PotionEffectType.getByName(raw);
    }

    public static void parseItemList(List<String> rawItems, List<Material> materials, List<String> nexoIds) {
        for (String rawItem : rawItems) {
            Material material = Material.matchMaterial(rawItem);
            if (material != null) {
                materials.add(material);
                continue;
            }
            if (NexoItems.itemFromId(rawItem) != null) {
                nexoIds.add(rawItem);
            }
        }
    }
}
