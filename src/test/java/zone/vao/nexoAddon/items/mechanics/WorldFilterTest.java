package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.utils.config.ServerSettings;

class WorldFilterTest {
    private World world(final String name) {
        final World world = mock(World.class);
        when(world.getName()).thenReturn(name);
        return world;
    }

    private YamlConfiguration defaults() throws Exception {
        try (final var reader = new InputStreamReader(getClass().getResourceAsStream("/config.yml"),
            StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }

    private ServerSettings readServerFile(final YamlConfiguration serverFile) {
        try { return ServerSettings.fromSection(serverFile); }
        catch (IllegalArgumentException failure) { return ServerSettings.UNCONFIGURED; }
    }

    @Test void literalNamesRemainExactCaseInsensitiveAndDenyWins() {
        final WorldFilter filter = new WorldFilter(Set.of(" Farmwelt ", "world"), Set.of("WORLD"));
        assertTrue(filter.isAllowed(world("FARMWELT")));
        assertFalse(filter.isAllowed(world("world")));
        assertFalse(filter.isAllowed(world("plotworld")));
        assertFalse(new WorldFilter(Set.of("farmwelt"), Set.of()).isAllowed(world("world")));
        assertTrue(WorldFilter.NONE.isAllowed(null));
        assertFalse(new WorldFilter(Set.of(), Set.of("plotworld")).isAllowed(null));
        assertFalse(WorldFilter.BLOCKED.isAllowed(world("world")));
    }

    @Test void explicitServerNameSeparatesIdenticallyNamedFarmLobbyAndEventWorlds() throws Exception {
        final NexoAddon addon = mock(NexoAddon.class);
        final var config = defaults();
        when(addon.getGlobalConfig()).thenReturn(config);
        final var serverFile = new YamlConfiguration();
        when(addon.getServerSettings()).thenAnswer(call -> readServerFile(serverFile));
        final WorldFilter allowed = new WorldFilter(Set.of("@farmwelt"), Set.of());
        final WorldFilter denied = new WorldFilter(Set.of(), Set.of("@farmwelt"));
        try (final var nexo = mockStatic(NexoAddon.class); final var bukkit = mockStatic(Bukkit.class)) {
            nexo.when(NexoAddon::getInstance).thenReturn(addon);
            for (final String server : Set.of("farming", "farming-dev", "customfarmwelt-dev")) {
                serverFile.set("server_name", server);
                for (final String name : Set.of("world", "WORLD_NETHER", "world_the_end", "customfarm")) {
                    assertTrue(allowed.isAllowed(world(name)), server + ":" + name);
                    assertFalse(denied.isAllowed(world(name)), server + ":" + name);
                }
                for (final String name : Set.of("hub", "plotworld", "Plots", "event", "rift_123")) {
                    assertFalse(allowed.isAllowed(world(name)), server + ":" + name);
                }
            }
            for (final String server : Set.of("lobby", "winter-quest", "rifts", "citybuild", "farming-typo")) {
                serverFile.set("server_name", server);
                assertFalse(allowed.isAllowed(world("world")), server);
                assertTrue(denied.isAllowed(world("world")), server);
            }
            bukkit.verifyNoInteractions();
        }
    }

    @Test void missingInvalidAndBlankIdentityBlocksBothAllowlistsAndDenylists() throws Exception {
        final NexoAddon addon = mock(NexoAddon.class);
        final var config = defaults();
        when(addon.getGlobalConfig()).thenReturn(config);
        final var serverFile = new YamlConfiguration();
        when(addon.getServerSettings()).thenAnswer(call -> readServerFile(serverFile));
        final WorldFilter allowed = new WorldFilter(Set.of("@farmwelt"), Set.of());
        final WorldFilter denied = new WorldFilter(Set.of(), Set.of("@farmwelt"));
        try (final var nexo = mockStatic(NexoAddon.class)) {
            nexo.when(NexoAddon::getInstance).thenReturn(addon);
            for (final Object invalid : List.of("", " ", 123, true, List.of("farming"), "farm/world", "farm*")) {
                serverFile.set("server_name", invalid);
                assertNull(readServerFile(serverFile).serverName());
                assertFalse(allowed.isAllowed(world("world")), invalid.toString());
                assertFalse(denied.isAllowed(world("world")), invalid.toString());
                assertFalse(denied.isAllowed(world("hub")), invalid.toString());
            }
            serverFile.set("server_name", null);
            assertFalse(allowed.isAllowed(world("world")));
            assertFalse(denied.isAllowed(world("world")));
            serverFile.set("server_name", " FARMING-DEV ");
            assertEquals("farming-dev", readServerFile(serverFile).serverName());
            assertTrue(allowed.isAllowed(world("world")));
        }
    }

    @Test void plotGroupRequiresConfiguredCitybuildServerAndMatchingWorld() throws Exception {
        final NexoAddon addon = mock(NexoAddon.class);
        final var config = defaults();
        when(addon.getGlobalConfig()).thenReturn(config);
        final var serverFile = new YamlConfiguration();
        when(addon.getServerSettings()).thenAnswer(call -> readServerFile(serverFile));
        final WorldFilter filter = new WorldFilter(Set.of("@plotwelt"), Set.of());
        try (final var nexo = mockStatic(NexoAddon.class)) {
            nexo.when(NexoAddon::getInstance).thenReturn(addon);
            for (final String server : Set.of("citybuild", "citybuild-dev")) {
                serverFile.set("server_name", server);
                assertTrue(filter.isAllowed(world("plotworld")));
                assertTrue(filter.isAllowed(world("Plots")));
                assertFalse(filter.isAllowed(world("world")));
            }
            serverFile.set("server_name", "rifts");
            assertFalse(filter.isAllowed(world("Plots")));
            serverFile.set("server_name", "farming");
            assertFalse(filter.isAllowed(world("plotworld")));
        }
    }

    @Test void unknownMalformedAndLegacyPluginGroupsNeverGrantAccess() throws Exception {
        final NexoAddon addon = mock(NexoAddon.class);
        final var config = defaults();
        when(addon.getGlobalConfig()).thenReturn(config);
        final var serverFile = new YamlConfiguration();
        serverFile.set("server_name", "farming");
        when(addon.getServerSettings()).thenAnswer(call -> readServerFile(serverFile));
        try (final var nexo = mockStatic(NexoAddon.class)) {
            nexo.when(NexoAddon::getInstance).thenReturn(addon);
            assertFalse(new WorldFilter(Set.of("world", "@typo"), Set.of()).isAllowed(world("world")));
            assertFalse(new WorldFilter(Set.of(), Set.of("@typo")).isAllowed(world("world")));
            config.set("world_groups.farmwelt.worlds", "world");
            assertFalse(new WorldFilter(Set.of("@farmwelt"), Set.of()).isAllowed(world("world")));
            config.set("world_groups.farmwelt.worlds", List.of("@farmwelt"));
            assertFalse(new WorldFilter(Set.of(), Set.of("@farmwelt")).isAllowed(world("world")));
            config.set("world_groups.farmwelt.worlds", List.of("world"));
            config.set("world_groups.farmwelt.servers", List.of());
            assertFalse(new WorldFilter(Set.of(), Set.of("@farmwelt")).isAllowed(world("world")));
            config.set("world_groups.farmwelt.servers", List.of("farming"));
            config.set("world_groups.farmwelt.requires_plugin", "FarmweltSystem");
            assertFalse(new WorldFilter(Set.of("@farmwelt"), Set.of()).isAllowed(world("world")));
        }
    }

    @Test void invalidWorldFilterCannotSilentlyBecomeUnrestricted() throws Exception {
        for (final String value : new String[] {"worlds: farmwelt", "worlds: {allow: farmwelt}",
            "worlds: {allow: [true]}", "worlds: {deny: ['']}", "worlds: {alow: [world]}"}) {
            final var config = new YamlConfiguration();
            config.loadFromString(value);
            assertThrows(IllegalArgumentException.class, () -> WorldFilter.fromSection(config), value);
            try (final var nexo = mockStatic(NexoAddon.class)) {
                assertFalse(MechanicLimits.fromSection(config).isAllowed(world("world")), value);
            }
        }
    }

    @Test void serverFileIsRequiredAndGlobalConfigIdentityIsIgnored() throws Exception {
        final NexoAddon addon = mock(NexoAddon.class);
        final var config = new YamlConfiguration();
        config.set("update_checker", false);
        config.set("server_name", "farming"); // The global config must never identify this server.
        config.setDefaults(defaults());
        when(addon.getGlobalConfig()).thenReturn(config);
        final var serverFile = new YamlConfiguration();
        when(addon.getServerSettings()).thenAnswer(call -> readServerFile(serverFile));
        final var mechanic = new YamlConfiguration();
        mechanic.loadFromString("worlds:\n  deny: ['@farmwelt']\n");
        final MechanicLimits limits = MechanicLimits.fromSection(mechanic);
        try (final var nexo = mockStatic(NexoAddon.class)) {
            nexo.when(NexoAddon::getInstance).thenReturn(addon);
            assertFalse(limits.isAllowed(world("world")));
            serverFile.set("server_name", "lobby");
            assertTrue(limits.isAllowed(world("world")));
            serverFile.set("server_name", "farming");
            assertFalse(limits.isAllowed(world("world")));
            serverFile.set("server_name", "winter-quest");
            assertTrue(limits.isAllowed(world("world")));
        }
    }
}
