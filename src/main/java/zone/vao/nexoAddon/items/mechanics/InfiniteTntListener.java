package zone.vao.nexoAddon.items.mechanics;

import java.util.function.Predicate;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.items.mechanics.InfiniteMechanic.Application;
import zone.vao.nexoAddon.items.mechanics.InfiniteSupport.Resolved;

/**
 * Markiert unendlich platzierte TNT-Blöcke und verhindert, dass sie als handelbares TNT zurückgewonnen werden:
 * Abbau ist gesperrt, Kolben bewegen markierte Blöcke nicht. Vanilla-Zündung und Explosionen bleiben unverändert.
 * Herkunft wird nie während eines abbrechbaren Entfernungsereignisses gelöscht. Veraltete Positionen werden
 * beim nächsten Platzieren bereinigt; damit kann auch ein später Abbruch die Herkunft nicht verlieren.
 */
public final class InfiniteTntListener implements Listener {
    private final java.util.function.Function<ItemStack, Resolved> resolve;
    private final Predicate<Block> marked;

    public InfiniteTntListener() { this(item -> InfiniteSupport.shared().resolve(item, Application.PLACEABLE)); }
    InfiniteTntListener(java.util.function.Function<ItemStack, Resolved> resolve) {
        this.resolve = resolve; this.marked = InfiniteTntOrigins::marked;
    }
    private static boolean tnt(Block block) { return block.getType() == Material.TNT; }

    // ---------------------------------------------------------- Platzierung

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void gatePlace(BlockPlaceEvent event) {
        if (!tnt(event.getBlockPlaced()) || resolve.apply(event.getItemInHand()) == null) return;
        if (!InfiniteTntOrigins.hasCapacity(event.getBlockPlaced())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void markPlace(BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        if (!tnt(block) || !event.canBuild()) return;
        if (resolve.apply(event.getItemInHand()) != null) {
            if (!InfiniteTntOrigins.mark(block)) event.setCancelled(true); // fail closed even after a reentrant placement
        } else InfiniteTntOrigins.unmark(block); // ordinary TNT replaces any stale marker
    }

    // ------------------------------------------------------ Rückgewinn verhindern

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (!tnt(block) || !marked.test(block)) return;
        event.setCancelled(true); // also prevents addon mining/reward paths from recovering TNT
        event.setDropItems(false);
        event.setExpToDrop(0);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void afterBreak(BlockBreakEvent event) {
        onBreak(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrops(BlockDropItemEvent event) {
        Block block = event.getBlock();
        if (event.getBlockState().getType() != Material.TNT || !marked.test(block)) return; // live block can already be AIR
        event.getItems().removeIf(item -> { boolean tntItem = item.getItemStack().getType() == Material.TNT; if (tntItem) item.remove(); return tntItem; });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onExtend(BlockPistonExtendEvent event) { if (event.getBlocks().stream().anyMatch(this::isMarked)) event.setCancelled(true); }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onRetract(BlockPistonRetractEvent event) { if (event.getBlocks().stream().anyMatch(this::isMarked)) event.setCancelled(true); }
    private boolean isMarked(Block block) { return tnt(block) && marked.test(block); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityChange(org.bukkit.event.entity.EntityChangeBlockEvent event) {
        if (isMarked(event.getBlock())) event.setCancelled(true); // e.g. a mob pickup, never native TNT priming
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDestroy(com.destroystokyo.paper.event.block.BlockDestroyEvent event) {
        if (isMarked(event.getBlock())) { event.setCancelled(true); event.setWillDrop(false); event.setExpToDrop(0); }
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockBreakBlock(io.papermc.paper.event.block.BlockBreakBlockEvent event) {
        if (marked.test(event.getBlock())) event.getDrops().removeIf(item -> item.getType() == Material.TNT);
    }
}
