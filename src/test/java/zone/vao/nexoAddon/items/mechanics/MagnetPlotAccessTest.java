package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.plotsquared.core.database.DBFunc;
import com.plotsquared.core.plot.Plot;
import com.plotsquared.core.plot.PlotArea;
import java.util.HashSet;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;

class MagnetPlotAccessTest {
    private final World world = mock(World.class);
    private final Player player = mock(Player.class);
    private final UUID uuid = UUID.randomUUID();
    private final Location drop = new Location(world, 0, 64, 0);
    private final Location destination = new Location(world, 4, 64, 0);
    private final PluginManager plugins = mock(PluginManager.class);
    private final Plot plot = mock(Plot.class);
    private final PlotArea area = mock(PlotArea.class);
    private final com.plotsquared.core.location.Location location = mock(com.plotsquared.core.location.Location.class);

    private void setupPlot() {
        when(world.getName()).thenReturn("plots");
        when(player.getWorld()).thenReturn(world);
        when(player.getUniqueId()).thenReturn(uuid);
        when(plugins.isPluginEnabled("PlotSquared")).thenReturn(true);
        when(location.getPlotArea()).thenReturn(area);
        when(area.getPlot(location)).thenReturn(plot);
        when(plot.hasOwner()).thenReturn(true);
        when(plot.getTrusted()).thenReturn(new HashSet<>());
    }

    private boolean pull(boolean trusted) {
        return MagnetPlotAccess.mayPull(player, drop, destination, false, trusted, false);
    }

    @Test void ownAndTrustedPlotsAllowItemsAndXpButVisitorsAndDeniedPlayersDoNot() {
        setupPlot();
        try (var bukkit = mockStatic(Bukkit.class); var util = mockStatic(com.plotsquared.core.location.Location.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            util.when(() -> com.plotsquared.core.location.Location.at(eq("plots"), anyInt(), anyInt(), anyInt())).thenReturn(location);
            assertFalse(pull(true));
            when(plot.isOwner(uuid)).thenReturn(true);
            assertTrue(pull(false));
            when(plot.isOwner(uuid)).thenReturn(false);
            plot.getTrusted().add(uuid);
            assertTrue(pull(true));
            assertFalse(pull(false));
            plot.getTrusted().clear();
            plot.getTrusted().add(DBFunc.EVERYONE);
            assertTrue(pull(true));
            when(plot.isDenied(uuid)).thenReturn(true);
            assertFalse(pull(true));
        }
    }

    @Test void foreignSourceDestinationAndIntermediatePlotEachBlockThePull() {
        setupPlot();
        when(plot.isOwner(uuid)).thenReturn(true);
        var forbidden = mock(com.plotsquared.core.location.Location.class);
        when(forbidden.getPlotArea()).thenReturn(area);
        Plot foreign = mock(Plot.class);
        when(foreign.hasOwner()).thenReturn(true);
        when(foreign.getTrusted()).thenReturn(new HashSet<>());
        when(area.getPlot(forbidden)).thenReturn(foreign);
        try (var bukkit = mockStatic(Bukkit.class); var util = mockStatic(com.plotsquared.core.location.Location.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            for (int forbiddenX : new int[] {0, 2, 4}) {
                util.when(() -> com.plotsquared.core.location.Location.at(eq("plots"), anyInt(), anyInt(), anyInt())).thenAnswer(call ->
                    call.getArgument(1, Integer.class) == forbiddenX ? forbidden : location);
                assertFalse(pull(true), "Forbidden block x=" + forbiddenX);
            }
            util.when(() -> com.plotsquared.core.location.Location.at(eq("plots"), anyInt(), anyInt(), anyInt())).thenReturn(location);
            assertTrue(pull(true));
        }
    }

    @Test void optionalModesApplyToBothEndsAndMergedRoadsUseResolvedPlot() {
        setupPlot();
        when(plot.isOwner(uuid)).thenReturn(true);
        try (var bukkit = mockStatic(Bukkit.class); var util = mockStatic(com.plotsquared.core.location.Location.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            util.when(() -> com.plotsquared.core.location.Location.at(eq("plots"), anyInt(), anyInt(), anyInt())).thenReturn(location);
            assertTrue(MagnetPlotAccess.mayPull(player, drop, destination, true, true, false));
            assertFalse(MagnetPlotAccess.mayPull(player, drop, destination, false, true, true));
            when(area.getPlot(location)).thenReturn(null);
            assertTrue(pull(true));
            assertFalse(MagnetPlotAccess.mayPull(player, drop, destination, true, true, false));
            when(area.getPlot(location)).thenReturn(plot); // Merged internal road.
            assertTrue(MagnetPlotAccess.mayPull(player, drop, destination, true, true, false));
        }
    }

    @Test void evenBriefDiagonalCrossingOfForeignPlotIsBlockedInBothDirections() {
        setupPlot();
        when(plot.isOwner(uuid)).thenReturn(true);
        var forbidden = mock(com.plotsquared.core.location.Location.class);
        when(forbidden.getPlotArea()).thenReturn(area);
        Plot foreign = mock(Plot.class);
        when(foreign.hasOwner()).thenReturn(true);
        when(foreign.getTrusted()).thenReturn(new HashSet<>());
        when(area.getPlot(forbidden)).thenReturn(foreign);
        Location from = new Location(world, .1, 64, .08);
        Location to = new Location(world, 2.1, 64, 2.08);
        try (var bukkit = mockStatic(Bukkit.class);
             var util = mockStatic(com.plotsquared.core.location.Location.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            util.when(() -> com.plotsquared.core.location.Location.at(eq("plots"), anyInt(), anyInt(), anyInt()))
                .thenAnswer(call -> call.getArgument(1, Integer.class) == 1
                    && call.getArgument(3, Integer.class) == 0 ? forbidden : location);
            assertFalse(MagnetPlotAccess.mayPull(player, from, to, false, true, false));
            assertFalse(MagnetPlotAccess.mayPull(player, to, from, false, true, false));
        }
    }

    @Test void absentDisabledAndBrokenPlotSquaredFailAsSpecified() {
        when(world.getName()).thenReturn("plots");
        when(player.getWorld()).thenReturn(world);
        try (var bukkit = mockStatic(Bukkit.class); var util = mockStatic(com.plotsquared.core.location.Location.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            assertTrue(pull(true));
            assertFalse(MagnetPlotAccess.mayPull(player, drop, destination, true, true, false));
            when(plugins.isPluginEnabled("PlotSquared")).thenReturn(true);
            util.when(() -> com.plotsquared.core.location.Location.at(eq("plots"), anyInt(), anyInt(), anyInt())).thenThrow(new IllegalStateException("unavailable"));
            assertFalse(pull(true));
            util.when(() -> com.plotsquared.core.location.Location.at(eq("plots"), anyInt(), anyInt(), anyInt())).thenThrow(new NoClassDefFoundError("incompatible"));
            assertFalse(pull(true));
            when(plugins.getPlugin("PlotSquared")).thenReturn(mock(Plugin.class));
            assertFalse(pull(true));
        }
    }
}
