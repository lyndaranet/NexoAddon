package zone.vao.nexoAddon.utils;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Map;

/** Same optional language-spigot / MiniMessage actionbar integration as container_sort and repair. */
public final class LocatorMessages {
    private LocatorMessages() {}
    private static final Map<String, String> DEFAULTS = Map.ofEntries(
        Map.entry("found", "<green>Fund: <white>{0} <gray>| <white>{1} m <gray>| Höhe: <white>{2} m"),
        Map.entry("not_found", "<gray>Scan abgeschlossen: Kein passender Block in geladenen Chunks gefunden."),
        Map.entry("changed", "<yellow>Der Zielblock ist nicht mehr verfügbar. Bitte erneut suchen."),
        Map.entry("empty", "<red>Keine Nutzungen mehr verfügbar."),
        Map.entry("cooldown", "<red>Noch <bold>{0}s</bold> Cooldown!"),
        Map.entry("north", "Norden"), Map.entry("north_east", "Nordosten"),
        Map.entry("east", "Osten"), Map.entry("south_east", "Südosten"),
        Map.entry("south", "Süden"), Map.entry("south_west", "Südwesten"),
        Map.entry("west", "Westen"), Map.entry("north_west", "Nordwesten"), Map.entry("here", "Hier"));

    public static String directionKey(double dx, double dz) {
        if (Math.abs(dx) < 0.0001 && Math.abs(dz) < 0.0001) return "here";
        String[] keys = {"south", "south_west", "west", "north_west", "north", "north_east", "east", "south_east"};
        return keys[Math.floorMod((int) Math.round(Math.atan2(-dx, dz) / (Math.PI / 4)), 8)];
    }

    /** Returns true only after a non-blank result was successfully sent. Billing depends on this. */
    public static boolean send(Player player, String name, Object... args) {
        try {
            if (name.equals("found")) {
                args = args.clone();
                args[0] = text(player, "direction." + args[0], DEFAULTS.get(String.valueOf(args[0])));
            }
            String text = text(player, name, DEFAULTS.get(name), args);
            if (text == null || text.isBlank()) return false;
            for (int i = 0; i < args.length; i++) text = text.replace("{" + i + "}", String.valueOf(args[i]));
            player.sendActionBar(MiniMessage.miniMessage().deserialize(text));
            return true;
        } catch (RuntimeException error) {
            return false;
        }
    }

    private static String text(Player player, String name, String fallback, Object... args) {
        String key = "nexoaddon.block_locator." + name;
        Plugin language = Bukkit.getPluginManager().getPlugin("language-spigot");
        if (language != null && language.isEnabled()) {
            try {
                Class<?> type = Class.forName("fyi.tiko.language.player.LanguagePlayer", true, language.getClass().getClassLoader());
                Object result = type.getMethod("getMessage", String.class, Object[].class)
                    .invoke(type.getMethod("of", Player.class).invoke(null, player), key, args);
                if (result instanceof String translated && !translated.contains(key)) return translated;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                // Missing or incompatible Language integration falls back to German, as in the existing mechanics.
            }
        }
        return fallback;
    }
}
