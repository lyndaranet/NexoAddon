package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.IntSupplier;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

/**
 * Führt {@code piercing_strike} aus: der Zuschlag wird im Schadens-Event selbst aufgeschlagen (kein zweiter
 * Schadensaufruf). Cooldown, Sound und Partikel folgen erst, wenn der Treffer bestätigt ist.
 */
public final class PiercingStrikeListener implements Listener, ConfirmedMeleeHits.Interest, AutoCloseable {

    /** Ab dieser Größe werden abgelaufene Cooldowns ausgemistet. */
    private static final int PRUNE_AT = 512;

    private record Pair(UUID attacker, UUID target) {
    }

    private record Strike(PiercingStrikeMechanic mechanic, boolean critical) {
    }

    private final Map<EntityDamageEvent, Strike> pending = Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<Pair, Integer> cooldowns = new ConcurrentHashMap<>();
    private final Function<ItemStack, String> ids;
    private final Function<String, PiercingStrikeMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final DoubleSupplier random;
    private final IntSupplier ticks;
    private boolean active = true;

    public PiercingStrikeListener(final ConfirmedMeleeHits hits) {
        this(NexoItems::idFromItem, id -> {
            final var item = NexoAddon.getInstance().getMechanics().get(id);
            return item == null ? null : item.getPiercingStrikeMechanic();
        }, ItemMechanics::memberships, () -> ThreadLocalRandom.current().nextDouble(), Bukkit::getCurrentTick);
        hits.register(this);
    }

    PiercingStrikeListener(final Function<ItemStack, String> ids,
        final Function<String, PiercingStrikeMechanic> mechanics, final Function<String, Set<String>> memberships,
        final DoubleSupplier random, final IntSupplier ticks) {
        this.ids = ids;
        this.mechanics = mechanics;
        this.memberships = memberships;
        this.random = random;
        this.ticks = ticks;
    }

    /** Ohne konfiguriertes Item bleibt der Listener untätig. */
    public void reload(final Collection<Mechanics> sources) {
        active = sources.stream().anyMatch(source -> source.getPiercingStrikeMechanic() != null);
        pending.clear();
        cooldowns.clear();
    }

    /** HIGH wie die übrigen Schadens-Multiplikatoren: nach den Schutz-Plugins. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(final EntityDamageEvent event) {
        if (!active || TriggerEvents.secondary(event) || !(event.getEntity() instanceof LivingEntity target)
            || !(TriggerEvents.attacker(event) instanceof Player player)
            || player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR
            || !TriggerEvents.effectiveDamage(event)) {
            return;
        }
        final double damage = event.getDamage();
        final double armor = value(target, Attribute.ARMOR);
        final double toughness = value(target, Attribute.ARMOR_TOUGHNESS);
        final PiercingStrikeMechanic mechanic = strongest(player, target,
            event.getCause() == EntityDamageEvent.DamageCause.PROJECTILE, damage, armor, toughness);
        if (mechanic == null || onCooldown(player, target)) {
            return;
        }
        // shortcut: ignoriert die Rüstungsschwächung durch Breach, erst nötig wenn Breach-Waffen dazukommen
        double wanted = PiercingStrikeMechanic.afterArmor(damage, armor, toughness)
            + mechanic.armorBonus(damage, armor, toughness);
        final boolean critical = mechanic.critChance() > 0 && random.getAsDouble() < mechanic.critChance();
        if (critical) {
            wanted += mechanic.critBonus(wanted);
        }
        final double raised = PiercingStrikeMechanic.beforeArmor(wanted, armor, toughness);
        if (raised > damage + 1.0E-6) {
            event.setDamage(raised);
        }
        pending.put(event, new Strike(mechanic, critical));
    }

    @Override
    public Object capture(final Player attacker, final LivingEntity target, final EntityDamageEvent event) {
        // Die Quelle wählt erst onDamage (HIGH); hier wird nur die Bestätigung angefordert.
        return active && EquipmentSetEvaluator.snapshot(attacker, ids).values().stream()
            .anyMatch(id -> id != null && mechanics.apply(id) != null) ? Boolean.TRUE : null;
    }

    @Override
    public void confirmed(final Object captured, final ConfirmedMeleeHits.Hit hit) {
        finish(hit.event(), hit.attacker(), hit.target());
    }

    /** Projektile bestätigt die gemeinsame Trefferbestätigung nicht, deshalb hier. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onProjectileDamage(final EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.PROJECTILE || !TriggerEvents.effectiveDamage(event)
            || !(event.getEntity() instanceof LivingEntity target)
            || !(TriggerEvents.attacker(event) instanceof Player player)) {
            return;
        }
        finish(event, player, target);
    }

    private void finish(final EntityDamageEvent event, final Player attacker, final LivingEntity target) {
        final Strike strike = pending.remove(event);
        if (strike == null) {
            return;
        }
        final PiercingStrikeMechanic mechanic = strike.mechanic();
        if (mechanic.cooldownTicks() > 0) {
            final int now = ticks.getAsInt();
            if (cooldowns.size() >= PRUNE_AT) {
                cooldowns.values().removeIf(until -> until <= now);
            }
            cooldowns.put(new Pair(attacker.getUniqueId(), target.getUniqueId()), now + mechanic.cooldownTicks());
        }
        if (!strike.critical()) {
            return;
        }
        final var at = target.getLocation().add(0, target.getHeight() / 2, 0);
        if (mechanic.sound() != null) {
            target.getWorld().playSound(at, mechanic.sound(), 1f, 1f);
        }
        if (mechanic.particle() != null) {
            mechanic.particle().spawn(target.getWorld(), at, 12, 0.3);
        }
    }

    private PiercingStrikeMechanic strongest(final Player player, final LivingEntity target, final boolean projectile,
        final double damage, final double armor, final double toughness) {
        final var equipment = EquipmentSetEvaluator.snapshot(player, ids);
        PiercingStrikeMechanic best = null;
        for (final EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            final String itemId = equipment.get(slot);
            final PiercingStrikeMechanic mechanic = itemId == null ? null : mechanics.apply(itemId);
            if (mechanic == null || projectile && mechanic.meleeOnly() || !mechanic.accepts(player, target)
                || best != null && mechanic.expected(damage, armor, toughness)
                <= best.expected(damage, armor, toughness)) {
                continue;
            }
            if (EquipmentConditions.matches(player, mechanic.slot(), slot, mechanic.limits(), mechanic.sets(),
                equipment, memberships)) {
                best = mechanic;
            }
        }
        return best;
    }

    private boolean onCooldown(final Player attacker, final LivingEntity target) {
        final Integer until = cooldowns.get(new Pair(attacker.getUniqueId(), target.getUniqueId()));
        return until != null && ticks.getAsInt() < until;
    }

    private static double value(final LivingEntity target, final Attribute attribute) {
        final AttributeInstance instance = target.getAttribute(attribute);
        return instance == null ? 0 : instance.getValue();
    }

    @EventHandler
    public void onQuit(final PlayerQuitEvent event) {
        final UUID id = event.getPlayer().getUniqueId();
        cooldowns.keySet().removeIf(pair -> pair.attacker().equals(id) || pair.target().equals(id));
    }

    @Override
    public void close() {
        pending.clear();
        cooldowns.clear();
    }
}
