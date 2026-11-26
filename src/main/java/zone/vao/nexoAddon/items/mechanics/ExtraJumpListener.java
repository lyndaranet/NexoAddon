package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;
import zone.vao.nexoAddon.utils.ExtraJumpAccess;

/** Paper input edges need no flight entitlement, flight toggle cancellation or fall-distance mutation. */
public final class ExtraJumpListener implements Listener, AutoCloseable {
    static final int DOUBLE_TAP_TICKS = 7;
    private static final NamespacedKey COOLDOWN = PersistentCooldowns.key("extra_jump", "player");
    private static final class State {
        final Player player;
        int capacity, used, groundSamples;
        int sampleTick = Integer.MIN_VALUE, lastTap = Integer.MIN_VALUE, lastJump = Integer.MIN_VALUE;
        Location groundAt;
        boolean pressed, activating;
        State(Player player) {
            this.player = player;
            var input = player.getCurrentInput();
            pressed = input != null && input.isJump();
        }
    }
    private record Source(String id, EquipmentSlot physical, ExtraJumpMechanic mechanic) {}
    @FunctionalInterface interface Access { boolean allowed(Player player, Location from, Vector velocity); }

    private final Map<UUID, State> states = new HashMap<>();
    private final Function<ItemStack, String> ids;
    private final Function<String, ExtraJumpMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final Function<ItemStack, Object> identity;
    private final Predicate<Player> supported;
    private final Access access;
    private final IntSupplier ticks;
    private final LongSupplier clock;
    private BukkitTask task;
    private boolean closed;

    public ExtraJumpListener() {
        this(NexoItems::idFromItem, id -> {
            var m = NexoAddon.getInstance().getMechanics().get(id);
            return m == null ? null : m.getExtraJumpMechanic();
        }, ItemMechanics::memberships, CraftItemStack::unwrap, ExtraJumpGround::supported, ExtraJumpAccess::allowed,
            Bukkit::getCurrentTick, System::currentTimeMillis);
    }

    ExtraJumpListener(Function<ItemStack, String> ids, Function<String, ExtraJumpMechanic> mechanics,
                      Function<String, Set<String>> memberships, Function<ItemStack, Object> identity,
                      Predicate<Player> supported, Access access, IntSupplier ticks, LongSupplier clock) {
        this.ids = ids; this.mechanics = mechanics; this.memberships = memberships; this.identity = identity;
        this.supported = supported; this.access = access; this.ticks = ticks; this.clock = clock;
    }

    public void start(NexoAddon plugin) {
        task = Bukkit.getScheduler().runTaskTimer(plugin,
            () -> Bukkit.getOnlinePlayers().forEach(this::observe), 1L, 1L);
    }

    private State state(Player player) {
        State state = states.get(player.getUniqueId());
        if (state == null || state.player != player) {
            state = new State(player); states.put(player.getUniqueId(), state);
        }
        return state;
    }

    static boolean eligible(Player player) {
        return player.isOnline() && !player.isDead() && player.getGameMode() != GameMode.CREATIVE
            && player.getGameMode() != GameMode.SPECTATOR && !player.getAllowFlight() && !player.isFlying()
            && !player.isGliding() && !player.isInsideVehicle() && !player.isSwimming()
            && !player.isInWater() && !player.isInLava() && !player.isRiptiding() && !wearingGlider(player);
    }

    private static boolean wearingGlider(Player player) {
        ItemStack chest = player.getInventory().getItem(EquipmentSlot.CHEST);
        return chest != null && !chest.getType().isAir() && chest.getAmount() > 0 && chest.hasData(DataComponentTypes.GLIDER);
    }

    /** Always observe players, including those without an item; equipping in the air must not seed a budget. */
    void observe(Player player) {
        if (closed) return;
        State s = state(player);
        if (!eligible(player)) { invalidate(player); return; }
        int tick = ticks.getAsInt();
        if (s.sampleTick == tick) return;
        if (supported.test(player)) {
            Location at = player.getLocation();
            boolean continuous = s.sampleTick == tick - 1 && s.groundAt != null
                && at.getWorld().equals(s.groundAt.getWorld()) && Math.abs(at.getY() - s.groundAt.getY()) <= .035;
            s.groundSamples = continuous ? Math.min(2, s.groundSamples + 1) : 1;
            s.groundAt = at.clone();
            if (s.groundSamples >= 2) {
                Source source = source(player);
                s.capacity = source == null ? 0 : source.mechanic.count();
                s.used = 0;
            }
        } else {
            s.groundSamples = 0; s.groundAt = null;
        }
        s.sampleTick = tick;
    }

    private Source source(Player player) {
        var equipment = EquipmentSetEvaluator.snapshot(player, ids);
        for (EquipmentSlot physical : EquipmentSetEvaluator.SLOTS) {
            String id = equipment.get(physical);
            ExtraJumpMechanic m = id == null ? null : mechanics.apply(id);
            if (m != null && EquipmentConditions.matches(player, m.slot(), physical, m.limits(), m.sets(),
                equipment, memberships)) return new Source(id, physical, m);
        }
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInput(PlayerInputEvent event) {
        if (closed) return;
        Player player = event.getPlayer();
        State s = state(player);
        boolean pressed = event.getInput().isJump();
        boolean rising = pressed && !s.pressed;
        s.pressed = pressed;
        if (!eligible(player)) { invalidate(player); return; }
        if (!rising || s.activating) return;
        int tick = ticks.getAsInt();
        long elapsed = (long) tick - s.lastTap;
        boolean doubleTap = elapsed > 0 && elapsed <= DOUBLE_TAP_TICKS;
        s.lastTap = tick;
        if (!doubleTap || supported.test(player)) return;
        s.lastTap = Integer.MIN_VALUE; // Every additional air jump needs a fresh pair of edges.
        jump(player, s, tick);
    }

    private void jump(Player player, State s, int tick) {
        if (s.lastJump == tick || s.used >= s.capacity || s.activating) return;
        Source source = source(player);
        if (source == null || s.used >= source.mechanic.count()) return;
        ExtraJumpMechanic m = source.mechanic;
        if (PersistentCooldowns.active(player, COOLDOWN, clock.getAsLong())) return;
        var bound = EquipmentBinding.capture(player, source.physical, source.id, m.slot(), m.limits(), m.sets(),
            ids, identity, memberships, () -> mechanics.apply(source.id) == m);
        Location from = player.getLocation().clone();
        Vector velocity = impulse(player.getVelocity(), from.getDirection(), m);
        if (velocity == null) return;
        s.activating = true;
        try {
            if (!access.allowed(player, from.clone(), velocity.clone()) || states.get(player.getUniqueId()) != s
                || closed || !eligible(player) || supported.test(player) || !from.equals(player.getLocation())
                || !bound.getAsBoolean() || s.used >= Math.min(s.capacity, m.count())
                || PersistentCooldowns.active(player, COOLDOWN, clock.getAsLong())) return;
            // Debit before invoking external velocity listeners; rejected impulses are deliberately not refunded.
            s.used++; s.lastJump = tick; s.groundSamples = 0; s.groundAt = null;
            if (m.cooldownSeconds() > 0) PersistentCooldowns.start(player, COOLDOWN,
                clock.getAsLong() + m.cooldownSeconds() * 1000L);
            player.setVelocity(velocity);
        } finally { s.activating = false; }
    }

    static Vector impulse(Vector current, Vector look, ExtraJumpMechanic m) {
        if (!finite(current) || !finite(look)) return null;
        Vector horizontal = look.clone().setY(0);
        if (horizontal.lengthSquared() > 1e-10) horizontal.normalize().multiply(m.horizontalImpulse());
        else horizontal.zero();
        horizontal.add(current.clone().setY(0));
        if (horizontal.lengthSquared() > 4) horizontal.normalize().multiply(2);
        return horizontal.setY(m.verticalStrength());
    }

    private static boolean finite(Vector v) {
        return Double.isFinite(v.getX()) && Double.isFinite(v.getY()) && Double.isFinite(v.getZ());
    }

    private void invalidate(Player player) { states.remove(player.getUniqueId()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) { invalidate(event.getPlayer()); }
    @EventHandler public void onWorld(PlayerChangedWorldEvent event) { invalidate(event.getPlayer()); }
    @EventHandler public void onDeath(PlayerDeathEvent event) { invalidate(event.getEntity()); }
    @EventHandler public void onQuit(PlayerQuitEvent event) { invalidate(event.getPlayer()); }
    @EventHandler public void onJoin(PlayerJoinEvent event) { invalidate(event.getPlayer()); }
    @EventHandler public void onRespawn(PlayerRespawnEvent event) { invalidate(event.getPlayer()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameMode(PlayerGameModeChangeEvent event) { invalidate(event.getPlayer()); }

    public void reload() { states.clear(); }
    @Override public void close() {
        closed = true;
        if (task != null) task.cancel();
        states.clear();
    }
}
