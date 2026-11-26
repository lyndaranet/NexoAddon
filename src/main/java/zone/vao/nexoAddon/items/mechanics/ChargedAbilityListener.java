package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoItems;
import com.nexomc.nexo.api.events.custom_block.NexoBlockBreakEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

import static zone.vao.nexoAddon.items.mechanics.ChargedAbilityMechanic.Ability;
import static zone.vao.nexoAddon.items.mechanics.ChargedAbilityMechanic.Kind;

/** Settled event receipts, one deferred batch per player; no polling or automatic trigger retries. */
public final class ChargedAbilityListener implements Listener, AutoCloseable {
    private record Receipt(Object key, BooleanSupplier valid, Kind kind, Material material, String blockId,
                           EntityType target, EntityDamageEvent.DamageCause cause, DoubleSupplier damage,
                           List<Ability> abilities) {}
    private static final class State {
        final Map<String, Integer> charges = new HashMap<>();
        final List<Receipt> pending = new ArrayList<>();
        Runnable cancel;
    }

    // A nested event is rejected when observed, not merely when its deferred callback runs.
    private static final ThreadLocal<Boolean> EXECUTING = new ThreadLocal<>();
    private final Map<UUID, State> states = new HashMap<>();
    private final Set<Event> handled = Collections.newSetFromMap(new WeakHashMap<>());
    private final Set<String> warned = new HashSet<>();
    private final Function<ItemStack, String> itemId;
    private final Function<String, ChargedAbilityMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final Function<Block, String> blockId;
    private final BiFunction<Player, Runnable, Runnable> later;
    private final BiPredicate<Player, PotionEffect> applyEffect;
    private final LongSupplier clock;
    private final Consumer<String> warning;
    private final Consumer<EntityDamageEvent> settleGuard;
    private AbsorptionShieldManager shields;
    private Function<ItemStack, Object> identity = item -> item;
    private boolean closed;

    public ChargedAbilityListener(DamageGuardListener guard) {
        this(NexoItems::idFromItem, id -> {
            Mechanics m = NexoAddon.getInstance().getMechanics().get(id);
            return m == null ? null : m.getChargedAbilityMechanic();
        }, ItemMechanics::memberships, block -> {
            var custom = NexoBlocks.customBlockMechanic(block);
            return custom == null ? null : custom.getItemID();
        }, (player, action) -> {
            var task = NexoAddon.getInstance().getFoliaLib().getScheduler().runAtEntityLater(player, action, 1L);
            return task::cancel;
        }, (player, effect) -> PotionApplications.apply(player, effect, EntityPotionEffectEvent.Cause.PLUGIN),
            System::currentTimeMillis, message -> NexoAddon.getInstance().getLogger().warning(message), guard::beforeReactions);
    }

    public ChargedAbilityListener(DamageGuardListener guard, AbsorptionShieldManager shields) {
        this(guard);
        this.shields = shields;
        this.identity = CraftItemStack::unwrap;
    }

    void attachShields(AbsorptionShieldManager shields) { this.shields = shields; }
    void attachShields(AbsorptionShieldManager shields, Function<ItemStack, Object> identity) { this.shields = shields; this.identity = identity; }

    ChargedAbilityListener(Function<ItemStack, String> itemId, Function<String, ChargedAbilityMechanic> mechanics,
                           Function<String, Set<String>> memberships, Function<Block, String> blockId,
                           BiFunction<Player, Runnable, Runnable> later, BiPredicate<Player, PotionEffect> applyEffect,
                           LongSupplier clock, Consumer<String> warning, Consumer<EntityDamageEvent> settleGuard) {
        this.itemId = itemId; this.mechanics = mechanics; this.memberships = memberships; this.blockId = blockId;
        this.later = later; this.applyEffect = applyEffect; this.clock = clock; this.warning = warning; this.settleGuard = settleGuard;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent event) {
        if (!observe(event)) return;
        Block block = event.getBlock();
        if (event instanceof HarvestContext.BreakAttempt harvest) {
            enqueue(event.getPlayer(), harvest, harvest::successful, Kind.BLOCK_BREAK, block.getType(), null,
                null, null, () -> 0);
            return;
        }
        Material before = block.getType();
        if (!before.isAir()) enqueue(event.getPlayer(), block,
            () -> !event.isCancelled() && (HarvestContext.confirmed(event) || block.getType() != before),
            Kind.BLOCK_BREAK, before, blockId.apply(block), null, null, () -> 0);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onNexoBreak(NexoBlockBreakEvent event) {
        if (!observe(event)) return;
        captureBreak(event.getPlayer(), event.getBlock(), event.getMechanic().getItemID(), event::isCancelled);
    }

    private void captureBreak(Player player, Block block, String id, BooleanSupplier cancelled) {
        Material before = block.getType();
        if (before.isAir()) return;
        enqueue(player, block, () -> !cancelled.getAsBoolean() && block.getType() != before,
            Kind.BLOCK_BREAK, before, id, null, null, () -> 0);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (TriggerEvents.secondary(event)) return;
        if (!(event.getEntity() instanceof LivingEntity) || !observe(event)) return;
        Entity attacker = event instanceof EntityDamageByEntityEvent hit ? attacker(hit.getDamager()) : null;
        BooleanSupplier valid = () -> {
            settleGuard.accept(event);
            return TriggerEvents.effectiveDamage(event);
        };
        if (attacker instanceof Player player && !player.equals(event.getEntity())) {
            enqueue(player, event, valid, Kind.HIT, null, null, event.getEntity().getType(), event.getCause(), event::getFinalDamage);
        }
        if (event.getEntity() instanceof Player player) {
            enqueue(player, event, valid, Kind.DAMAGE, null, null, attacker == null ? null : attacker.getType(), event.getCause(), event::getFinalDamage);
        }
    }

    private static Entity attacker(Entity entity) {
        return entity instanceof Projectile projectile ? projectile.getShooter() instanceof Entity shooter ? shooter : null : entity;
    }

    private boolean observe(Event event) {
        return !closed && !TriggerEvents.reacting() && !Boolean.TRUE.equals(EXECUTING.get()) && handled.add(event);
    }

    private void enqueue(Player player, Object key, BooleanSupplier valid, Kind kind, Material material, String id,
                         EntityType target, EntityDamageEvent.DamageCause cause, DoubleSupplier damage) {
        if (!alive(player)) return;
        List<Ability> abilities = active(player).values().stream().map(ChargedAbilityMechanic::ability)
            .filter(a -> a.triggers().stream().anyMatch(t -> t.on() == kind))
            .filter(a -> a.chargeDuringCooldown() || !cooling(player, a)).toList();
        if (abilities.isEmpty()) return;
        State state = states.computeIfAbsent(player.getUniqueId(), ignored -> new State());
        state.pending.add(new Receipt(key, valid, kind, material, id, target, cause, damage, abilities));
        if (state.cancel == null) state.cancel = later.apply(player, () -> complete(player, state));
    }

    private Map<String, ChargedAbilityMechanic> active(Player player) {
        Map<EquipmentSlot, String> equipment = EquipmentSetEvaluator.snapshot(player, itemId);
        Map<String, ChargedAbilityMechanic> active = new LinkedHashMap<>();
        for (EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            String id = equipment.get(slot);
            ChargedAbilityMechanic m = id == null ? null : mechanics.apply(id);
            if (m != null && EquipmentConditions.matches(player, m.slot(), slot, m.limits(), m.sets(), equipment, memberships)) {
                active.putIfAbsent(m.ability().id(), m);
            }
        }
        return active;
    }

    private void complete(Player player, State state) {
        if (closed || states.get(player.getUniqueId()) != state) return;
        state.cancel = null;
        List<Receipt> receipts = new ArrayList<>(state.pending);
        state.pending.clear();
        Map<Object, Set<String>> counted = new HashMap<>();
        Set<String> failed = new HashSet<>();
        for (Receipt receipt : receipts) {
            if (states.get(player.getUniqueId()) != state || !alive(player)) return;
            if (!receipt.valid.getAsBoolean()) continue;
            for (Ability ability : receipt.abilities) {
                ChargedAbilityMechanic source = active(player).get(ability.id());
                if (source == null || !source.ability().equals(ability)
                    || ability.triggers().stream().noneMatch(t -> t.matches(receipt.kind, receipt.material, receipt.blockId,
                        receipt.target, receipt.cause, receipt.damage.getAsDouble()))) continue;
                if (!counted.computeIfAbsent(receipt.key, ignored -> new HashSet<>()).add(ability.id())) continue;
                boolean cooling = cooling(player, ability);
                if (cooling && !ability.chargeDuringCooldown()) continue;
                int charges = state.charges.getOrDefault(ability.id(), 0);
                if (charges < ability.threshold()) charges++;
                state.charges.put(ability.id(), charges);
                if (charges < ability.threshold() || cooling || failed.contains(ability.id())) continue;
                boolean success = execute(player, ability, state, source);
                if (success) {
                    // A synchronous potion listener may log out/kill/reload. Never resurrect its old state,
                    // but an accepted action still earns its persistent cooldown.
                    if (ability.cooldownSeconds() > 0) PersistentCooldowns.start(player,
                        PersistentCooldowns.key("charged_ability", ability.id()), clock.getAsLong() + ability.cooldownSeconds() * 1000L);
                    if (states.get(player.getUniqueId()) == state) state.charges.remove(ability.id());
                } else failed.add(ability.id()); // no automatic retry, at most one failed attempt per batch
                if (closed || states.get(player.getUniqueId()) != state || !alive(player)) return;
            }
        }
    }

    private boolean execute(Player player, Ability ability, State state, ChargedAbilityMechanic source) {
        EXECUTING.set(true);
        try {
            BooleanSupplier bound = ability.shield() == null ? () -> true : binding(player, source);
            return EquippedActions.execute(player, ability.effects(), ability.shield(), shields, "charged:" + ability.id(),
                () -> !closed && states.get(player.getUniqueId()) == state && alive(player) && bound.getAsBoolean(),
                applyEffect, error -> {
                    if (warned.add(ability.id())) warning.accept("charged_ability '" + ability.id() + "': action failed: " + error);
                });
        } finally { EXECUTING.remove(); }
    }

    private BooleanSupplier binding(Player player, ChargedAbilityMechanic source) {
        for (EquipmentSlot physical : EquipmentSetEvaluator.SLOTS) {
            ItemStack item = player.getInventory().getItem(physical);
            if (item == null || item.getAmount() <= 0 || item.getType().isAir()) continue;
            String id = itemId.apply(item);
            if (id != null && mechanics.apply(id) == source && EquipmentConditions.slotMatches(source.slot(), physical)) {
                return EquipmentBinding.capture(player, physical, id, source.slot(), source.limits(), source.sets(), itemId,
                    identity, memberships, () -> mechanics.apply(id) == source);
            }
        }
        return () -> false;
    }

    private boolean cooling(Player player, Ability ability) {
        return PersistentCooldowns.active(player, PersistentCooldowns.key("charged_ability", ability.id()), clock.getAsLong());
    }

    private static boolean alive(Player player) {
        return player.isOnline() && player.isValid() && !player.isDead() && player.getHealth() > 0;
    }

    int charges(Player player, String id) {
        State state = states.get(player.getUniqueId());
        return state == null ? 0 : state.charges.getOrDefault(id, 0);
    }

    private void reset(Player player) {
        State state = states.remove(player.getUniqueId());
        if (state != null && state.cancel != null) state.cancel.run();
    }

    public void reload() {
        states.values().forEach(state -> { if (state.cancel != null) state.cancel.run(); });
        states.clear();
        warned.clear();
        // Keep handled receipts and all PDC deadlines: redispatch/reload cannot replay old events.
    }

    @Override public void close() { closed = true; reload(); }
    @EventHandler public void onQuit(PlayerQuitEvent event) { reset(event.getPlayer()); }
    @EventHandler public void onDeath(PlayerDeathEvent event) { reset(event.getEntity()); }
}
