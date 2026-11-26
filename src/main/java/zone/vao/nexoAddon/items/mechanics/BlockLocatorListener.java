package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.utils.LocatorMessages;

/** Sequential entity -> owning chunk -> entity handoff; only immutable coordinates cross regions. */
public final class BlockLocatorListener implements Listener {
    private static final NamespacedKey SCAN_ITEM = new NamespacedKey("nexoaddon", "block_locator_item");

    interface Access {
        void playerLater(Player player, Runnable action, Runnable retired);
        void blockLater(Location location, Runnable action);
        boolean matches(BlockLocatorMechanic mechanic, Block block);
        boolean message(Player player, String key, Object... args);
        long now();
    }

    private final Access access;
    private record CooldownKey(UUID player, String item) {}
    private final Map<UUID, Search> active = new ConcurrentHashMap<>();
    private final Map<CooldownKey, Long> cooldowns = new ConcurrentHashMap<>();

    public BlockLocatorListener() {
        this(new Access() {
            public void playerLater(Player player, Runnable action, Runnable retired) {
                NexoAddon.getInstance().getFoliaLib().getScheduler().runAtEntityLater(player, action, retired, 1L);
            }
            public void blockLater(Location location, Runnable action) {
                NexoAddon.getInstance().getFoliaLib().getScheduler().runAtLocationLater(location, action, 1L);
            }
            public boolean matches(BlockLocatorMechanic mechanic, Block block) { return mechanic.matches(block); }
            public boolean message(Player player, String key, Object... args) { return LocatorMessages.send(player, key, args); }
            public long now() { return System.currentTimeMillis(); }
        });
    }

    BlockLocatorListener(Access access) { this.access = access; }

    private static final class Search {
        final Player player;
        final UUID uuid;
        final World world;
        final int slot;
        final ItemStack original;
        final BlockLocatorMechanic mechanic;
        final BlockLocatorScan scan;

        Search(Player player, ItemStack original, BlockLocatorMechanic mechanic) {
            this.player = player;
            uuid = player.getUniqueId();
            world = player.getWorld();
            slot = player.getInventory().getHeldItemSlot();
            this.original = original;
            this.mechanic = mechanic;
            Location origin = player.getLocation();
            scan = new BlockLocatorScan(origin.getX(), origin.getY(), origin.getZ(), mechanic.radius(),
                mechanic.verticalRange(), world.getMinHeight(), world.getMaxHeight());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        // RIGHT_CLICK_AIR is often pre-cancelled by Bukkit: check item-use denial, not isCancelled().
        if (event.getHand() != EquipmentSlot.HAND
            || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)
            || event.useItemInHand() == Event.Result.DENY
            || (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.useInteractedBlock() == Event.Result.DENY)) return;
        Player player = event.getPlayer();
        String id = NexoItems.idFromItem(player.getInventory().getItemInMainHand());
        var mechanics = id == null ? null : NexoAddon.getInstance().getMechanics().get(id);
        if (mechanics == null || mechanics.getBlockLocatorMechanic() == null) return;
        event.setCancelled(true);
        start(player, id, mechanics.getBlockLocatorMechanic());
    }

    enum Start { STARTED, BUSY, DENIED, EMPTY, COOLDOWN }

    Start start(Player player, String itemId, BlockLocatorMechanic mechanic) {
        UUID uuid = player.getUniqueId();
        if (active.containsKey(uuid)) return Start.BUSY;
        if (!player.isOnline() || !mechanic.limits().isAllowedFor(player)) return Start.DENIED;
        ItemStack held = player.getInventory().getItemInMainHand();
        if (mechanic.limits().hasUses() && mechanic.limits().getUses(held) <= 0) {
            access.message(player, "empty");
            return Start.EMPTY;
        }
        long now = access.now();
        cooldowns.entrySet().removeIf(entry -> entry.getValue() <= now);
        CooldownKey key = new CooldownKey(uuid, itemId);
        long remaining = cooldowns.getOrDefault(key, 0L) - now;
        if (remaining > 0) {
            access.message(player, "cooldown", (remaining + 999) / 1000);
            return Start.COOLDOWN;
        }

        // Per-start marker distinguishes two otherwise identical Nexo exemplars in the same slot.
        var meta = held.getItemMeta();
        if (meta == null) return Start.DENIED;
        meta.getPersistentDataContainer().set(SCAN_ITEM, PersistentDataType.STRING, UUID.randomUUID().toString());
        if (!held.setItemMeta(meta)) return Start.DENIED;
        player.getInventory().setItemInMainHand(held);
        Search search = new Search(player, held.clone(), mechanic);
        if (active.putIfAbsent(uuid, search) != null) return Start.BUSY;
        cooldowns.put(key, now + mechanic.cooldownSeconds() * 1000L);
        access.message(player, "searching", mechanic.radius());
        queuePlayer(search);
        return Start.STARTED;
    }

    private boolean active(Search search) { return active.get(search.uuid) == search; }

    /** Must run on the player's entity scheduler. Also checks limits again after a long scan. */
    private boolean valid(Search search) {
        if (!active(search)) return false;
        Player player = search.player;
        if (!player.isOnline() || player.getWorld() != search.world
            || player.getInventory().getHeldItemSlot() != search.slot
            || !search.original.equals(player.getInventory().getItemInMainHand())
            || !search.mechanic.limits().isAllowedFor(player)
            || (search.mechanic.limits().hasUses()
                && search.mechanic.limits().getUses(player.getInventory().getItemInMainHand()) <= 0)) {
            if (player.isOnline()) access.message(player, "cancelled");
            finish(search);
            return false;
        }
        return true;
    }

    private void queuePlayer(Search search) {
        access.playerLater(search.player, () -> {
            if (!valid(search)) return;
            if (search.scan.done()) {
                BlockLocatorScan.Position target = search.scan.best();
                if (target == null) {
                    access.message(search.player, "not_found");
                    finish(search);
                } else verifyTarget(search, target);
            } else scanChunk(search);
        }, () -> finish(search));
    }

    private void scanChunk(Search search) {
        var position = search.scan.next();
        // isChunkLoaded is a non-loading query. Avoid scheduling work into an already dormant Folia region.
        if (!search.world.isChunkLoaded(position.chunkX(), position.chunkZ())) {
            search.scan.skipChunk();
            queuePlayer(search);
            return;
        }
        access.blockLater(location(search, position), () -> stepRegion(search, position));
    }

    /** One bounded batch on the owning region; the player coordinator dispatches every following step. */
    private void stepRegion(Search search, BlockLocatorScan.Position chunk) {
        if (!active(search)) return;
        // No getChunkAt, snapshots, tickets or async chunk loads, including during revalidation.
        if (!search.world.isChunkLoaded(chunk.chunkX(), chunk.chunkZ())) search.scan.skipChunk();
        else search.scan.stepChunk(search.mechanic.positionsPerTick(), p -> active(search)
            && access.matches(search.mechanic, search.world.getBlockAt(p.x(), p.y(), p.z())));
        if (active(search)) queuePlayer(search);
    }

    private void verifyTarget(Search search, BlockLocatorScan.Position target) {
        if (!search.world.isChunkLoaded(target.chunkX(), target.chunkZ())) {
            access.message(search.player, "changed");
            finish(search);
            return;
        }
        access.blockLater(location(search, target), () -> {
            if (!active(search)) return;
            boolean matches = search.world.isChunkLoaded(target.chunkX(), target.chunkZ())
                && access.matches(search.mechanic, search.world.getBlockAt(target.x(), target.y(), target.z()));
            access.playerLater(search.player, () -> {
                if (!valid(search)) return;
                if (matches) showFound(search, target);
                else access.message(search.player, "changed");
                finish(search);
            }, () -> finish(search));
        });
    }

    private void showFound(Search search, BlockLocatorScan.Position target) {
        ItemStack used = search.player.getInventory().getItemInMainHand().clone();
        if (search.mechanic.limits().tryUse(used) == MechanicLimits.UseResult.EMPTY) return;
        Location current = search.player.getLocation();
        double dx = target.x() + 0.5 - current.getX(), dy = target.y() + 0.5 - current.getY();
        double dz = target.z() + 0.5 - current.getZ();
        String direction = LocatorMessages.directionKey(dx, dz);
        if (access.message(search.player, "found", direction,
            String.format(Locale.ROOT, "%.1f", Math.sqrt(dx * dx + dy * dy + dz * dz)),
            String.format(Locale.ROOT, "%+.1f", dy),
            target.x() + " " + target.y() + " " + target.z()) && search.mechanic.limits().hasUses()) {
            search.player.getInventory().setItemInMainHand(used);
        }
    }

    private static Location location(Search search, BlockLocatorScan.Position position) {
        return new Location(search.world, position.x(), position.y(), position.z());
    }

    private void finish(Search search) { active.remove(search.uuid, search); }
    private void cancel(UUID uuid) { active.remove(uuid); }

    @EventHandler public void onQuit(PlayerQuitEvent event) { cancel(event.getPlayer().getUniqueId()); }
    @EventHandler public void onWorldChange(PlayerChangedWorldEvent event) { cancel(event.getPlayer().getUniqueId()); }
    @EventHandler public void onDeath(PlayerDeathEvent event) { cancel(event.getEntity().getUniqueId()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent event) { cancel(event.getPlayer().getUniqueId()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent event) { cancel(event.getPlayer().getUniqueId()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) { cancel(event.getPlayer().getUniqueId()); }
    @EventHandler(priority = EventPriority.MONITOR)
    public void onSlotChange(PlayerInventorySlotChangeEvent event) {
        Search search = active.get(event.getPlayer().getUniqueId());
        if (search != null && event.getSlot() == search.slot && !search.original.equals(event.getNewItemStack())) {
            finish(search);
        }
    }
    // Inventory moves can replace a same-ID exemplar and even move it back within one tick. Cancel conservatively.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) { cancel(event.getWhoClicked().getUniqueId()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) { cancel(event.getWhoClicked().getUniqueId()); }
    @EventHandler public void onDisable(PluginDisableEvent event) {
        if (event.getPlugin() == NexoAddon.getInstance()) { active.clear(); cooldowns.clear(); }
    }
}
