package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import io.papermc.paper.event.entity.EntityEquipmentChangedEvent;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityAirChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.IntSupplier;

/**
 * Raises the MAXIMUM air only; the remaining air is never increased (vanilla breathing refills it, +4/tick).
 * Own share and foreign share are kept apart by delta accounting: the target is always derived from the live
 * {@code getMaximumAir()} minus the share we still own, never from a cached total. The strongest valid source wins.
 * Updates ride on Paper's equipment event plus join/world/quit/death/reload; there is no task. While a bonus is
 * held, air-change events re-read conditions (job level) at most once per second.
 */
public final class AirSupplyListener implements Listener, AutoCloseable {
    static final int RECHECK_TICKS = 20;

    /** Durable record of our share, because Paper persists the maximum ({@code Bukkit.MaxAirSupply}) with the player. */
    interface Marker {
        int[] read(Player player);
        void write(Player player, int granted, int expectedMaximum);
        void clear(Player player);
    }

    static final class PdcMarker implements Marker {
        private static final NamespacedKey KEY = new NamespacedKey("nexoaddon", "air_supply_grant");
        @Override public int[] read(Player player) { return player.getPersistentDataContainer().get(KEY, PersistentDataType.INTEGER_ARRAY); }
        @Override public void write(Player player, int granted, int expectedMaximum) {
            player.getPersistentDataContainer().set(KEY, PersistentDataType.INTEGER_ARRAY, new int[]{granted, expectedMaximum});
        }
        @Override public void clear(Player player) { player.getPersistentDataContainer().remove(KEY); }
    }

    private static final class State {
        Player player;
        int granted;   // our share of the current maximum
        int observed;  // the maximum right after our last write
        int checked;   // last tick conditions were re-read from an air-change event
    }

    private final Map<UUID, State> states = new ConcurrentHashMap<>();
    private final Function<ItemStack, String> ids;
    private final Function<String, AirSupplyMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final Marker marker;
    private final IntSupplier ticks;
    private volatile boolean active = true;
    private boolean busy, closed;

    public AirSupplyListener() {
        this(NexoItems::idFromItem, id -> {
            var m = NexoAddon.getInstance().getMechanics().get(id);
            return m == null ? null : m.getAirSupplyMechanic();
        }, id -> {
            var m = NexoAddon.getInstance().getMechanics().get(id);
            return m == null ? Set.of() : m.getEquipmentSets();
        }, new PdcMarker(), Bukkit::getCurrentTick);
    }

    AirSupplyListener(Function<ItemStack, String> ids, Function<String, AirSupplyMechanic> mechanics,
                      Function<String, Set<String>> memberships, Marker marker, IntSupplier ticks) {
        this.ids = ids; this.mechanics = mechanics; this.memberships = memberships; this.marker = marker; this.ticks = ticks;
    }

    /** Re-evaluates everyone online; a removed mechanic releases its share here. */
    public void reload(Collection<Mechanics> sources) { reload(sources, Bukkit.getOnlinePlayers()); }

    void reload(Collection<Mechanics> sources, Collection<? extends Player> online) {
        active = sources.stream().anyMatch(m -> m.getAirSupplyMechanic() != null);
        new ArrayList<>(online).forEach(this::refresh);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEquipmentChanged(EntityEquipmentChangedEvent event) { if (event.getEntity() instanceof Player player) refresh(player); }
    @EventHandler public void onWorldChange(PlayerChangedWorldEvent event) { refresh(event.getPlayer()); }
    @EventHandler public void onJoin(PlayerJoinEvent event) { recover(event.getPlayer()); refresh(event.getPlayer()); }
    @EventHandler public void onQuit(PlayerQuitEvent event) { end(event.getPlayer()); }
    @EventHandler public void onDeath(PlayerDeathEvent event) { end(event.getEntity()); }

    /** The new value is applied by vanilla after the event, so a release inside it must lower the pending amount too. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAirChange(EntityAirChangeEvent event) {
        if (busy || !(event.getEntity() instanceof Player player)) return;
        State state = states.get(player.getUniqueId());
        int now = ticks.getAsInt();
        if (state == null || now - state.checked < RECHECK_TICKS) return;
        state.checked = now;
        if (reconcile(player, desired(player), false) && event.getAmount() > player.getMaximumAir()) event.setAmount(player.getMaximumAir());
    }

    private void refresh(Player player) {
        if (closed || !active && !states.containsKey(player.getUniqueId())) return;
        reconcile(player, desired(player), true);
    }

    /** Crash/kill leftovers: only remove the share when the persisted maximum still is exactly what we wrote. */
    void recover(Player player) {
        int[] saved = marker.read(player);
        if (saved == null || states.containsKey(player.getUniqueId())) return;
        marker.clear(player);
        int current = player.getMaximumAir();
        if (saved.length == 2 && saved[0] > 0 && current == saved[1] && current - saved[0] > 0) apply(player, current - saved[0], true);
    }

    private void end(Player player) { reconcile(player, 0, true); }

    @Override public void close() {
        closed = true;
        for (State state : new ArrayList<>(states.values())) reconcile(state.player, 0, true);
        states.clear();
    }

    int desired(Player player) {
        if (closed) return 0;
        var equipment = EquipmentSetEvaluator.snapshot(player, ids);
        int best = 0;
        for (EquipmentSlot physical : EquipmentSetEvaluator.SLOTS) {
            String id = equipment.get(physical);
            AirSupplyMechanic m = id == null ? null : mechanics.apply(id);
            if (m != null && m.ticks() > best && EquipmentConditions.matches(player, m.slot(), physical, m.limits(), m.sets(), equipment, memberships)) best = m.ticks();
        }
        return best;
    }

    /** @return true when the maximum was lowered. */
    private boolean reconcile(Player player, int desired, boolean clamp) {
        UUID id = player.getUniqueId();
        State state = states.get(id);
        if (state == null && desired <= 0) return false;
        if (state == null) recover(player); // leftover share must be gone before the live value becomes our "foreign" base
        int current = player.getMaximumAir();
        int granted = state == null ? 0 : state.granted;
        // A foreign decrease is charged to our share first: never subtract more than what is still verifiably ours.
        if (state != null && current < state.observed) granted = Math.max(0, granted - (state.observed - current));
        int base = current - granted;
        int target = desired <= 0 ? 0 : Math.max(0, Math.min(desired, Short.MAX_VALUE - base));
        int next = base + target;
        if (next != current) apply(player, next, clamp);
        int after = player.getMaximumAir();
        int kept = Math.max(0, Math.min(target, after - base));
        if (kept <= 0) {
            if (states.remove(id) != null || target > 0) marker.clear(player);
            return next < current;
        }
        boolean changed = state == null || state.granted != kept || state.observed != after;
        if (state == null) { state = new State(); state.checked = ticks.getAsInt(); states.put(id, state); }
        state.player = player; state.granted = kept; state.observed = after;
        if (changed) marker.write(player, kept, after);
        return next < current;
    }

    /** Writes the maximum; a lowered maximum also caps the remaining air, which is never raised and never touched below it. */
    private void apply(Player player, int maximum, boolean clamp) {
        boolean wasBusy = busy;
        busy = true;
        try {
            boolean lowered = maximum < player.getMaximumAir();
            player.setMaximumAir(maximum);
            if (clamp && lowered && player.getRemainingAir() > maximum) player.setRemainingAir(maximum);
        } finally { busy = wasBusy; }
    }
}
