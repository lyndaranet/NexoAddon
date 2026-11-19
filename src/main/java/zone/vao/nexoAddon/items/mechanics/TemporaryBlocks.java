package zone.vao.nexoAddon.items.mechanics;

import com.jeff_media.customblockdata.CustomBlockData;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.mechanics.TemporaryBlockRegistry.Entry;
import zone.vao.nexoAddon.items.mechanics.TemporaryBlockRegistry.Position;
import zone.vao.nexoAddon.utils.EventUtil;
import zone.vao.nexoAddon.utils.PlacementSupport;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** One shared ownership index; the complete authoritative record is persisted in the block's chunk PDC. */
public final class TemporaryBlocks {
    private static volatile TemporaryBlocks instance;
    private static final NamespacedKey RECORD = new NamespacedKey("nexoaddon", "temporary_blocks");
    private final NexoAddon plugin;
    private final TemporaryBlockRegistry registry;
    private final Map<Position, Object> scheduled = new ConcurrentHashMap<>();
    private final Set<BlockPlaceEvent> ownPlacements = ConcurrentHashMap.newKeySet();
    private volatile boolean running = true;
    private final AtomicLong lastWarning = new AtomicLong();

    public TemporaryBlocks(NexoAddon plugin) {
        this.plugin = plugin;
        registry = new TemporaryBlockRegistry(new TemporaryBlockRegistry.Access() {
            public String stored(Position at) { return data(block(at)).get(RECORD, PersistentDataType.STRING); }
            public void store(Entry entry) {
                CustomBlockData data = data(block(entry.position()));
                data.set(RECORD, PersistentDataType.STRING, entry.encode());
                data.setProtected(true); // the library must not erase recovery records on cancelled events
            }
            public void clear(Entry entry) {
                CustomBlockData data = data(block(entry.position()));
                if (entry.encode().equals(data.get(RECORD, PersistentDataType.STRING))) {
                    data.remove(RECORD);
                    data.setProtected(false); // placements only start on positions without our other metadata
                }
            }
            public String current(Position at) { return block(at).getBlockData().getAsString(); }
            public void set(Position at, String value) { block(at).setBlockData(Bukkit.createBlockData(value), false); }
            public boolean vanilla(Position at) { return PlacementSupport.vanilla(block(at)); }
            public void restoreJobMark(Entry entry) { PlacementSupport.restoreJobMark(block(entry.position()), entry.jobMark()); }
        });
        instance = this;
    }

    public static Position position(Block block) {
        return new Position(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
    }
    public static boolean isTemporary(Block block) {
        TemporaryBlocks service = instance;
        if (service == null || !service.running || block == null) return false;
        Position at = position(block);
        if (service.registry.contains(at)) return true; // safe for the existing async prechecks as well
        try {
            if (!PlacementSupport.ownedAndLoaded(block)) return false;
            return service.data(block).has(RECORD);
        }
        catch (RuntimeException | LinkageError error) { service.warn(error); return true; }
    }
    public boolean ownPlacement(BlockPlaceEvent event) { return ownPlacements.contains(event); }
    public boolean confirms(Block block, UUID operation) {
        Entry entry = registry.get(position(block));
        return entry != null && entry.operation().equals(operation) && PlacementSupport.ownedAndLoaded(block)
            && entry.encode().equals(data(block).get(RECORD, PersistentDataType.STRING))
            && entry.expected().equals(block.getBlockData().getAsString()) && PlacementSupport.vanilla(block);
    }
    private CustomBlockData data(Block block) { return new CustomBlockData(block, plugin); }
    private Block block(Position at) {
        World world = Bukkit.getWorld(at.world());
        if (world == null || !world.isChunkLoaded(at.x() >> 4, at.z() >> 4)) throw new IllegalStateException("chunk not loaded");
        Block block = world.getBlockAt(at.x(), at.y(), at.z());
        if (!PlacementSupport.ownedAndLoaded(block)) throw new IllegalStateException("position not owned by this region");
        return block;
    }

    public boolean place(Player player, Block target, Block against, ItemStack item, TemporaryBlocksMechanic mechanic,
                         UUID operation, long expiresAt) {
        if (!running || !PlacementSupport.ownedAndLoaded(target) || isTemporary(target)) return false;
        try {
            if (!PlacementSupport.simpleSource(target) || CustomBlockData.hasCustomBlockData(target, plugin)) return false;
            boolean eligible = mechanic.mode() == TemporaryBlocksMechanic.Mode.PLACE ? target.getType().isAir()
                : mechanic.replacements().contains(target.getType());
            if (!eligible) return false;
            var temporary = mechanic.material().createBlockData();
            String before = target.getBlockData().getAsString(), expected = temporary.getAsString();
            if (before.equals(expected) || !PlacementSupport.mayPlace(player, target, temporary)) return false;
            // CanBuild callbacks may edit the block; capture a snapshot only after exact revalidation.
            if (!before.equals(target.getBlockData().getAsString()) || !PlacementSupport.simpleSource(target)
                || isTemporary(target) || CustomBlockData.hasCustomBlockData(target, plugin)) return false;
            BlockState snapshot = target.getState();
            Entry entry = new Entry(operation, position(target), before, expected, expiresAt, PlacementSupport.jobMark(target));
            boolean success = registry.place(entry, () -> {
                BlockPlaceEvent event = new BlockPlaceEvent(target, snapshot, against, item.clone(), player, true, EquipmentSlot.HAND);
                ownPlacements.add(event);
                try {
                    boolean allowed = EventUtil.callEvent(event) && event.canBuild()
                        && PlacementSupport.mayPlace(player, target, temporary);
                    PlacementSupport.restoreJobMark(target, entry.jobMark());
                    return allowed;
                } finally { ownPlacements.remove(event); }
            });
            Entry active = registry.get(entry.position());
            if (active != null) {
                if (!success) warn(new IllegalStateException("rollback not confirmed at " + entry.position()));
                schedule(active);
            }
            return success;
        } catch (RuntimeException | LinkageError error) { warn(error); return false; }
    }

    public void scan(Chunk chunk) {
        if (!running || !chunk.isLoaded()) return;
        Set<Block> blocks;
        try { blocks = CustomBlockData.getBlocksWithCustomData(plugin, chunk); }
        catch (RuntimeException | LinkageError error) { warn(error); return; }
        for (Block block : blocks) {
            Entry entry = null;
            try {
                if (!PlacementSupport.ownedAndLoaded(block)) continue;
                CustomBlockData data = data(block);
                String value = data.get(RECORD, PersistentDataType.STRING);
                if (value == null) {
                    if (data.has(RECORD)) throw new IllegalArgumentException("record at " + position(block) + " is not a String");
                    continue;
                }
                entry = Entry.decode(value);
                if (!entry.position().equals(position(block))) throw new IllegalArgumentException("record position mismatch");
                // Invalid BlockData remains quarantined rather than being silently discarded.
                Bukkit.createBlockData(entry.original());
                Bukkit.createBlockData(entry.expected());
                registry.recover(entry, System.currentTimeMillis());
            } catch (RuntimeException | LinkageError error) { warn(error); }
            finally {
                if (entry != null) {
                    Entry active = registry.get(entry.position());
                    if (active != null) scheduleRetry(active);
                }
            }
        }
    }

    public void loadedWorld(World world) {
        for (Chunk chunk : world.getLoadedChunks()) {
            Location at = new Location(world, (chunk.getX() << 4) + 8, world.getMinHeight(), (chunk.getZ() << 4) + 8);
            plugin.getFoliaLib().getScheduler().runAtLocationLater(at, task -> {
                if (running && world.isChunkLoaded(chunk.getX(), chunk.getZ())) scan(chunk);
            }, 1L);
        }
    }
    public void unload(Chunk chunk) {
        for (Entry entry : registry.entries()) {
            Position at = entry.position();
            if (at.world().equals(chunk.getWorld().getUID()) && at.x() >> 4 == chunk.getX() && at.z() >> 4 == chunk.getZ()) {
                registry.forget(at);
                scheduled.remove(at);
            }
        }
    }
    public void unloadWorld(UUID world) {
        for (Entry entry : registry.entries()) {
            if (!entry.position().world().equals(world)) continue;
            registry.forget(entry.position());
            scheduled.remove(entry.position());
        }
    }

    private void schedule(Entry entry) {
        Position at = entry.position();
        Object ticket = new Object();
        if (!running || scheduled.putIfAbsent(at, ticket) != null) return;
        World world = Bukkit.getWorld(at.world());
        if (world == null || !world.isChunkLoaded(at.x() >> 4, at.z() >> 4)) { scheduled.remove(at, ticket); return; }
        long ticks = Math.max(1, Math.min(1200, (entry.expiresAt() - System.currentTimeMillis() + 49) / 50));
        try {
            plugin.getFoliaLib().getScheduler().runAtLocationLater(new Location(world, at.x(), at.y(), at.z()), task -> {
                if (!scheduled.remove(at, ticket) || !running || registry.get(at) != entry) return;
                if (!world.isChunkLoaded(at.x() >> 4, at.z() >> 4)) { registry.forget(at); return; }
                try {
                    long now = System.currentTimeMillis();
                    if (!registry.settle(entry, now)) {
                        if (now >= entry.expiresAt()) warn(new IllegalStateException("restore not confirmed at " + at));
                        scheduleRetry(entry);
                    }
                } catch (RuntimeException | LinkageError error) { warn(error); scheduleRetry(entry); }
            }, ticks);
        } catch (RuntimeException | LinkageError error) {
            scheduled.remove(at, ticket); // a rejected task must not block later chunk/startup recovery
            warn(error);
        }
    }
    private void scheduleRetry(Entry entry) {
        // Avoid a one-tick hot loop on a failing setter after expiry.
        if (System.currentTimeMillis() >= entry.expiresAt()) {
            Position at = entry.position();
            World world = Bukkit.getWorld(at.world());
            if (world == null || !world.isChunkLoaded(at.x() >> 4, at.z() >> 4)) return;
            plugin.getFoliaLib().getScheduler().runAtLocationLater(new Location(world, at.x(), at.y(), at.z()),
                task -> { if (running && registry.get(at) == entry) schedule(entry); }, 20L);
        } else schedule(entry);
    }
    public void close() {
        running = false;
        registry.clearIndex();
        scheduled.clear();
        ownPlacements.clear();
        if (instance == this) instance = null;
    }
    public void rollback(UUID operation) {
        for (Entry entry : registry.entries()) {
            if (!entry.operation().equals(operation)) continue;
            try { registry.settle(entry, Long.MAX_VALUE); }
            catch (RuntimeException | LinkageError error) { warn(error); scheduleRetry(entry); }
        }
    }
    private void warn(Throwable error) {
        long now = System.currentTimeMillis(), previous = lastWarning.get();
        if (now - previous < 30000 || !lastWarning.compareAndSet(previous, now)) return;
        plugin.getLogger().warning("temporary_blocks: operation/recovery deferred or refused: " + error);
    }
}
