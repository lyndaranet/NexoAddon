package zone.vao.nexoAddon.utils.placement;

import org.bukkit.block.BlockState;

import java.util.List;

/** Outcome of a placement: what was set (with the state it replaced) and what was skipped, each with a reason. */
public record PlacementResult(List<PlacedBlock> placed, List<Skipped> skipped) {
    public enum Reason { OUT_OF_WORLD, NOT_LOADED, OCCUPIED, ENTITY_IN_WAY, PROTECTED, BLOCK_DENIED, NO_MATERIAL, UNSUPPORTED, CANCELLED, FAILED }

    public record PlacedBlock(Placement placement, BlockState before) {}
    public record Skipped(Placement placement, Reason reason) {}

    public int placedCount() { return placed.size(); }
    public boolean isEmpty() { return placed.isEmpty(); }

    /** Number of skipped positions with this reason. */
    public long skipped(Reason reason) { return skipped.stream().filter(s -> s.reason() == reason).count(); }
}
