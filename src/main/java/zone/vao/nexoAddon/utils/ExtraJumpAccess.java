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
            return ItemProtection.canUse(player, from) && ItemProtection.canInteract(player, from)
                && ItemProtection.canUse(player, next) && ItemProtection.canInteract(player, next);
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
    }
}
