package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.Bukkit;
import org.bukkit.block.Biome;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Unabhängige Event-Trigger: {@code on_kill}, {@code damage_modifier} und
 * {@code on_damage} (Reaktionen auf abgeschlossenen eingehenden Spielerschaden).
 */
public record EventTriggerMechanic(@Nullable OnKill onKill, @Nullable DamageModifier damageModifier,
                                  @Nullable OnDamage onDamage) {

    public EventTriggerMechanic(@Nullable OnKill onKill, @Nullable DamageModifier damageModifier) {
        this(onKill, damageModifier, null);
    }

    public static final String TIME_ANY = "any";
    public static final String TIME_DAY = "day";
    public static final String TIME_NIGHT = "night";

    public record KillEffect(PotionEffectType type, int amplifier, int durationSeconds, double chance) {
    }

    /** Incoming damage: one roll for the entire reaction, effects always target the injured player. */
    public record OnDamage(String slot, Set<DamageCause> causes, double minDamage, double chance,
                           int cooldownSeconds, List<OnHitMechanic.OnHitEffect> effects, MechanicLimits limits) {
    }

    /** Leerer {@code mobFilter} bedeutet alle Wesen. */
    public record OnKill(Set<EntityType> mobFilter, boolean includePlayers, int cooldownSeconds,
                         List<KillEffect> effects, List<String> commands) {
    }

    /** Leerer {@code mobFilter} / {@code biomes} bedeutet keine Einschränkung. */
    public record DamageModifier(String worldTime, double factor, Set<EntityType> mobFilter, Set<Biome> biomes) {
    }

    public static class EventTriggerMechanicListener implements Listener {

        private static final Map<String, Long> cooldowns = new HashMap<>();
        // Guards against on_kill commands/effects causing further damage or kill events that re-enter this
        // mechanic. Held until the (next-tick) commands have run.
        private static final Set<UUID> processing = new HashSet<>();

        @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
        public void onDamage(EntityDamageByEntityEvent event) {
            if (TriggerEvents.secondary(event)) return;
            if (!(event.getDamager() instanceof Player player) || !(event.getEntity() instanceof LivingEntity target)) {
                return;
            }
            if (processing.contains(player.getUniqueId())) {
                return;
            }
            Resolved resolved = resolve(player);
            if (resolved == null || resolved.mechanic().damageModifier() == null) {
                return;
            }
            DamageModifier modifier = resolved.mechanic().damageModifier();
            if (!matches(modifier, player, target)) {
                return;
            }
            // getDamage() is the raw base damage of the hit; setDamage() rescales the vanilla reductions
            // (armor, resistance, ...) from it, so only the base is multiplied.
            event.setDamage(event.getDamage() * modifier.factor());
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onDeath(EntityDeathEvent event) {
            if (TriggerEvents.reacting()) return;
            LivingEntity victim = event.getEntity();
            Player player = victim.getKiller();
            if (player == null || processing.contains(player.getUniqueId())) {
                return;
            }
            Resolved resolved = resolve(player);
            if (resolved == null || resolved.mechanic().onKill() == null) {
                return;
            }
            OnKill onKill = resolved.mechanic().onKill();
            if (victim instanceof Player && !onKill.includePlayers()) {
                return;
            }
            if (!onKill.mobFilter().isEmpty() && !onKill.mobFilter().contains(victim.getType())) {
                return;
            }

            String cooldownKey = player.getUniqueId() + ":" + resolved.itemId();
            long now = System.currentTimeMillis();
            Long last = cooldowns.get(cooldownKey);
            if (last != null && (now - last) < onKill.cooldownSeconds() * 1000L) {
                return;
            }
            if (onKill.cooldownSeconds() > 0) {
                cooldowns.put(cooldownKey, now);
            }

            trigger(player, victim, onKill);
        }

        private static void trigger(Player player, LivingEntity victim, OnKill onKill) {
            UUID playerId = player.getUniqueId();
            processing.add(playerId);
            boolean releaseLater = false;
            try {
                for (KillEffect effect : onKill.effects()) {
                    if (effect.chance() < 1.0 && ThreadLocalRandom.current().nextDouble() >= effect.chance()) {
                        continue;
                    }
                    player.addPotionEffect(new PotionEffect(
                        effect.type(), effect.durationSeconds() * 20, effect.amplifier()));
                }

                if (!onKill.commands().isEmpty()) {
                    String playerName = player.getName();
                    String targetName = victim.getName();
                    List<String> commands = onKill.commands().stream()
                        .map(raw -> raw.replace("{player}", playerName).replace("{target}", targetName))
                        .toList();
                    releaseLater = true;
                    NexoAddon.getInstance().getFoliaLib().getScheduler().runNextTick(t -> {
                        try {
                            for (String command : commands) {
                                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
                            }
                        } finally {
                            processing.remove(playerId);
                        }
                    });
                }
            } finally {
                if (!releaseLater) {
                    processing.remove(playerId);
                }
            }
        }

        private static boolean matches(DamageModifier modifier, Player player, LivingEntity target) {
            if (!modifier.mobFilter().isEmpty() && !modifier.mobFilter().contains(target.getType())) {
                return false;
            }
            // Same day/night split as passive_effect.
            String worldTime = modifier.worldTime();
            if (!TIME_ANY.equals(worldTime)) {
                boolean isDay = player.getWorld().getTime() < 12000L;
                if (TIME_DAY.equals(worldTime) && !isDay) {
                    return false;
                }
                if (TIME_NIGHT.equals(worldTime) && isDay) {
                    return false;
                }
            }
            return modifier.biomes().isEmpty() || modifier.biomes().contains(player.getLocation().getBlock().getBiome());
        }

        private record Resolved(String itemId, EventTriggerMechanic mechanic) {
        }

        @Nullable
        private static Resolved resolve(Player player) {
            ItemStack weapon = player.getEquipment().getItemInMainHand();
            String itemId = NexoItems.idFromItem(weapon);
            if (itemId == null) {
                return null;
            }
            Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(itemId);
            if (mechanics == null || mechanics.getEventTriggerMechanic() == null) {
                return null;
            }
            return new Resolved(itemId, mechanics.getEventTriggerMechanic());
        }
    }
}
