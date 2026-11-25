package zone.vao.nexoAddon.utils.placement;

/**
 * Options of one {@link PlacementService#place} call.
 *
 * @param replace         {@code AIR}: only air; {@code REPLACEABLE}: also replaceable blocks (grass, snow layers)
 * @param fluids          allow placing into water/lava
 * @param slots           which inventory slots count as material source (default: storage slots 0-35)
 * @param supportCheck    require that the block state survives on its own (torches need a wall); area_plant checks soil itself
 * @param filter          which placed block types are allowed at all
 */
public record PlacementOptions(Replace replace, boolean fluids, SlotScope slots, boolean supportCheck, BlockFilter filter) {
    public enum Replace { AIR, REPLACEABLE }

    /** Inventory slots a placement may be paid from. */
    public enum SlotScope {
        /** Slots 0-35 (hotbar and storage). */ STORAGE,
        /** Slots 0-35 and the offhand. */ STORAGE_AND_OFFHAND,
        /** Slots 0-8. */ HOTBAR,
        /** Only the offhand. */ OFFHAND
    }

    public static PlacementOptions defaults() {
        return new PlacementOptions(Replace.AIR, false, SlotScope.STORAGE, true, BlockFilter.DEFAULT);
    }

    public PlacementOptions withFilter(BlockFilter value) { return new PlacementOptions(replace, fluids, slots, supportCheck, value); }
}
