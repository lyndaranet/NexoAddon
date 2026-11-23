package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;

/** Require an actual collision surface below the feet; a wall or a client ground bit is insufficient. */
final class ExtraJumpGround {
    private ExtraJumpGround() {}

    static boolean supported(Player player) {
        // Vanilla gravity can leave a small negative velocity even while standing on a block.
        if (!player.isOnGround() || player.getVelocity().getY() > .03) return false;
        BoundingBox feet = player.getBoundingBox();
        var world = player.getWorld();
        for (int x = (int) Math.floor(feet.getMinX()); x <= (int) Math.floor(feet.getMaxX()); x++) {
            for (int z = (int) Math.floor(feet.getMinZ()); z <= (int) Math.floor(feet.getMaxZ()); z++) {
                if (!world.isChunkLoaded(x >> 4, z >> 4)) return false;
                // Fences and walls can extend above the block containing their collision shape.
                for (int y = (int) Math.floor(feet.getMinY()) - 2; y <= (int) Math.floor(feet.getMinY()); y++) {
                    if (y < world.getMinHeight() || y >= world.getMaxHeight()) continue;
                    for (BoundingBox local : world.getBlockAt(x, y, z).getCollisionShape().getBoundingBoxes()) {
                        if (supports(feet, local.clone().shift(x, y, z))) return true;
                    }
                }
            }
        }
        return false;
    }

    static boolean supports(BoundingBox feet, BoundingBox surface) {
        double gap = feet.getMinY() - surface.getMaxY();
        return gap >= -.001 && gap <= .001
            && feet.getMaxX() > surface.getMinX() + 1e-5 && feet.getMinX() < surface.getMaxX() - 1e-5
            && feet.getMaxZ() > surface.getMinZ() + 1e-5 && feet.getMinZ() < surface.getMaxZ() - 1e-5;
    }
}
