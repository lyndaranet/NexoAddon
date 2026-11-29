package zone.vao.nexoAddon.utils.config;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

/** Lokale Serverkennung aus {@code server.yml}; ohne gültige Angabe bleiben Servergruppen gesperrt. */
public record ServerSettings(@Nullable String serverName) {
    public static final ServerSettings UNCONFIGURED = new ServerSettings(null);

    public ServerSettings {
        if (serverName != null) {
            serverName = serverName.trim().toLowerCase(Locale.ROOT);
            if (serverName.isEmpty()) serverName = null;
            else if (!validName(serverName)) {
                throw new IllegalArgumentException("server_name: expected 1-64 letters, digits, '.', '_' or '-'");
            }
        }
    }

    public static boolean validName(final String name) {
        return name.matches("[a-z0-9][a-z0-9._-]{0,63}");
    }

    public static ServerSettings fromSection(final ConfigurationSection section) {
        if (!Set.of("server_name").containsAll(section.getKeys(false))) {
            throw new IllegalArgumentException("server.yml: only server_name is supported");
        }
        final Object raw = section.get("server_name");
        if (raw == null) return UNCONFIGURED;
        if (!(raw instanceof String name)) throw new IllegalArgumentException("server_name: expected a string");
        return new ServerSettings(name);
    }

    /** Liest streng; eine fehlerhafte Datei behält niemals eine zuvor geladene Kennung. */
    public static ServerSettings load(final File file, final Logger logger) {
        try {
            final var config = new YamlConfiguration();
            config.load(file);
            final ServerSettings settings = fromSection(config);
            if (settings.serverName() == null) {
                logger.warning("server_name is missing or empty in NexoAddon/server.yml; "
                    + "server-bound world groups remain blocked.");
            } else {
                logger.info("Configured NexoAddon server: " + settings.serverName());
            }
            return settings;
        } catch (IOException | InvalidConfigurationException | IllegalArgumentException failure) {
            logger.warning("Cannot load NexoAddon/server.yml: " + failure.getMessage()
                + " - server-bound world groups remain blocked.");
            return UNCONFIGURED;
        }
    }
}
