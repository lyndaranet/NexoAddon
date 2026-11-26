package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import io.papermc.paper.event.entity.EntityEquipmentChangedEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

/** One batched event update and one 20-tick reconciliation for all players, never one task per item. */
public final class MaterialCounterListener implements Listener, AutoCloseable {
    private record Display(Player player, Component text, int sentAt) {}
    private final Map<UUID, Display> displays = new HashMap<>();
    private final Map<UUID, Player> pending = new LinkedHashMap<>();
    private final Map<MaterialCounterMechanic.Target, Component> names = new HashMap<>();
    private final Function<ItemStack, String> itemId;
    private final Function<String, MaterialCounterMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final Function<Runnable, BukkitTask> later;
    private final Supplier<? extends Collection<? extends Player>> online;
    private final Function<MaterialCounterMechanic.Target, Component> targetName;
    private final IntSupplier ticks;
    private BukkitTask pendingTask;
    private BukkitTask reconciliation;
    private long generation;
    private boolean closed;

    public MaterialCounterListener() {
        this(NexoItems::idFromItem, id -> {
            Mechanics m = NexoAddon.getInstance().getMechanics().get(id);
            return m == null ? null : m.getMaterialCounterMechanic();
        }, ItemMechanics::memberships, action -> Bukkit.getScheduler().runTaskLater(NexoAddon.getInstance(), action, 1L),
            Bukkit::getOnlinePlayers, MaterialCounterListener::name, Bukkit::getCurrentTick);
        reconciliation = Bukkit.getScheduler().runTaskTimer(NexoAddon.getInstance(), this::reconcile, 20L, 20L);
    }

    MaterialCounterListener(Function<ItemStack, String> itemId, Function<String, MaterialCounterMechanic> mechanics,
                            Function<String, Set<String>> memberships, Function<Runnable, BukkitTask> later,
                            Supplier<? extends Collection<? extends Player>> online,
                            Function<MaterialCounterMechanic.Target, Component> targetName, IntSupplier ticks) {
        this.itemId = itemId;
        this.mechanics = mechanics;
        this.memberships = memberships;
        this.later = later;
        this.online = online;
        this.targetName = targetName;
        this.ticks = ticks;
    }

    public void reload() {
        if (closed) return;
        cancelPending();
        displays.values().forEach(d -> clear(d.player()));
        displays.clear();
        names.clear();
        online.get().forEach(this::scheduleRefresh);
    }

    void scheduleRefresh(Player player) {
        if (closed) return;
        pending.put(player.getUniqueId(), player);
        if (pendingTask != null) return;
        long ticket = generation;
        pendingTask = later.apply(() -> {
            if (closed || ticket != generation) return;
            pendingTask = null;
            List<Player> players = new ArrayList<>(pending.values());
            pending.clear();
            players.forEach(this::refresh);
        });
    }

    /** Also discovers sources equipped by plugins without events and re-evaluates world/job/set conditions. */
    void reconcile() {
        if (closed) return;
        Set<UUID> seen = new HashSet<>();
        for (Player player : online.get()) {
            seen.add(player.getUniqueId());
            refresh(player);
        }
        displays.keySet().removeIf(id -> !seen.contains(id));
    }

    void refresh(Player player) {
        if (closed) return;
        if (!player.isOnline() || player.isDead()) { deactivate(player); return; }
        Map<EquipmentSlot, String> equipment = EquipmentSetEvaluator.snapshot(player, itemId);
        // Same stable physical-slot order as passive_effect; the first eligible source owns the display.
        for (EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            String id = equipment.get(slot);
            MaterialCounterMechanic m = id == null ? null : mechanics.apply(id);
            if (m == null || m.actionbar().isBlank() || !EquipmentConditions.matches(player, m.slot(), slot,
                m.limits(), m.sets(), equipment, memberships)) continue;
            MaterialCounterMechanic.Target target = m.resolve(player.getInventory(), itemId);
            if (target == null) continue;
            Component name = m.target() == null ? player.getInventory().getItemInMainHand().displayName()
                : names.computeIfAbsent(target, targetName);
            Component text = render(m.actionbar(), name, m.count(player.getInventory(), target, itemId));
            Display previous = displays.get(player.getUniqueId());
            int now = ticks.getAsInt();
            if (previous == null || !previous.text().equals(text) || now - previous.sentAt() >= 20) {
                player.sendActionBar(text);
                displays.put(player.getUniqueId(), new Display(player, text, now));
            }
            return;
        }
        deactivate(player);
    }

    static Component render(String template, Component material, long amount) {
        return MiniMessage.miniMessage().deserialize(template,
            Placeholder.component("material", material), Placeholder.unparsed("amount", Long.toString(amount)));
    }

    private static Component name(MaterialCounterMechanic.Target target) {
        if (target.nexoId() == null) return Component.translatable(target.material().translationKey());
        var builder = NexoItems.itemFromId(target.nexoId());
        return builder == null ? Component.text(target.nexoId()) : builder.build().displayName();
    }

    void deactivate(Player player) {
        pending.remove(player.getUniqueId());
        if (pending.isEmpty()) cancelPending();
        if (displays.remove(player.getUniqueId()) != null) clear(player);
    }

    private static void clear(Player player) {
        if (player.isOnline()) player.sendActionBar(Component.empty());
    }

    private void cancelPending() {
        generation++;
        if (pendingTask != null) pendingTask.cancel();
        pendingTask = null;
        pending.clear();
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        cancelPending();
        if (reconciliation != null) reconciliation.cancel();
        displays.values().forEach(d -> clear(d.player()));
        displays.clear();
        names.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) { if (e.getWhoClicked() instanceof Player p) scheduleRefresh(p); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) { if (e.getWhoClicked() instanceof Player p) scheduleRefresh(p); }
    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent e) { if (e.getPlayer() instanceof Player p) scheduleRefresh(p); }
    @EventHandler(priority = EventPriority.MONITOR)
    public void onEquipment(EntityEquipmentChangedEvent e) { if (e.getEntity() instanceof Player p) scheduleRefresh(p); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent e) { scheduleRefresh(e.getPlayer()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) { scheduleRefresh(e.getPlayer()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) { if (e.getEntity() instanceof Player p) scheduleRefresh(p); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) { scheduleRefresh(e.getPlayer()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent e) { scheduleRefresh(e.getPlayer()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) { if (e.getEntity() instanceof Player p) scheduleRefresh(p); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent e) { if (e.getEntity().getShooter() instanceof Player p) scheduleRefresh(p); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) { scheduleRefresh(e.getPlayer()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) { scheduleRefresh(e.getPlayer()); }
    @EventHandler(priority = EventPriority.MONITOR)
    public void onBreak(PlayerItemBreakEvent e) { scheduleRefresh(e.getPlayer()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) { scheduleRefresh(e.getPlayer()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent e) { scheduleRefresh(e.getPlayer()); }
    @EventHandler public void onJoin(PlayerJoinEvent e) { scheduleRefresh(e.getPlayer()); }
    @EventHandler public void onRespawn(PlayerRespawnEvent e) { scheduleRefresh(e.getPlayer()); }
    @EventHandler public void onWorld(PlayerChangedWorldEvent e) { scheduleRefresh(e.getPlayer()); }
    @EventHandler public void onQuit(PlayerQuitEvent e) { deactivate(e.getPlayer()); }
    @EventHandler public void onDeath(PlayerDeathEvent e) { deactivate(e.getEntity()); }
}
