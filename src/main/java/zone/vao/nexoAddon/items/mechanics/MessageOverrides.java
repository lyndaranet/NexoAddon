package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import zone.vao.nexoAddon.utils.Messages;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Per-item overrides of player messages ({@code messages.<name>}). A blank override switches that message off;
 * messages without an override come from the language database via {@link Messages}.
 */
public record MessageOverrides(Map<String, String> texts) {
    public static final MessageOverrides NONE = new MessageOverrides(Map.of());

    public MessageOverrides { texts = Map.copyOf(texts); }

    static MessageOverrides parse(ConfigurationSection parent, Set<String> names) {
        ConfigurationSection section = StrictConfig.section(parent, "messages");
        if (section == null) return NONE;
        Map<String, String> result = new HashMap<>();
        for (String key : section.getKeys(false)) {
            if (!names.contains(key)) throw new IllegalArgumentException("messages." + key + ": unknown message, expected one of " + new java.util.TreeSet<>(names));
            if (!(section.get(key) instanceof String text)) throw new IllegalArgumentException("messages." + key + ": expected text (empty = off)");
            result.put(key, text);
        }
        return new MessageOverrides(result);
    }

    /** Actionbar message: override text if configured, otherwise language key {@code langKey}. */
    public boolean send(Player player, String name, String langKey, Object... args) {
        String override = texts.get(name);
        return override != null ? Messages.sendText(player, override, args) : Messages.send(player, langKey, args);
    }

    /** Same as {@link #send} but as a chat line. */
    public boolean chat(Player player, String name, String langKey, Object... args) {
        String override = texts.get(name);
        if (override == null) return Messages.chat(player, langKey, args);
        if (override.isBlank()) return false;
        String filled = override;
        for (int i = 0; i < args.length; i++) filled = filled.replace("{" + i + "}", String.valueOf(args[i]));
        player.sendMessage(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(filled));
        return true;
    }
}
