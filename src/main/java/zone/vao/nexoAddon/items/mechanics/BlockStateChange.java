package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Door;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.utils.PlacementSupport;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Small compare/write/confirm transaction, including both vertical door halves. No physics or drops. */
final class BlockStateChange {
    private record Edit(Block block, BlockState snapshot, BlockData before, BlockData after) {}
    private final List<Edit> edits;

    private BlockStateChange(List<Edit> edits) { this.edits = List.copyOf(edits); }

    static boolean vanilla(Block block) {
        return !TemporaryBlocks.isTemporary(block) && PlacementSupport.vanilla(block);
    }

    static BlockStateChange plan(Block block, BlockStateMechanic mechanic, Predicate<Block> vanilla) {
        if (block == null || !mechanic.materials().contains(block.getType()) || !vanilla.test(block)) return null;
        BlockData original = block.getBlockData();
        List<Block> blocks = List.of(block);
        if (original instanceof Door door) {
            int offset = door.getHalf() == Bisected.Half.BOTTOM ? 1 : -1;
            int otherY = block.getY() + offset;
            if (otherY < block.getWorld().getMinHeight() || otherY >= block.getWorld().getMaxHeight()) return null;
            Block other = block.getRelative(offset > 0 ? BlockFace.UP : BlockFace.DOWN);
            if (other.getType() != block.getType() || !vanilla.test(other)
                || !(other.getBlockData() instanceof Door partner) || partner.getHalf() == door.getHalf()) return null;
            Door normalized = (Door) partner.clone();
            normalized.setHalf(door.getHalf());
            if (!BlockStateMechanic.same(original, normalized)) return null; // incomplete/inconsistent door
            blocks = offset > 0 ? List.of(block, other) : List.of(other, block);
        }
        List<Edit> edits = new ArrayList<>();
        for (Block target : blocks) {
            BlockState snapshot = target.getState();
            BlockData before = snapshot.getBlockData().clone();
            BlockData after = mechanic.operation().next(before);
            if (after == null) return null;
            edits.add(new Edit(target, snapshot, before, after));
        }
        return new BlockStateChange(edits);
    }

    List<Block> blocks() { return edits.stream().map(Edit::block).toList(); }

    boolean unchanged(Predicate<Block> vanilla) {
        return edits.stream().allMatch(edit -> vanilla.test(edit.block())
            && BlockStateMechanic.same(edit.before(), edit.block().getBlockData()));
    }

    boolean commit(Predicate<Block> vanilla) {
        if (!unchanged(vanilla)) return false;
        try {
            for (Edit edit : edits) edit.block().setBlockData(edit.after().clone(), false);
            if (edits.stream().allMatch(edit -> vanilla.test(edit.block())
                && BlockStateMechanic.same(edit.after(), edit.block().getBlockData()))) return true;
        } catch (RuntimeException | LinkageError error) {
            warn("state change failed: " + error);
        }
        restore(vanilla);
        return false;
    }

    /** Restore only data still owned by this transaction, never a foreign replacement/custom block. */
    void restore(Predicate<Block> vanilla) {
        for (Edit edit : edits) {
            try {
                BlockData current = edit.block().getBlockData();
                if (BlockStateMechanic.same(edit.before(), current)) continue;
                if (!vanilla.test(edit.block()) || !BlockStateMechanic.same(edit.after(), current)) {
                    warn("cannot restore foreign state at " + edit.block().getLocation());
                    continue;
                }
                if (!edit.snapshot().update(false, false)
                    || !BlockStateMechanic.same(edit.before(), edit.block().getBlockData())) {
                    warn("FAILED to restore " + edit.block().getLocation());
                }
            } catch (RuntimeException | LinkageError error) {
                warn("restoration failed: " + error);
            }
        }
    }

    private static void warn(String text) {
        if (NexoAddon.getInstance() != null) NexoAddon.getInstance().getLogger().warning("block_state: " + text);
    }
}
