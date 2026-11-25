package zone.vao.nexoAddon.utils.placement;

/**
 * Options of one {@link PlacementService#place} call.
 *
 * @param replace         {@code AIR}: only air; {@code REPLACEABLE}: also replaceable blocks (grass, snow layers)
 * @param fluids          allow placing into water/lava
 * @param offhand         the offhand slot also counts as material source (slots 0-35 always do)
 * @param supportCheck    require that the block state survives on its own (torches need a wall); area_plant checks soil itself
 * @param filter          which placed block types are allowed at all
 */
public record PlacementOptions(Replace replace, boolean fluids, boolean offhand, boolean supportCheck, BlockFilter filter) {
    public enum Replace { AIR, REPLACEABLE }

    public static PlacementOptions defaults() {
        return new PlacementOptions(Replace.AIR, false, false, true, BlockFilter.DEFAULT);
    }

    public PlacementOptions withFilter(BlockFilter value) { return new PlacementOptions(replace, fluids, offhand, supportCheck, value); }
}
