package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import io.papermc.paper.event.entity.EntityEquipmentChangedEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.IntSupplier;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Biome;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

public record PassiveEffectMechanic(String slot, int reapplyTicks, List<PassivePotionEffect> potionEffects,
                                    List<PassiveAttributeModifier> attributeModifiers, PassiveConditions conditions,
                                    @Nullable Particle ambientParticle, @Nullable Sound activateSound,
                                    @Nullable Sound deactivateSound) {
    public record PassivePotionEffect(PotionEffectType type, int amplifier) {}
    public record PassiveAttributeModifier(Attribute attribute, AttributeModifier.Operation operation, double amount) {}
    public record PassiveConditions(boolean onSneak, boolean onSprint, int healthBelowPercent, Set<Biome> biomes,
                                    String worldTime, List<EquipmentSetCondition> sets) {
        public PassiveConditions {
            sets = List.copyOf(sets);
        }

        public PassiveConditions(boolean onSneak, boolean onSprint, int healthBelowPercent, Set<Biome> biomes,
                                 String worldTime) {
            this(onSneak, onSprint, healthBelowPercent, biomes, worldTime, List.of());
        }
    }

    /** A source is a physical slot plus the exact Nexo id, including two copies of the same item. */
    private record Source(EquipmentSlot slot, String id) {}
    private static final class Active {
        final PassiveEffectMechanic mechanic;
        int nextEvaluation;
        boolean enabled;
        boolean setsMet;
        Active(PassiveEffectMechanic mechanic) { this.mechanic = mechanic; }
    }
    private record Modifier(Attribute attribute, AttributeModifier value) {}
    private record PotionChoice(int amplifier, int duration) {}

    public static class PassiveEffectMechanicListener implements Listener, AutoCloseable {
        private static final class State {
            final Map<Source, Active> sources = new LinkedHashMap<>();
            final Map<NamespacedKey, Modifier> modifiers = new LinkedHashMap<>();
            final PassivePotionTracker potions = new PassivePotionTracker();
            BukkitTask task;
        }

        private final Map<UUID, State> states = new HashMap<>();
        private final Map<UUID, BukkitTask> pending = new HashMap<>();
        private final Function<ItemStack, String> itemId;
        private final Function<String, PassiveEffectMechanic> mechanics;
        private final Function<String, Set<String>> memberships;
        private final BiConsumer<Player, Runnable> later;
        private final IntSupplier ticks;
        private boolean closed;

        public PassiveEffectMechanicListener() {
            this(NexoItems::idFromItem, id -> {
                Mechanics m = NexoAddon.getInstance().getMechanics().get(id);
                return m == null ? null : m.getPassiveEffectMechanic();
            }, ItemMechanics::memberships, null, Bukkit::getCurrentTick);
        }

        // Tests use the same reconciliation and event handlers with an explicit clock and task queue.
        PassiveEffectMechanicListener(Function<ItemStack, String> itemId,
                                      Function<String, PassiveEffectMechanic> mechanics,
                                      BiConsumer<Player, Runnable> later, IntSupplier ticks) {
            this(itemId, mechanics, id -> Set.of(), later, ticks);
        }

        PassiveEffectMechanicListener(Function<ItemStack, String> itemId,
                                      Function<String, PassiveEffectMechanic> mechanics,
                                      Function<String, Set<String>> memberships,
                                      BiConsumer<Player, Runnable> later, IntSupplier ticks) {
            this.itemId = itemId;
            this.mechanics = mechanics;
            this.memberships = memberships;
            this.later = later;
            this.ticks = ticks;
        }

        public void reload() {
            if (!closed) Bukkit.getOnlinePlayers().forEach(this::scheduleRefresh);
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onItemHeld(PlayerItemHeldEvent event) { scheduleRefresh(event.getPlayer()); }
        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onSwapHands(PlayerSwapHandItemsEvent event) { scheduleRefresh(event.getPlayer()); }
        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onInventoryClick(InventoryClickEvent event) {
            if (event.getWhoClicked() instanceof Player p) scheduleRefresh(p);
        }
        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onInventoryDrag(InventoryDragEvent event) {
            if (event.getWhoClicked() instanceof Player p) scheduleRefresh(p);
        }
        @EventHandler(priority = EventPriority.MONITOR)
        public void onEquipmentChanged(EntityEquipmentChangedEvent event) {
            if (event.getEntity() instanceof Player p) scheduleRefresh(p);
        }
        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onDrop(PlayerDropItemEvent event) { scheduleRefresh(event.getPlayer()); }
        @EventHandler(priority = EventPriority.MONITOR)
        public void onBreak(PlayerItemBreakEvent event) { scheduleRefresh(event.getPlayer()); }
        @EventHandler public void onJoin(PlayerJoinEvent event) { scheduleRefresh(event.getPlayer()); }
        @EventHandler public void onRespawn(PlayerRespawnEvent event) { scheduleRefresh(event.getPlayer()); }
        @EventHandler public void onWorldChange(PlayerChangedWorldEvent event) { scheduleRefresh(event.getPlayer()); }
        @EventHandler public void onQuit(PlayerQuitEvent event) { deactivateFor(event.getPlayer()); }
        @EventHandler public void onDeath(PlayerDeathEvent event) { deactivateFor(event.getEntity()); }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onPotionChange(EntityPotionEffectEvent event) {
            State state = states.get(event.getEntity().getUniqueId());
            if (state != null) state.potions.onChange(event, ticks.getAsInt());
        }

        /** Inventory events precede the committed slot change. Coalesce them until the next tick. */
        private void scheduleRefresh(Player player) {
            if (closed) return;
            if (later != null) {
                later.accept(player, () -> refresh(player));
            } else if (!pending.containsKey(player.getUniqueId())) {
                BukkitTask task = Bukkit.getScheduler().runTaskLater(NexoAddon.getInstance(), () -> {
                    pending.remove(player.getUniqueId());
                    refresh(player);
                }, 1L);
                pending.put(player.getUniqueId(), task);
            }
        }

        void refresh(Player player) {
            if (closed || !player.isOnline() || player.isDead()) return;
            UUID id = player.getUniqueId();
            State state = states.computeIfAbsent(id, ignored -> new State());
            Map<EquipmentSlot, String> equipment = EquipmentSetEvaluator.snapshot(player, itemId);
            Map<Source, PassiveEffectMechanic> equipped = findActive(equipment);
            for (var entry : new ArrayList<>(state.sources.entrySet())) {
                if (!entry.getValue().mechanic.equals(equipped.get(entry.getKey()))) {
                    state.sources.remove(entry.getKey());
                    playSound(player, entry.getValue().mechanic.deactivateSound());
                }
            }
            int now = ticks.getAsInt();
            boolean reapply = false;
            for (var entry : equipped.entrySet()) {
                Active active = state.sources.get(entry.getKey());
                if (active == null) {
                    active = new Active(entry.getValue());
                    active.nextEvaluation = now;
                    state.sources.put(entry.getKey(), active);
                    playSound(player, active.mechanic.activateSound());
                }
                active.setsMet = EquipmentSetEvaluator.matches(active.mechanic.conditions().sets(), equipment, memberships);
                if (now - active.nextEvaluation >= 0) {
                    active.enabled = conditionsMet(player, active.mechanic.conditions());
                    active.nextEvaluation = now + Math.max(1, active.mechanic.reapplyTicks());
                    if (active.enabled && active.setsMet) spawnParticle(player, active.mechanic);
                    reapply = true;
                }
            }

            Map<PotionEffectType, PotionChoice> potions = new LinkedHashMap<>();
            Map<NamespacedKey, Modifier> modifiers = new LinkedHashMap<>();
            // Iterate physical slots, independent of insertion history: first slot wins equal-amplifier ties.
            for (var entry : equipped.entrySet()) {
                Active active = state.sources.get(entry.getKey());
                if (!active.enabled || !active.setsMet) continue;
                PassiveEffectMechanic m = active.mechanic;
                int duration = (int) Math.min(Integer.MAX_VALUE, (long) Math.max(1, m.reapplyTicks()) + 20);
                for (PassivePotionEffect effect : m.potionEffects()) {
                    PotionChoice current = potions.get(effect.type());
                    if (current == null || effect.amplifier() > current.amplifier()) {
                        potions.put(effect.type(), new PotionChoice(effect.amplifier(), duration));
                    }
                }
                for (int index = 0; index < m.attributeModifiers().size(); index++) {
                    PassiveAttributeModifier mod = m.attributeModifiers().get(index);
                    NamespacedKey key = modifierKey(entry.getKey(), index);
                    modifiers.put(key, new Modifier(mod.attribute(), new AttributeModifier(key, mod.amount(), mod.operation())));
                }
            }
            double healthBefore = player.getHealth();
            reconcileModifiers(player, state, modifiers);
            Map<PotionEffectType, PotionEffect> desired = new LinkedHashMap<>();
            potions.forEach((type, choice) -> desired.put(type,
                new PotionEffect(type, choice.duration(), choice.amplifier(), true, false, true)));
            state.potions.reconcile(player, desired, now, reapply);
            preserveHealth(player, healthBefore);

            if (state.sources.isEmpty()) {
                if (state.task != null) state.task.cancel();
                states.remove(id);
            } else if (state.task == null && later == null) {
                // Scan all slots each tick so removing the winning source immediately exposes the next one.
                state.task = Bukkit.getScheduler().runTaskTimer(NexoAddon.getInstance(), () -> refresh(player), 1L, 1L);
            }
        }

        void deactivateFor(Player player) {
            BukkitTask refresh = pending.remove(player.getUniqueId());
            if (refresh != null) refresh.cancel();
            State state = states.get(player.getUniqueId());
            if (state == null) return;
            if (state.task != null) state.task.cancel();
            double healthBefore = player.getHealth();
            reconcileModifiers(player, state, Map.of());
            state.potions.reconcile(player, Map.of(), ticks.getAsInt(), false);
            preserveHealth(player, healthBefore);
            state.sources.values().forEach(active -> playSound(player, active.mechanic.deactivateSound()));
            states.remove(player.getUniqueId());
        }

        @Override public void close() {
            closed = true;
            pending.values().forEach(BukkitTask::cancel);
            pending.clear();
            for (UUID id : new ArrayList<>(states.keySet())) {
                Player player = Bukkit.getPlayer(id);
                if (player != null) deactivateFor(player);
                else {
                    State state = states.remove(id);
                    if (state.task != null) state.task.cancel();
                }
            }
        }

        private Map<Source, PassiveEffectMechanic> findActive(Map<EquipmentSlot, String> equipment) {
            Map<Source, PassiveEffectMechanic> result = new LinkedHashMap<>();
            for (EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
                String id = equipment.get(slot);
                PassiveEffectMechanic m = id == null ? null : mechanics.apply(id);
                if (m != null && slotMatches(m.slot(), slot)) result.put(new Source(slot, id), m);
            }
            return result;
        }

        /** Increasing max health grants capacity only; decreasing it clamps to the final maximum. */
        private static void preserveHealth(Player player, double before) {
            AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
            if (maxHealth == null) return;
            double current = player.getHealth();
            double capped = Math.max(0, Math.min(Math.min(before, current), maxHealth.getValue()));
            if (current > capped) player.setHealth(capped);
        }

        static boolean slotMatches(String configSlot, EquipmentSlot physicalSlot) {
            return EquipmentConditions.slotMatches(configSlot, physicalSlot);
        }

        private static void reconcileModifiers(Player player, State state, Map<NamespacedKey, Modifier> desired) {
            for (var entry : new ArrayList<>(state.modifiers.entrySet())) {
                if (!entry.getValue().equals(desired.get(entry.getKey()))) {
                    AttributeInstance instance = player.getAttribute(entry.getValue().attribute());
                    if (instance != null) instance.removeModifier(entry.getValue().value());
                    state.modifiers.remove(entry.getKey());
                }
            }
            desired.forEach((key, mod) -> {
                AttributeInstance instance = player.getAttribute(mod.attribute());
                if (instance == null) return;
                boolean present = instance.getModifiers().stream().anyMatch(m -> m.equals(mod.value()));
                if (!present) instance.addTransientModifier(mod.value());
                state.modifiers.put(key, mod);
            });
        }

        private static NamespacedKey modifierKey(Source source, int index) {
            // UUID hashes the unmodified id, avoiding collisions after character replacement.
            String sourceId = UUID.nameUUIDFromBytes(source.id().getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
            return new NamespacedKey("nexoaddon", "passive/" + source.slot().name().toLowerCase(Locale.ROOT) + "/" + sourceId + "/" + index);
        }

        private static boolean conditionsMet(Player player, PassiveConditions c) {
            if (c.onSneak() && !player.isSneaking()) {
                return false;
            }
            if (c.onSprint() && !player.isSprinting()) {
                return false;
            }

            double max = 20.0;
            AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
            if (maxHealth != null && maxHealth.getValue() > 0) {
                max = maxHealth.getValue();
            }
            double healthPercent = (player.getHealth() / max) * 100.0;
            if (healthPercent > c.healthBelowPercent()) {
                return false;
            }

            if (!c.biomes().isEmpty() && !c.biomes().contains(player.getLocation().getBlock().getBiome())) {
                return false;
            }

            String worldTime = c.worldTime();
            if (worldTime != null && !worldTime.equals("any")) {
                boolean isDay = player.getWorld().getTime() < 12000L;
                if (worldTime.equals("day") && !isDay) {
                    return false;
                }
                if (worldTime.equals("night") && isDay) {
                    return false;
                }
            }
            return true;
        }

        private static void spawnParticle(Player player, PassiveEffectMechanic mechanic) {
            if (mechanic.ambientParticle() != null) {
                player.getWorld().spawnParticle(mechanic.ambientParticle(),
                    player.getLocation().add(0, 1, 0), 3, 0.3, 0.5, 0.3, 0.0);
            }
        }

        private static void playSound(Player player, @Nullable Sound sound) {
            if (sound != null) {
                player.playSound(player.getLocation(), sound, 1.0f, 1.0f);
            }
        }
    }
}
