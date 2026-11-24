package zone.vao.nexoAddon.utils;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoFurniture;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Material;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.Orientable;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockCanBuildEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.attribute.Attribute;
import org.bukkit.util.BoundingBox;
import zone.vao.nexoAddon.NexoAddon;

import java.util.List;
import java.util.Set;

/** Shared conservative first-version placement checks. Never infer Vanilla identity from its carrier material. */
public final class PlacementSupport {
    private PlacementSupport() {}
    private static final Set<Material> SPECIAL = Set.of(Material.TNT, Material.REDSTONE_BLOCK, Material.SPONGE,
        Material.WET_SPONGE, Material.BUDDING_AMETHYST, Material.SCULK, Material.SCULK_CATALYST);

    public static boolean vanilla(Block block) {
        return !NexoBlocks.isCustomBlock(block) && NexoBlocks.customBlockMechanic(block) == null
            && NexoFurniture.furnitureMechanic(block) == null && !NexoFurniture.isFurniture(block.getLocation());
    }

    public static boolean simpleMaterial(Material material) {
        if (material == null || material.isLegacy() || !material.isBlock() || material.isAir()
            || !material.isSolid() || material.hasGravity() || material.isInteractable()
            || material.getHardness() < 0 || SPECIAL.contains(material) || material.name().startsWith("INFESTED_")) return false;
        BlockData data = material.createBlockData();
        // State-free full building blocks and axis blocks; this excludes multipart, redstone, growth,
        // waterlogging, ageable and attached blocks. Tile state is checked independently as a second boundary.
        return (data instanceof Orientable || !data.getAsString().contains("["))
            && !(data.createBlockState() instanceof TileState);
    }

    /** Quellblöcke von Wasser und Lava sind ersetzbar (nur Level 0, siehe simpleSource). */
    public static boolean isFluid(Material material) {
        return material == Material.WATER || material == Material.LAVA;
    }

    public static boolean replaceableMaterial(Material material) {
        return isFluid(material) || simpleMaterial(material);
    }

    public static boolean simpleSource(Block block) {
        if (block.getState() instanceof TileState || !vanilla(block)) return false;
        if (isFluid(block.getType())) {
            return block.getBlockData() instanceof Levelled water && water.getLevel() == 0;
        }
        if (block.getType().isAir()) return true;
        return simpleMaterial(block.getType());
    }

    public static boolean ownedAndLoaded(Block block) {
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)
            && Bukkit.isOwnedByCurrentRegion(block);
    }

    public static boolean mayPlace(Player player, Block block, BlockData target) {
        if (!BlockStateAccess.mayModify(player, List.of(block))) return false;
        if (!spaceForBlock(block)) return false;
        BlockCanBuildEvent event = new BlockCanBuildEvent(block, player, target.clone(), true, EquipmentSlot.HAND);
        Bukkit.getPluginManager().callEvent(event);
        return event.isBuildable();
    }

    static boolean spaceForBlock(Block block) {
        BoundingBox volume = new BoundingBox(block.getX(), block.getY(), block.getZ(),
            block.getX() + 1, block.getY() + 1, block.getZ() + 1);
        for (var entity : block.getWorld().getNearbyLivingEntities(block.getLocation().add(.5, .5, .5), 2)) {
            if (!Bukkit.isOwnedByCurrentRegion(entity) || entity.getBoundingBox().overlaps(volume)) return false;
        }
        return true;
    }

    public static Block waterTarget(Player player) {
        var attribute = player.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
        double reach = attribute == null ? 4.5 : attribute.getValue();
        var eye = player.getEyeLocation();
        reach = loadedRayRange(eye, reach);
        if (reach <= 0) return null;
        var ray = player.getWorld().rayTraceBlocks(eye, eye.getDirection(), reach, FluidCollisionMode.SOURCE_ONLY, true);
        return ray != null && ray.getHitBlock() != null && isFluid(ray.getHitBlock().getType()) ? ray.getHitBlock() : null;
    }

    /** Stop ray traces before an unloaded/foreign region: CraftWorld's native trace may otherwise fetch chunks. */
    public static double loadedRayRange(Location eye, double requested) {
        if (!Double.isFinite(requested) || requested <= 0) return 0;
        double reach = Math.min(requested, 16), safe = 0;
        var direction = eye.getDirection();
        for (double distance = 0; distance <= reach + .249; distance += .25) {
            double step = Math.min(distance, reach);
            Location at = eye.clone().add(direction.clone().multiply(step));
            if (!at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4) || !Bukkit.isOwnedByCurrentRegion(at)) return safe;
            safe = step;
            if (step == reach) break;
        }
        return safe;
    }

    /** Preserve JobSystem's player-placed classification across synthetic placement notifications. */
    public static int jobMark(Block block) {
        var plugin = Bukkit.getPluginManager().getPlugin("JobSystem");
        if (plugin == null) return -1;
        if (!plugin.isEnabled()) throw new IllegalStateException("JobSystem is disabled");
        try {
            Object tracker = plugin.getClass().getMethod("placedBlocks").invoke(plugin);
            return (boolean) tracker.getClass().getMethod("isPlaced", Block.class).invoke(tracker, block) ? 1 : 0;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("JobSystem placed-block API unavailable", error);
        }
    }

    public static void restoreJobMark(Block block, int original) {
        if (original != 0) return; // existing marks are never cleared by BlockPlaceEvent
        try {
            var plugin = Bukkit.getPluginManager().getPlugin("JobSystem");
            if (plugin == null || !plugin.isEnabled()) return;
            Object tracker = plugin.getClass().getMethod("placedBlocks").invoke(plugin);
            tracker.getClass().getMethod("unmark", Block.class).invoke(tracker, block);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            // An optional API upgrade must never stop restoration of already persisted blocks.
            if (NexoAddon.getInstance() != null) NexoAddon.getInstance().getLogger()
                .warning("temporary_blocks: JobSystem mark restore failed; leaving conservative classification: " + error);
        }
    }
}
