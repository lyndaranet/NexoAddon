package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.FallingBlock;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPistonEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import zone.vao.nexoAddon.NexoAddon;

/**
 * Merkt sich von Spielern platzierte Blöcke als Bitfeld je Chunk-Sektion im Chunk-PDC (höchstens 512 Byte je
 * Sektion, ohne Zustand im Speicher). Kolben und fallende Blöcke nehmen die Markierung mit, natürliches Wachstum
 * entfernt sie. Andere Entfernungen (Explosion, WorldEdit) lassen sie stehen: das kostet höchstens einen Bonus.
 */
public final class PlacedBlockTracker implements Listener {

    private static final NamespacedKey FALLING = new NamespacedKey("nexoaddon", "placed_falling");

    private final BiConsumer<Block, Runnable> nextTick;
    /** Nur diese Typen werden beim Platzieren gemerkt; leer = untätig. */
    private volatile Set<Material> tracked = Set.of();

    public PlacedBlockTracker() {
        this((block, task) -> NexoAddon.getInstance().getFoliaLib().getScheduler()
            .runAtLocationLater(block.getLocation(), task, 1L));
    }

    PlacedBlockTracker(final BiConsumer<Block, Runnable> nextTick) {
        this.nextTick = nextTick;
    }

    void track(final Set<Material> types) {
        tracked = Set.copyOf(types);
    }

    boolean isPlaced(final Block block) {
        final long[] bits = block.getChunk().getPersistentDataContainer().get(key(block), PersistentDataType.LONG_ARRAY);
        return bits != null && (bits[index(block) >> 6] & 1L << index(block)) != 0;
    }

    private void set(final Block block, final boolean placed) {
        final PersistentDataContainer pdc = block.getChunk().getPersistentDataContainer();
        final NamespacedKey key = key(block);
        long[] bits = pdc.get(key, PersistentDataType.LONG_ARRAY);
        if (bits == null) {
            if (!placed) {
                return;
            }
            bits = new long[64];
        }
        final int index = index(block);
        if (placed) {
            bits[index >> 6] |= 1L << index;
        } else {
            bits[index >> 6] &= ~(1L << index);
            boolean empty = true;
            for (final long word : bits) {
                empty &= word == 0;
            }
            if (empty) {
                pdc.remove(key);
                return;
            }
        }
        pdc.set(key, PersistentDataType.LONG_ARRAY, bits);
    }

    private static NamespacedKey key(final Block block) {
        return new NamespacedKey("nexoaddon", "placed_" + (block.getY() >> 4));
    }

    private static int index(final Block block) {
        return (block.getY() & 15) << 8 | (block.getZ() & 15) << 4 | block.getX() & 15;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(final BlockPlaceEvent event) {
        if (tracked.isEmpty() || !event.canBuild()) {
            return;
        }
        if (event instanceof BlockMultiPlaceEvent multi) {
            multi.getReplacedBlockStates().forEach(state -> placed(state.getBlock()));
        } else {
            placed(event.getBlockPlaced());
        }
    }

    private void placed(final Block block) {
        if (tracked.contains(block.getType())) {
            set(block, true);
        }
    }

    /** Erst im nächsten Tick: das folgende {@code BlockDropItemEvent} muss die Markierung noch sehen. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(final BlockBreakEvent event) {
        final Block block = event.getBlock();
        if (tracked.isEmpty() || event instanceof HarvestContext.BreakAttempt || !isPlaced(block)) {
            return;
        }
        final Material type = block.getType();
        nextTick.accept(block, () -> {
            if (block.getType() != type) {
                set(block, false);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExtend(final BlockPistonExtendEvent event) {
        move(event, event.getBlocks(), false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRetract(final BlockPistonRetractEvent event) {
        move(event, event.getBlocks(), true);
    }

    private void move(final BlockPistonEvent event, final List<Block> blocks, final boolean retract) {
        if (tracked.isEmpty() || blocks.isEmpty()) {
            return;
        }
        final BlockFace facing = ((Directional) event.getBlock().getBlockData()).getFacing();
        final BlockFace direction = retract ? facing.getOppositeFace() : facing;
        final List<Block> marked = new ArrayList<>();
        for (final Block block : blocks) {
            if (isPlaced(block)) {
                marked.add(block);
            }
        }
        // Erst alle lösen, dann setzen: in einer Reihe ist das Ziel des einen die Quelle des nächsten.
        marked.forEach(block -> set(block, false));
        marked.forEach(block -> set(block.getRelative(direction), true));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFallingBlock(final EntityChangeBlockEvent event) {
        if (tracked.isEmpty() || !(event.getEntity() instanceof FallingBlock falling)) {
            return;
        }
        final Block block = event.getBlock();
        if (falling.getPersistentDataContainer().has(FALLING) && !InfiniteMechanic.isAir(event.getTo())) {
            set(block, true);
        } else if (isPlaced(block)) {
            falling.getPersistentDataContainer().set(FALLING, PersistentDataType.BOOLEAN, true);
            set(block, false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGrow(final BlockGrowEvent event) {
        if (!tracked.isEmpty()) {
            grown(event.getBlock(), event.getNewState().getBlockData());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFertilize(final BlockFertilizeEvent event) {
        if (!tracked.isEmpty()) {
            event.getBlocks().forEach(state -> grown(state.getBlock(), state.getBlockData()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onStructure(final StructureGrowEvent event) {
        if (!tracked.isEmpty()) {
            for (final BlockState state : event.getBlocks()) {
                set(state.getBlock(), false);
            }
        }
    }

    /** Eine selbst gesäte Pflanze zählt erst ausgewachsen als natürlich, sonst wäre Säen und Abbauen ein Farm-Trick. */
    private void grown(final Block block, final BlockData data) {
        if (!(data instanceof Ageable ageable) || ageable.getAge() >= ageable.getMaximumAge()) {
            set(block, false);
        }
    }
}
