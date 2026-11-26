package zone.vao.nexoAddon.items.mechanics;

import static org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK;
import static org.bukkit.event.entity.EntityDamageEvent.DamageCause.FIRE;
import static org.bukkit.event.entity.EntityDamageEvent.DamageCause.FIRE_TICK;
import static org.bukkit.event.entity.EntityDamageEvent.DamageCause.LAVA;
import static org.bukkit.event.entity.EntityDamageEvent.DamageCause.values;
import static org.bukkit.inventory.EquipmentSlot.CHEST;
import static org.bukkit.inventory.EquipmentSlot.HAND;
import static org.bukkit.inventory.EquipmentSlot.HEAD;
import static org.bukkit.inventory.EquipmentSlot.OFF_HAND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.common.base.Function;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;

@SuppressWarnings("deprecation")
class DamageGuardWindowTest {
    private Player player;
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, DamageGuardMechanic> configs = new HashMap<>();
    private final Map<String, Set<String>> memberships = new HashMap<>();
    private final Map<NamespacedKey, Object> persisted = new HashMap<>();
    private final List<Runnable> queued = new ArrayList<>();
    private final Map<UUID, Runnable> observers = new HashMap<>();
    private PersistentDataContainer pdc;
    private DamageGuardListener listener;
    private MechanicLimits limits;
    private ItemStack source;
    private long now;
    private int rolls;

    @BeforeEach void setup() throws Exception {
        limits = IncomingDamageListenerTest.limits(5, "keep");
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.getHealth()).thenReturn(20.0);
        World world = mock(World.class);
        when(world.getName()).thenReturn("world");
        when(player.getWorld()).thenReturn(world);
        PlayerInventory inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(call -> equipment.get(call.getArgument(0)));
        when(inventory.getContents()).thenAnswer(call -> equipment.values().toArray(ItemStack[]::new));
        pdc = mock(PersistentDataContainer.class, call -> switch (call.getMethod().getName()) {
            case "get" -> persisted.get(call.getArgument(0));
            case "set" -> { persisted.put(call.getArgument(0), call.getArgument(2)); yield null; }
            case "remove" -> { persisted.remove(call.getArgument(0)); yield null; }
            default -> RETURNS_DEFAULTS.answer(call);
        });
        when(player.getPersistentDataContainer()).thenReturn(pdc);
        listener = newListener();
        source = equip("heat", OFF_HAND);
        configs.put("heat", window("offhand", 0, true, Set.of(LAVA), Set.of(LAVA, FIRE, FIRE_TICK), limits));
    }

    private DamageGuardListener newListener() {
        return new DamageGuardListener(ids::get, configs::get, item -> item, (p, task) -> queued.add(task),
            () -> now, () -> { rolls++; return 0; }, memberships::get, (p, task) -> {
                UUID id = p.getUniqueId();
                observers.put(id, task);
                return () -> observers.remove(id);
            });
    }

    private DamageGuardMechanic window(String slot, double multiplier, boolean first, Set<DamageCause> trigger,
                                       Set<DamageCause> protectedCauses, MechanicLimits limit) {
        return new DamageGuardMechanic(slot, Set.of(), 1, multiplier, 90, limit,
            new DamageGuardMechanic.Window(trigger, protectedCauses, 5, first), List.of());
    }

    private ItemStack equip(String id, EquipmentSlot slot) {
        ItemStack item = new IncomingDamageListenerTest.Stack(1).item;
        equipment.put(slot, item); ids.put(item, id);
        return item;
    }

    private EntityDamageEvent event(DamageCause cause, double base, double blocking) {
        Map<DamageModifier, Double> values = new EnumMap<>(DamageModifier.class);
        values.put(DamageModifier.BASE, base); values.put(DamageModifier.BLOCKING, blocking);
        Map<DamageModifier, Function<? super Double, Double>> functions = new EnumMap<>(DamageModifier.class);
        values.keySet().forEach(modifier -> functions.put(modifier, value -> 0.0));
        return new EntityDamageEvent(player, cause, mock(DamageSource.class), values, functions);
    }

    private EntityDamageEvent hit(DamageCause cause) {
        var event = event(cause, 4, 0); listener.onDamage(event); return event;
    }

    private void settle() {
        var tasks = new ArrayList<>(queued); queued.clear(); tasks.forEach(Runnable::run);
    }

    private void observe() { new ArrayList<>(observers.values()).forEach(Runnable::run); }

    @Test void triggeringHitWindowAndCooldownUseContactTimeRatherThanSettlementTime() {
        now = 1000;
        assertEquals(0, hit(LAVA).getFinalDamage());
        assertEquals(5, limits.getUses(source));
        now = 1100; settle();
        assertEquals(4, limits.getUses(source));
        now = 5999; assertEquals(0, hit(FIRE_TICK).getFinalDamage());
        now = 6000; assertEquals(4, hit(LAVA).getFinalDamage());
        now = 90999; assertEquals(4, hit(LAVA).getFinalDamage());
        now = 91000; assertEquals(0, hit(LAVA).getFinalDamage()); settle();
        assertEquals(3, limits.getUses(source));
    }

    @Test void continuousLavaAndAfterburnNeverExtendWindowOrCooldownOrSpendAdditionalUses() {
        hit(LAVA); settle();
        for (now = 500; now < 5000; now += 500) {
            assertEquals(0, hit(now % 1000 == 0 ? LAVA : FIRE_TICK).getFinalDamage()); settle();
        }
        assertEquals(4, limits.getUses(source));
        for (now = 5000; now < 90000; now += 500) assertEquals(4, hit(LAVA).getFinalDamage());
        assertEquals(0, hit(LAVA).getFinalDamage()); settle();
        assertEquals(3, limits.getUses(source));
    }

    @Test void separateTriggerAndProtectedCausesAndUnprotectedFirstHit() {
        configs.put("heat", window("offhand", .25, false, Set.of(ENTITY_ATTACK), Set.of(FIRE), limits));
        assertEquals(4, hit(FIRE).getFinalDamage()); assertTrue(queued.isEmpty());
        assertEquals(4, hit(ENTITY_ATTACK).getFinalDamage()); settle();
        assertEquals(1, hit(FIRE).getFinalDamage());
        assertEquals(4, hit(ENTITY_ATTACK).getFinalDamage());
        assertEquals(4, hit(FIRE_TICK).getFinalDamage());
        assertEquals(4, limits.getUses(source));
    }

    @Test void protectTriggerAlsoProtectsTriggerCauseOutsideTheLaterProtectedList() {
        configs.put("heat", window("offhand", .5, true, Set.of(ENTITY_ATTACK), Set.of(FIRE), limits));
        assertEquals(2, hit(ENTITY_ATTACK).getFinalDamage()); settle();
        assertEquals(4, hit(ENTITY_ATTACK).getFinalDamage());
        assertEquals(2, hit(FIRE).getFinalDamage());
    }

    @Test void cancelledBlockedAndInvalidContactsNeverActivateOrReserve() {
        var cancelled = event(LAVA, 4, 0); cancelled.setCancelled(true); listener.onDamage(cancelled);
        listener.onDamage(event(LAVA, 4, -4));
        for (double damage : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY}) listener.onDamage(event(LAVA, damage, 0));
        settle(); assertTrue(persisted.isEmpty()); assertTrue(observers.isEmpty());
        assertEquals(5, limits.getUses(source));
        assertEquals(0, hit(LAVA).getFinalDamage());
    }

    @Test void lateCancellationOrIndependentFullPreventionDoesNotCommitAnActivation() {
        for (boolean first : List.of(true, false)) {
            configs.put("heat", window("offhand", .5, first, Set.of(LAVA), Set.of(FIRE), limits));
            var cancelled = hit(LAVA); cancelled.setCancelled(true); settle();
            var zero = hit(LAVA); zero.setDamage(DamageModifier.BASE, 0); settle();
            assertTrue(observers.isEmpty()); assertTrue(persisted.isEmpty());
            assertEquals(5, limits.getUses(source));
        }
        configs.put("heat", window("offhand", 0, true, Set.of(LAVA), Set.of(FIRE), limits));
        hit(LAVA); settle(); assertEquals(4, limits.getUses(source));
    }

    @Test void pendingActivationReservesOnceEvenWithZeroCooldownAndDuplicateDispatch() {
        var guard = window("offhand", 0, true, Set.of(LAVA), Set.of(LAVA), limits);
        configs.put("heat", new DamageGuardMechanic(guard.slot(), guard.causes(), .5, 0, 0, limits, guard.window(), List.of()));
        var first = hit(LAVA); listener.onDamage(first);
        assertEquals(4, hit(LAVA).getFinalDamage()); // awaiting confirmation of the first contact
        assertEquals(1, rolls); settle();
        for (now = 1000; now < 5000; now += 1000) assertEquals(0, hit(LAVA).getFinalDamage());
        assertEquals(1, rolls); assertEquals(4, limits.getUses(source));
        assertEquals(0, hit(LAVA).getFinalDamage()); settle();
        assertEquals(2, rolls); assertEquals(3, limits.getUses(source));
    }

    @Test void unequippingBetweenHitsEndsWindowAndReequippingCannotRestoreIt() {
        hit(LAVA); settle(); equipment.remove(OFF_HAND); observe();
        assertTrue(observers.isEmpty());
        equipment.put(OFF_HAND, source);
        assertEquals(4, hit(LAVA).getFinalDamage());
        now = 90000; assertEquals(0, hit(LAVA).getFinalDamage());
    }

    @Test void swappingAllowedSlotsOrReplacingSameIdEndsTheOriginalWindow() {
        configs.put("heat", window("any", 0, true, Set.of(LAVA), Set.of(LAVA), limits));
        hit(LAVA); settle(); equipment.remove(OFF_HAND); equipment.put(HAND, source);
        assertEquals(4, hit(LAVA).getFinalDamage());
        equipment.remove(HAND); equipment.put(OFF_HAND, source);
        assertEquals(4, hit(LAVA).getFinalDamage());
        now = 90000; hit(LAVA); settle(); equip("heat", OFF_HAND);
        assertEquals(4, hit(LAVA).getFinalDamage());
    }

    @Test void losingSetEvenBetweenHitsEndsWindowPermanentlyAndRetainsCooldown() {
        var old = configs.get("heat");
        configs.put("heat", new DamageGuardMechanic(old.slot(), old.causes(), old.chance(), old.multiplier(), old.cooldownSeconds(),
            limits, old.window(), List.of(new EquipmentSetCondition("heatset", 2, Set.of(HEAD, CHEST), Set.of("helm")))));
        memberships.put("helm", Set.of("heatset")); memberships.put("chest", Set.of("heatset"));
        equip("helm", HEAD);
        assertEquals(4, hit(LAVA).getFinalDamage()); assertTrue(queued.isEmpty());
        equip("chest", CHEST); hit(LAVA); settle();
        memberships.put("chest", Set.of("other")); observe();
        memberships.put("chest", Set.of("heatset"));
        assertEquals(4, hit(LAVA).getFinalDamage());
        now = 90000; assertEquals(0, hit(LAVA).getFinalDamage());
    }

    @Test void worldOrExistingRequirementLossEndsWindowAndDoesNotResetCooldown() {
        MechanicLimits requirements = mock(MechanicLimits.class);
        when(requirements.isAllowedFor(player)).thenReturn(false);
        when(requirements.tryUse(any())).thenReturn(MechanicLimits.UseResult.UNLIMITED);
        configs.put("heat", window("offhand", 0, true, Set.of(LAVA), Set.of(LAVA), requirements));
        assertEquals(4, hit(LAVA).getFinalDamage());
        when(requirements.isAllowedFor(player)).thenReturn(true); hit(LAVA); settle();
        when(requirements.isAllowedFor(player)).thenReturn(false); observe();
        when(requirements.isAllowedFor(player)).thenReturn(true);
        assertEquals(4, hit(LAVA).getFinalDamage());
    }

    @Test void reconnectAndNewListenerReadPersistentCooldownForSamePlayerAndNexoId() {
        hit(LAVA); settle();
        var quit = mock(PlayerQuitEvent.class); when(quit.getPlayer()).thenReturn(player); listener.onQuit(quit);
        assertTrue(observers.isEmpty());
        UUID uuid = player.getUniqueId();
        PlayerInventory inventory = player.getInventory();
        World world = player.getWorld();
        Player reconnected = mock(Player.class);
        when(reconnected.getUniqueId()).thenReturn(uuid);
        when(reconnected.isOnline()).thenReturn(true);
        when(reconnected.getInventory()).thenReturn(inventory);
        when(reconnected.getWorld()).thenReturn(world);
        when(reconnected.getPersistentDataContainer()).thenReturn(pdc);
        player = reconnected; listener = newListener(); source = equip("heat", OFF_HAND);
        now = 89999; assertEquals(4, hit(LAVA).getFinalDamage());
        now = 90000; assertEquals(0, hit(LAVA).getFinalDamage());
    }

    @Test void reloadEndsActiveAndPendingWindowsButKeepsDeliveredActivationCostsAndCooldown() {
        hit(LAVA); listener.reload(); settle();
        assertTrue(observers.isEmpty()); assertEquals(4, limits.getUses(source));
        assertEquals(4, hit(LAVA).getFinalDamage());
        now = 90000; hit(LAVA); settle();
        configs.put("heat", window("offhand", .5, true, Set.of(LAVA), Set.of(LAVA), limits));
        assertEquals(4, hit(LAVA).getFinalDamage());
        listener.reload(); listener.close(); listener = newListener();
        assertEquals(4, hit(LAVA).getFinalDamage());
    }

    @Test void closeSettlesDeliveredProtectionAndNewListenerCannotBypassCooldown() {
        hit(LAVA); listener.close(); settle();
        assertEquals(4, limits.getUses(source)); assertTrue(observers.isEmpty());
        listener = newListener(); assertEquals(4, hit(LAVA).getFinalDamage());
    }

    @Test void multipleItemsKeepStrongestThenPhysicalSlotOrderAndNeverStackOrDoubleActivate() {
        ItemStack main = equip("main", HAND);
        configs.put("main", window("mainhand", .5, true, Set.of(LAVA), Set.of(LAVA), limits));
        assertEquals(0, hit(LAVA).getFinalDamage()); settle();
        assertEquals(5, limits.getUses(main));
        assertEquals(0, hit(LAVA).getFinalDamage()); settle();
        assertEquals(4, limits.getUses(source)); assertEquals(5, limits.getUses(main));
        now = 5000; assertEquals(2, hit(LAVA).getFinalDamage()); settle();
        assertEquals(4, limits.getUses(main));
        now = 10000; listener.refresh(player);
        configs.put("legacy", new DamageGuardMechanic("armor_head", Set.of(LAVA), 1, .75, 0, limits));
        ItemStack legacy = equip("legacy", HEAD);
        assertEquals(3, hit(LAVA).getFinalDamage()); settle(); assertEquals(4, limits.getUses(legacy));
        now = 95000;
        configs.put("heat", window("offhand", .5, true, Set.of(LAVA), Set.of(LAVA), limits));
        assertEquals(2, hit(LAVA).getFinalDamage()); settle();
        assertEquals(3, limits.getUses(main)); // equal strength: main hand wins
        assertEquals(4, limits.getUses(source));
    }

    @Test void sameIdInBothHandsSharesOneWindowAndCooldownAndLastKeepUsePaysForWholeWindow() throws Exception {
        limits = IncomingDamageListenerTest.limits(1, "keep");
        configs.put("heat", window("any", 0, true, Set.of(LAVA), Set.of(LAVA), limits));
        ItemStack main = equip("heat", HAND);
        hit(LAVA); settle();
        assertEquals(0, limits.getUses(main)); assertEquals(1, limits.getUses(source));
        now = 4999; assertEquals(0, hit(LAVA).getFinalDamage());
        now = 5000; assertEquals(4, hit(LAVA).getFinalDamage());
        now = 90000; assertEquals(0, hit(LAVA).getFinalDamage()); settle();
        assertEquals(0, limits.getUses(source));
    }
}
