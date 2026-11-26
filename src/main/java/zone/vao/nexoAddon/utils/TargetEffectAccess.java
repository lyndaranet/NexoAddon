package zone.vao.nexoAddon.utils;

import com.plotsquared.bukkit.util.BukkitEntityUtil;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.flags.Flags;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;

/** Directed effects require attack rights even when Bukkit emits no damage event (e.g. slowness). */
public final class TargetEffectAccess {
    private TargetEffectAccess() {}

    public static boolean mayAffect(Player owner, LivingEntity target) {
        try {
            if (!owner.getWorld().equals(target.getWorld())) return false;
            if (target instanceof Player player) {
                if (!owner.getWorld().getPVP() || player.getGameMode() == GameMode.SPECTATOR
                    || player.getGameMode() == GameMode.CREATIVE || !friendlyFire(owner, player)) return false;
            }
            // Reuse the existing Rift participant/boss authorization, backed by its actual runtime API.
            if (target instanceof Mob mob && !MobPullAccess.riftAllowed(owner, mob)) return false;
            for (var provider : ProtectionQueries.providers()) {
                if (!java.util.Set.of("PlotSquared", "WorldGuard").contains(provider.getPlugin().getName())) return false;
            }
            if (enabled("PlotSquared") && !BukkitEntityUtil.entityDamage(owner, target)) return false;
            if (enabled("WorldGuard") && (!Regions.allowed(owner, target, owner.getLocation())
                || !Regions.allowed(owner, target, target.getLocation()))) return false;
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            return false; // Missing/failed entity adapters must not silently authorize hostile effects.
        }
    }

    private static boolean friendlyFire(Player owner, Player target) {
        // The victim's scoreboard controls friendly fire, as in the native player attack path.
        var team = target.getScoreboard().getEntryTeam(target.getName());
        return team == null || team.allowFriendlyFire() || !team.hasEntry(owner.getName());
    }

    private static boolean enabled(String name) {
        var plugin = Bukkit.getPluginManager().getPlugin(name);
        if (plugin != null && !plugin.isEnabled()) throw new IllegalStateException(name + " disabled");
        return plugin != null;
    }

    private static final class Regions {
        static boolean allowed(Player owner, LivingEntity target, Location at) {
            var local = WorldGuardPlugin.inst().wrapPlayer(owner);
            var platform = WorldGuard.getInstance().getPlatform();
            if (platform.getSessionManager().hasBypass(local, local.getWorld())) return true;
            var query = platform.getRegionContainer().createQuery();
            return target instanceof Player
                ? query.testState(BukkitAdapter.adapt(at), local, Flags.PVP)
                : query.testBuild(BukkitAdapter.adapt(at), local, Flags.DAMAGE_ANIMALS);
        }
    }
}
