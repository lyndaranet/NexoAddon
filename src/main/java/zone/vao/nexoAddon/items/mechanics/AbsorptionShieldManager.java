package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffectType;
import zone.vao.nexoAddon.NexoAddon;

/** Own-first delta accounting. Sources share depletion and contribute their maximum, never their sum. */
public final class AbsorptionShieldManager implements Listener, AutoCloseable {
    interface Access {
        double amount(Player player);
        void amount(Player player, double amount);
        boolean capacity(Player player, double points);
        boolean releaseCapacity(Player player);
    }

    private static final class Source {
        double remaining;
        final long until;
        final BooleanSupplier allowed;
        Source(double remaining, long until, BooleanSupplier allowed) { this.remaining = remaining; this.until = until; this.allowed = allowed; }
    }
    private static final class State {
        final Player player;
        final Map<String, Source> sources = new LinkedHashMap<>();
        final List<EntityDamageEvent> damage = new ArrayList<>();
        double observed;
        Runnable cancel;
        State(Player player, double observed) { this.player = player; this.observed = observed; }
        double own() { return sources.values().stream().mapToDouble(s -> s.remaining).max().orElse(0); }
        void consume(double loss) { sources.values().forEach(s -> s.remaining = Math.max(0, s.remaining - loss)); }
    }

    private final Map<UUID, State> states = new HashMap<>();
    private final Set<EntityDamageEvent> handled = Collections.newSetFromMap(new WeakHashMap<>());
    private final Access access;
    private final LongSupplier clock;
    private final BiFunction<Player, Runnable, Runnable> watch;
    private boolean closed;

    public AbsorptionShieldManager() {
        this(new ShieldAbsorptionAccess(), System::currentTimeMillis, (player, action) -> {
            var task = NexoAddon.getInstance().getFoliaLib().getScheduler().runAtEntityTimer(player, action, 1L, 1L);
            return task::cancel;
        });
    }

    AbsorptionShieldManager(Access access, LongSupplier clock, BiFunction<Player, Runnable, Runnable> watch) {
        this.access = access; this.clock = clock; this.watch = watch;
    }

    /** True only for a measured positive change. Running/depleted/ended sources retain a persisted lock. */
    public boolean activate(Player player, String sourceId, AbsorptionShieldMechanic.Shield shield, BooleanSupplier allowed) {
        if (closed || !alive(player) || !allowed.getAsBoolean()) return false;
        refresh(player);
        long now = clock.getAsLong();
        var lease = PersistentCooldowns.key("absorption_shield_source", sourceId);
        if (PersistentCooldowns.active(player, lease, now)) return false;
        State state = states.get(player.getUniqueId());
        double own = state == null ? 0 : state.own();
        double additional = shield.points() - own;
        if (additional <= 0) return false;
        double before = access.amount(player);
        // Reserve enough capacity for the CURRENT foreign value too. Never clamp it away on a
        // rejected request, including opaque NMS values above a subsequently lowered server limit.
        if (!access.capacity(player, before + additional)) { access.releaseCapacity(player); return false; }
        access.amount(player, before + additional);
        double after = access.amount(player);
        double granted = Math.max(0, after - before);
        if (granted <= 0) { access.releaseCapacity(player); return false; }
        if (state == null) { state = new State(player, after); states.put(player.getUniqueId(), state); }
        state.observed = after;
        long until = now + shield.durationSeconds() * 1000L;
        state.sources.put(sourceId, new Source(own + granted, until, allowed));
        PersistentCooldowns.start(player, lease, until);
        startWatching(state);
        return true;
    }

    private void startWatching(State state) {
        if (state.cancel == null) state.cancel = watch.apply(state.player, () -> {
            if (states.get(state.player.getUniqueId()) == state) refresh(state.player, true);
        });
    }

    /** Only recover a leftover capacity lease, never protection or an activation. */
    public void recover(Player player) {
        if (closed || states.containsKey(player.getUniqueId()) || access.releaseCapacity(player)) return;
        State state = new State(player, access.amount(player));
        states.put(player.getUniqueId(), state);
        startWatching(state);
    }

    public void refresh(Player player) {
        refresh(player, true);
    }

    private void refresh(Player player, boolean committed) {
        State state = states.get(player.getUniqueId());
        if (state == null) return;
        observe(state, committed);
        double before = state.own();
        long now = clock.getAsLong();
        state.sources.values().forEach(s -> { if (closed || !alive(player) || now >= s.until || !s.allowed.getAsBoolean()) s.remaining = 0; });
        subtractOwn(state, before - state.own());
        state.sources.entrySet().removeIf(entry -> now >= entry.getValue().until);
        retireIfEmpty(state);
    }

    @SuppressWarnings("deprecation")
    private void observe(State state, boolean committed) {
        double current = access.amount(state.player);
        double decrease = Math.max(0, state.observed - current);
        double consumed = 0;
        // The tick watcher runs after native damage. Positive observed loss also allows immediate
        // settlement before another activation. Keep zero-delta receipts until committed: a foreign
        // increase can otherwise hide damage in the shared scalar.
        if (committed || decrease > 0) {
            for (EntityDamageEvent event : state.damage) {
                if (!event.isCancelled() && event.isApplicable(EntityDamageEvent.DamageModifier.ABSORPTION)) {
                    double absorbed = -event.getDamage(EntityDamageEvent.DamageModifier.ABSORPTION);
                    if (Double.isFinite(absorbed) && absorbed > 0) consumed += absorbed;
                }
            }
            state.damage.clear();
            state.consume(consumed);
        }
        // An opaque external replacement/decrease is not evidence that the surviving value is ours.
        // Surrender ownership rather than deleting foreign absorption on a later expiry.
        double tolerance = 4 * Math.max(Math.ulp((float) state.observed), Math.ulp((float) current));
        if (decrease > consumed + tolerance) state.consume(state.own());
        // Defensive against imprecise/opaque writes: ownership can never exceed the visible total.
        state.consume(Math.max(0, state.own() - current));
        state.observed = current;
    }

    private void subtractOwn(State state, double remaining) {
        if (remaining > 0) access.amount(state.player, Math.max(0, access.amount(state.player) - remaining));
        state.observed = access.amount(state.player);
    }

    private void retireIfEmpty(State state) {
        if (state.own() > 0) return;
        state.sources.clear(); // Persisted source locks remain, including after complete consumption.
        if (!access.releaseCapacity(state.player)) return; // retain only a capacity lease for foreign points
        if (state.cancel != null) state.cancel.run();
        states.remove(state.player.getUniqueId(), state);
    }

    /** End protection without restoring any previous total; lock deadlines are deliberately untouched. */
    public void end(Player player) {
        State state = states.get(player.getUniqueId());
        if (state == null) return;
        observe(state, true);
        subtractOwn(state, state.own());
        state.sources.clear();
        retireIfEmpty(state);
    }

    double remaining(Player player, String id) {
        State state = states.get(player.getUniqueId());
        Source source = state == null ? null : state.sources.get(id);
        return source == null ? 0 : source.remaining;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    @SuppressWarnings("deprecation") // Pinned Paper: recalculate only absorption if expiry/binding removed it.
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        double before = access.amount(player);
        refresh(player);
        double after = access.amount(player);
        if (after < before && event.isApplicable(EntityDamageEvent.DamageModifier.ABSORPTION)) {
            double beforeAbsorption = event.getFinalDamage() - event.getDamage(EntityDamageEvent.DamageModifier.ABSORPTION);
            event.setDamage(EntityDamageEvent.DamageModifier.ABSORPTION, -Math.min(after, Math.max(0, beforeAbsorption)));
        }
        State state = states.get(player.getUniqueId());
        if (state != null && handled.add(event)) state.damage.add(event);
    }

    /** Foreign potion mutations supersede own shields BEFORE vanilla merges/clamps the shared scalar. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPotion(EntityPotionEffectEvent event) {
        if (!event.isCancelled() && event.getEntity() instanceof Player player && event.getModifiedType().equals(PotionEffectType.ABSORPTION)) end(player);
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) { end(event.getPlayer()); forget(event.getPlayer()); }
    @EventHandler public void onDeath(PlayerDeathEvent event) { end(event.getEntity()); forget(event.getEntity()); }
    @EventHandler public void onJoin(PlayerJoinEvent event) { recover(event.getPlayer()); }

    private void forget(Player player) {
        State state = states.remove(player.getUniqueId());
        if (state != null && state.cancel != null) state.cancel.run();
    }

    public void reload() { new ArrayList<>(states.values()).forEach(s -> end(s.player)); }
    @Override public void close() {
        closed = true;
        reload();
        new ArrayList<>(states.values()).forEach(s -> forget(s.player));
    }

    private static boolean alive(Player player) { return player.isOnline() && player.isValid() && !player.isDead() && player.getHealth() > 0; }
}
