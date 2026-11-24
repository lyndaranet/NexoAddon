package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.Cancellable;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.HumanEntity;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.mechanics.InfiniteMechanic.Application;
import zone.vao.nexoAddon.items.mechanics.InfiniteSupport.Charged;
import zone.vao.nexoAddon.items.mechanics.InfiniteSupport.Denial;
import zone.vao.nexoAddon.items.mechanics.InfiniteSupport.Resolved;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;

/**
 * Eng begrenzter Abschluss für Vanilla-Knochenmehl, platzierte Pulverschneeeimer und TNT. Knochenmehl verlangt den
 * nativen Quellstack (auch bei Menge null) und genau eine verbrauchte Einheit, unabhängig von sichtbarem Wachstum.
 * Pulverschnee verlangt zusätzlich das akzeptierte native BlockPlaceEvent und einen einzelnen leeren Ergebniseimer.
 * Abschluss im nächsten Entity-Tick oder vor einem weiteren Eingriff; kein Inventarscan, keine eigenen Weltänderungen.
 */
public final class InfiniteDeferredListener implements Listener {

    /** Ein festgehaltener Verbrauchsversuch. {@code denied}: Wachstum wurde abgelehnt, es wird nicht abgerechnet. */
    static final class Pending {
        final EquipmentSlot hand;
        final ItemStack snapshot;
        final Resolved resolved;
        final boolean bucketResult;
        PlayerInteractEvent interaction;
        Cancellable operation;
        BooleanSupplier bound = () -> true;
        boolean denied;
        boolean nativeUse;
        /** Block placement of a PLACEABLE item (TNT): accepted only by a final BlockPlaceEvent, like powder snow. */
        boolean placement;

        Pending(EquipmentSlot hand, ItemStack snapshot, Resolved resolved, boolean bucketResult) {
            this.hand = hand;
            this.snapshot = snapshot;
            this.resolved = resolved;
            this.bucketResult = bucketResult;
        }
    }

    private static final Set<Material> CAULDRONS = EnumSet.of(Material.CAULDRON, Material.WATER_CAULDRON,
        Material.LAVA_CAULDRON, Material.POWDER_SNOW_CAULDRON);

    private final InfiniteSupport support;
    private final BiConsumer<Player, Runnable> scheduler;
    private final BiFunction<Player, EquipmentSlot, BooleanSupplier> binding;
    private final Map<UUID, List<Pending>> pending = new ConcurrentHashMap<>();

    public InfiniteDeferredListener() {
        this(InfiniteSupport.shared(), (player, task) -> NexoAddon.getInstance().getFoliaLib().getScheduler()
            .runAtEntityLater(player, ignored -> task.run(), 1L), InfiniteDeferredListener::bind);
    }

    InfiniteDeferredListener(InfiniteSupport support, BiConsumer<Player, Runnable> scheduler) {
        this(support, scheduler, (player, hand) -> () -> true);
    }

    InfiniteDeferredListener(InfiniteSupport support, BiConsumer<Player, Runnable> scheduler,
                             BiFunction<Player, EquipmentSlot, BooleanSupplier> binding) {
        this.support = support;
        this.scheduler = scheduler;
        this.binding = binding;
    }

    /** Keep the raw source even at count zero. An arbitrary empty slot is not evidence of consumption. */
    private static BooleanSupplier bind(Player player, EquipmentSlot hand) {
        var inventory = ((CraftPlayer) player).getHandle().getInventory();
        int slot = hand == EquipmentSlot.OFF_HAND ? 40 : player.getInventory().getHeldItemSlot();
        var source = inventory.getItem(slot);
        return () -> inventory.getItem(slot) == source;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beforeInteract(PlayerInteractEvent event) {
        settleAll(event.getPlayer());
        support.settle(event.getPlayer());
    }

    // ------------------------------------------------------------------ Gate

    @EventHandler(priority = EventPriority.LOW)
    public void gate(PlayerInteractEvent event) {
        Resolved resolved = target(event);
        if (resolved == null || event.useItemInHand() == Event.Result.DENY) return;
        Player player = event.getPlayer();
        Block clicked = event.getClickedBlock();
        if (!support.mayModify(player, clicked)) { // gehärtete Schutzabfrage, nicht nur ProtectionLib
            support.send(player, "infinite.denied");
            event.setCancelled(true);
        } else if (support.check(player, event.getItem(), resolved) != Denial.NONE) {
            event.setCancelled(true); // abgelehnt: Vanilla darf das Item nicht verbrauchen
        } else if (!InfiniteSupport.creative(player)) support.hold(player, resolved, event);
    }

    /** Hält die Anwendung fest, die nach allen Abbrüchen noch aktiv ist. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void record(PlayerInteractEvent event) {
        Resolved resolved = target(event);
        Player player = event.getPlayer();
        if (resolved == null || event.useItemInHand() == Event.Result.DENY || InfiniteSupport.creative(player)) return;
        if (!same(event.getItem(), player.getInventory().getItem(event.getHand()))) {
            event.setCancelled(true); // never bind an already empty/replaced slot as proof of later native consumption
            return;
        }
        boolean bucketResult = resolved.mechanic().application() == Application.BUCKET;
        Pending entry = new Pending(event.getHand(), event.getItem().clone(), resolved, bucketResult);
        entry.interaction = event;
        entry.placement = resolved.mechanic().application() == Application.PLACEABLE;
        entry.bound = binding.apply(player, event.getHand());
        support.transferHold(event);
        support.reserve(player, resolved);
        pending.compute(player.getUniqueId(), (id, list) -> {
            List<Pending> next = list == null ? new ArrayList<>() : new ArrayList<>(list);
            next.add(entry);
            return next;
        });
        scheduler.accept(player, () -> settle(player, entry));
    }

    /** Native bone meal or powder-snow block placement; cauldrons have their own bucket result event. */
    private Resolved target(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() == null
            || event.getClickedBlock() == null || event.getItem() == null) return null;
        Material held = event.getItem().getType(); // billiger Vorfilter vor der Nexo-Auflösung bei jedem Rechtsklick
        if (held != Material.BONE_MEAL && held != Material.POWDER_SNOW_BUCKET && held != Material.TNT) return null;
        Resolved resolved = support.resolve(event.getItem(), Application.BONE_MEAL, Application.BUCKET, Application.PLACEABLE);
        if (resolved == null) return null;
        if (resolved.mechanic().application() == Application.BUCKET
            && (event.getItem().getType() != Material.POWDER_SNOW_BUCKET
                || CAULDRONS.contains(event.getClickedBlock().getType()))) return null; // native bucket event, also in cauldrons
        return resolved;
    }

    /** Powder snow uses SolidBucketItem/BlockPlaceEvent, NOT PlayerBucketEmptyEvent on pinned Paper. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPowderPlace(BlockPlaceEvent event) {
        List<Pending> list = pending.get(event.getPlayer().getUniqueId());
        if (list == null) return;
        for (Pending entry : list) {
            boolean powder = entry.bucketResult && entry.snapshot.getType() == Material.POWDER_SNOW_BUCKET;
            boolean tnt = entry.placement && event.getBlockPlaced().getType() == Material.TNT;
            if ((!powder && !tnt) || event.getHand() != entry.hand) continue;
            entry.operation = event;
            if (!support.mayModify(event.getPlayer(), event.getBlockPlaced())) {
                entry.denied = true;
                event.setCancelled(true);
            }
        }
    }

    // ------------------------------------------------------- Schutz beim Wachstum

    /**
     * Paper emits USE_ITEM for accepted native bone-meal attempts, including attempts without block changes.
     * Observe the attempt even if another plugin cancels only the statistic update; that does not undo Vanilla use.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onNativeUse(org.bukkit.event.player.PlayerStatisticIncrementEvent event) {
        if (event.getStatistic() != org.bukkit.Statistic.USE_ITEM || event.getMaterial() != Material.BONE_MEAL) return;
        List<Pending> list = pending.get(event.getPlayer().getUniqueId());
        if (list != null) for (Pending entry : list) if (!entry.bucketResult) entry.nativeUse = true;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFertilize(BlockFertilizeEvent event) {
        Player player = event.getPlayer();
        if (player == null) return;
        guardGrowth(player, event.getBlocks().stream().map(BlockState::getBlock).toList(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onStructureGrow(StructureGrowEvent event) {
        Player player = event.getPlayer();
        if (player == null || !event.isFromBonemeal()) return;
        guardGrowth(player, event.getBlocks().stream().map(BlockState::getBlock).toList(), event);
    }

    /** Wachstum, das über die Schutzgrenze hinausreicht, wird abgelehnt; abgerechnet wird dann nicht. */
    private void guardGrowth(Player player, List<Block> blocks, org.bukkit.event.Cancellable event) {
        List<Pending> mine = pending.get(player.getUniqueId());
        if (mine == null || blocks.isEmpty()) return;
        for (Pending entry : mine) {
            if (entry.bucketResult || entry.placement) continue;
            entry.operation = event;
            for (Block block : blocks) {
                if (!support.mayModify(player, block)) {
                    entry.denied = true;
                    event.setCancelled(true);
                    support.send(player, "infinite.denied");
                    return;
                }
            }
        }
    }

    // ------------------------------------------------------------ Abschluss

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent event) {
        // Drop fires after the inventory split. Let Vanilla roll that split back, then settle normally.
        if (pending.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHeld(PlayerItemHeldEvent event) {
        settleAll(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        ItemStack main = event.getPlayer().getInventory().getItem(EquipmentSlot.HAND).clone();
        ItemStack off = event.getPlayer().getInventory().getItem(EquipmentSlot.OFF_HAND).clone();
        settleAll(event.getPlayer());
        // Swap event results were copied before dispatch. Carry completed state into those results as well.
        if (same(event.getMainHandItem(), off)) event.setMainHandItem(event.getPlayer().getInventory().getItem(EquipmentSlot.OFF_HAND));
        if (same(event.getOffHandItem(), main)) event.setOffHandItem(event.getPlayer().getInventory().getItem(EquipmentSlot.HAND));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        HumanEntity who = event.getWhoClicked();
        if (who instanceof Player player) {
            if (pending.containsKey(player.getUniqueId()) || support.hasPending(player)) event.setCancelled(true);
            settleAll(player);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player) {
            if (pending.containsKey(player.getUniqueId()) || support.hasPending(player)) event.setCancelled(true);
            settleAll(player);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        support.settle(player);
        if (event.getKeepInventory()) { settleAll(player); return; }
        List<Pending> list = pending.remove(player.getUniqueId());
        if (list == null) return;
        for (Pending entry : list) {
            try {
                if (!accepted(entry) || !entry.bucketResult && !entry.bound.getAsBoolean()) continue;
                ItemStack current = player.getInventory().getItem(entry.hand);
                if (!consumedByVanilla(entry, current)) continue;
                int index = -1;
                if (current != null && !InfiniteMechanic.isAir(current.getType())) {
                    // Only the native source's drop; never another item with the same Nexo ID.
                    var nativeSource = org.bukkit.craftbukkit.inventory.CraftItemStack.unwrap(current);
                    for (int i = 0; i < event.getDrops().size(); i++) {
                        if (org.bukkit.craftbukkit.inventory.CraftItemStack.unwrap(event.getDrops().get(i)) == nativeSource) {
                            index = i; break;
                        }
                    }
                    if (index < 0) continue; // another plugin took ownership of this source
                }
                Charged charged = support.charge(entry.resolved, entry.snapshot);
                support.book(player, entry.resolved);
                if (index >= 0) event.getDrops().remove(index);
                if (!charged.exhausted()) event.getDrops().add(charged.stack());
            } finally { support.release(player, entry.resolved); }
        }
    }

    /** Vor dem Speichern des Inventars; sonst ginge ein verbrauchtes Exemplar beim Logout verloren. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        settleAll(event.getPlayer());
    }

    void settleAll(Player player) {
        support.settle(player);
        List<Pending> list = pending.remove(player.getUniqueId());
        if (list != null) list.forEach(entry -> apply(player, entry));
    }

    void settle(Player player, Pending entry) {
        List<Pending> list = pending.get(player.getUniqueId());
        if (list == null || !list.contains(entry)) return; // schon abgeschlossen
        pending.compute(player.getUniqueId(), (id, current) -> {
            if (current == null) return null;
            List<Pending> next = new ArrayList<>(current);
            next.remove(entry);
            return next.isEmpty() ? null : next;
        });
        apply(player, entry);
    }

    private void apply(Player player, Pending entry) {
        try {
            if (!player.isOnline() || !accepted(entry)) return;
            if (!entry.bucketResult && !entry.bound.getAsBoolean()) return;
            ItemStack current = player.getInventory().getItem(entry.hand);
            if (!consumedByVanilla(entry, current)) return;
            if (entry.denied || entry.operation != null && entry.operation.isCancelled()) {
                player.getInventory().setItem(entry.hand, entry.snapshot);
                return;
            }
            Charged charged = support.charge(entry.resolved, entry.snapshot);
            support.book(player, entry.resolved);
            player.getInventory().setItem(entry.hand, support.resultOrAir(charged));
            if (entry.bucketResult) support.resync(player);
        } finally {
            support.release(player, entry.resolved);
        }
    }

    private static boolean accepted(Pending entry) {
        if (entry.interaction.useItemInHand() == Event.Result.DENY) return false;
        return !entry.bucketResult && !entry.placement ? entry.nativeUse : entry.operation != null && !entry.operation.isCancelled()
            && !(entry.operation instanceof BlockPlaceEvent place && !place.canBuild());
    }

    private static boolean same(ItemStack first, ItemStack second) {
        return first != null && second != null && first.getAmount() == second.getAmount() && first.isSimilar(second);
    }

    /** Hat Vanilla genau eine Einheit des festgehaltenen Exemplars aus genau diesem Slot verbraucht? */
    static boolean consumedByVanilla(Pending entry, ItemStack current) {
        ItemStack snapshot = entry.snapshot;
        if (entry.bucketResult) { // der volle Eimer wurde zum leeren Standardeimer
            return snapshot.getAmount() == 1 && current != null && current.getType() == Material.BUCKET
                && current.getAmount() == 1 && !current.hasItemMeta();
        }
        if (snapshot.getAmount() == 1) return InfiniteMechanic.isAir(current == null ? null : current.getType());
        if (current == null || current.getAmount() != snapshot.getAmount() - 1) return false;
        ItemStack probe = current.clone();
        probe.setAmount(snapshot.getAmount());
        return probe.isSimilar(snapshot);
    }
}
