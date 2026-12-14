package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

/**
 * Führt {@code periodic_boon} aus: ein gemeinsamer Sekunden-Task für alle Spieler.
 * Von mehreren gültigen Quellen zählt nur die mit dem kürzesten Intervall. Ohne gültige Quelle, im
 * Creative/Spectator und im Tod pausiert der Zähler; verworfen wird er erst beim Verlassen des Servers.
 */
public final class PeriodicBoonListener implements Listener, AutoCloseable {

    private static final int TICKS_PER_SECOND = 20;

    private final Map<UUID, State> states = new HashMap<>();
    private final Function<ItemStack, String> ids;
    private final Function<String, PeriodicBoonMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final RandomGenerator random;
    private final BiPredicate<Player, PotionEffect> apply;
    private BukkitTask task;
    private boolean active = true;

    private static final class State {
        private int seconds;
        private Set<PotionEffectType> last = Set.of();
    }

    public PeriodicBoonListener() {
        this(NexoItems::idFromItem, id -> ItemMechanics.byId(id, Mechanics::getPeriodicBoonMechanic),
            ItemMechanics::memberships, ThreadLocalRandom.current(),
            (player, effect) -> PotionApplications.apply(player, effect, EntityPotionEffectEvent.Cause.PLUGIN));
        task = Bukkit.getScheduler().runTaskTimer(NexoAddon.getInstance(),
            () -> Bukkit.getOnlinePlayers().forEach(this::step), TICKS_PER_SECOND, TICKS_PER_SECOND);
    }

    PeriodicBoonListener(final Function<ItemStack, String> ids,
        final Function<String, PeriodicBoonMechanic> mechanics, final Function<String, Set<String>> memberships,
        final RandomGenerator random, final BiPredicate<Player, PotionEffect> apply) {
        this.ids = ids;
        this.mechanics = mechanics;
        this.memberships = memberships;
        this.random = random;
        this.apply = apply;
    }

    /** Ohne konfiguriertes Item bleibt der Task untätig. Zähler überstehen den Reload. */
    public void reload(final Collection<Mechanics> sources) {
        active = sources.stream().anyMatch(source -> source.getPeriodicBoonMechanic() != null);
    }

    /** Eine Sekunde für einen Spieler. */
    void step(final Player player) {
        if (!active || player.isDead() || player.getGameMode() == GameMode.CREATIVE
            || player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        final PeriodicBoonMechanic mechanic = fastest(player);
        if (mechanic == null) {
            return;
        }
        State state = states.get(player.getUniqueId());
        if (state == null) {
            state = new State();
            states.put(player.getUniqueId(), state);
            if (mechanic.immediate()) {
                grant(player, mechanic, state);
                return;
            }
        }
        if (++state.seconds >= mechanic.intervalSeconds()) {
            state.seconds = 0;
            grant(player, mechanic, state);
        }
    }

    private PeriodicBoonMechanic fastest(final Player player) {
        final var equipment = EquipmentSetEvaluator.snapshot(player, ids);
        PeriodicBoonMechanic best = null;
        for (final EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            final String itemId = equipment.get(slot);
            final PeriodicBoonMechanic mechanic = itemId == null ? null : mechanics.apply(itemId);
            if (mechanic == null || best != null && mechanic.intervalSeconds() >= best.intervalSeconds()) {
                continue;
            }
            if (EquipmentConditions.matches(player, mechanic.slot(), slot, mechanic.limits(), mechanic.sets(),
                equipment, memberships)) {
                best = mechanic;
            }
        }
        return best;
    }

    private void grant(final Player player, final PeriodicBoonMechanic mechanic, final State state) {
        final var picks = pick(mechanic, state.last);
        state.last = picks.stream().map(PeriodicBoonMechanic.Boon::type).collect(Collectors.toSet());
        final List<Component> granted = new ArrayList<>();
        for (final PeriodicBoonMechanic.Boon boon : picks) {
            final int ticks = boon.durationSeconds() * TICKS_PER_SECOND;
            final PotionEffect running = player.getPotionEffect(boon.type());
            // Stärker oder länger laufend bleibt unangetastet, auch wenn nur eines von beidem zutrifft.
            if (running != null && (running.getAmplifier() > boon.amplifier() || running.isInfinite()
                || running.getDuration() > ticks)) {
                continue;
            }
            if (apply.test(player, new PotionEffect(boon.type(), ticks, boon.amplifier(), false, false, true))) {
                granted.add(Component.translatable(boon.type().translationKey()));
            }
        }
        if (granted.isEmpty()) {
            return;
        }
        if (mechanic.message() != null) {
            player.sendMessage(MiniMessage.miniMessage().deserialize(
                mechanic.message().replace("{effect}", "<effect>"),
                Placeholder.component("effect", Component.join(JoinConfiguration.commas(true), granted))));
        }
        if (mechanic.sound() != null) {
            player.playSound(player.getLocation(), mechanic.sound(), 1f, 1f);
        }
    }

    /** Gewichtet ohne Zurücklegen; reicht der Pool ohne die letzte Gabe nicht, wird aus ihr aufgefüllt. */
    private List<PeriodicBoonMechanic.Boon> pick(final PeriodicBoonMechanic mechanic,
        final Set<PotionEffectType> last) {
        final List<PeriodicBoonMechanic.Boon> open = new ArrayList<>(mechanic.effects());
        final List<PeriodicBoonMechanic.Boon> picks = new ArrayList<>();
        while (picks.size() < mechanic.pickCount() && !open.isEmpty()) {
            var candidates = open;
            if (mechanic.noRepeat()) {
                final var fresh = open.stream().filter(boon -> !last.contains(boon.type())).toList();
                if (!fresh.isEmpty()) {
                    candidates = new ArrayList<>(fresh);
                }
            }
            long roll = random.nextLong(candidates.stream().mapToLong(PeriodicBoonMechanic.Boon::weight).sum());
            int index = 0;
            while (roll >= candidates.get(index).weight()) {
                roll -= candidates.get(index++).weight();
            }
            final var boon = candidates.get(index);
            picks.add(boon);
            open.removeIf(other -> other.type().equals(boon.type()));
        }
        return picks;
    }

    @EventHandler
    public void onQuit(final PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    @Override
    public void close() {
        if (task != null) {
            task.cancel();
        }
        states.clear();
    }
}
