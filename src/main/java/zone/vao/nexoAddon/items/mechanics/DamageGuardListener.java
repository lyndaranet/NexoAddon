package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.NamespacedKey;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;

/** Applies protection during dispatch, reserves resources, then settles after the entire handler list. */
@SuppressWarnings("deprecation") // Pinned Paper 26.1.2: individual modifiers avoid nonlinear base-damage recalculation.
public final class DamageGuardListener implements Listener, AutoCloseable {
    private static final NamespacedKey INSTANCE = new NamespacedKey("nexoaddon", "damage_guard_instance");
    private static final List<EquipmentSlot> SLOTS = List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND,
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
    private record Key(UUID player, String itemId) {}
    private record Candidate(String id, DamageGuardMechanic guard, ItemStack item, Object instance,
                             EquipmentSlot slot, boolean activeWindow) {}
    private record Activation(Candidate source, Key key, double before, double after, long startedAt, long generation) {}
    private record Protection(Candidate source, long until) {}
    private record BoundItem(ItemStack item, Item dropped) {}

    private static final class State {
        final Map<EntityDamageEvent, Activation> pending = new IdentityHashMap<>();
        final Map<String, Item> drops = new HashMap<>();
        final List<ItemStack> transfers = new ArrayList<>();
    }

    private final Map<UUID, State> states = new ConcurrentHashMap<>();
    private final Map<String, Integer> reservations = new ConcurrentHashMap<>();
    private final Map<Key, Long> cooldowns = new ConcurrentHashMap<>();
    private final Map<Key, Protection> windows = new ConcurrentHashMap<>();
    private final Map<UUID, Runnable> watchers = new ConcurrentHashMap<>();
    private final Map<EntityDamageEvent, Boolean> handled = Collections.synchronizedMap(new WeakHashMap<>());
    private final Function<ItemStack, String> itemId;
    private final Function<String, DamageGuardMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final Function<ItemStack, Object> identity;
    private final BiConsumer<Player, Runnable> later;
    private final LongSupplier clock;
    private final DoubleSupplier random;
    private final BiFunction<Player, Runnable, Runnable> watch;
    private volatile long generation;
    private volatile boolean closed;

    public DamageGuardListener() {
        this(NexoItems::idFromItem, id -> {
            Mechanics mechanic = NexoAddon.getInstance().getMechanics().get(id);
            return mechanic == null ? null : mechanic.getDamageGuardMechanic();
        }, CraftItemStack::unwrap, (player, action) -> NexoAddon.getInstance().getFoliaLib().getScheduler()
            .runAtEntityLater(player, task -> action.run(), 1L), System::currentTimeMillis,
            () -> ThreadLocalRandom.current().nextDouble(), id -> {
                Mechanics mechanic = NexoAddon.getInstance().getMechanics().get(id);
                return mechanic == null ? Set.of() : mechanic.getEquipmentSets();
            }, (player, action) -> {
                var task = NexoAddon.getInstance().getFoliaLib().getScheduler().runAtEntityTimer(player, action, 1L, 1L);
                return task::cancel;
            });
    }

    DamageGuardListener(Function<ItemStack, String> itemId, Function<String, DamageGuardMechanic> mechanics,
                        Function<ItemStack, Object> identity, BiConsumer<Player, Runnable> later,
                        LongSupplier clock, DoubleSupplier random) {
        this(itemId, mechanics, identity, later, clock, random, id -> Set.of(), (player, action) -> () -> {});
    }

    DamageGuardListener(Function<ItemStack, String> itemId, Function<String, DamageGuardMechanic> mechanics,
                        Function<ItemStack, Object> identity, BiConsumer<Player, Runnable> later,
                        LongSupplier clock, DoubleSupplier random, Function<String, Set<String>> memberships,
                        BiFunction<Player, Runnable, Runnable> watch) {
        this.itemId = itemId;
        this.mechanics = mechanics;
        this.identity = identity;
        this.later = later;
        this.clock = clock;
        this.random = random;
        this.memberships = memberships;
        this.watch = watch;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (closed || !(event.getEntity() instanceof Player player) || event.isCancelled()
            || handled.putIfAbsent(event, Boolean.TRUE) != null) return;
        double before = event.getFinalDamage();
        if (!Double.isFinite(before) || before <= 0) return;
        UUID uuid = player.getUniqueId();
        State state = states.computeIfAbsent(uuid, ignored -> new State());
        long now = clock.getAsLong();
        Map<EquipmentSlot, String> equipment = EquipmentSetEvaluator.snapshot(player, itemId);
        refresh(player, equipment, now);
        Candidate best = null;
        for (EquipmentSlot slot : SLOTS) {
            ItemStack item = player.getInventory().getItem(slot);
            if (item == null || item.getType().isAir() || item.getAmount() <= 0) continue;
            String id = itemId.apply(item);
            DamageGuardMechanic guard = id == null ? null : mechanics.apply(id);
            if (guard == null || guard.multiplier() >= 1 || guard.chance() <= 0
                || !EquipmentConditions.matches(player, guard.slot(), slot, guard.limits(), guard.sets(), equipment, memberships)) continue;
            Key key = new Key(uuid, id);
            Protection protection = windows.get(key);
            if (protection != null) {
                if (protection.source().slot() != slot || !guard.window().protectedCauses().contains(event.getCause())) continue;
                if (best == null || guard.multiplier() < best.guard().multiplier()) best = protection.source();
                continue;
            }
            if (guard.window() == null ? !guard.causes().isEmpty() && !guard.causes().contains(event.getCause())
                : !guard.window().triggerCauses().contains(event.getCause())) continue;
            if (onCooldown(player, key, now)) continue;
            // An unsettled successful roll reserves the cooldown as well, across copies of this Nexo ID.
            if ((guard.cooldownSeconds() > 0 || guard.window() != null)
                && state.pending.values().stream().anyMatch(a -> a.key().equals(key))) continue;
            String token = token(item);
            Object instance = token == null ? identity.apply(item) : token;
            int reserved = token == null ? 0 : reservations.getOrDefault(token, 0);
            if (guard.limits().hasUses() && guard.limits().getUses(item) <= reserved) continue;
            if (guard.limits().hasUses()) {
                ItemStack prepared = item.clone();
                MechanicLimits.UseResult result = guard.limits().tryUse(prepared);
                if (result == MechanicLimits.UseResult.EMPTY
                    || !IncomingDamageListener.debitPrepared(guard.limits(), item, prepared, result)) continue;
            }
            // Strict comparison keeps the fixed physical slot order for ties. No stacking or fallback roll.
            if (best == null || guard.multiplier() < best.guard().multiplier()) {
                best = new Candidate(id, guard, item, instance, slot, false);
            }
        }
        if (best == null) {
            if (state.pending.isEmpty()) states.remove(uuid, state);
            return;
        }
        DamageGuardMechanic guard = best.guard();
        if (best.activeWindow()) {
            scale(event, guard.multiplier());
            if (state.pending.isEmpty()) states.remove(uuid, state);
            return;
        }
        if (guard.chance() < 1 && random.getAsDouble() >= guard.chance()) {
            if (state.pending.isEmpty()) states.remove(uuid, state);
            return;
        }
        if ((guard.limits().hasUses() || guard.window() != null) && !(best.instance() instanceof String)) {
            // Inventory transfers can copy NMS stacks. A private PDC identity follows the actual source
            // through such moves; an unrelated copy of the same Nexo ID never inherits this identity.
            ItemMeta meta = best.item().getItemMeta();
            if (meta == null) {
                if (state.pending.isEmpty()) states.remove(uuid, state);
                return;
            }
            String token = UUID.randomUUID().toString();
            meta.getPersistentDataContainer().set(INSTANCE, PersistentDataType.STRING, token);
            if (!best.item().setItemMeta(meta)) {
                if (state.pending.isEmpty()) states.remove(uuid, state);
                return;
            }
            best = new Candidate(best.id(), guard, best.item(), token, best.slot(), false);
        }
        if (guard.limits().hasUses()) {
            int available = guard.limits().getUses(best.item());
            boolean[] acquired = {false};
            reservations.compute((String) best.instance(), (token, count) -> {
                int current = count == null ? 0 : count;
                if (current >= available) return count;
                acquired[0] = true;
                return current + 1;
            });
            if (!acquired[0]) {
                if (state.pending.isEmpty()) states.remove(uuid, state);
                return;
            }
        }
        // Scale the ALREADY computed damage contributions together, including absorption.
        // setDamage(double) would instead recompute armor etc. from a different raw damage.
        if (guard.window() == null || guard.window().protectTrigger()) scale(event, guard.multiplier());
        Activation activation = new Activation(best, new Key(uuid, best.id()), before, event.getFinalDamage(), now, generation);
        state.pending.put(event, activation);
        later.accept(player, () -> complete(event));
    }

    private static void scale(EntityDamageEvent event, double multiplier) {
        for (DamageModifier modifier : DamageModifier.values()) {
            if (event.isApplicable(modifier)) event.setDamage(modifier,
                multiplier == 0 ? 0 : event.getDamage(modifier) * multiplier);
        }
    }

    /** Also called before event_trigger.on_damage so that it cannot spend our reserved last use first. */
    void complete(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        State state = states.get(player.getUniqueId());
        if (state == null) return;
        Activation activation = state.pending.remove(event);
        if (activation == null) return;
        Candidate source = activation.source();
        try {
            double damage = event.getFinalDamage();
            boolean protectsTrigger = source.guard().window() == null || source.guard().window().protectTrigger();
            if (event.isCancelled() || !Double.isFinite(damage) || damage < 0) return;
            if (protectsTrigger ? damage >= activation.before() || (damage == 0 && activation.after() != 0) : damage <= 0) return;
            // Resolve the source by its private instance token; never charge a slot replacement by Nexo ID alone.
            // A slot replacement, reload, death or quit cannot redirect or erase a protection already delivered.
            BoundItem binding = findSource(player, source, state);
            ItemStack original = binding.item();
            MechanicLimits limits = source.guard().limits();
            if (original.getAmount() <= 0 || original.getType().isAir()) {
                // Vanilla may break armor or consume a vanilla totem after dispatch. The actual
                // source is already gone; do not redirect its debit, but retain the successful cooldown.
                confirm(player, activation);
                return;
            }
            ItemStack charged = original.clone();
            MechanicLimits.UseResult result = limits.tryUse(charged);
            if (result == MechanicLimits.UseResult.EMPTY
                || !IncomingDamageListener.debitPrepared(limits, original, charged, result)) return;
            if (limits.hasUses()) {
                if (!original.setItemMeta(charged.getItemMeta())) return;
                original.setAmount(charged.getAmount());
                if (binding.dropped() != null) {
                    if (original.getAmount() == 0) binding.dropped().remove();
                    else binding.dropped().setItemStack(original);
                }
            }
            confirm(player, activation);
        } finally {
            if (source.guard().limits().hasUses()) {
                reservations.computeIfPresent((String) source.instance(), (key, count) -> count == 1 ? null : count - 1);
            }
            if (state.pending.isEmpty()) states.remove(player.getUniqueId(), state);
        }
    }

    private void confirm(Player player, Activation activation) {
        Candidate source = activation.source();
        DamageGuardMechanic guard = source.guard();
        long now = clock.getAsLong();
        // Legacy one-hit guards retain their settlement-time cooldown. Windows start at contact time.
        if (guard.cooldownSeconds() > 0) {
            long until = (guard.window() == null ? now : activation.startedAt()) + guard.cooldownSeconds() * 1000L;
            cooldowns.merge(activation.key(), until, Math::max);
            if (guard.window() != null) {
                player.getPersistentDataContainer().set(cooldownKey(source.id()), PersistentDataType.LONG, until);
            }
        }
        if (guard.window() == null || closed || activation.generation() != generation) return;
        long until = activation.startedAt() + guard.window().durationSeconds() * 1000L;
        if (now >= until || !boundAndAllowed(player, source, EquipmentSetEvaluator.snapshot(player, itemId))) return;
        Candidate active = new Candidate(source.id(), guard, source.item(), source.instance(), source.slot(), true);
        windows.put(activation.key(), new Protection(active, until));
        watchers.computeIfAbsent(player.getUniqueId(), ignored -> watch.apply(player, () -> refresh(player)));
    }

    private boolean onCooldown(Player player, Key key, long now) {
        Long memory = cooldowns.get(key);
        if (memory != null && now < memory) return true;
        if (memory != null) cooldowns.remove(key, memory);
        // Window cooldowns also survive listener/plugin replacement and server restart.
        var pdc = player.getPersistentDataContainer();
        Long persisted = pdc == null ? null : pdc.get(cooldownKey(key.itemId()), PersistentDataType.LONG);
        if (persisted != null && now < persisted) return true;
        if (persisted != null) pdc.remove(cooldownKey(key.itemId()));
        return false;
    }

    private static NamespacedKey cooldownKey(String id) {
        return new NamespacedKey("nexoaddon", "damage_guard_cooldown/"
            + UUID.nameUUIDFromBytes(id.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    /** Entity-thread observer: lost prerequisites invalidate a window permanently, even between hits. */
    void refresh(Player player) {
        refresh(player, EquipmentSetEvaluator.snapshot(player, itemId), clock.getAsLong());
    }

    private void refresh(Player player, Map<EquipmentSlot, String> equipment, long now) {
        UUID uuid = player.getUniqueId();
        windows.entrySet().removeIf(entry -> entry.getKey().player().equals(uuid)
            && (closed || !player.isOnline() || player.isDead() || now >= entry.getValue().until()
                || !boundAndAllowed(player, entry.getValue().source(), equipment)));
        if (windows.keySet().stream().noneMatch(key -> key.player().equals(uuid))) stopWatching(uuid);
    }

    private boolean boundAndAllowed(Player player, Candidate source, Map<EquipmentSlot, String> equipment) {
        if (mechanics.apply(source.id()) != source.guard() || !source.id().equals(equipment.get(source.slot()))
            || !EquipmentConditions.matches(player, source.guard().slot(), source.slot(), source.guard().limits(),
                source.guard().sets(), equipment, memberships)) return false;
        ItemStack item = player.getInventory().getItem(source.slot());
        return source.instance() instanceof String token ? token.equals(token(item)) : identity.apply(item) == source.instance();
    }

    private void stopWatching(UUID uuid) {
        Runnable stop = watchers.remove(uuid);
        if (stop != null) stop.run();
    }

    private void endWindows(Player player) {
        windows.keySet().removeIf(key -> key.player().equals(player.getUniqueId()));
        stopWatching(player.getUniqueId());
    }

    /** Config reload ends protection but retains settled and pending cooldowns/costs. */
    public void reload() {
        generation++;
        windows.clear();
        new ArrayList<>(watchers.keySet()).forEach(this::stopWatching);
    }

    @Override public void close() {
        closed = true;
        reload();
        for (State state : new ArrayList<>(states.values())) new ArrayList<>(state.pending.keySet()).forEach(this::complete);
    }

    private static String token(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(INSTANCE, PersistentDataType.STRING);
    }

    private BoundItem findSource(Player player, Candidate source, State state) {
        if (!(source.instance() instanceof String token)) return new BoundItem(source.item(), null);
        // Resolve copied mirrors after normal inventory transfers, including cursor and an open container.
        List<ItemStack> items = new ArrayList<>(state.transfers);
        ItemStack[] contents = player.getInventory().getContents();
        if (contents != null) Collections.addAll(items, contents);
        items.add(player.getItemOnCursor());
        if (player.getOpenInventory() != null && player.getOpenInventory().getTopInventory() != null) {
            ItemStack[] top = player.getOpenInventory().getTopInventory().getContents();
            if (top != null) Collections.addAll(items, top);
        }
        for (ItemStack item : items) {
            if (item != null && source.id().equals(itemId.apply(item)) && token.equals(token(item))) return new BoundItem(item, null);
        }
        Item drop = state.drops.get(token);
        if (drop != null && drop.isValid() && !drop.isDead()) {
            ItemStack item = drop.getItemStack();
            if (source.id().equals(itemId.apply(item)) && token.equals(token(item))) return new BoundItem(item, drop);
        }
        return new BoundItem(source.item(), null);
    }

    /** All earlier hits have finished dispatch when the deferred reaction scheduler calls this. */
    void beforeReactions(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player) completePlayer(player);
    }

    private void completePlayer(Player player) {
        State state = states.get(player.getUniqueId());
        if (state != null) new ArrayList<>(state.pending.keySet()).forEach(this::complete);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        State state = states.get(event.getEntity().getUniqueId());
        if (state != null) {
            state.transfers.addAll(event.getDrops());
            completePlayer(event.getEntity());
            event.getDrops().removeIf(item -> item.getAmount() <= 0);
        }
        endWindows(event.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        State state = states.get(event.getPlayer().getUniqueId());
        String token = token(event.getItemDrop().getItemStack());
        if (state != null && token != null) state.drops.put(token, event.getItemDrop());
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        State state = states.get(player.getUniqueId());
        if (state != null) Collections.addAll(state.transfers, event.getInventory().getContents());
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        completePlayer(event.getPlayer());
        endWindows(event.getPlayer());
        cooldowns.entrySet().removeIf(entry -> entry.getValue() <= clock.getAsLong());
    }
}
