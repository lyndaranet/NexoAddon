package zone.vao.nexoAddon.utils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.nexomc.protectionlib.ProtectionCompatibility;
import com.plotsquared.core.plot.Plot;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Openable;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BlockStateAccessTest {
    private Player player;
    private World world;
    private PluginManager plugins;
    private Block bottom, top;
    @BeforeEach void setup() {
        world = mock(World.class);
        player = mock(Player.class);
        when(player.getWorld()).thenReturn(world);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        plugins = mock(PluginManager.class);
        bottom = block(64);
        top = block(65);
    }
    private Block block(int y) {
        Block block = mock(Block.class);
        when(block.getLocation()).thenReturn(new Location(world, 0, y, 0));
        when(block.getBlockData()).thenReturn(mock(BlockData.class));
        return block;
    }

    @Test void unprotectedWorldPermitsBothPositionsButEmptyTargetNeverSucceeds() {
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            assertTrue(BlockStateAccess.mayModify(player, List.of(bottom, top)));
            assertFalse(BlockStateAccess.mayModify(player, List.of()));
        }
    }

    @Test void actualBuildBreakAndUseRightsAreRequiredForEveryPosition() throws Exception {
        var provider = mock(ProtectionCompatibility.class);
        Plugin plugin = mock(Plugin.class);
        when(plugin.getName()).thenReturn("Towny");
        when(provider.getPlugin()).thenReturn(plugin);
        when(provider.canBuild(any(), any())).thenReturn(true);
        when(provider.canBreak(any(), any())).thenReturn(true);
        when(provider.canInteract(any(), any())).thenReturn(true);
        when(provider.canUse(any(), any())).thenReturn(true);
        try (var bukkit = mockStatic(Bukkit.class); var queries = mockStatic(ProtectionQueries.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            queries.when(ProtectionQueries::providers).thenReturn(List.of(provider));
            assertTrue(BlockStateAccess.mayModify(player, List.of(bottom, top)));
            when(provider.canBuild(player, top.getLocation())).thenReturn(false);
            assertFalse(BlockStateAccess.mayModify(player, List.of(bottom, top)));
            when(provider.canBuild(player, top.getLocation())).thenReturn(true);
            when(provider.canBreak(player, top.getLocation())).thenReturn(false);
            assertFalse(BlockStateAccess.mayModify(player, List.of(bottom, top)));
            when(provider.canBreak(player, top.getLocation())).thenReturn(true);
            when(provider.canUse(player, top.getLocation())).thenReturn(false);
            assertFalse(BlockStateAccess.mayModify(player, List.of(bottom, top)));
        }
    }

    @Test void foreignPlotPublicUseDoesNotGrantModificationButAddedPlayerDoes() {
        Plot plot = mock(Plot.class);
        when(plot.hasOwner()).thenReturn(true);
        UUID uuid = player.getUniqueId();
        assertFalse(BlockStateAccess.plotAllows(uuid, plot));
        when(plot.isAdded(uuid)).thenReturn(true);
        assertTrue(BlockStateAccess.plotAllows(uuid, plot));
        when(plot.isDenied(uuid)).thenReturn(true);
        assertFalse(BlockStateAccess.plotAllows(uuid, plot));
        assertFalse(BlockStateAccess.plotAllows(uuid, null)); // road/unclaimed
        when(plot.isDenied(uuid)).thenReturn(false);
        when(plot.hasOwner()).thenReturn(false);
        assertFalse(BlockStateAccess.plotAllows(uuid, plot));
    }

    @Test void locksAreReusedForBothOpenablePositions() throws Exception {
        when(bottom.getBlockData()).thenReturn(mock(Openable.class));
        when(top.getBlockData()).thenReturn(mock(Openable.class));
        try (var bukkit = mockStatic(Bukkit.class); var locks = mockStatic(ContainerAccess.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            locks.when(() -> ContainerAccess.locksAllow(player, bottom)).thenReturn(true);
            locks.when(() -> ContainerAccess.locksAllow(player, top)).thenReturn(false);
            assertFalse(BlockStateAccess.mayModify(player, List.of(bottom, top)));
            locks.verify(() -> ContainerAccess.locksAllow(player, bottom));
            locks.verify(() -> ContainerAccess.locksAllow(player, top));
        }
    }

    @Test void disabledMissingAndBrokenProvidersFailClosed() throws Exception {
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            when(plugins.getPlugin("WorldGuard")).thenReturn(mock(Plugin.class));
            assertFalse(BlockStateAccess.mayModify(player, List.of(bottom)));
            when(plugins.getPlugin("WorldGuard")).thenReturn(null);
            when(plugins.isPluginEnabled("Towny")).thenReturn(true);
            assertFalse(BlockStateAccess.mayModify(player, List.of(bottom)));
        }
        try (var queries = mockStatic(ProtectionQueries.class)) {
            queries.when(ProtectionQueries::providers).thenThrow(new IllegalStateException("query unavailable"));
            assertFalse(BlockStateAccess.mayModify(player, List.of(bottom, top)));
        }
    }
}
