package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.utils.BlockStateAccess;
import zone.vao.nexoAddon.utils.BlockStateMessages;

import java.util.Map;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Reserves the click at the final interaction boundary; commits on the player's next tick. */
public final class BlockStateListener implements Listener {
    interface Access {
        String itemId(ItemStack item);
        BlockStateMechanic mechanic(String id);
        Object identity(ItemStack item);
        void later(Player player, Runnable action);
        boolean vanilla(Block block);
        boolean mayModify(Player player, List<Block> blocks);
        boolean owns(Block block);
        int tick();
        long now();
        default void message(Player player, String key, Object... args) { BlockStateMessages.send(player, key, args); }
    }

    private record Key(UUID player, String item) {}
    private record Pending(PlayerInteractEvent event, String id, BlockStateMechanic mechanic, int slot,
                           ItemStack original, Object identity, BlockStateChange change) {}
    private final Access access;
    private final Map<UUID, Integer> handledTick = new ConcurrentHashMap<>();
    private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();
    private final Map<Key, Long> cooldowns = new ConcurrentHashMap<>();

    public BlockStateListener() {
        this(new Access() {
            public String itemId(ItemStack item) { return NexoItems.idFromItem(item); }
            public BlockStateMechanic mechanic(String id) {
                var mechanics = NexoAddon.getInstance().getMechanics().get(id);
                return mechanics == null ? null : mechanics.getBlockStateMechanic();
            }
            public Object identity(ItemStack item) { return CraftItemStack.unwrap(item); }
            public void later(Player player, Runnable action) {
                NexoAddon.getInstance().getFoliaLib().getScheduler().runAtEntityLater(player,
                    task -> action.run(), 1L);
            }
            public boolean vanilla(Block block) { return BlockStateChange.vanilla(block); }
            public boolean mayModify(Player player, List<Block> blocks) { return BlockStateAccess.mayModify(player, blocks); }
            public boolean owns(Block block) {
                return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)
                    && Bukkit.isOwnedByCurrentRegion(block);
            }
            public int tick() { return Bukkit.getCurrentTick(); }
            public long now() { return System.currentTimeMillis(); }
        });
    }

    BlockStateListener(Access access) { this.access = access; }

    /**
     * Observe all modifying priorities before claiming the click. In particular, cancelling at HIGH/HIGHEST
     * would hide a later setCancelled(true) behind our own DENY flags. MONITOR is the final Bukkit boundary;
     * other MONITOR listeners must follow Bukkit's read-only contract (see staging notes).
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK && event.getAction() != Action.RIGHT_CLICK_AIR) return;
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        // Also suppress the offhand/air duplicate: it must not open a door or place an item after our click.
        Integer lastTick = handledTick.get(uuid);
        if (lastTick != null && lastTick == access.tick()) {
            suppress(event);
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK
            || event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
        ItemStack held = player.getInventory().getItemInMainHand();
        String id = access.itemId(held);
        BlockStateMechanic mechanic = id == null ? null : access.mechanic(id);
        Block block = event.getClickedBlock();
        if (mechanic == null || block == null || !access.owns(block)) return;

        try {
            BlockStateChange change = BlockStateChange.plan(block, mechanic, access::vanilla);
            // A malformed door of an allowed material is ours too: never fall through to Vanilla repair/toggle.
            if (!mechanic.materials().contains(block.getType()) || !access.vanilla(block)) return;
            suppress(event);
            handledTick.put(uuid, access.tick());
            if (pending.containsKey(uuid) || change == null || !mechanic.limits().isAllowedFor(player)) return;
            long remaining = cooldowns.getOrDefault(new Key(uuid, id), 0L) - access.now();
            if (remaining > 0) {
                access.message(player, "cooldown", (remaining + 999) / 1000);
                return;
            }
            if (mechanic.limits().hasUses() && mechanic.limits().getUses(held) <= 0) {
                access.message(player, "empty");
                return;
            }
            if (!access.mayModify(player, change.blocks())) {
                access.message(player, "denied");
                return;
            }
            Pending activation = new Pending(event, id, mechanic, player.getInventory().getHeldItemSlot(),
                held.clone(), access.identity(held), change);
            pending.put(uuid, activation);
            access.later(player, () -> complete(player, activation));
        } catch (RuntimeException | LinkageError error) {
            pending.remove(uuid);
            suppress(event); // fail closed on broken custom-block/protection queries
        }
    }

    private void complete(Player player, Pending activation) {
        UUID uuid = player.getUniqueId();
        if (pending.get(uuid) != activation) return;
        BlockStateMechanic mechanic = activation.mechanic();
        boolean billed = false;
        boolean changed = false;
        try {
            ItemStack held = player.getInventory().getItemInMainHand();
            if (!player.isOnline() || player.isDead() || access.mechanic(activation.id()) != mechanic
                || activation.event().useInteractedBlock() != Event.Result.DENY
                || activation.event().useItemInHand() != Event.Result.DENY
                || player.getInventory().getHeldItemSlot() != activation.slot()
                || access.identity(held) != activation.identity() || !activation.original().equals(held)
                || !mechanic.limits().isAllowedFor(player)
                || activation.change().blocks().stream().anyMatch(block -> block.getWorld() != player.getWorld()
                    || !access.owns(block))) return;
            if (!activation.change().unchanged(access::vanilla)) {
                access.message(player, "changed");
                return;
            }
            // Recheck EVERY door half after the full event dispatch, immediately before the write.
            if (!access.mayModify(player, activation.change().blocks())) {
                access.message(player, "denied");
                return;
            }
            ItemStack used = held.clone();
            MechanicLimits.UseResult result = mechanic.limits().tryUse(used);
            if (result == MechanicLimits.UseResult.EMPTY || !mechanic.limits().isPreparedUse(held, used, result)) return;
            if (!activation.change().commit(access::vanilla)) {
                access.message(player, "changed");
                return;
            }
            changed = true;
            // SetBlockData with physics=false fires no interaction callbacks. Still never debit a replacement.
            ItemStack current = player.getInventory().getItemInMainHand();
            if (player.getInventory().getHeldItemSlot() != activation.slot()
                || access.identity(current) != activation.identity() || !activation.original().equals(current)) {
                activation.change().restore(access::vanilla);
                return;
            }
            if (mechanic.limits().hasUses()) player.getInventory().setItemInMainHand(used);
            billed = true;
            if (mechanic.cooldownSeconds() > 0) {
                cooldowns.put(new Key(uuid, activation.id()), access.now() + mechanic.cooldownSeconds() * 1000L);
            }
            access.message(player, "success");
        } catch (RuntimeException | LinkageError error) {
            if (changed && !billed) activation.change().restore(access::vanilla);
        } finally {
            pending.remove(uuid, activation);
        }
    }

    private static void suppress(PlayerInteractEvent event) {
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        pending.remove(uuid);
        handledTick.remove(uuid);
        cooldowns.keySet().removeIf(key -> key.player().equals(uuid));
    }

    @EventHandler public void onDisable(PluginDisableEvent event) {
        if (event.getPlugin() == NexoAddon.getInstance()) { pending.clear(); handledTick.clear(); cooldowns.clear(); }
    }
}
