package zone.vao.nexoAddon.items.mechanics;

import zone.vao.nexoAddon.utils.Messages;
import com.nexomc.nexo.api.NexoItems;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.utils.PlacementSupport;

import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** A bounded synchronous activation after the final interaction boundary; expiry never depends on the item. */
public final class TemporaryBlocksListener implements Listener {
    interface Access {
        String id(ItemStack item);
        TemporaryBlocksMechanic mechanic(String id);
        Object identity(ItemStack item);
        void later(Player player, Runnable action);
        boolean owns(Block block);
        Block waterTarget(Player player);
        boolean place(Player player, Block block, Block against, ItemStack held, TemporaryBlocksMechanic mechanic,
                      UUID operation, long expiresAt);
        void rollback(UUID operation);
        boolean confirms(Block block, UUID operation);
        int tick();
        long now();
        default void message(Player player, String key, Object... args) { Messages.send(player, "temporary_blocks." + key, args); }
    }
    private record Key(UUID player, String id) {}
    private record Pending(PlayerInteractEvent event, String id, TemporaryBlocksMechanic mechanic, ItemStack original,
                           Object identity, int slot, Block origin, Block against, BlockFace facing) {}
    private final Access access;
    private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> ticks = new ConcurrentHashMap<>();
    private final Map<Key, Long> cooldowns = new ConcurrentHashMap<>();

    public TemporaryBlocksListener(NexoAddon plugin, TemporaryBlocks blocks) {
        this(new Access() {
            public String id(ItemStack item) { return NexoItems.idFromItem(item); }
            public TemporaryBlocksMechanic mechanic(String id) {
                var config = plugin.getMechanics().get(id);
                return config == null ? null : config.getTemporaryBlocksMechanic();
            }
            public Object identity(ItemStack item) { return CraftItemStack.unwrap(item); }
            public void later(Player player, Runnable action) { plugin.getFoliaLib().getScheduler().runAtEntityLater(player, task -> action.run(), 1L); }
            public boolean owns(Block block) { return PlacementSupport.ownedAndLoaded(block); }
            public Block waterTarget(Player player) { return PlacementSupport.waterTarget(player); }
            public boolean place(Player player, Block block, Block against, ItemStack held, TemporaryBlocksMechanic mechanic,
                                 UUID operation, long expiresAt) { return blocks.place(player, block, against, held, mechanic, operation, expiresAt); }
            public void rollback(UUID operation) { blocks.rollback(operation); }
            public boolean confirms(Block block, UUID operation) { return blocks.confirms(block, operation); }
            public int tick() { return Bukkit.getCurrentTick(); }
            public long now() { return System.currentTimeMillis(); }
        });
    }
    TemporaryBlocksListener(Access access) { this.access = access; }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK && event.getAction() != Action.RIGHT_CLICK_AIR) return;
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        if (ticks.getOrDefault(uuid, Integer.MIN_VALUE) == access.tick()) { event.setCancelled(true); return; }
        if (event.getHand() != EquipmentSlot.HAND || event.useItemInHand() == Event.Result.DENY
            || (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.useInteractedBlock() == Event.Result.DENY)) return;
        ItemStack held = player.getInventory().getItemInMainHand();
        String id = access.id(held);
        TemporaryBlocksMechanic mechanic = id == null ? null : access.mechanic(id);
        Block against = event.getClickedBlock();
        if (mechanic == null) return;
        if (mechanic.mode() == TemporaryBlocksMechanic.Mode.REPLACE && mechanic.replacements().stream().anyMatch(PlacementSupport::isFluid)) {
            Block water = access.waterTarget(player);
            if (water != null) against = water;
        }
        if (against == null) { access.message(player, "no_target"); return; }
        event.setCancelled(true);
        ticks.put(uuid, access.tick());
        if (pending.containsKey(uuid) || !mechanic.limits().isAllowedFor(player)) return;
        long remaining = cooldowns.getOrDefault(new Key(uuid, id), 0L) - access.now();
        if (remaining > 0) { access.message(player, "cooldown", (remaining + 999) / 1000); return; }
        if (mechanic.limits().hasUses() && mechanic.limits().getUses(held) <= 0) { access.message(player, "empty"); return; }
        Block origin = mechanic.mode() == TemporaryBlocksMechanic.Mode.REPLACE ? against : against.getRelative(event.getBlockFace());
        Pending activation = new Pending(event, id, mechanic, held.clone(), access.identity(held),
            player.getInventory().getHeldItemSlot(), origin, against, player.getFacing());
        pending.put(uuid, activation);
        try { access.later(player, () -> complete(player, activation)); }
        catch (RuntimeException error) { pending.remove(uuid, activation); }
    }

    private boolean bound(Player player, Pending activation) {
        ItemStack item = player.getInventory().getItemInMainHand();
        return player.isOnline() && !player.isDead() && player.getWorld() == activation.origin().getWorld()
            && player.getInventory().getHeldItemSlot() == activation.slot()
            && access.identity(item) == activation.identity() && activation.original().equals(item);
    }

    private void complete(Player player, Pending activation) {
        UUID uuid = player.getUniqueId(), operation = UUID.randomUUID();
        if (pending.get(uuid) != activation) return;
        boolean billed = false;
        List<Block> changed = new ArrayList<>();
        try {
            TemporaryBlocksMechanic mechanic = activation.mechanic();
            if (!bound(player, activation) || access.mechanic(activation.id()) != mechanic
                || activation.event().useInteractedBlock() != Event.Result.DENY
                || activation.event().useItemInHand() != Event.Result.DENY || !mechanic.limits().isAllowedFor(player)) return;
            ItemStack used = player.getInventory().getItemInMainHand().clone();
            var use = mechanic.limits().tryUse(used);
            if (use == MechanicLimits.UseResult.EMPTY
                || !mechanic.limits().isPreparedUse(activation.original(), used, use)) return;
            long expiresAt = access.now() + mechanic.durationSeconds() * 1000L;
            for (int[] offset : mechanic.offsets(activation.facing())) {
                if (changed.size() >= mechanic.blockLimit()) break;
                if (!bound(player, activation)) { access.rollback(operation); return; }
                int y = activation.origin().getY() + offset[1];
                if (y < player.getWorld().getMinHeight() || y >= player.getWorld().getMaxHeight()) continue;
                int x = activation.origin().getX() + offset[0], z = activation.origin().getZ() + offset[2];
                if (!player.getWorld().isChunkLoaded(x >> 4, z >> 4)) continue;
                Block target = player.getWorld().getBlockAt(x, y, z);
                if (!access.owns(target)) continue;
                if (access.place(player, target, activation.against(), player.getInventory().getItemInMainHand(), mechanic,
                    operation, expiresAt)) changed.add(target);
            }
            int successes = (int) changed.stream().filter(block -> access.confirms(block, operation)).count();
            if (successes == 0) { access.message(player, "failed"); return; }
            if (!bound(player, activation)) { access.rollback(operation); return; }
            if (mechanic.limits().hasUses()) player.getInventory().setItemInMainHand(used);
            billed = true;
            if (mechanic.cooldownSeconds() > 0) cooldowns.put(new Key(uuid, activation.id()), access.now() + mechanic.cooldownSeconds() * 1000L);
            access.message(player, "success", successes);
        } catch (RuntimeException | LinkageError error) {
            if (!billed) access.rollback(operation);
        } finally { pending.remove(uuid, activation); }
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        pending.remove(uuid);
        ticks.remove(uuid);
        cooldowns.keySet().removeIf(key -> key.player().equals(uuid));
    }
}
