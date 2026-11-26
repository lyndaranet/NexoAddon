package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import zone.vao.nexoAddon.NexoAddon;

/**
 * Gemeinsame Trefferbestätigung für {@code bleeding} und {@code double_strike}: ein direkter Spielertreffer
 * (Nahkampf) gilt erst als bestätigt, wenn nach dem gesamten Handler-Durchlauf Gesundheit verloren wurde.
 * Interessenten erfassen ihre Quelle beim Treffer (LOWEST) und erhalten das Ergebnis im Folgetick oder vor dem
 * nächsten Schadens-/Heilereignis desselben Ziels. Folgeaktionen ({@link TriggerEvents#secondary}) lösen nie aus.
 */
public final class ConfirmedMeleeHits implements Listener, AutoCloseable {
    /** Bestätigter Treffer; {@code loss} ist der beobachtete Gesundheitsverlust des Ziels. */
    public record Hit(Player attacker, LivingEntity target, EntityDamageEvent event, double loss) {}

    public interface Interest {
        /** Beim Treffer (LOWEST): erfasste Quelle oder {@code null}, wenn die Mechanic nicht zuständig ist. */
        Object capture(Player attacker, LivingEntity target, EntityDamageEvent event);
        /** Nach Bestätigung; läuft nicht innerhalb einer Reaktionssperre, der Interessent setzt sie selbst. */
        void confirmed(Object captured, Hit hit);
    }

    private record Capture(Interest interest, Object value) {}
    private static final class Receipt {
        final EntityDamageEvent event; final Player attacker; final double before; final List<Capture> captures;
        Double after;
        Receipt(EntityDamageEvent event, Player attacker, double before, List<Capture> captures) {
            this.event = event; this.attacker = attacker; this.before = before; this.captures = captures;
        }
    }
    private static final class Window {
        final LivingEntity target; final List<Receipt> receipts = new ArrayList<>(); Runnable cancel;
        Window(LivingEntity target) { this.target = target; }
    }

    private final List<Interest> interests = new ArrayList<>();
    private final Map<UUID, Window> windows = new ConcurrentHashMap<>();
    private final Set<EntityDamageEvent> handled = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private final BiFunction<LivingEntity, Runnable, Runnable> watch;
    private final Predicate<LivingEntity> owned;
    private final Consumer<EntityDamageEvent> settleGuard;
    private final Consumer<Throwable> failure;
    private volatile boolean closed;

    public ConfirmedMeleeHits(DamageGuardListener guard) {
        this((entity, action) -> {
            var task = NexoAddon.getInstance().getFoliaLib().getScheduler().runAtEntityTimer(entity, action, 1L, 1L);
            return task::cancel;
        }, Bukkit::isOwnedByCurrentRegion, guard::beforeReactions,
            error -> NexoAddon.getInstance().getLogger().warning("melee hit confirmation: " + error));
    }

    ConfirmedMeleeHits(BiFunction<LivingEntity, Runnable, Runnable> watch, Predicate<LivingEntity> owned,
                       Consumer<EntityDamageEvent> settleGuard, Consumer<Throwable> failure) {
        this.watch = watch; this.owned = owned; this.settleGuard = settleGuard; this.failure = failure;
    }

    public void register(Interest interest) { interests.add(interest); }

    static boolean alive(Player player) { return player.isOnline() && player.isValid() && !player.isDead() && player.getHealth() > 0; }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof LivingEntity target) || !handled.add(event)) return;
        Window window = windows.get(target.getUniqueId());
        if (window != null) boundary(window);
        if (closed || TriggerEvents.secondary(event) || !(event instanceof EntityDamageByEntityEvent hit)
            || !(hit.getDamager() instanceof Player attacker)
            || (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && event.getCause() != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK)
            || attacker.getUniqueId().equals(target.getUniqueId()) || !alive(attacker) || !owned.test(attacker)
            || target.getHealth() <= 0) return;
        List<Capture> captures = new ArrayList<>();
        for (Interest interest : interests) {
            Object value = interest.capture(attacker, target, event);
            if (value != null) captures.add(new Capture(interest, value));
        }
        if (captures.isEmpty()) return;
        if (window == null) { window = new Window(target); windows.put(target.getUniqueId(), window); }
        window.receipts.add(new Receipt(event, attacker, target.getHealth(), captures));
        if (window.cancel == null) {
            Window captured = window;
            try { window.cancel = watch.apply(target, () -> complete(captured)); }
            catch (RuntimeException | LinkageError error) { windows.remove(target.getUniqueId(), window); failure.accept(error); }
        }
    }

    private static void boundary(Window window) {
        for (Receipt receipt : window.receipts) if (receipt.after == null) receipt.after = window.target.getHealth();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHeal(EntityRegainHealthEvent event) {
        Window window = windows.get(event.getEntity().getUniqueId());
        if (window != null) boundary(window);
    }

    private void complete(Window window) {
        if (closed || !windows.remove(window.target.getUniqueId(), window)) return;
        if (window.cancel != null) window.cancel.run();
        boundary(window);
        LivingEntity target = window.target;
        for (Receipt receipt : window.receipts) {
            try {
                settleGuard.accept(receipt.event);
                // A lethal or removed target needs no follow-up; dead targets never bleed or take extra hits.
                if (!TriggerEvents.confirmedHealthLoss(receipt.event, receipt.before, receipt.after)
                    || !target.isValid() || target.isDead() || target.getHealth() <= 0) continue;
                Hit hit = new Hit(receipt.attacker, target, receipt.event, receipt.before - receipt.after);
                for (Capture capture : receipt.captures) {
                    try { capture.interest.confirmed(capture.value, hit); }
                    catch (RuntimeException | LinkageError error) { failure.accept(error); }
                }
            } catch (RuntimeException | LinkageError error) { failure.accept(error); }
        }
    }

    private void drop(UUID target) {
        Window window = windows.remove(target);
        if (window != null && window.cancel != null) window.cancel.run();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) { drop(event.getEntity().getUniqueId()); }
    @EventHandler public void onRemove(com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent event) { drop(event.getEntity().getUniqueId()); }
    @EventHandler public void onQuit(PlayerQuitEvent event) { drop(event.getPlayer().getUniqueId()); }

    public void reload() { new ArrayList<>(windows.keySet()).forEach(this::drop); }
    @Override public void close() { closed = true; reload(); }
}
