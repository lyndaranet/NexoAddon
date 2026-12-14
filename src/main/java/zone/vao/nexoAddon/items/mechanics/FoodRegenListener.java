package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

/**
 * Führt {@code food_regen} aus: ein gemeinsamer Task für alle Spieler, je Spieler nur ein Tick-Zähler.
 * Die stärkste gültige Quelle (Hungerpunkte pro Zeit) gewinnt, Quellen addieren sich nicht.
 */
public final class FoodRegenListener implements Listener, AutoCloseable {

    /** Entspricht dem kleinsten erlaubten Intervall, dadurch höchstens eine Auffüllung je Durchlauf. */
    static final int PERIOD = 20;

    private final Map<UUID, Integer> counters = new HashMap<>();
    private final Map<UUID, Integer> lastCombat = new HashMap<>();
    private final Function<ItemStack, String> ids;
    private final Function<String, FoodRegenMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final Predicate<FoodLevelChangeEvent> fire;
    private final IntSupplier ticks;
    private BukkitTask task;
    private boolean active = true;

    public FoodRegenListener() {
        this(NexoItems::idFromItem, id -> {
            final var item = NexoAddon.getInstance().getMechanics().get(id);
            return item == null ? null : item.getFoodRegenMechanic();
        }, ItemMechanics::memberships, FoodLevelChangeEvent::callEvent, Bukkit::getCurrentTick);
        task = Bukkit.getScheduler().runTaskTimer(NexoAddon.getInstance(),
            () -> Bukkit.getOnlinePlayers().forEach(this::step), PERIOD, PERIOD);
    }

    FoodRegenListener(final Function<ItemStack, String> ids, final Function<String, FoodRegenMechanic> mechanics,
        final Function<String, Set<String>> memberships, final Predicate<FoodLevelChangeEvent> fire,
        final IntSupplier ticks) {
        this.ids = ids;
        this.mechanics = mechanics;
        this.memberships = memberships;
        this.fire = fire;
        this.ticks = ticks;
    }

    /** Ohne konfiguriertes Item bleiben Task und Schadens-Listener untätig. */
    public void reload(final Collection<Mechanics> sources) {
        active = sources.stream().anyMatch(source -> source.getFoodRegenMechanic() != null);
        counters.clear();
    }

    /** Ein Durchlauf für einen Spieler; während einer Sperre bleibt der Zähler stehen. */
    void step(final Player player) {
        if (!active || player.isDead() || player.getGameMode() == GameMode.CREATIVE
            || player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        final UUID id = player.getUniqueId();
        final FoodRegenMechanic mechanic = strongest(player);
        if (mechanic == null) {
            counters.remove(id);
            return;
        }
        if (player.getFoodLevel() >= mechanic.untilFoodLevel() || inCombat(id, mechanic.pauseInCombatTicks())) {
            return;
        }
        final int elapsed = counters.getOrDefault(id, 0) + PERIOD;
        if (elapsed < mechanic.intervalTicks()) {
            counters.put(id, elapsed);
            return;
        }
        // Modulo statt Differenz: nach einem Wechsel auf ein kürzeres Intervall darf kein Guthaben nachlaufen.
        counters.put(id, elapsed % mechanic.intervalTicks());
        refill(player, mechanic);
    }

    private FoodRegenMechanic strongest(final Player player) {
        final var equipment = EquipmentSetEvaluator.snapshot(player, ids);
        FoodRegenMechanic best = null;
        for (final EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            final String itemId = equipment.get(slot);
            final FoodRegenMechanic mechanic = itemId == null ? null : mechanics.apply(itemId);
            if (mechanic == null || best != null && (long) mechanic.amount() * best.intervalTicks()
                <= (long) best.amount() * mechanic.intervalTicks()) {
                continue;
            }
            if (EquipmentConditions.matches(player, mechanic.slot(), slot, mechanic.limits(), mechanic.sets(),
                equipment, memberships)) {
                best = mechanic;
            }
        }
        return best;
    }

    private boolean inCombat(final UUID id, final int pause) {
        final Integer last = lastCombat.get(id);
        return last != null && ticks.getAsInt() - last < pause;
    }

    /** {@code setFoodLevel} feuert selbst kein Event, deshalb hier, damit andere Plugins reagieren können. */
    private void refill(final Player player, final FoodRegenMechanic mechanic) {
        final var event = new FoodLevelChangeEvent(player, Math.min(20, player.getFoodLevel() + mechanic.amount()));
        if (!fire.test(event)) {
            return;
        }
        final int level = Math.clamp(event.getFoodLevel(), 0, 20);
        player.setFoodLevel(level);
        if (mechanic.saturation() > 0) {
            player.setSaturation((float) Math.min(level, player.getSaturation() + mechanic.saturation()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(final EntityDamageEvent event) {
        // Verhungern zählt nicht als Kampf, sonst sperrt es das Auffüllen eines hungernden Spielers dauerhaft.
        if (!active || event.getCause() == EntityDamageEvent.DamageCause.STARVATION || event.getFinalDamage() <= 0) {
            return;
        }
        stamp(event.getEntity());
        stamp(TriggerEvents.responsibleAttacker(event));
    }

    private void stamp(final Entity entity) {
        if (entity instanceof Player player) {
            lastCombat.put(player.getUniqueId(), ticks.getAsInt());
        }
    }

    @EventHandler
    public void onQuit(final PlayerQuitEvent event) {
        counters.remove(event.getPlayer().getUniqueId());
        lastCombat.remove(event.getPlayer().getUniqueId());
    }

    @Override
    public void close() {
        if (task != null) {
            task.cancel();
        }
        counters.clear();
        lastCombat.clear();
    }
}
