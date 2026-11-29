package zone.vao.nexoAddon.utils.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ServerSettingsTest {
    @TempDir Path directory;
    private final Logger logger = mock(Logger.class);

    private ServerSettings load(final String yaml) throws Exception {
        final Path file = directory.resolve("server.yml");
        Files.writeString(file, yaml, StandardCharsets.UTF_8);
        return ServerSettings.load(file.toFile(), logger);
    }

    @Test void readsAndNormalizesOnlyTheLocalServerFile() throws Exception {
        assertEquals("farming-dev", load("server_name: ' FARMING-DEV '\n").serverName());
        assertEquals("citybuild", load("server_name: citybuild\n").serverName());
        verify(logger).info("Configured NexoAddon server: citybuild");
    }

    @Test void missingFileBlocksInsteadOfInferringAnIdentity() {
        assertNull(ServerSettings.load(directory.resolve("server.yml").toFile(), logger).serverName());
        verify(logger).warning(contains("server-bound world groups remain blocked"));
    }

    @Test void blankOrMissingNameStaysUnconfigured() throws Exception {
        for (final String yaml : List.of("", "server_name: ''\n", "server_name: '   '\n", "server_name: null\n")) {
            assertNull(load(yaml).serverName(), yaml);
        }
    }

    @Test void malformedYamlDoesNotRetainThePreviousIdentity() throws Exception {
        ServerSettings settings = load("server_name: farming\n");
        assertEquals("farming", settings.serverName());
        settings = load("server_name: [farming\n");
        assertNull(settings.serverName());
        verify(logger).warning(contains("Cannot load NexoAddon/server.yml"));
    }

    @Test void invalidTypesNamesAndUnknownFieldsAreRejected() throws Exception {
        for (final String yaml : List.of("server_name: true", "server_name: 42", "server_name: [farming]",
            "server_name: farm/world", "server_name: 'farm*'", "server_name: farming\nserver_type: farm")) {
            assertNull(load(yaml).serverName(), yaml);
        }
        assertThrows(IllegalArgumentException.class, () -> new ServerSettings("a".repeat(65)));
    }

    @Test void loadingExistingFileDoesNotRewriteIt() throws Exception {
        final String yaml = "# This file is local\nserver_name: CITYBUILD\n";
        assertEquals("citybuild", load(yaml).serverName());
        assertEquals(yaml, Files.readString(directory.resolve("server.yml"), StandardCharsets.UTF_8));
    }

    @Test void shippedServerFileRequiresConfigurationAndMainConfigHasNoIdentityDefault() throws Exception {
        try (final var reader = new InputStreamReader(getClass().getResourceAsStream("/server.yml"),
            StandardCharsets.UTF_8)) {
            assertNull(ServerSettings.fromSection(YamlConfiguration.loadConfiguration(reader)).serverName());
        }
        try (final var reader = new InputStreamReader(getClass().getResourceAsStream("/config.yml"),
            StandardCharsets.UTF_8)) {
            assertNull(YamlConfiguration.loadConfiguration(reader).get("server_name"));
        }
    }
}
