package zone.vao.nexoAddon.items.mechanics;

import com.plotsquared.core.database.DBFunc;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import zone.vao.nexoAddon.items.mechanics.MagnetPlotRules.Where;

/** Plot protection for both magnet types, including the player and the route of the pull. */
final class MagnetPlotAccess {
    private MagnetPlotAccess() {}

    static boolean mayUse(Player player, Location at, boolean plotOnly, boolean trusted, boolean wildernessOnly) {
        return mayUse(player, at, plotOnly, trusted, wildernessOnly, WorldFilter.NONE);
    }

    static boolean mayUse(Player player, Location at, boolean plotOnly, boolean trusted, boolean wildernessOnly,
                          WorldFilter worlds) {
        if (!worlds.isAllowedAt(player, at)) return false;
        Access access = query(player, at, trusted, worlds.allowEverywhere());
        return access.allowed() && (!plotOnly || access.where() == Where.CLAIMED)
            && (!wildernessOnly || access.where() == Where.NOT_PLOT_WORLD);
    }

    static boolean mayPull(Player player, Location from, Location to,
                           boolean plotOnly, boolean trusted, boolean wildernessOnly) {
        return mayPull(player, from, to, plotOnly, trusted, wildernessOnly, WorldFilter.NONE);
    }

    static boolean mayPull(Player player, Location from, Location to,
                           boolean plotOnly, boolean trusted, boolean wildernessOnly, WorldFilter worlds) {
        if (from.getWorld() == null || !from.getWorld().equals(to.getWorld())
            || !from.getWorld().equals(player.getWorld())) return false;
        if (!mayUse(player, from, plotOnly, trusted, wildernessOnly, worlds)
            || !mayUse(player, to, plotOnly, trusted, wildernessOnly, worlds)) return false;
        var delta = to.toVector().subtract(from.toVector());
        double distance = delta.length();
        if (!Double.isFinite(distance)) return false;
        // Visit each crossed block, including very short diagonal intersections with a foreign plot.
        double[] start = {from.getX(), from.getY(), from.getZ()};
        double[] direction = {delta.getX(), delta.getY(), delta.getZ()};
        double[] next = new double[3];
        double[] stride = new double[3];
        for (int axis = 0; axis < 3; axis++) {
            double d = direction[axis];
            stride[axis] = d == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(d);
            double boundary = d > 0 ? Math.floor(start[axis]) + 1 : Math.floor(start[axis]);
            next[axis] = d == 0 ? Double.POSITIVE_INFINITY : (boundary - start[axis]) / d;
        }
        double previous = 0;
        while (previous < 1) {
            double crossing = Math.min(1, Math.min(next[0], Math.min(next[1], next[2])));
            Location point = from.clone().add(delta.clone().multiply((previous + crossing) / 2));
            if (!mayUse(player, point, false, trusted, wildernessOnly, worlds)) return false;
            for (int axis = 0; axis < 3; axis++) {
                if (next[axis] <= crossing) next[axis] += stride[axis];
            }
            previous = crossing;
        }
        return true;
    }

    private record Access(Where where, boolean allowed) {}

    private static Access query(Player player, Location at, boolean trusted, boolean allowEverywhere) {
        try {
            if (at.getWorld() == null || !at.getWorld().equals(player.getWorld())) return new Access(null, false);
            var plugin = Bukkit.getPluginManager().getPlugin("PlotSquared");
            if (plugin != null && !plugin.isEnabled()) return new Access(null, false);
            if (plugin == null && !Bukkit.getPluginManager().isPluginEnabled("PlotSquared")) {
                return new Access(Where.NOT_PLOT_WORLD, true);
            }
            return Plots.query(player, at, trusted, allowEverywhere);
        } catch (RuntimeException | LinkageError failure) {
            return new Access(null, false);
        }
    }

    private static final class Plots {
        static Access query(Player player, Location at, boolean trusted, boolean allowEverywhere) {
            var location = com.plotsquared.core.location.Location.at(
                at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
            var area = location.getPlotArea();
            if (area == null) return new Access(Where.NOT_PLOT_WORLD, true);
            var plot = area.getPlot(location);
            if (plot == null) return new Access(Where.ROAD, true);
            if (!plot.hasOwner()) return new Access(Where.UNCLAIMED, true);
            var uuid = player.getUniqueId();
            boolean isTrusted = plot.getTrusted().contains(uuid) || plot.getTrusted().contains(DBFunc.EVERYONE);
            boolean allowed = allowEverywhere || !plot.isDenied(uuid) && MagnetPlotRules.mayPull(
                Where.CLAIMED, plot.isOwner(uuid), isTrusted, trusted);
            return new Access(Where.CLAIMED, allowed);
        }
    }
}
