package zone.vao.nexoAddon.utils;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;

public final class TemporaryBlocksMessages {
    private TemporaryBlocksMessages() {}
    private static final Map<String, String> DEFAULTS = Map.of(
        "success", "<green>{0} temporäre Blöcke gesetzt.", "empty", "<red>Keine Nutzungen mehr verfügbar.",
        "cooldown", "<red>Noch <bold>{0}s</bold> Cooldown!");
    public static void send(Player player, String name, Object... args) {
        try {
            String text = null, key = "nexoaddon.temporary_blocks." + name;
            var language = Bukkit.getPluginManager().getPlugin("language-spigot");
            if (language != null && language.isEnabled()) {
                try {
                    Class<?> type = Class.forName("fyi.tiko.language.player.LanguagePlayer", true, language.getClass().getClassLoader());
                    Object result = type.getMethod("getMessage", String.class, Object[].class)
                        .invoke(type.getMethod("of", Player.class).invoke(null, player), key, args);
                    if (result instanceof String translated && !translated.contains(key)) text = translated;
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { }
            }
            if (text == null) text = DEFAULTS.get(name);
            if (text == null || text.isBlank()) return;
            for (int i = 0; i < args.length; i++) text = text.replace("{" + i + "}", String.valueOf(args[i]));
            player.sendActionBar(MiniMessage.miniMessage().deserialize(text));
        } catch (RuntimeException | LinkageError ignored) { }
    }
}
