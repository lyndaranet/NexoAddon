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
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Modification rights, not merely public interaction/use rights on a Vanilla carrier. */
public final class BlockStateAccess {
    private BlockStateAccess() {}
    private static long lastWarning;

    /** Admins mit dieser Permission umgehen die Zusatzprüfungen (Plot-/Regionsschutz anderer Plugins gilt weiter). */
    public static final String BYPASS_PERMISSION = "nexoaddon.bypass.protection";
    private static final String PLOT_ADMIN_OTHER = "plots.admin.build.other";
    private static final String PLOT_ADMIN_ROAD = "plots.admin.build.road";
    private static final String PLOT_ADMIN_UNOWNED = "plots.admin.build.unowned";
    private static final Map<UUID, Long> lastDenialLog = new ConcurrentHashMap<>();

    public static boolean mayModify(Player player, List<Block> blocks) {
        if (blocks.isEmpty()) return false;
        if (player.hasPermission(BYPASS_PERMISSION)) return true;
        String denial = denial(player, blocks);
        if (denial != null) logDenial(player, blocks.get(0), denial);
        return denial == null;
    }

    /** Grund der Ablehnung oder null, wenn alle Blöcke verändert werden dürfen. */
    private static String denial(Player player, List<Block> blocks) {
        try {
            for (Block block : blocks) {
                Location at = block.getLocation();
                if (at.getWorld() != player.getWorld()) return "andere Welt";
                for (var provider : ProtectionQueries.providers()) {
                    String name = provider.getPlugin().getName();
                    if (name.equals("PlotSquared") || name.equals("WorldGuard")) continue;
                    if (!provider.canBreak(player, at) || !provider.canBuild(player, at)
                        || !provider.canInteract(player, at) || !provider.canUse(player, at)) return name;
                }
                if (enabled("PlotSquared") && !Plots.allowed(player, at)) return "PlotSquared";
                if (enabled("WorldGuard") && !Regions.allowed(player, block)) return "WorldGuard";
                if (block.getBlockData() instanceof Openable) {
                    enabled("LWC");
                    enabled("LockettePro");
                    if (!ContainerAccess.locksAllow(player, block)) return "Container-/Türsperre";
                }
            }
            return null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            long now = System.currentTimeMillis();
            if (now - lastWarning > 30_000) {
                lastWarning = now;
                if (NexoAddon.getInstance() != null) NexoAddon.getInstance().getLogger()
                    .warning("block_state: access query failed, refusing modification: " + error);
            }
            return "Fehler: " + error.getClass().getSimpleName();
        }
    }

    /** Pro Spieler höchstens alle 10 s, damit Verweigerungen im Log nachvollziehbar bleiben, ohne zu fluten. */
    private static void logDenial(Player player, Block block, String reason) {
        if (NexoAddon.getInstance() == null) return;
        long now = System.currentTimeMillis();
        Long last = lastDenialLog.put(player.getUniqueId(), now);
        if (last != null && now - last < 10_000) return;
        NexoAddon.getInstance().getLogger().info("Änderung für " + player.getName() + " bei "
            + block.getWorld().getName() + " " + block.getX() + "," + block.getY() + "," + block.getZ()
            + " abgelehnt durch: " + reason);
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
            // Straße und unbeanspruchte Plots nur mit den PlotSquared-Admin-Rechten.
            if (plot == null) return player.hasPermission(PLOT_ADMIN_ROAD);
            if (!plot.hasOwner()) return player.hasPermission(PLOT_ADMIN_UNOWNED);
            if (plot.isDenied(player.getUniqueId())) return player.hasPermission(PLOT_ADMIN_OTHER);
            // Owner und Trusted (Member nur bei Online-Owner) dürfen; öffentliche Use-Flags erlauben nie eine Änderung.
            return plotAllows(player.getUniqueId(), plot) || player.hasPermission(PLOT_ADMIN_OTHER);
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
