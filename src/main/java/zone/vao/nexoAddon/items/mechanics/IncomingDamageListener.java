package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.craftbukkit.entity.CraftLivingEntity;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.craftbukkit.potion.CraftPotionUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.EventTriggerMechanic.OnDamage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;

/** The deferred half of event_trigger.on_damage; all inventory/effect work stays on the player's thread. */
public final class IncomingDamageListener implements Listener {
    private static final List<EquipmentSlot> SLOTS = List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND,
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

    private record Key(UUID player, String itemId) {}
    private record Equipped(String itemId, OnDamage reaction, EquipmentSlot slot, Object instance) {}

    // Event has identity equality. Weak keys keep duplicate dispatches from rerolling without retaining old hits.
    private final Map<EntityDamageEvent, Boolean> handled = Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<Key, Long> cooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Object> sessions = new ConcurrentHashMap<>();
    private final Set<UUID> processing = ConcurrentHashMap.newKeySet();
    private final Function<ItemStack, String> itemId;
    private final Function<String, EventTriggerMechanic> mechanics;
    private final Function<ItemStack, Object> identity;
    private final BiConsumer<Player, Runnable> later;
    private final LongSupplier clock;
    private final DoubleSupplier random;
    private final BiPredicate<Player, PotionEffect> applyEffect;
    private java.util.function.Consumer<EntityDamageEvent> settleGuard = event -> {};

    public IncomingDamageListener(DamageGuardListener guard) {
        this();
        settleGuard = guard::beforeReactions;
    }

    IncomingDamageListener(Function<ItemStack, String> itemId, Function<String, EventTriggerMechanic> mechanics,
                           Function<ItemStack, Object> identity, BiConsumer<Player, Runnable> later,
                           LongSupplier clock, DoubleSupplier random, BiPredicate<Player, PotionEffect> applyEffect,
                           DamageGuardListener guard) {
        this(itemId, mechanics, identity, later, clock, random, applyEffect);
        settleGuard = guard::beforeReactions;
    }

    public IncomingDamageListener() {
        this(NexoItems::idFromItem, id -> {
            Mechanics mechanic = NexoAddon.getInstance().getMechanics().get(id);
            return mechanic == null ? null : mechanic.getEventTriggerMechanic();
        }, CraftItemStack::unwrap,
            (player, action) -> NexoAddon.getInstance().getFoliaLib().getScheduler()
                .runAtEntityLater(player, task -> action.run(), 1L),
            System::currentTimeMillis, () -> ThreadLocalRandom.current().nextDouble(), IncomingDamageListener::applyEffect);
    }

    IncomingDamageListener(Function<ItemStack, String> itemId, Function<String, EventTriggerMechanic> mechanics,
                           Function<ItemStack, Object> identity, BiConsumer<Player, Runnable> later,
                           LongSupplier clock, DoubleSupplier random, BiPredicate<Player, PotionEffect> applyEffect) {
        this.itemId = itemId;
        this.mechanics = mechanics;
        this.identity = identity;
        this.later = later;
        this.clock = clock;
        this.random = random;
        this.applyEffect = applyEffect;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || processing.contains(player.getUniqueId())
            || handled.putIfAbsent(event, Boolean.TRUE) != null) return;

        List<Equipped> equipped = new ArrayList<>();
        for (EquipmentSlot slot : SLOTS) {
            ItemStack item = player.getInventory().getItem(slot);
            if (item == null || item.getType().isAir() || item.getAmount() <= 0) continue;
            String id = itemId.apply(item);
            EventTriggerMechanic mechanic = id == null ? null : mechanics.apply(id);
            OnDamage reaction = mechanic == null ? null : mechanic.onDamage();
            if (reaction != null && slotMatches(reaction.slot(), slot)) {
                equipped.add(new Equipped(id, reaction, slot, identity.apply(item)));
            }
        }
        if (equipped.isEmpty()) return;
        UUID playerId = player.getUniqueId();
        Object session = sessions.computeIfAbsent(playerId, ignored -> new Object());
        // Paper 26.1.2 build 59: actuallyHurt checks cancellation AFTER the whole handler list,
        // then applies getFinalDamage to health. MONITOR itself is still inside that list.
        later.accept(player, () -> complete(event, player, session, equipped));
    }

    private void complete(EntityDamageEvent event, Player player, Object session, List<Equipped> equipped) {
        settleGuard.accept(event);
        UUID playerId = player.getUniqueId();
        double damage = event.getFinalDamage();
        if (sessions.get(playerId) != session || !alive(player) || event.isCancelled()
            || !Double.isFinite(damage) || damage <= 0 || !processing.add(playerId)) return;
        try {
            Set<String> evaluated = new HashSet<>();
            for (Equipped source : equipped) {
                OnDamage reaction = source.reaction();
                if (evaluated.contains(source.itemId()) || damage < reaction.minDamage()
                    || (!reaction.causes().isEmpty() && !reaction.causes().contains(event.getCause()))) continue;
                // Reloads invalidate the captured configuration, rather than executing stale reactions.
                EventTriggerMechanic current = mechanics.apply(source.itemId());
                if (current == null || current.onDamage() != reaction || !alive(player)
                    || !reaction.limits().isAllowedFor(player)) continue;
                ItemStack item = boundItem(player, source);
                if (item == null || (reaction.limits().hasUses() && reaction.limits().getUses(item) <= 0)) continue;

                // Same reaction in both hands: choose the first still bound, usable source; roll only once.
                evaluated.add(source.itemId());
                Key key = new Key(playerId, source.itemId());
                long now = clock.getAsLong();
                Long until = cooldowns.get(key);
                if (until != null && now < until) continue;
                if (until != null) cooldowns.remove(key, until);
                if (reaction.chance() <= 0 || (reaction.chance() < 1 && random.getAsDouble() >= reaction.chance())) continue;

                // Stage the debit before effects. EMPTY never applies effects; LAST_USE still does.
                ItemStack charged = item.clone();
                MechanicLimits.UseResult use = reaction.limits().tryUse(charged);
                if (use == MechanicLimits.UseResult.EMPTY || !debitPrepared(reaction.limits(), item, charged, use)) continue;
                boolean success = false;
                for (OnHitMechanic.OnHitEffect effect : reaction.effects()) {
                    success |= applyEffect.test(player, new PotionEffect(effect.type(),
                        effect.durationSeconds() * 20, effect.amplifier()));
                }
                // Potion events may cancel all effects or synchronously change inventory/player state.
                if (!success || !alive(player) || sessions.get(playerId) != session) continue;
                ItemStack bound = boundItem(player, source);
                if (bound != null && reaction.limits().hasUses()) {
                    // Craft mirrors mutate the actual NMS stack. Preserve its identity for other queued hits;
                    // setItem would replace it with a copy. Never write the staged item over a replacement.
                    if (!bound.setItemMeta(charged.getItemMeta())) continue;
                    bound.setAmount(charged.getAmount());
                }
                if (reaction.cooldownSeconds() > 0) {
                    cooldowns.put(key, clock.getAsLong() + reaction.cooldownSeconds() * 1000L);
                }
            }
        } finally {
            processing.remove(playerId);
        }
    }

    private ItemStack boundItem(Player player, Equipped source) {
        ItemStack item = player.getInventory().getItem(source.slot());
        return item != null && !item.getType().isAir() && item.getAmount() > 0
            && source.itemId().equals(itemId.apply(item)) && identity.apply(item) == source.instance() ? item : null;
    }

    private static boolean alive(Player player) {
        return player.isOnline() && player.isValid() && !player.isDead() && player.getHealth() > 0;
    }

    static boolean debitPrepared(MechanicLimits limits, ItemStack original, ItemStack charged,
                                         MechanicLimits.UseResult result) {
        if (!limits.hasUses()) return true;
        if (result == MechanicLimits.UseResult.USED || (result == MechanicLimits.UseResult.LAST_USE
            && limits.uses().onEmpty() == MechanicLimits.OnEmpty.KEEP)) {
            return charged.getAmount() == original.getAmount()
                && limits.getUses(charged) == limits.getUses(original) - 1;
        }
        if (result != MechanicLimits.UseResult.LAST_USE) return false;
        if (limits.uses().onEmpty() == MechanicLimits.OnEmpty.CONSUME && original.getAmount() > 1) {
            return charged.getAmount() == original.getAmount() - 1
                && limits.getUses(charged) == limits.getMax(original);
        }
        return charged.getAmount() == 0;
    }

    private static boolean applyEffect(Player player, PotionEffect effect) {
        // In the pinned Paper build CraftLivingEntity.addPotionEffect unconditionally returns true,
        // even if EntityPotionEffectEvent was cancelled. Use the underlying, truthful result while
        // preserving the same Bukkit event/cause and vanilla effect merge behavior.
        return ((CraftLivingEntity) player).getHandle().addEffect(CraftPotionUtil.fromBukkit(effect),
            EntityPotionEffectEvent.Cause.PLUGIN);
    }

    static boolean slotMatches(String configured, EquipmentSlot slot) {
        return switch (configured) {
            case "any" -> slot == EquipmentSlot.HAND || slot == EquipmentSlot.OFF_HAND;
            case "mainhand" -> slot == EquipmentSlot.HAND;
            case "offhand" -> slot == EquipmentSlot.OFF_HAND;
            case "armor_head" -> slot == EquipmentSlot.HEAD;
            case "armor_chest" -> slot == EquipmentSlot.CHEST;
            case "armor_legs" -> slot == EquipmentSlot.LEGS;
            case "armor_feet" -> slot == EquipmentSlot.FEET;
            default -> false;
        };
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sessions.remove(event.getPlayer().getUniqueId());
        // Keep unexpired cooldowns over a relog; no pending task may follow into the next session.
        long now = clock.getAsLong();
        cooldowns.entrySet().removeIf(entry -> entry.getValue() <= now);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        sessions.remove(event.getEntity().getUniqueId());
    }
}
