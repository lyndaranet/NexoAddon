package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.event.world.StructureGrowEvent;

import java.util.List;
import java.util.function.Predicate;

/** Resource blocks remain immovable and unbreakable for their whole lifetime. No fake break rewards. */
public final class TemporaryBlocksGuard implements Listener {
    private final TemporaryBlocks service;
    private final Predicate<Block> temporary;
    public TemporaryBlocksGuard(TemporaryBlocks service) { this(service, TemporaryBlocks::isTemporary); }
    TemporaryBlocksGuard(TemporaryBlocks service, Predicate<Block> temporary) { this.service = service; this.temporary = temporary; }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent event) {
        if (!temporary.test(event.getBlock())) return;
        event.setCancelled(true);
        event.setDropItems(false);
        event.setExpToDrop(0);
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBreakFinal(BlockBreakEvent event) { onBreak(event); }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(BlockDamageEvent event) { if (temporary.test(event.getBlock())) event.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrops(BlockDropItemEvent event) {
        if (!temporary.test(event.getBlock())) return;
        event.setCancelled(true);
        event.getItems().forEach(org.bukkit.entity.Item::remove);
        event.getItems().clear();
    }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent event) {
        if (!service.ownPlacement(event) && temporary.test(event.getBlockPlaced())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getClickedBlock() != null && temporary.test(event.getClickedBlock())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        if (temporary.test(event.getBlock()) || temporary.test(event.getBlockClicked())
            || temporary.test(event.getBlockClicked().getRelative(event.getBlockFace()))) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onBucketFill(PlayerBucketFillEvent event) {
        if (temporary.test(event.getBlock()) || temporary.test(event.getBlockClicked())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDispense(BlockDispenseEvent event) {
        if (event.getBlock().getBlockData() instanceof org.bukkit.block.data.Directional data
            && temporary.test(event.getBlock().getRelative(data.getFacing()))) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onEntityChange(EntityChangeBlockEvent event) { if (temporary.test(event.getBlock())) event.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onFade(BlockFadeEvent event) { if (temporary.test(event.getBlock())) event.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onForm(BlockFormEvent event) { if (temporary.test(event.getBlock())) event.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onSpread(BlockSpreadEvent event) {
        if (temporary.test(event.getBlock()) || temporary.test(event.getSource())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onFlow(BlockFromToEvent event) {
        if (temporary.test(event.getBlock()) || temporary.test(event.getToBlock())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPhysics(BlockPhysicsEvent event) {
        if (temporary.test(event.getBlock())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onBurn(BlockBurnEvent event) { if (temporary.test(event.getBlock())) event.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onIgnite(BlockIgniteEvent event) { if (temporary.test(event.getBlock())) event.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onGrow(BlockGrowEvent event) { if (temporary.test(event.getBlock())) event.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onLeaves(LeavesDecayEvent event) { if (temporary.test(event.getBlock())) event.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onExtend(BlockPistonExtendEvent event) {
        if (pistonTouches(event.getBlock(), event.getBlocks(), event.getDirection())) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onRetract(BlockPistonRetractEvent event) {
        // Check both candidate directions as Bukkit/server piston direction conventions differ by action.
        if (pistonTouches(event.getBlock(), event.getBlocks(), event.getDirection())
            || pistonTouches(event.getBlock(), event.getBlocks(), event.getDirection().getOppositeFace())) event.setCancelled(true);
    }
    private boolean pistonTouches(Block piston, List<Block> blocks, org.bukkit.block.BlockFace direction) {
        if (temporary.test(piston) || temporary.test(piston.getRelative(direction))) return true;
        return blocks.stream().anyMatch(block -> temporary.test(block) || temporary.test(block.getRelative(direction)));
    }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onExplosion(EntityExplodeEvent event) { event.blockList().removeIf(temporary); }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onBlockExplosion(BlockExplodeEvent event) { event.blockList().removeIf(temporary); }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onExplosionFinal(EntityExplodeEvent event) { onExplosion(event); }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockExplosionFinal(BlockExplodeEvent event) { onBlockExplosion(event); }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onTree(StructureGrowEvent event) { event.getBlocks().removeIf(state -> temporary.test(state.getBlock())); }
    @EventHandler(priority = EventPriority.LOWEST)
    public void onFertilize(BlockFertilizeEvent event) { event.getBlocks().removeIf(state -> temporary.test(state.getBlock())); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChunkLoad(ChunkLoadEvent event) { service.scan(event.getChunk()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChunkUnload(ChunkUnloadEvent event) { service.unload(event.getChunk()); }
    @EventHandler public void onWorldLoad(WorldLoadEvent event) { service.loadedWorld(event.getWorld()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWorldUnload(WorldUnloadEvent event) { service.unloadWorld(event.getWorld().getUID()); }
}
