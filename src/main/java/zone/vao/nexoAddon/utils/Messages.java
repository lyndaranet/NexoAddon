package zone.vao.nexoAddon.utils;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Zentrale Nachrichten-Schnittstelle. Schlüssel werden ohne Plugin-Präfix übergeben ({@code mob_pull.denied}
 * ergibt {@code nexoaddon.mob_pull.denied}). Texte kommen aus Lyndaras language-spigot; fehlt es, gelten die
 * deutschen Werte aus {@code languages.sql}, der einzigen Quelle aller Texte.
 */
public final class Messages {
    private static final String PREFIX = "nexoaddon.";
    private static final String RESOURCE = "/languages.sql";
    private static final Pattern GERMAN_ROW = Pattern.compile(
        "^\\('de',\\s*'" + Pattern.quote(PREFIX) + "([^']+)',\\s*'((?:[^']|'')*)'\\)");
    private static volatile Map<String, String> fallbacks;

    private Messages() {}

    /** Sendet die Nachricht als Actionbar; true nur, wenn ein nicht leerer Text wirklich gesendet wurde. */
    public static boolean send(Player player, String key, Object... args) {
        try {
            String text = text(player, key, args);
            return text != null && sendText(player, text, args);
        } catch (RuntimeException | LinkageError error) {
            return false;
        }
    }

    /** Wie {@link #send}, aber als Chatnachricht (für Ergebnisse, die nicht in der Actionbar untergehen sollen). */
    public static boolean chat(Player player, String key, Object... args) {
        try {
            String text = text(player, key, args);
            if (text == null || text.isBlank()) return false;
            player.sendMessage(MiniMessage.miniMessage().deserialize(fill(text, args)));
            return true;
        } catch (RuntimeException | LinkageError error) {
            return false;
        }
    }

    /** Sendet einen fertigen MiniMessage-Text (z. B. ein Override aus der Item-Config) mit {0}-Platzhaltern. */
    public static boolean sendText(Player player, String text, Object... args) {
        if (text == null || text.isBlank()) return false;
        try {
            player.sendActionBar(MiniMessage.miniMessage().deserialize(fill(text, args)));
            return true;
        } catch (RuntimeException | LinkageError error) {
            return false;
        }
    }

    /** Übersetzter Text, sonst der deutsche Fallback; null, wenn der Schlüssel unbekannt ist. */
    public static String text(Player player, String key, Object... args) {
        String translated = translate(player, PREFIX + key, args);
        return translated != null ? translated : fallback(key);
    }

    /** Deutscher Text aus languages.sql ohne Spielerbezug; null, wenn der Schlüssel unbekannt ist. */
    public static String fallback(String key) {
        return fallbacks().get(key);
    }

    /** Alle Nachrichtennamen eines Systems, z. B. {@code container_sort} -> success, unchanged, ... */
    public static Set<String> names(String system) {
        String prefix = system + ".";
        Set<String> names = new TreeSet<>();
        for (String key : fallbacks().keySet()) {
            if (key.startsWith(prefix) && key.indexOf('.', prefix.length()) < 0) names.add(key.substring(prefix.length()));
        }
        return names;
    }

    private static String translate(Player player, String fullKey, Object[] args) {
        Plugin language = Bukkit.getPluginManager().getPlugin("language-spigot");
        if (language == null || !language.isEnabled()) return null;
        try {
            Class<?> type = Class.forName("fyi.tiko.language.player.LanguagePlayer", true,
                language.getClass().getClassLoader());
            Object result = type.getMethod("getMessage", String.class, Object[].class)
                .invoke(type.getMethod("of", Player.class).invoke(null, player), fullKey, args);
            return result instanceof String text && !text.contains(fullKey) ? text : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return null; // Fehlende oder inkompatible Language-Integration: deutscher Fallback.
        }
    }

    private static String fill(String text, Object[] args) {
        for (int i = 0; i < args.length; i++) text = text.replace("{" + i + "}", String.valueOf(args[i]));
        return text;
    }

    private static Map<String, String> fallbacks() {
        Map<String, String> loaded = fallbacks;
        if (loaded == null) fallbacks = loaded = load();
        return loaded;
    }

    private static Map<String, String> load() {
        Map<String, String> rows = new LinkedHashMap<>();
        try (InputStream in = Messages.class.getResourceAsStream(RESOURCE)) {
            if (in == null) return rows;
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                Matcher row = GERMAN_ROW.matcher(line);
                if (row.find()) rows.put(row.group(1), row.group(2).replace("''", "'"));
            }
        } catch (IOException ignored) {
            // Ohne Fallback bleibt nur die Übersetzung aus der Language-Datenbank.
        }
        return Map.copyOf(rows);
    }
}
