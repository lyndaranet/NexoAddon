package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.function.Predicate;

/** One build pattern of the builder wand. Pure planning: reads cells, never changes the world. */
public interface WandMode {
    String id();

    /** Free cells to fill, nearest first, at most {@code ctx.config().maxBlocks()} (surface) or {@code length} (line, row). */
    List<Block> plan(Context ctx);

    /** @param free whether a cell may receive a block (loaded, owned, air/replaceable per config) */
    record Context(Player player, Block clicked, BlockFace face, BuilderWandMechanic config, Predicate<Block> free) {}
}
