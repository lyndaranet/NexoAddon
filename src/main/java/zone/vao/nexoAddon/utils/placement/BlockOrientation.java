package zone.vao.nexoAddon.utils.placement;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.Rotatable;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.entity.Player;

/**
 * BlockData for a block placed "by hand": oriented like normal placing (axis from the clicked face, stairs and
 * half blocks by look direction and click height) and/or randomly rotated within the valid states of the block.
 */
public final class BlockOrientation {
    private static final BlockFace[] ROTATIONS = {BlockFace.NORTH, BlockFace.NORTH_NORTH_EAST, BlockFace.NORTH_EAST, BlockFace.EAST_NORTH_EAST,
        BlockFace.EAST, BlockFace.EAST_SOUTH_EAST, BlockFace.SOUTH_EAST, BlockFace.SOUTH_SOUTH_EAST, BlockFace.SOUTH,
        BlockFace.SOUTH_SOUTH_WEST, BlockFace.SOUTH_WEST, BlockFace.WEST_SOUTH_WEST, BlockFace.WEST, BlockFace.WEST_NORTH_WEST,
        BlockFace.NORTH_WEST, BlockFace.NORTH_NORTH_WEST};

    private BlockOrientation() {}

    /**
     * @param face   clicked face; @param hitY height of the click inside the clicked block (0..1)
     * @param orient apply the "normal placing" orientation; @param random rotate randomly afterwards
     */
    public static BlockData create(Material material, Player player, BlockFace face, double hitY, boolean orient, boolean random, Random rng) {
        BlockData data = material.createBlockData();
        if (orient) player(data, player, face, hitY);
        if (random) random(data, rng);
        return data;
    }

    static void player(BlockData data, Player player, BlockFace face, double hitY) {
        BlockFace look = player.getFacing();
        boolean upperHalf = face == BlockFace.DOWN || (face != BlockFace.UP && hitY > .5);
        if (data instanceof Orientable orientable) {
            Axis axis = face.getModX() != 0 ? Axis.X : face.getModY() != 0 ? Axis.Y : Axis.Z;
            if (orientable.getAxes().contains(axis)) orientable.setAxis(axis);
        }
        if (data instanceof Rotatable rotatable) rotatable.setRotation(look.getOppositeFace());
        if (data instanceof Directional directional) {
            Set<BlockFace> faces = directional.getFaces();
            if (data instanceof Stairs && faces.contains(look)) directional.setFacing(look);
            else if (faces.contains(BlockFace.UP) && faces.contains(BlockFace.DOWN) && faces.contains(face)) directional.setFacing(face);
            else if (faces.contains(look.getOppositeFace())) directional.setFacing(look.getOppositeFace());
        }
        if (data instanceof Bisected bisected && !(data instanceof Door)) bisected.setHalf(upperHalf ? Bisected.Half.TOP : Bisected.Half.BOTTOM);
        if (data instanceof Slab slab) slab.setType(upperHalf ? Slab.Type.TOP : Slab.Type.BOTTOM);
    }

    static void random(BlockData data, Random rng) {
        if (data instanceof Directional directional) {
            List<BlockFace> horizontal = new ArrayList<>(directional.getFaces().stream().filter(f -> f.getModY() == 0).toList());
            List<BlockFace> choices = horizontal.isEmpty() ? new ArrayList<>(directional.getFaces()) : horizontal;
            if (!choices.isEmpty()) directional.setFacing(choices.get(rng.nextInt(choices.size())));
        }
        if (data instanceof Orientable orientable) {
            List<Axis> axes = new ArrayList<>(orientable.getAxes());
            if (!axes.isEmpty()) orientable.setAxis(axes.get(rng.nextInt(axes.size())));
        }
        if (data instanceof Rotatable rotatable) rotatable.setRotation(ROTATIONS[rng.nextInt(ROTATIONS.length)]);
    }
}
