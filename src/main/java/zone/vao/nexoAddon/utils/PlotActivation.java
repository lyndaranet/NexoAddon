package zone.vao.nexoAddon.utils;

import com.plotsquared.core.database.DBFunc;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.utils.config.ServerSettings;

/** Gemeinsame Aktivierungsregel: auf ausdrücklich konfiguriertem Citybuild nur Besitzer oder Trusted. */
public final class PlotActivation {
    private PlotActivation() {}

    public static boolean isAllowed(final Player player, final Location at, final boolean allowEverywhere) {
        try {
            final NexoAddon addon = NexoAddon.getInstance();
            final ServerSettings settings = addon == null ? null : addon.getServerSettings();
            final String server = settings == null ? null : settings.serverName();
            final boolean citybuild = server != null
                && (server.equals("citybuild") || server.startsWith("citybuild-"));
            if (!citybuild) return true;
            if (at == null || at.getWorld() == null || !at.getWorld().equals(player.getWorld())) return false;
            if (allowEverywhere) return true;
            final var manager = Bukkit.getPluginManager();
            final var plugin = manager.getPlugin("PlotSquared");
            if (plugin != null && !plugin.isEnabled()) return false;
            if (plugin == null && !manager.isPluginEnabled("PlotSquared")) return false;
            return Plots.isAllowed(player, at);
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
    }

    private static final class Plots {
        static boolean isAllowed(final Player player, final Location at) {
            final var location = com.plotsquared.core.location.Location.at(at.getWorld().getName(),
                at.getBlockX(), at.getBlockY(), at.getBlockZ());
            final var area = location.getPlotArea();
            if (area == null) return false;
            final var plot = area.getPlot(location);
            if (plot == null || !plot.hasOwner() || plot.isDenied(player.getUniqueId())) return false;
            return plot.isOwner(player.getUniqueId()) || plot.getTrusted().contains(player.getUniqueId())
                || plot.getTrusted().contains(DBFunc.EVERYONE);
        }
    }
}
