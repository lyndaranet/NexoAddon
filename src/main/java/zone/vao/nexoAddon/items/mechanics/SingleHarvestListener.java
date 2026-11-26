package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;
import zone.vao.nexoAddon.utils.PlacementSupport;

/** Bridges native single breaks into the same confirmed loot context, after final drop modifiers. */
public final class SingleHarvestListener implements Listener, AutoCloseable {
    interface Access {
        String itemId(ItemStack stack);
        AutoReplantMechanic mechanic(String id);
        Set<String> memberships(String id);
        boolean owns(Block block);
        boolean vanilla(Block block);
        void later(Player player, Runnable task);
        void event(Event event);
        default void deliver(BlockDropItemEvent event) { Telekinesis.completeNativeDrops(event); }
    }
    private record Key(UUID player, UUID world, int x, int y, int z) {
        static Key of(Player player, Block b) { return new Key(player.getUniqueId(), b.getWorld().getUID(), b.getX(), b.getY(), b.getZ()); }
    }
    private record Pending(BlockBreakEvent event, String id, AutoReplantMechanic mechanic, BlockState original, ItemStack tool) {}
    private static final Map<Key, Pending> DEFERRED = new ConcurrentHashMap<>();
    private final Map<Key, Pending> pending = new ConcurrentHashMap<>();
    private final Set<Event> seen = Collections.newSetFromMap(Collections.synchronizedMap(new WeakHashMap<>()));
    private final Access access;
    private volatile boolean closed;
    private org.bukkit.plugin.Plugin owner;

    public SingleHarvestListener() {
        this(new Access() {
            public String itemId(ItemStack stack) { return NexoItems.idFromItem(stack); }
            public AutoReplantMechanic mechanic(String id) { var m = NexoAddon.getInstance().getMechanics().get(id); return m == null ? null : m.getAutoReplantMechanic(); }
            public Set<String> memberships(String id) { return ItemMechanics.memberships(id); }
            public boolean owns(Block block) { return PlacementSupport.ownedAndLoaded(block); }
            public boolean vanilla(Block block) { return !TemporaryBlocks.isTemporary(block) && PlacementSupport.vanilla(block); }
            public void later(Player player, Runnable task) { NexoAddon.getInstance().getFoliaLib().getScheduler().runAtEntityLater(player, task, 1L); }
            public void event(Event event) { org.bukkit.Bukkit.getPluginManager().callEvent(event); }
        });
        owner = NexoAddon.getInstance();
    }
    SingleHarvestListener(Access access) { this.access = access; }

    static boolean defers(BlockDropItemEvent event) { return DEFERRED.containsKey(Key.of(event.getPlayer(), event.getBlock())); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent event) {
        if (closed || event instanceof HarvestContext.BreakAttempt || HarvestContext.processing() || !seen.add(event)) return;
        Player player = event.getPlayer(); Block block = event.getBlock();
        if (!access.owns(block) || !access.vanilla(block)) return;
        ItemStack tool = player.getInventory().getItemInMainHand();
        String id = access.itemId(tool);
        AutoReplantMechanic mechanic = id == null ? null : access.mechanic(id);
        if (mechanic == null || tool.getAmount() != 1 || !mechanic.mature(block.getType(), block.getBlockData())
            || !EquipmentConditions.matches(player, mechanic.slot(), EquipmentSlot.HAND, mechanic.limits(), mechanic.sets(),
                EquipmentSetEvaluator.snapshot(player, access::itemId), access::memberships)) return;
        Key key = Key.of(player, block);
        Pending receipt = new Pending(event, id, mechanic, block.getState(), tool.clone());
        pending.put(key, receipt); DEFERRED.put(key, receipt);
        access.later(player, () -> {
            if (pending.get(key) != receipt) return;
            discard(key, receipt);
            // No drop event (creative, setDropItems(false), or an empty loot table): never reroll loot.
            if (valid(receipt) && access.owns(block) && block.getType() == Material.AIR)
                complete(receipt, List.of(), ignored -> {});
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCancelled(BlockBreakEvent event) {
        if (!event.isCancelled()) return;
        Key key = Key.of(event.getPlayer(), event.getBlock()); Pending receipt = pending.get(key);
        if (receipt != null && receipt.event() == event) discard(key, receipt);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDrops(BlockDropItemEvent event) {
        if (closed || !seen.add(event)) return;
        Key key = Key.of(event.getPlayer(), event.getBlock()); Pending receipt = pending.get(key);
        if (receipt == null) return;
        discard(key, receipt);
        if (!valid(receipt) || event.getBlockState().getType() != receipt.original().getType()
            || !event.getBlockState().getBlockData().equals(receipt.original().getBlockData())) {
            access.deliver(event); return;
        }
        List<ItemStack> drops = event.isCancelled() ? List.of() : event.getItems().stream().map(Item::getItemStack).toList();
        complete(receipt, drops, finalDrops -> {
            if (!event.isCancelled()) reconcile(event.getItems(), finalDrops);
            access.deliver(event);
        });
    }

    private boolean valid(Pending receipt) {
        return !closed && !receipt.event().isCancelled() && receipt.event().getPlayer().isOnline()
            && access.mechanic(receipt.id()) == receipt.mechanic();
    }
    private void complete(Pending receipt, List<ItemStack> drops, java.util.function.Consumer<List<ItemStack>> deliver) {
        HarvestContext.confirm(receipt.event());
        new HarvestContext(receipt.event().getPlayer(), receipt.original(), receipt.tool(), drops).finish(access::event, deliver);
    }
    private void discard(Key key, Pending receipt) { pending.remove(key, receipt); DEFERRED.remove(key, receipt); }

    /** Keep native entities/velocities/metadata; reservations may only reduce their exact original totals. */
    static void reconcile(List<Item> entities, List<ItemStack> remaining) {
        List<ItemStack> pool = new ArrayList<>(remaining.stream().map(ItemStack::clone).toList());
        for (Iterator<Item> iterator = entities.iterator(); iterator.hasNext();) {
            Item entity = iterator.next(); ItemStack original = entity.getItemStack(); int amount = 0;
            for (ItemStack stack : pool) {
                if (!original.isSimilar(stack)) continue;
                int take = Math.min(original.getAmount() - amount, stack.getAmount());
                amount += take; stack.setAmount(stack.getAmount() - take);
            }
            if (amount == 0) iterator.remove();
            else if (amount != original.getAmount()) { ItemStack changed = original.clone(); changed.setAmount(amount); entity.setItemStack(changed); }
        }
        if (pool.stream().anyMatch(stack -> stack.getAmount() > 0)) throw new IllegalStateException("harvest context created additional native loot");
    }
    @EventHandler public void onQuit(PlayerQuitEvent event) {
        pending.forEach((key, receipt) -> { if (key.player().equals(event.getPlayer().getUniqueId())) discard(key, receipt); });
    }
    @EventHandler public void onDisable(PluginDisableEvent event) { if (event.getPlugin() == owner) close(); }
    @Override public void close() { closed = true; pending.forEach(this::discard); }
}
