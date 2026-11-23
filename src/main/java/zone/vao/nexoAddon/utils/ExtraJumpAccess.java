package zone.vao.nexoAddon.utils;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** Reuse registered ProtectionLib use/interaction adapters; regular move/velocity guards stay active. */
public final class ExtraJumpAccess {
    private ExtraJumpAccess() {}

    public static boolean allowed(Player player, Location from, Vector velocity) {
        try {
            Location next = from.clone().add(velocity);
            if (!from.getWorld().equals(player.getWorld())
                || !next.getWorld().isChunkLoaded(next.getBlockX() >> 4, next.getBlockZ() >> 4)) return false;
            for (var provider : ProtectionQueries.providers()) {
                if (!provider.canUse(player, from) || !provider.canInteract(player, from)
                    || !provider.canUse(player, next) || !provider.canInteract(player, next)) return false;
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            return false;
        }
    }
}
