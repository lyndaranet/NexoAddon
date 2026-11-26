package zone.vao.nexoAddon.utils.placement;

import com.nexomc.nexo.api.NexoBlocks;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.Wall;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vehicle;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;
import org.jspecify.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.mechanics.TemporaryBlocks;
import zone.vao.nexoAddon.utils.BlockStateAccess;
import zone.vao.nexoAddon.utils.PlacementSupport;
import zone.vao.nexoAddon.utils.placement.PlacementOptions.Replace;
import zone.vao.nexoAddon.utils.placement.PlacementResult.PlacedBlock;
import zone.vao.nexoAddon.utils.placement.PlacementResult.Reason;
import zone.vao.nexoAddon.utils.placement.PlacementResult.Skipped;

/**
 * Shared "place blocks from the player's inventory" service of builder_wand, random_place and area_plant.
 *
 * <p>Steps: validate every position on its own (world bounds, loaded chunk owned by this region, free or replaceable,
 * no entity in the way, protection/build rights, filter) -> limit to the material the player has -> fire the
 * cancellable {@link AddonMultiPlaceEvent} -> validate the remaining list again -> place one block at a time:
 * check, set, verify, <em>then</em> debit one item. A block that cannot be verified is reverted and costs nothing,
 * so the service prefers fewer blocks over material paid without a block. Creative players are never charged.
 * Every placement is logged to CoreProtect (reflection, silent without the plugin). Chunks are never loaded.
 */
public final class PlacementService {
    private PlacementService() {}

    private static final int FIRST_SLOT = 0, HOTBAR_LAST = 8, LAST_SLOT = 35, OFFHAND_SLOT = 40;

    /** Whether the cell may receive a block at all (loaded, owned, free). Cheap; used by planners and previews. */
    public static boolean isFree(Block block, PlacementOptions options) {
        var w = block.getWorld();
        if (block.getY() < w.getMinHeight() || block.getY() >= w.getMaxHeight()) return false;
        if (!w.isChunkLoaded(block.getX() >> 4, block.getZ() >> 4) || !PlacementSupport.ownedAndLoaded(block)) return false;
        Material type = block.getType();
        if (type.isAir()) return true;
        if (PlacementSupport.isFluid(type)) return options.fluids();
        if (!PlacementSupport.vanilla(block) || TemporaryBlocks.isTemporary(block)) return false;
        return options.replace() == Replace.REPLACEABLE && block.isReplaceable();
    }


    public static PlacementResult place(Player player, String tool, List<Placement> planned, PlacementOptions options) {
        List<Skipped> skipped = new ArrayList<>();
        if (player.getGameMode() == GameMode.SPECTATOR) {
            planned.forEach(p -> skipped.add(new Skipped(p, Reason.PROTECTED)));
            return new PlacementResult(List.of(), skipped);
        }
        boolean creative = player.getGameMode() == GameMode.CREATIVE;
        List<Placement> valid = new ArrayList<>();
        Set<Block> seen = new HashSet<>();
        for (Placement placement : planned) {
            if (!seen.add(placement.block())) continue;
            Reason reason = check(player, placement, options);
            if (reason != null) skipped.add(new Skipped(placement, reason)); else valid.add(placement);
        }
        if (!creative) valid = limitToMaterial(player, valid, options, skipped);
        if (valid.isEmpty()) return new PlacementResult(List.of(), skipped);

        AddonMultiPlaceEvent event = new AddonMultiPlaceEvent(player, tool, new ArrayList<>(valid));
        if (!event.callEvent()) {
            valid.forEach(p -> skipped.add(new Skipped(p, Reason.CANCELLED)));
            return new PlacementResult(List.of(), skipped);
        }
        Set<Placement> kept = Collections.newSetFromMap(new IdentityHashMap<>());
        kept.addAll(event.getPlacements());

        List<PlacedBlock> placed = new ArrayList<>();
        for (Placement placement : valid) {
            if (!kept.contains(placement)) { skipped.add(new Skipped(placement, Reason.CANCELLED)); continue; }
            if (!player.isOnline() || player.isDead()) { skipped.add(new Skipped(placement, Reason.FAILED)); continue; }
            Reason reason = check(player, placement, options);
            if (reason == null && options.supportCheck() && placement.data() != null && !placement.data().isSupported(placement.block())) reason = Reason.UNSUPPORTED;
            if (reason != null) { skipped.add(new Skipped(placement, reason)); continue; }
            int slot = creative ? -1 : findSlot(player.getInventory(), placement.cost(), options.slots());
            if (!creative && slot < 0) { skipped.add(new Skipped(placement, Reason.NO_MATERIAL)); continue; }
            BlockState before = placement.block().getState();
            if (!set(placement)) { restore(before); skipped.add(new Skipped(placement, Reason.FAILED)); continue; }
            if (!creative && !debit(player.getInventory(), slot, placement.cost())) {
                restore(before); // never keep a block the player did not pay for
                skipped.add(new Skipped(placement, Reason.FAILED));
                break;
            }
            placed.add(new PlacedBlock(placement, before, placement.block().getBlockData()));
            CoreProtectLog.placed(player, placement);
            JobMark.mark(placement.block());
        }
        // Snapshot after the batch: later placements may still have changed connections of earlier ones.
        placed.replaceAll(p -> new PlacedBlock(p.placement(), p.before(), p.placement().block().getBlockData()));
        return new PlacementResult(placed, skipped);
    }

    /**
     * Reverts earlier placements: only blocks that still hold exactly what was placed, only where the player may
     * modify, previous state restored. Returns the items to hand back (the caller gives them to the player).
     */
    public static List<ItemStack> undo(Player player, List<PlacedBlock> blocks) {
        List<ItemStack> refund = new ArrayList<>();
        for (int i = blocks.size() - 1; i >= 0; i--) {
            PlacedBlock placed = blocks.get(i);
            Block block = placed.placement().block();
            if (!PlacementSupport.ownedAndLoaded(block) || !unchanged(placed) || !BlockStateAccess.mayModify(player, List.of(block))) continue;
            BlockData removedData = block.getBlockData();
            boolean nexo = placed.placement().data() == null;
            if (nexo) { if (!NexoBlocks.remove(block.getLocation())) continue; }
            else block.setBlockData(Material.AIR.createBlockData(), false);
            if (!placed.before().getType().isAir()) restore(placed.before());
            CoreProtectLog.removed(player, block, removedData);
            if (player.getGameMode() != GameMode.CREATIVE) refund.add(placed.placement().cost().toItem());
        }
        return refund;
    }

    // ------------------------------------------------------------------ checks

    private static @Nullable Reason check(Player player, Placement placement, PlacementOptions options) {
        Block block = placement.block();
        var world = block.getWorld();
        if (world != player.getWorld() || block.getY() < world.getMinHeight() || block.getY() >= world.getMaxHeight()
            || !world.getWorldBorder().isInside(block.getLocation())) return Reason.OUT_OF_WORLD;
        if (!world.isChunkLoaded(block.getX() >> 4, block.getZ() >> 4) || !PlacementSupport.ownedAndLoaded(block)) return Reason.NOT_LOADED;
        if (!options.filter().accepts(placement.placedRef())) return Reason.BLOCK_DENIED;
        if (!isFree(block, options)) return Reason.OCCUPIED;
        BlockData data = placement.data() != null ? placement.data() : NexoBlocks.blockData(placement.cost().nexoId());
        if (data != null && entityInWay(player, block, data)) return Reason.ENTITY_IN_WAY;
        if (!BlockStateAccess.mayModify(player, List.of(block))) return Reason.PROTECTED;
        if (data != null) {
            var event = new org.bukkit.event.block.BlockCanBuildEvent(block, player, data.clone(), true, org.bukkit.inventory.EquipmentSlot.HAND);
            Bukkit.getPluginManager().callEvent(event);
            if (!event.isBuildable()) return Reason.PROTECTED;
        }
        return null;
    }

    private static boolean entityInWay(Player player, Block block, BlockData data) {
        try {
            if (data.getCollisionShape(block.getLocation()).getBoundingBoxes().isEmpty()) return false;
        } catch (RuntimeException error) {
            return true;
        }
        BoundingBox cell = new BoundingBox(block.getX(), block.getY(), block.getZ(), block.getX() + 1, block.getY() + 1, block.getZ() + 1);
        for (Entity entity : block.getWorld().getNearbyEntities(cell, e -> blocksPlacement(e))) {
            if (!Bukkit.isOwnedByCurrentRegion(entity)) return true;
            if (entity.getBoundingBox().overlaps(cell)) return true;
        }
        return false;
    }

    private static boolean blocksPlacement(Entity entity) {
        if (entity instanceof Player player) return player.getGameMode() != GameMode.SPECTATOR;
        return entity instanceof LivingEntity || entity instanceof Hanging || entity instanceof Vehicle;
    }

    // ------------------------------------------------------------------ material

    private static List<Placement> limitToMaterial(Player player, List<Placement> valid, PlacementOptions options, List<Skipped> skipped) {
        Map<BlockRef, Integer> available = new HashMap<>();
        List<Placement> result = new ArrayList<>();
        for (Placement placement : valid) {
            BlockRef cost = placement.cost();
            int left = available.computeIfAbsent(cost, ref -> count(player.getInventory(), ref, options.slots()));
            if (left <= 0) { skipped.add(new Skipped(placement, Reason.NO_MATERIAL)); continue; }
            available.put(cost, left - 1);
            result.add(placement);
        }
        return result;
    }

    public static int count(PlayerInventory inventory, BlockRef ref, PlacementOptions.SlotScope scope) {
        int total = 0;
        for (int slot : slots(scope)) {
            ItemStack stack = inventory.getItem(slot);
            if (ref.matches(stack)) total += stack.getAmount();
        }
        return total;
    }

    private static int findSlot(PlayerInventory inventory, BlockRef ref, PlacementOptions.SlotScope scope) {
        for (int slot : slots(scope)) if (ref.matches(inventory.getItem(slot))) return slot;
        return -1;
    }

    private static boolean debit(PlayerInventory inventory, int slot, BlockRef ref) {
        ItemStack stack = inventory.getItem(slot);
        if (!ref.matches(stack)) return false;
        if (stack.getAmount() <= 1) inventory.setItem(slot, null);
        else { stack.setAmount(stack.getAmount() - 1); inventory.setItem(slot, stack); }
        return true;
    }

    private static int[] slots(PlacementOptions.SlotScope scope) {
        return switch (scope) {
            case OFFHAND -> new int[]{OFFHAND_SLOT};
            case HOTBAR -> java.util.stream.IntStream.rangeClosed(0, HOTBAR_LAST).toArray();
            case STORAGE -> java.util.stream.IntStream.rangeClosed(FIRST_SLOT, LAST_SLOT).toArray();
            case STORAGE_AND_OFFHAND -> java.util.stream.IntStream.concat(java.util.stream.IntStream.rangeClosed(FIRST_SLOT, LAST_SLOT),
                java.util.stream.IntStream.of(OFFHAND_SLOT)).toArray();
        };
    }

    // ------------------------------------------------------------------ world changes

    private static boolean set(Placement placement) {
        Block block = placement.block();
        if (placement.data() == null) {
            NexoBlocks.place(placement.cost().nexoId(), block.getLocation());
            return NexoBlocks.isCustomBlock(block);
        }
        BlockData data = placement.data().clone();
        if (data instanceof Waterlogged water && water.isWaterlogged() && !PlacementSupport.isFluid(block.getType())) water.setWaterlogged(false);
        // Shape-dependent blocks (fences, panes, walls, stairs, and neighbours of them) update their connections;
        // everything else is set without physics so a placement never starts a chain reaction.
        block.setBlockData(data, needsShapeUpdate(block, data));
        return block.getBlockData().getMaterial() == data.getMaterial();
    }

    private static boolean needsShapeUpdate(Block block, BlockData data) {
        if (shaped(data)) return true;
        for (var face : SIX) {
            Block next = block.getRelative(face);
            if (next.getWorld().isChunkLoaded(next.getX() >> 4, next.getZ() >> 4) && shaped(next.getBlockData())) return true;
        }
        return false;
    }

    private static final org.bukkit.block.BlockFace[] SIX = {org.bukkit.block.BlockFace.UP, org.bukkit.block.BlockFace.DOWN,
        org.bukkit.block.BlockFace.NORTH, org.bukkit.block.BlockFace.SOUTH, org.bukkit.block.BlockFace.EAST, org.bukkit.block.BlockFace.WEST};

    private static boolean shaped(BlockData data) { return data instanceof MultipleFacing || data instanceof Wall || data instanceof Stairs; }

    private static void restore(BlockState before) {
        before.update(true, false);
    }

    /**
     * Whether the block still is what was placed. The block data must match, so a slab completed to a double slab is
     * kept; only blocks whose data changes on its own (connections, stair shape, leaf distance) compare the type.
     */
    private static boolean unchanged(PlacedBlock placed) {
        Placement placement = placed.placement();
        Block block = placement.block();
        if (placement.data() == null) {
            var mechanic = NexoBlocks.customBlockMechanic(block);
            return mechanic != null && placement.cost().nexoId().equals(mechanic.getItemID());
        }
        BlockData now = block.getBlockData();
        if (shaped(placed.after()) || placed.after() instanceof Leaves) return now.getMaterial() == placed.after().getMaterial();
        return now.equals(placed.after());
    }

    // ------------------------------------------------------------------ optional integrations

    /** CoreProtect through its public API by reflection; no compile dependency, silent without the plugin. */
    static final class CoreProtectLog {
        private static boolean failed;

        static void placed(Player player, Placement placement) {
            Block block = placement.block();
            BlockData data = block.getBlockData();
            call("logPlacement", player, block.getLocation(), block.getType(), data);
        }

        static void removed(Player player, Block block, BlockData data) {
            call("logRemoval", player, block.getLocation(), data.getMaterial(), data);
        }

        private static void call(String method, Player player, Location at, Material type, BlockData data) {
            if (failed) return;
            Plugin plugin = Bukkit.getPluginManager().getPlugin("CoreProtect");
            if (plugin == null || !plugin.isEnabled()) return;
            try {
                Object api = plugin.getClass().getMethod("getAPI").invoke(plugin);
                Method m = api.getClass().getMethod(method, String.class, Location.class, Material.class, BlockData.class);
                m.invoke(api, player.getName(), at, type, data);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                failed = true; // one warning, then quiet: logging must never break building
                if (NexoAddon.getInstance() != null) NexoAddon.getInstance().getLogger().warning("CoreProtect logging unavailable, disabled for this run: " + error);
            }
        }
    }

    /** Marks placed blocks for the JobSystem's player-placed tracker if it has such an API; ignored otherwise. */
    static final class JobMark {
        static void mark(Block block) {
            try {
                Plugin plugin = Bukkit.getPluginManager().getPlugin("JobSystem");
                if (plugin == null || !plugin.isEnabled()) return;
                Object tracker = plugin.getClass().getMethod("placedBlocks").invoke(plugin);
                tracker.getClass().getMethod("mark", Block.class).invoke(tracker, block);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                // optional API
            }
        }
    }
}
