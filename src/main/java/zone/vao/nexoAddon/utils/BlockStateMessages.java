package zone.vao.nexoAddon.utils;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Map;

/** Optional Lyndara LanguagePlayer integration with the usual German MiniMessage fallback. */
public final class BlockStateMessages {
    private BlockStateMessages() {}
    private static final Map<String, String> DEFAULTS = Map.of(
        "success", "<green>Blockzustand geändert.",
        "denied", "<red>Du darfst diesen Blockzustand nicht ändern.",
        "changed", "<yellow>Der Block oder das Item wurde verändert. Bitte erneut versuchen.",
        "empty", "<red>Keine Nutzungen mehr verfügbar.",
        "cooldown", "<red>Noch <bold>{0}s</bold> Cooldown!");

    public static void send(Player player, String name, Object... args) {
        try {
            String text = null;
            String key = "nexoaddon.block_state." + name;
            Plugin language = Bukkit.getPluginManager().getPlugin("language-spigot");
            if (language != null && language.isEnabled()) {
                try {
                    Class<?> type = Class.forName("fyi.tiko.language.player.LanguagePlayer", true,
                        language.getClass().getClassLoader());
                    Object result = type.getMethod("getMessage", String.class, Object[].class)
                        .invoke(type.getMethod("of", Player.class).invoke(null, player), key, args);
                    if (result instanceof String translated && !translated.contains(key)) text = translated;
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                    // Fall back without affecting the state transaction.
                }
            }
            if (text == null) text = DEFAULTS.get(name);
            if (text == null || text.isBlank()) return;
            for (int i = 0; i < args.length; i++) text = text.replace("{" + i + "}", String.valueOf(args[i]));
            player.sendActionBar(MiniMessage.miniMessage().deserialize(text));
        } catch (RuntimeException | LinkageError ignored) {
            // Feedback cannot undo a committed change or prevent its debit.
        }
    }
}
