package zone.vao.nexoAddon.utils.placement;

import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.jetbrains.annotations.Nullable;

/**
 * One planned block: the position, what it costs ({@code cost}: item taken from the inventory) and what is placed
 * ({@code data} for Vanilla blocks; null for a Nexo block, which {@code cost.nexoId()} identifies). A Nexo item may
 * also plant Vanilla data (seeds), and a Vanilla seed item places a crop: cost and result are independent.
 */
public record Placement(Block block, BlockRef cost, @Nullable BlockData data) {
    public Placement {
        if (data == null && !cost.isNexo()) throw new IllegalArgumentException("a placement without BlockData must be a Nexo block");
    }

    /** What ends up in the world, for filter checks. */
    public BlockRef placedRef() { return data == null ? cost : BlockRef.vanilla(data.getMaterial()); }

    /** A Vanilla block whose placed data differs from its inventory item (seeds -> crop). */
    public static Placement of(Block block, BlockRef cost, BlockData data) { return new Placement(block, cost, data); }

    /** A Nexo block, costing its own item. */
    public static Placement nexo(Block block, String id) { return new Placement(block, BlockRef.nexo(id), null); }
}
