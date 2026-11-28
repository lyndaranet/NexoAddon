package zone.vao.nexoAddon.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexomc.protectionlib.ProtectionCompatibility;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExtraJumpAccessTest {
    private Player player;
    private World world;
    private Location from;
    private ProtectionCompatibility<?> provider;
    private org.mockito.MockedStatic<Bukkit> bukkit;

    @BeforeEach void setup() {
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getPluginManager).thenReturn(mock(PluginManager.class));
        player = mock(Player.class); world = mock(World.class); when(player.getWorld()).thenReturn(world);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        from = new Location(world, 1, 64, 2);
        provider = mock(ProtectionCompatibility.class);
        Plugin plugin = mock(Plugin.class);
        when(plugin.getName()).thenReturn("WorldGuard");
        when(provider.getPlugin()).thenReturn(plugin);
        when(provider.canUse(eq(player), any())).thenReturn(true);
        when(provider.canInteract(eq(player), any())).thenReturn(true);
    }
    @AfterEach void teardown() { bukkit.close(); }
    @Test void sharedProvidersMustAuthorizeStartAndFirstTickDestination() throws Exception {
        try (var query = mockStatic(ProtectionQueries.class)) {
            query.when(ProtectionQueries::providers).thenReturn(List.of(provider));
            var velocity = new Vector(0, .6, .25);
            assertTrue(ExtraJumpAccess.allowed(player, from, velocity));
            verify(provider).canUse(player, from); verify(provider).canUse(player, from.clone().add(velocity));
            verify(provider).canInteract(player, from); verify(provider).canInteract(player, from.clone().add(velocity));
            assertEquals(new Location(world, 1, 64, 2), from); assertEquals(new Vector(0, .6, .25), velocity);
        }
    }
    @Test void deniedDestinationPreventsImpulse() throws Exception {
        try (var query = mockStatic(ProtectionQueries.class)) {
            query.when(ProtectionQueries::providers).thenReturn(List.of(provider));
            when(provider.canUse(eq(player), argThat(at -> at.getY() > 64))).thenReturn(false);
            assertFalse(ExtraJumpAccess.allowed(player, from, new Vector(0, .6, 0)));
        }
    }
    @Test void providerExceptionsFailClosed() throws Exception {
        try (var query = mockStatic(ProtectionQueries.class)) {
            query.when(ProtectionQueries::providers).thenReturn(List.of(provider));
            when(provider.canInteract(any(), any())).thenThrow(new IllegalStateException("unavailable"));
            assertFalse(ExtraJumpAccess.allowed(player, from, new Vector(0, .6, 0)));
            query.when(ProtectionQueries::providers).thenThrow(new ReflectiveOperationException("adapter discovery failed"));
            assertFalse(ExtraJumpAccess.allowed(player, from, new Vector(0, .6, 0)));
        }
    }
    @Test void unloadedDestinationAndWorldMismatchFailClosed() {
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(false);
        assertFalse(ExtraJumpAccess.allowed(player, from, new Vector(0, .6, 0)));
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true); when(player.getWorld()).thenReturn(mock(World.class));
        assertFalse(ExtraJumpAccess.allowed(player, from, new Vector(0, .6, 0)));
    }
    @Test void noProvidersAllowsOrdinaryServerImpulse() {
        try (var query = mockStatic(ProtectionQueries.class)) {
            query.when(ProtectionQueries::providers).thenReturn(List.of());
            assertTrue(ExtraJumpAccess.allowed(player, from, new Vector(0, .6, 0)));
        }
    }
}
