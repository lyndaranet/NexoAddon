package zone.vao.nexoAddon.utils;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/** Item actions require actual plot access; ProtectionLib's PlotSquared adapter only checks bans. */
public final class ItemProtection {
    private ItemProtection() {}

    public static boolean canBuild(Player player, Location at) { return allowed(player, at, Action.BUILD); }
    public static boolean canBreak(Player player, Location at) { return allowed(player, at, Action.BREAK); }
    public static boolean canInteract(Player player, Location at) { return allowed(player, at, Action.INTERACT); }
    public static boolean canUse(Player player, Location at) { return allowed(player, at, Action.USE); }

    /** Erkennt ein echtes PlotSquared-Gebiet unabhängig vom Weltordnernamen. */
    public static boolean isPlotWorld(final Location at) {
        try {
            if (at.getWorld() == null) return false;
            final var plugin = Bukkit.getPluginManager().getPlugin("PlotSquared");
            if (plugin != null && !plugin.isEnabled()) return false;
            return (plugin != null || Bukkit.getPluginManager().isPluginEnabled("PlotSquared"))
                && Plots.isPlotWorld(at);
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
    }

    private enum Action { BUILD, BREAK, INTERACT, USE }

    private static boolean allowed(Player player, Location at, Action action) {
        try {
            if (at.getWorld() == null || !at.getWorld().equals(player.getWorld())) return false;
            var plugin = Bukkit.getPluginManager().getPlugin("PlotSquared");
            if (plugin != null && !plugin.isEnabled()) return false;
            if ((plugin != null || Bukkit.getPluginManager().isPluginEnabled("PlotSquared"))
                && !Plots.allowed(player, at, action)) return false;
            for (var provider : ProtectionQueries.providers()) {
                if (provider.getPlugin().getName().equals("PlotSquared")) continue;
                boolean permitted = switch (action) {
                    case BUILD -> provider.canBuild(player, at);
                    case BREAK -> provider.canBreak(player, at);
                    case INTERACT -> provider.canInteract(player, at);
                    case USE -> provider.canUse(player, at);
                };
                if (!permitted) return false;
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            return false;
        }
    }

    private static final class Plots {
        static boolean isPlotWorld(final Location at) {
            return com.plotsquared.core.location.Location.at(at.getWorld().getName(),
                at.getBlockX(), at.getBlockY(), at.getBlockZ()).getPlotArea() != null;
        }

        static boolean allowed(Player player, Location at, Action action) {
            var location = com.plotsquared.core.location.Location.at(
                at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
            var area = location.getPlotArea();
            if (area == null) return true;
            var plot = area.getPlot(location); // Includes merged plots and their internal roads.
            String permission = action == Action.BUILD || action == Action.BREAK
                ? "plots.admin.build." : "plots.admin.interact.";
            if (plot == null) return player.hasPermission(permission + "road");
            if (!plot.hasOwner()) return player.hasPermission(permission + "unowned");
            return (!plot.isDenied(player.getUniqueId()) && plot.isAdded(player.getUniqueId()))
                || player.hasPermission(permission + "other");
        }
    }
}
