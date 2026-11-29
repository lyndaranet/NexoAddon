package zone.vao.nexoAddon.utils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.nexomc.protectionlib.ProtectionCompatibility;
import com.plotsquared.core.database.DBFunc;
import com.plotsquared.core.plot.Plot;
import com.plotsquared.core.plot.PlotArea;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;

class ItemProtectionTest {
    private final World world = mock(World.class);
    private final Player player = mock(Player.class);
    private final UUID uuid = UUID.randomUUID();
    private final Location at = new Location(world, 0, 64, 0);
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
        when(plot.getMembers()).thenReturn(new HashSet<>());
        when(plot.getTrusted()).thenReturn(new HashSet<>());
        when(plot.getDenied()).thenReturn(new HashSet<>());
        when(plot.isAdded(uuid)).thenCallRealMethod();
    }

    private void assertAll(boolean allowed) {
        org.junit.jupiter.api.Assertions.assertEquals(allowed, ItemProtection.canBuild(player, at));
        org.junit.jupiter.api.Assertions.assertEquals(allowed, ItemProtection.canBreak(player, at));
        org.junit.jupiter.api.Assertions.assertEquals(allowed, ItemProtection.canInteract(player, at));
        org.junit.jupiter.api.Assertions.assertEquals(allowed, ItemProtection.canUse(player, at));
    }

    @Test void ownerTrustedAndNativeMemberRulesApplyToEveryAction() {
        setupPlot();
        try (var bukkit = mockStatic(Bukkit.class); var util = mockStatic(com.plotsquared.core.location.Location.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            util.when(() -> com.plotsquared.core.location.Location.at("plots", 0, 64, 0)).thenReturn(location);
            assertAll(false); // A visitor is not banned, but has no access.
            when(plot.isOwner(uuid)).thenReturn(true);
            assertAll(true);
            when(plot.isOwner(uuid)).thenReturn(false);
            plot.getTrusted().add(uuid);
            assertAll(true); // Trusted does not depend on the owner's online status.
            plot.getTrusted().clear();
            plot.getTrusted().add(DBFunc.EVERYONE);
            assertAll(true);
            plot.getTrusted().clear();
            plot.getMembers().add(uuid);
            assertAll(false);
            when(plot.isOnline()).thenReturn(true);
            assertAll(true);
            when(plot.isDenied(uuid)).thenReturn(true);
            assertAll(false);
        }
    }

    @Test void roadsUnclaimedPlotsMergedResolutionAndNativeAdminPermissions() {
        setupPlot();
        try (var bukkit = mockStatic(Bukkit.class); var util = mockStatic(com.plotsquared.core.location.Location.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            util.when(() -> com.plotsquared.core.location.Location.at("plots", 0, 64, 0)).thenReturn(location);
            when(area.getPlot(location)).thenReturn(null);
            assertAll(false);
            when(player.hasPermission("plots.admin.build.road")).thenReturn(true);
            assertTrue(ItemProtection.canBuild(player, at));
            assertFalse(ItemProtection.canUse(player, at));
            when(area.getPlot(location)).thenReturn(plot);
            when(plot.hasOwner()).thenReturn(false);
            assertAll(false);
            when(plot.hasOwner()).thenReturn(true);
            when(plot.isOwner(uuid)).thenReturn(true);
            assertAll(true); // area.getPlot also resolves internal roads of merged plots.
        }
    }

    @Test void otherProtectionProvidersStillVetoAndErrorsDoNotGrantAccess() throws Exception {
        setupPlot();
        when(plot.isOwner(uuid)).thenReturn(true);
        var provider = mock(ProtectionCompatibility.class);
        Plugin plugin = mock(Plugin.class);
        when(plugin.getName()).thenReturn("WorldGuard");
        when(provider.getPlugin()).thenReturn(plugin);
        try (var bukkit = mockStatic(Bukkit.class); var util = mockStatic(com.plotsquared.core.location.Location.class);
             var queries = mockStatic(ProtectionQueries.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            util.when(() -> com.plotsquared.core.location.Location.at("plots", 0, 64, 0)).thenReturn(location);
            queries.when(ProtectionQueries::providers).thenReturn(List.of(provider));
            assertAll(false);
            when(provider.canBuild(player, at)).thenReturn(true);
            when(provider.canBreak(player, at)).thenReturn(true);
            when(provider.canInteract(player, at)).thenReturn(true);
            when(provider.canUse(player, at)).thenReturn(true);
            assertAll(true);
            when(provider.canUse(player, at)).thenThrow(new IllegalStateException("unavailable"));
            assertFalse(ItemProtection.canUse(player, at));
            util.when(() -> com.plotsquared.core.location.Location.at("plots", 0, 64, 0)).thenThrow(new NoClassDefFoundError("broken PlotSquared"));
            assertAll(false);
        }
    }

    @Test void absentPlotsNonPlotWorldAndDisabledPlots() {
        when(world.getName()).thenReturn("plots");
        when(player.getWorld()).thenReturn(world);
        try (var bukkit = mockStatic(Bukkit.class); var util = mockStatic(com.plotsquared.core.location.Location.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            assertAll(true);
            when(plugins.isPluginEnabled("PlotSquared")).thenReturn(true);
            util.when(() -> com.plotsquared.core.location.Location.at("plots", 0, 64, 0)).thenReturn(location);
            assertAll(true); // No plot area in this world.
            when(plugins.getPlugin("PlotSquared")).thenReturn(mock(Plugin.class));
            assertAll(false);
        }
    }

    @Test void plotWorldDetectionUsesNativeAreaInsteadOfLiteralWorldName() {
        setupPlot();
        try (var bukkit = mockStatic(Bukkit.class);
             var util = mockStatic(com.plotsquared.core.location.Location.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            util.when(() -> com.plotsquared.core.location.Location.at("plots", 0, 64, 0)).thenReturn(location);
            assertTrue(ItemProtection.isPlotWorld(at));
            when(location.getPlotArea()).thenReturn(null);
            assertFalse(ItemProtection.isPlotWorld(at));
            when(location.getPlotArea()).thenReturn(area);
            when(plugins.getPlugin("PlotSquared")).thenReturn(mock(Plugin.class));
            assertFalse(ItemProtection.isPlotWorld(at));
        }
    }
}
