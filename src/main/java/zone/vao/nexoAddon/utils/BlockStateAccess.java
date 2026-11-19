package zone.vao.nexoAddon.utils;

import com.plotsquared.bukkit.util.BukkitUtil;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.data.Openable;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import zone.vao.nexoAddon.NexoAddon;

import java.util.List;
import java.util.UUID;

/** Modification rights, not merely public interaction/use rights on a Vanilla carrier. */
public final class BlockStateAccess {
    private BlockStateAccess() {}
    private static long lastWarning;

    public static boolean mayModify(Player player, List<Block> blocks) {
        try {
            for (Block block : blocks) {
                Location at = block.getLocation();
                if (at.getWorld() != player.getWorld()) return false;
                for (var provider : ProtectionQueries.providers()) {
                    String name = provider.getPlugin().getName();
                    if (name.equals("PlotSquared") || name.equals("WorldGuard")) continue;
                    if (!provider.canBreak(player, at) || !provider.canBuild(player, at)
                        || !provider.canInteract(player, at) || !provider.canUse(player, at)) return false;
                }
                if (enabled("PlotSquared") && !Plots.allowed(player, at)) return false;
                if (enabled("WorldGuard") && !Regions.allowed(player, block)) return false;
                if (block.getBlockData() instanceof Openable) {
                    enabled("LWC");
                    enabled("LockettePro");
                    if (!ContainerAccess.locksAllow(player, block)) return false;
                }
            }
            return !blocks.isEmpty();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            long now = System.currentTimeMillis();
            if (now - lastWarning > 30_000) {
                lastWarning = now;
                if (NexoAddon.getInstance() != null) NexoAddon.getInstance().getLogger()
                    .warning("block_state: access query failed, refusing modification: " + error);
            }
            return false;
        }
    }

    private static boolean enabled(String name) {
        Plugin plugin = Bukkit.getPluginManager().getPlugin(name);
        if (plugin != null && !plugin.isEnabled()) throw new IllegalStateException(name + " is disabled");
        return plugin != null || Bukkit.getPluginManager().isPluginEnabled(name);
    }

    static boolean plotAllows(UUID player, com.plotsquared.core.plot.Plot plot) {
        return plot != null && plot.hasOwner() && !plot.isDenied(player) && plot.isAdded(player);
    }

    private static final class Plots {
        static boolean allowed(Player player, Location at) {
            var location = BukkitUtil.adapt(at);
            var area = location.getPlotArea();
            if (area == null) return true;
            var plot = area.getPlot(location);
            // isAdded includes owner/trusted and members only with an online owner. Public use flags
            // never authorize changing a block. Match the conservative policy used by mob_pull.
            return plotAllows(player.getUniqueId(), plot);
        }
    }

    private static final class Regions {
        static boolean allowed(Player player, Block block) {
            var local = com.sk89q.worldguard.bukkit.WorldGuardPlugin.inst().wrapPlayer(player);
            var platform = com.sk89q.worldguard.WorldGuard.getInstance().getPlatform();
            if (platform.getSessionManager().hasBypass(local, local.getWorld())) return true;
            var query = platform.getRegionContainer().createQuery();
            if (!query.testBuild(BukkitAdapter.adapt(block.getLocation()), local,
                com.sk89q.worldguard.protection.flags.Flags.BLOCK_BREAK,
                com.sk89q.worldguard.protection.flags.Flags.BLOCK_PLACE)) return false;
            return !(block.getBlockData() instanceof Openable) || query.testBuild(
                BukkitAdapter.adapt(block.getLocation()), local,
                com.sk89q.worldguard.protection.flags.Flags.INTERACT,
                com.sk89q.worldguard.protection.flags.Flags.USE);
        }
    }
}
