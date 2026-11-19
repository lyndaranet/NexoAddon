package zone.vao.nexoAddon.utils;

import com.plotsquared.bukkit.util.BukkitEntityUtil;
import com.plotsquared.bukkit.util.BukkitUtil;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.mechanics.MobPullPlanner;

import java.util.UUID;

/** Explicit entity authorization plus rights over the complete swept volume, never a caster-only block check. */
public final class MobPullAccess {
    private MobPullAccess() {}
    private static long lastWarning;

    public static boolean mayPull(Player player, Mob mob, Location from, Location destination) {
        try {
            if (from.getWorld() == null || !from.getWorld().equals(destination.getWorld())
                || !from.getWorld().equals(player.getWorld()) || !riftAllowed(player, mob)) return false;
            // Those adapters expose only block/item rights. They cannot prove entity movement rights.
            for (var provider : ProtectionQueries.providers()) {
                String name = provider.getPlugin().getName();
                if (!name.equals("PlotSquared") && !name.equals("WorldGuard")) return false;
            }
            if (enabled("PlotSquared") && !Plots.entityAllowed(player, mob)) return false;
            for (var cell : MobPullPlanner.corridor(from.toVector(), destination.toVector(), mob.getWidth(), mob.getHeight())) {
                if (!from.getWorld().isChunkLoaded(cell.x() >> 4, cell.z() >> 4)
                    || cell.y() < from.getWorld().getMinHeight() || cell.y() >= from.getWorld().getMaxHeight()) return false;
                Location at = new Location(from.getWorld(), cell.x() + .5, cell.y() + .5, cell.z() + .5);
                if (enabled("PlotSquared") && !Plots.atAllowed(player, at)) return false;
                if (enabled("WorldGuard") && !Regions.allowed(player, at)) return false;
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            long now = System.currentTimeMillis();
            if (now - lastWarning > 30000) {
                lastWarning = now;
                if (NexoAddon.getInstance() != null) {
                    NexoAddon.getInstance().getLogger().warning("mob_pull: protection query failed, refusing pull: " + error);
                }
            }
            return false;
        }
    }

    /** Capture uses the same native entity-removal authorization at the actual source. */
    public static boolean mayCapture(Player player, Mob mob) {
        return mayPull(player, mob, mob.getLocation(), mob.getLocation());
    }

    /** Detached entity: query rights and caps at its prospective destination, never at the caster. */
    public static boolean mayRelease(Player player, Mob mob, Location at) {
        try {
            if (at.getWorld() == null || !at.getWorld().equals(player.getWorld())) return false;
            for (var provider : ProtectionQueries.providers()) {
                if (!SetHolder.SUPPORTED.contains(provider.getPlugin().getName())) return false;
            }
            if (enabled("PlotSquared")) {
                if (!Plots.atAllowed(player, at)) return false;
                var plot = BukkitUtil.adapt(at).getPlot();
                if (plot != null && BukkitEntityUtil.checkEntity(mob.getType(), plot.getBasePlot(false))) return false;
            }
            for (var cell : MobPullPlanner.corridor(at.toVector(), at.toVector(), mob.getWidth(), mob.getHeight())) {
                if (!at.getWorld().isChunkLoaded(cell.x() >> 4, cell.z() >> 4)
                    || cell.y() < at.getWorld().getMinHeight() || cell.y() >= at.getWorld().getMaxHeight()) return false;
                Location point = new Location(at.getWorld(),cell.x()+.5,cell.y()+.5,cell.z()+.5);
                if (enabled("PlotSquared") && !Plots.atAllowed(player,point)) return false;
                if (enabled("WorldGuard") && !Regions.allowed(player,point)) return false;
            }
            // Lyndara PlotworldSystem's copper-golem limit remains enforced by its real spawn event.
            // Rift worlds are not a release destination; no new unmanaged participant mobs in an active run.
            Plugin rifts = Bukkit.getPluginManager().getPlugin("MysticRifts");
            if (rifts != null) {
                if (!rifts.isEnabled()) return false;
                Object cache = rifts.getClass().getMethod("getRunCache").invoke(rifts);
                if (cache.getClass().getMethod("getRift",String.class).invoke(cache,at.getWorld().getName()) != null) return false;
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) { return false; }
    }

    private static final class SetHolder {
        private static final java.util.Set<String> SUPPORTED = java.util.Set.of("PlotSquared", "WorldGuard");
    }

    static boolean riftAllowed(Player player, Mob mob) throws ReflectiveOperationException {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("MysticRifts");
        if (plugin == null) return true;
        if (!plugin.isEnabled()) return false;
        Object cache = plugin.getClass().getMethod("getRunCache").invoke(plugin);
        Object rift = cache.getClass().getMethod("getRift", String.class).invoke(cache, mob.getWorld().getName());
        if (rift == null) return true;
        return Boolean.TRUE.equals(rift.getClass().getMethod("hasPlayer", UUID.class).invoke(rift, player.getUniqueId()))
            && Boolean.FALSE.equals(rift.getClass().getMethod("isBoss", UUID.class).invoke(rift, mob.getUniqueId()));
    }

    private static boolean enabled(String name) {
        Plugin plugin = Bukkit.getPluginManager().getPlugin(name);
        if (plugin != null && !plugin.isEnabled()) throw new IllegalStateException(name + " is disabled");
        return plugin != null;
    }

    private static final class Plots {
        static boolean entityAllowed(Player player, Mob mob) {
            return atAllowed(player, mob.getLocation()) && BukkitEntityUtil.entityDamage(player, mob);
        }
        static boolean atAllowed(Player player, Location at) {
            var location = BukkitUtil.adapt(at);
            var area = location.getPlotArea();
            if (area == null) return true;
            var plot = area.getPlot(location);
            // Native isAdded includes owner/trusted and members only with an online owner. Public interaction
            // flags alone never grant removal rights. Roads/unclaimed plots are deliberately not a transfer route.
            return plot != null && plot.hasOwner() && !plot.isDenied(player.getUniqueId()) && plot.isAdded(player.getUniqueId());
        }
    }

    private static final class Regions {
        static boolean allowed(Player player, Location at) {
            var local = com.sk89q.worldguard.bukkit.WorldGuardPlugin.inst().wrapPlayer(player);
            var platform = com.sk89q.worldguard.WorldGuard.getInstance().getPlatform();
            if (platform.getSessionManager().hasBypass(local, local.getWorld())) return true;
            return platform.getRegionContainer().createQuery().testBuild(BukkitAdapter.adapt(at), local,
                com.sk89q.worldguard.protection.flags.Flags.DAMAGE_ANIMALS,
                com.sk89q.worldguard.protection.flags.Flags.INTERACT);
        }
    }
}
