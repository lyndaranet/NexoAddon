package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static zone.vao.nexoAddon.items.mechanics.IncomingDamageListenerTest.limits;

import com.google.common.base.Function;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;

@SuppressWarnings("deprecation")
class DamageGuardListenerTest {
    private Player player;
    private final Map<EquipmentSlot, ItemStack> inventory = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, DamageGuardMechanic> mechanics = new HashMap<>();
    private final List<Runnable> tasks = new ArrayList<>();
    private DamageGuardListener listener;
    private long now;
    private double roll;
    private int rolls;
    private IncomingDamageListenerTest.Stack source;
    private MechanicLimits limit;

    @BeforeEach void setup() throws Exception {
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.isValid()).thenReturn(true);
        when(player.getHealth()).thenReturn(20.0);
        World world = mock(World.class);
        when(world.getName()).thenReturn("farmwelt");
        when(player.getWorld()).thenReturn(world);
        PlayerInventory inv = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inv);
        when(inv.getItem(any(EquipmentSlot.class))).thenAnswer(call -> inventory.get(call.getArgument(0)));
        when(inv.getContents()).thenAnswer(call -> inventory.values().toArray(ItemStack[]::new));
        listener = new DamageGuardListener(ids::get, mechanics::get, item -> item,
            (p, task) -> tasks.add(task), () -> now, () -> { rolls++; return roll; });
        limit = limits(3, "keep");
        source = equip("guard", EquipmentSlot.OFF_HAND);
        configure("guard", "offhand", .75, 1, 0, limit);
    }

    private IncomingDamageListenerTest.Stack equip(String id, EquipmentSlot slot) {
        var stack = new IncomingDamageListenerTest.Stack(1);
        ids.put(stack.item, id);
        inventory.put(slot, stack.item);
        return stack;
    }

    private void configure(String id, String slot, double multiplier, double chance, int cooldown, MechanicLimits limits) {
        mechanics.put(id, new DamageGuardMechanic(slot, Set.of(), chance, multiplier, cooldown, limits));
    }

    private EntityDamageEvent event(double base, double armor, double absorption) {
        return event(Map.of(DamageModifier.BASE, base, DamageModifier.ARMOR, armor, DamageModifier.ABSORPTION, absorption));
    }

    private EntityDamageEvent event(Map<DamageModifier, Double> modifiers) {
        Map<DamageModifier, Double> values = new EnumMap<>(modifiers);
        Map<DamageModifier, Function<? super Double, Double>> functions = new EnumMap<>(DamageModifier.class);
        values.keySet().forEach(modifier -> functions.put(modifier, value -> 0.0));
        return new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, mock(DamageSource.class), values, functions);
    }

    private EntityDamageEvent hit() {
        EntityDamageEvent event = event(8, -2, -2);
        listener.onDamage(event);
        return event;
    }

    private void complete() {
        List<Runnable> queued = new ArrayList<>(tasks);
        tasks.clear();
        queued.forEach(Runnable::run);
    }

    @Test void reductionScalesComputedContributionsWithoutRecalculatingArmor() {
        EntityDamageEvent event = hit();
        assertEquals(3, event.getFinalDamage());
        assertEquals(6, event.getDamage());
        assertEquals(-1.5, event.getDamage(DamageModifier.ARMOR));
        assertEquals(-1.5, event.getDamage(DamageModifier.ABSORPTION));
        assertEquals(3, limit.getUses(source.item));
        complete();
        assertEquals(2, limit.getUses(source.item));
    }

    @Test void fullProtectionSucceedsWithoutCancellingAndPreservesAbsorption() {
        configure("guard", "offhand", 0, 1, 5, limit);
        EntityDamageEvent event = hit();
        assertEquals(0, event.getFinalDamage());
        assertEquals(0, event.getDamage(DamageModifier.ABSORPTION));
        assertFalse(event.isCancelled());
        complete();
        assertEquals(2, limit.getUses(source.item));
        assertEquals(4, hit().getFinalDamage());
    }

    @Test void preCancelledAndIneffectiveHitsNeverReserveRollOrCharge() {
        for (double damage : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY}) {
            EntityDamageEvent event = event(damage, 0, 0);
            listener.onDamage(event);
        }
        EntityDamageEvent cancelled = event(8, 0, 0);
        cancelled.setCancelled(true);
        listener.onDamage(cancelled);
        EntityDamageEvent absorbed = event(8, -2, -6);
        listener.onDamage(absorbed);
        assertTrue(tasks.isEmpty());
        assertEquals(3, limit.getUses(source.item));
        assertEquals(0, rolls);
    }

    @Test void shieldBlockedHitHasNoCost() {
        EntityDamageEvent event = event(Map.of(DamageModifier.BASE, 8.0, DamageModifier.BLOCKING, -8.0));
        listener.onDamage(event);
        assertTrue(tasks.isEmpty());
    }

    @Test void lateIndependentCancellationRefundsPartialAndFullProtection() {
        for (double multiplier : new double[]{.75, 0}) {
            now += 10000;
            source = equip("guard", EquipmentSlot.OFF_HAND);
            configure("guard", "offhand", multiplier, 1, 10, limit);
            EntityDamageEvent event = hit();
            event.setCancelled(true); // later HIGHEST or MONITOR listener, including custom totem
            complete();
            assertEquals(3, limit.getUses(source.item));
            assertEquals(4 * multiplier, hit().getFinalDamage()); // no cooldown was committed
            complete();
        }
    }

    @Test void laterIndependentZeroDamageDoesNotChargePartialProtection() {
        EntityDamageEvent event = hit();
        event.setDamage(DamageModifier.BASE, 3); // contributions now sum to zero
        complete();
        assertEquals(3, limit.getUses(source.item));
    }

    @Test void failedBestChanceRollsOnceWithoutTryingWeakerItems() {
        configure("guard", "offhand", .25, .5, 10, limit);
        var weaker = equip("weak", EquipmentSlot.HEAD);
        configure("weak", "armor_head", .5, 1, 0, limit);
        roll = .5;
        EntityDamageEvent event = hit();
        listener.onDamage(event);
        assertEquals(4, event.getFinalDamage());
        assertEquals(1, rolls);
        assertTrue(tasks.isEmpty());
        assertEquals(3, limit.getUses(source.item));
        assertEquals(3, limit.getUses(weaker.item));
        roll = .499;
        assertEquals(1, hit().getFinalDamage());
        complete();
        assertEquals(2, limit.getUses(source.item));
    }

    @Test void chanceZeroAndMultiplierOneAreUnavailableWithoutCost() {
        configure("guard", "offhand", 0, 0, 0, limit);
        assertEquals(4, hit().getFinalDamage());
        configure("guard", "offhand", 1, 1, 0, limit);
        assertEquals(4, hit().getFinalDamage());
        assertEquals(0, rolls);
        assertTrue(tasks.isEmpty());
    }

    @Test void pendingCooldownAndCommittedCooldownBlockOtherCopiesUntilExactBoundary() {
        configure("guard", "any", .75, 1, 10, limit);
        hit();
        var replacement = equip("guard", EquipmentSlot.HAND);
        assertEquals(4, hit().getFinalDamage());
        complete();
        assertEquals(2, limit.getUses(source.item));
        assertEquals(3, limit.getUses(replacement.item));
        now = 9999;
        assertEquals(4, hit().getFinalDamage());
        now = 10000;
        assertEquals(3, hit().getFinalDamage());
        complete();
        assertEquals(2, limit.getUses(replacement.item));
    }

    @Test void lastUseIsReservedBeforeSecondHitAndReleasedAfterCancellation() throws Exception {
        limit = limits(1, "keep");
        configure("guard", "offhand", 0, 1, 0, limit);
        EntityDamageEvent first = hit();
        assertEquals(0, first.getFinalDamage());
        assertEquals(4, hit().getFinalDamage());
        first.setCancelled(true);
        complete();
        assertEquals(1, limit.getUses(source.item));
        assertEquals(0, hit().getFinalDamage());
        complete();
        assertEquals(0, limit.getUses(source.item));
        assertEquals(4, hit().getFinalDamage());
    }

    @Test void severalUsesAllowExactlyThatManyQueuedHits() throws Exception {
        limit = limits(2, "keep");
        configure("guard", "offhand", .75, 1, 0, limit);
        assertEquals(3, hit().getFinalDamage());
        assertEquals(3, hit().getFinalDamage());
        assertEquals(4, hit().getFinalDamage());
        complete();
        assertEquals(0, limit.getUses(source.item));
    }

    @Test void strongestWinsAndTiesUseFixedPhysicalSlotOrder() {
        var main = equip("main", EquipmentSlot.HAND);
        var head = equip("head", EquipmentSlot.HEAD);
        configure("main", "mainhand", .5, 1, 0, limit);
        configure("head", "armor_head", .25, 1, 0, limit);
        assertEquals(1, hit().getFinalDamage());
        complete();
        assertEquals(2, limit.getUses(head.item));
        configure("head", "armor_head", .5, 1, 0, limit);
        assertEquals(2, hit().getFinalDamage());
        complete();
        assertEquals(2, limit.getUses(main.item));
        assertEquals(3, limit.getUses(source.item));
    }

    @Test void exhaustedOrReservedBestSourceAllowsNextAvailableCopy() throws Exception {
        limit = limits(1, "keep");
        configure("guard", "any", .5, 1, 0, limit);
        var main = equip("guard", EquipmentSlot.HAND);
        hit(); hit();
        assertEquals(4, hit().getFinalDamage());
        complete();
        assertEquals(0, limit.getUses(main.item));
        assertEquals(0, limit.getUses(source.item));
    }

    @Test void causesSlotsWorldAndRequirementsAreCheckedBeforeIntervening() {
        mechanics.put("guard", new DamageGuardMechanic("offhand", Set.of(DamageCause.FIRE), 1, 0, 0, limit));
        assertEquals(4, hit().getFinalDamage());
        configure("guard", "armor_head", 0, 1, 0, limit);
        assertEquals(4, hit().getFinalDamage());
        MechanicLimits denied = mock(MechanicLimits.class);
        configure("guard", "offhand", 0, 1, 0, denied);
        assertEquals(4, hit().getFinalDamage());
        verify(denied, never()).tryUse(any());
        when(denied.isAllowedFor(player)).thenReturn(true);
        when(denied.tryUse(any())).thenReturn(MechanicLimits.UseResult.UNLIMITED);
        assertEquals(0, hit().getFinalDamage());
        complete();
    }

    @Test void replacementWithSameIdNeverPaysForOriginalProtection() {
        hit();
        var replacement = equip("guard", EquipmentSlot.OFF_HAND);
        complete();
        assertEquals(2, limit.getUses(source.item));
        assertEquals(3, limit.getUses(replacement.item));
    }

    @Test void movedOriginalRetainsItsDebitAndDoesNotOverwriteOldSlot() {
        hit();
        inventory.put(EquipmentSlot.HAND, source.item);
        var replacement = equip("other", EquipmentSlot.OFF_HAND);
        complete();
        assertSame(source.item, inventory.get(EquipmentSlot.HAND));
        assertEquals(2, limit.getUses(source.item));
        assertEquals(3, limit.getUses(replacement.item));
    }

    @Test void inventoryTransferThatCopiesNmsStackStillChargesOnlyTheMovedSource() {
        hit();
        ItemStack moved = source.item.clone();
        ids.put(moved, "guard");
        inventory.put(EquipmentSlot.HAND, moved);
        var replacement = equip("guard", EquipmentSlot.OFF_HAND);
        complete();
        assertEquals(2, limit.getUses(moved));
        assertEquals(3, limit.getUses(replacement.item));
    }

    @Test void copiedPendingSourceCannotClaimItsReservedLastUseAgain() throws Exception {
        limit = limits(1, "keep");
        configure("guard", "any", 0, 1, 0, limit);
        hit();
        ItemStack moved = source.item.clone();
        ids.put(moved, "guard");
        inventory.put(EquipmentSlot.OFF_HAND, moved);
        assertEquals(4, hit().getFinalDamage());
        complete();
        assertEquals(0, limit.getUses(moved));
    }

    @Test void reservedLastUseAlsoBlocksSameSourceHeldByAnotherPlayer() throws Exception {
        limit = limits(1, "keep");
        configure("guard", "offhand", 0, 1, 0, limit);
        hit();
        Player original = player;
        Player receiver = mock(Player.class);
        when(receiver.getUniqueId()).thenReturn(UUID.randomUUID());
        PlayerInventory sharedInventory = original.getInventory();
        when(receiver.getInventory()).thenReturn(sharedInventory);
        player = receiver;
        assertEquals(4, hit().getFinalDamage());
        player = original;
        complete();
        assertEquals(0, limit.getUses(source.item));
    }

    @Test void sourceMovedToContainerStillPaysAfterContainerCloses() {
        hit();
        ItemStack moved = source.item.clone();
        ids.put(moved, "guard");
        var replacement = equip("guard", EquipmentSlot.OFF_HAND);
        Inventory container = mock(Inventory.class);
        when(container.getContents()).thenReturn(new ItemStack[]{moved});
        InventoryCloseEvent close = mock(InventoryCloseEvent.class);
        when(close.getPlayer()).thenReturn(player);
        when(close.getInventory()).thenReturn(container);
        listener.onClose(close);
        assertEquals(3, limit.getUses(moved));
        complete();
        assertEquals(2, limit.getUses(moved));
        assertEquals(3, limit.getUses(replacement.item));
    }

    @Test void droppedSourceIsDebitedThroughItsCopiedItemEntityStack() {
        hit();
        ItemStack dropped = source.item.clone();
        ids.put(dropped, "guard");
        inventory.clear();
        Item entity = mock(Item.class);
        when(entity.getItemStack()).thenReturn(dropped);
        when(entity.isValid()).thenReturn(true);
        PlayerDropItemEvent event = mock(PlayerDropItemEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getItemDrop()).thenReturn(entity);
        listener.onDrop(event);
        complete();
        assertEquals(2, limit.getUses(dropped));
        verify(entity).setItemStack(dropped);
    }

    @Test void lethalHitChargesCopiedDeathDropInsteadOfDetachedInventorySource() {
        hit();
        ItemStack dropped = source.item.clone();
        ids.put(dropped, "guard");
        PlayerDeathEvent death = mock(PlayerDeathEvent.class);
        when(death.getEntity()).thenReturn(player);
        when(death.getDrops()).thenReturn(new ArrayList<>(List.of(dropped)));
        listener.onDeath(death);
        complete();
        assertEquals(2, limit.getUses(dropped));
    }

    @Test void readOnlyItemMetadataCannotGrantUnaccountableProtection() {
        source.acceptMeta = false;
        assertEquals(4, hit().getFinalDamage());
        assertEquals(3, limit.getUses(source.item));
        assertTrue(tasks.isEmpty());
    }

    @Test void damageReactionsSeeReducedDamageAndFullProtectionSuppressesThem() {
        when(player.addPotionEffect(any())).thenReturn(true);
        var reaction = new EventTriggerMechanic.OnDamage("offhand", Set.of(), 3, 1, 0,
            List.of(new OnHitMechanic.OnHitEffect(IncomingDamageListenerTest.EFFECT, 0, 1)), MechanicLimits.NONE);
        IncomingDamageListener incoming = new IncomingDamageListener(ids::get,
            id -> new EventTriggerMechanic(null, null, reaction), item -> item, (p, task) -> tasks.add(task),
            () -> now, () -> 0, Player::addPotionEffect, listener);
        for (double multiplier : new double[]{.75, .5, 0}) {
            configure("guard", "offhand", multiplier, 1, 0, MechanicLimits.NONE);
            EntityDamageEvent event = event(8, -2, -2);
            incoming.onDamage(event); // LOWEST captures equipment before guard's HIGH handler
            listener.onDamage(event);
            complete();
        }
        verify(player, times(1)).addPotionEffect(any()); // only final damage 3 meets min_damage
    }

    @Test void reservedUsesFromAllHitsSettleBeforeSharedLimitDamageReactions() throws Exception {
        limit = limits(2, "keep");
        configure("guard", "offhand", .75, 1, 0, limit);
        when(player.addPotionEffect(any())).thenReturn(true);
        var reaction = new EventTriggerMechanic.OnDamage("offhand", Set.of(), 0, 1, 0,
            List.of(new OnHitMechanic.OnHitEffect(IncomingDamageListenerTest.EFFECT, 0, 1)), limit);
        IncomingDamageListener incoming = new IncomingDamageListener(ids::get,
            id -> new EventTriggerMechanic(null, null, reaction), item -> item, (p, task) -> tasks.add(task),
            () -> now, () -> 0, Player::addPotionEffect, listener);
        for (int i = 0; i < 2; i++) {
            EntityDamageEvent event = event(8, -2, -2);
            incoming.onDamage(event);
            listener.onDamage(event);
        }
        complete();
        assertEquals(0, limit.getUses(source.item));
        verify(player, never()).addPotionEffect(any());
    }

    @Test void protectionCanMakeLethalDamageNonLethalBeforeTotemCheck() {
        when(player.getHealth()).thenReturn(3.5);
        EntityDamageEvent event = hit();
        assertTrue(4 >= player.getHealth());
        assertTrue(event.getFinalDamage() < player.getHealth());
        assertFalse(event.isCancelled());
        new TotemMechanic.TotemMechanicListener().onDamage(event);
        verify(player, never()).setHealth(anyDouble());
        complete();
        assertEquals(2, limit.getUses(source.item));
    }

    @Test void customTotemCancellationDoesNotChargeGuardButChargesTotem() throws Exception {
        doAnswer(call -> mock(Attribute.class)).when(Registry.ATTRIBUTE).getOrThrow(any(net.kyori.adventure.key.Key.class));
        when(player.getHealth()).thenReturn(2.0);
        var totem = equip("totem", EquipmentSlot.HAND);
        var totemLimits = limits(1, "keep");
        Mechanics definition = new Mechanics("totem");
        definition.setTotemMechanic("mainhand", 5, 0, 0, true, List.of(), null, null, totemLimits);
        when(player.getInventory().getItemInMainHand()).thenReturn(totem.item);
        when(player.getInventory().getItemInOffHand()).thenReturn(source.item);
        when(player.getInventory().getItem(anyInt())).thenAnswer(call -> {
            int slot = call.getArgument(0);
            return slot == 0 ? totem.item : slot == 40 ? source.item : null;
        });
        EntityDamageEvent event = hit();
        new TotemMechanic.TotemMechanicListener(ids::get, id -> id.equals("totem") ? definition : null).onDamage(event);
        assertTrue(event.isCancelled());
        complete();
        assertEquals(3, limit.getUses(source.item));
        assertEquals(0, totemLimits.getUses(totem.item));
        verify(player).setHealth(5);
    }

    @Test void sourceConsumedByVanillaStillStartsCooldownWithoutChargingAnotherCopy() {
        configure("guard", "offhand", .75, 1, 10, limit);
        hit();
        source.item.setAmount(0); // armor break / vanilla totem consumption AFTER damage dispatch
        var replacement = equip("guard", EquipmentSlot.OFF_HAND);
        complete();
        assertEquals(3, limit.getUses(replacement.item));
        assertEquals(4, hit().getFinalDamage());
    }

    @Test void unavailableStrongerCooldownFallsBackToAvailableWeakerProtection() {
        configure("guard", "offhand", .25, 1, 10, limit);
        var weaker = equip("weak", EquipmentSlot.CHEST);
        configure("weak", "armor_chest", .5, 1, 0, limit);
        assertEquals(1, hit().getFinalDamage());
        assertEquals(2, hit().getFinalDamage()); // strongest source's cooldown is reserved
        complete();
        assertEquals(2, limit.getUses(source.item));
        assertEquals(2, limit.getUses(weaker.item));
        assertEquals(2, hit().getFinalDamage()); // strongest cooldown is now committed
        complete();
    }

    @Test void lastUseSupportsDestroyKeepAndConsume() throws Exception {
        for (String mode : List.of("destroy", "keep", "consume")) {
            source = equip("guard", EquipmentSlot.OFF_HAND);
            limit = limits(1, mode);
            configure("guard", "offhand", 0, 1, 0, limit);
            assertEquals(0, hit().getFinalDamage());
            complete();
            assertEquals(mode.equals("keep") ? 1 : 0, source.item.getAmount());
            if (mode.equals("keep")) assertEquals(0, limit.getUses(source.item));
        }
    }

    @Test void consumeStackDoesNotReserveNextUnitBeforeSettlement() throws Exception {
        source.item.setAmount(2);
        limit = limits(1, "consume");
        configure("guard", "offhand", 0, 1, 0, limit);
        hit();
        assertEquals(4, hit().getFinalDamage());
        complete();
        assertEquals(1, source.item.getAmount());
        assertEquals(0, hit().getFinalDamage());
        complete();
        assertEquals(0, source.item.getAmount());
    }

    @Test void duplicateEventNeverProtectsOrChargesTwice() {
        EntityDamageEvent event = hit();
        listener.onDamage(event);
        assertEquals(3, event.getFinalDamage());
        assertEquals(1, tasks.size());
        complete();
        listener.onDamage(event);
        assertTrue(tasks.isEmpty());
        assertEquals(2, limit.getUses(source.item));
    }

    @Test void deathQuitAndReloadCannotEraseAlreadyEffectiveProtection() {
        configure("guard", "offhand", .5, 1, 10, limit);
        hit();
        mechanics.clear();
        PlayerDeathEvent death = mock(PlayerDeathEvent.class);
        when(death.getEntity()).thenReturn(player);
        listener.onDeath(death);
        complete();
        assertEquals(2, limit.getUses(source.item));
        configure("guard", "offhand", .5, 1, 10, limit);
        now = 10000;
        hit();
        PlayerQuitEvent quit = mock(PlayerQuitEvent.class);
        when(quit.getPlayer()).thenReturn(player);
        listener.onQuit(quit);
        complete();
        assertEquals(1, limit.getUses(source.item));
        assertEquals(4, hit().getFinalDamage());
    }
}
