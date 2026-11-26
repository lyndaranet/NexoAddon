package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static zone.vao.nexoAddon.items.mechanics.InfiniteTestKit.uses;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.InfiniteMechanic.Application;
import zone.vao.nexoAddon.items.mechanics.InfiniteTestKit.Fake;

/** Mockito-Fakes mit echten Event-Objekten; keine Bukkit-Server-Integration. */
class InfiniteDeferredListenerTest {
    private InfiniteTestKit kit;
    private InfiniteDeferredListener listener;
    private final List<Runnable> tasks = new ArrayList<>();
    private Block clicked;

    @BeforeEach void setup() {
        kit = new InfiniteTestKit();
        listener = new InfiniteDeferredListener(kit.support, (player, task) -> tasks.add(task));
        clicked = kit.block(Material.GRASS_BLOCK);
    }

    private PlayerInteractEvent click(Fake item, EquipmentSlot hand) {
        var event = new PlayerInteractEvent(kit.player, Action.RIGHT_CLICK_BLOCK, item.item, clicked, BlockFace.UP, hand);
        listener.beforeInteract(event);
        listener.gate(event);
        if (event.useItemInHand() != Event.Result.DENY) listener.record(event);
        return event;
    }

    private void runTasks() {
        List<Runnable> queued = new ArrayList<>(tasks);
        tasks.clear();
        queued.forEach(Runnable::run);
    }

    /** Vanilla verbraucht eine Einheit des Slots. */
    private void vanillaConsumes(EquipmentSlot slot, Fake item) {
        if (item.type == Material.BONE_MEAL) listener.onNativeUse(new org.bukkit.event.player.PlayerStatisticIncrementEvent(
            kit.player, org.bukkit.Statistic.USE_ITEM, 0, 1, Material.BONE_MEAL));
        if (item.amount == 1) kit.slots.remove(slot); else item.amount--;
    }

    @Test void unrelatedItemRemovalWithoutANativeAttemptNeverProducesBoneMeal() {
        kit.configure("meal", Application.BONE_MEAL, 0, MechanicLimits.NONE);
        Fake meal = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 4, "meal", "unique");
        click(meal, EquipmentSlot.HAND);
        meal.amount--; // a foreign consumer removed one; no native USE_ITEM attempt
        runTasks();
        assertEquals(3, meal.amount);
        assertSame(meal.item, kit.slots.get(EquipmentSlot.HAND));
    }

    @Test void cancellingTheStatisticDoesNotCancelAnAcceptedNativeUse() {
        kit.configure("meal", Application.BONE_MEAL, 0, MechanicLimits.NONE);
        Fake meal = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 4, "meal", "unique");
        click(meal, EquipmentSlot.HAND);
        var statistic = new org.bukkit.event.player.PlayerStatisticIncrementEvent(kit.player, org.bukkit.Statistic.USE_ITEM, 0, 1, Material.BONE_MEAL);
        statistic.setCancelled(true);
        listener.onNativeUse(statistic);
        meal.amount--;
        runTasks();
        assertEquals(4, kit.slots.get(EquipmentSlot.HAND).getAmount());
    }

    @Test void validAttemptWithoutVisibleChangeRestoresFullStackAndBooksOnce() {
        kit.configure("meal", Application.BONE_MEAL, 10, MechanicLimits.NONE);
        Fake meal = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 8, "meal", "a");
        click(meal, EquipmentSlot.HAND);
        vanillaConsumes(EquipmentSlot.HAND, meal);
        runTasks();
        assertEquals(8, kit.slots.get(EquipmentSlot.HAND).getType() == Material.BONE_MEAL
            ? kit.slots.get(EquipmentSlot.HAND).getAmount() : -1);
        runTasks(); // kein zweiter Abschluss
        assertTrue(click(meal, EquipmentSlot.HAND).isCancelled()); // Cooldown wurde gebucht
    }

    @Test void invalidTargetThatVanillaDidNotConsumeChangesNothingAndBooksNothing() {
        kit.configure("meal", Application.BONE_MEAL, 10, MechanicLimits.NONE);
        Fake meal = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 8, "meal", "a");
        click(meal, EquipmentSlot.HAND);
        runTasks();
        assertSame(meal.item, kit.slots.get(EquipmentSlot.HAND));
        assertFalse(click(meal, EquipmentSlot.HAND).isCancelled());
    }

    @Test void lastItemOfASingleExemplarIsRestoredWithChargedUses() {
        MechanicLimits limits = uses(3, "keep");
        kit.configure("meal", Application.BONE_MEAL, 0, limits);
        Fake meal = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 1, "meal", "a");
        click(meal, EquipmentSlot.HAND);
        vanillaConsumes(EquipmentSlot.HAND, meal);
        runTasks();
        assertEquals(2, limits.getUses(kit.slots.get(EquipmentSlot.HAND)));
    }

    @Test void lastUseDestroyStaysConsumed() {
        kit.configure("meal", Application.BONE_MEAL, 0, uses(1, "destroy"));
        Fake meal = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 1, "meal", "a");
        click(meal, EquipmentSlot.HAND);
        vanillaConsumes(EquipmentSlot.HAND, meal);
        runTasks();
        assertEquals(Material.AIR, kit.slots.get(EquipmentSlot.HAND).getType());
    }

    @Test void gateRefusalCancelsSoVanillaCannotConsume() {
        kit.configure("meal", Application.BONE_MEAL, 0, InfiniteTestKit.limits("worlds:\n  deny: [event]"));
        Fake meal = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 2, "meal", "a");
        kit.worldName = "event";
        assertTrue(click(meal, EquipmentSlot.HAND).isCancelled());
        assertTrue(tasks.isEmpty());
        kit.worldName = "farmwelt";
        kit.protectionAllows = false;
        assertTrue(click(meal, EquipmentSlot.HAND).isCancelled());
        assertEquals("infinite.denied", kit.messages.get(kit.messages.size() - 1));
    }

    @Test void growthBeyondProtectionIsCancelledAndRestoredWithoutCharging() {
        MechanicLimits limits = uses(3, "keep");
        kit.configure("meal", Application.BONE_MEAL, 0, limits);
        Fake meal = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 1, "meal", "a");
        click(meal, EquipmentSlot.HAND);
        BlockState state = mock(BlockState.class);
        Block grown = kit.block(Material.OAK_LOG);
        when(state.getBlock()).thenReturn(grown);
        kit.protectionAllows = false;
        var fertilize = new BlockFertilizeEvent(clicked, kit.player, List.of(state));
        listener.onFertilize(fertilize);
        assertTrue(fertilize.isCancelled());
        vanillaConsumes(EquipmentSlot.HAND, meal);
        runTasks();
        assertEquals(3, limits.getUses(kit.slots.get(EquipmentSlot.HAND)));
    }

    @Test void swappedSlotOrChangedExemplarIsNeverTouched() {
        kit.configure("meal", Application.BONE_MEAL, 0, MechanicLimits.NONE);
        Fake meal = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 4, "meal", "a");
        click(meal, EquipmentSlot.HAND);
        Fake other = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 3, "meal", "other");
        runTasks();
        assertSame(other.item, kit.slots.get(EquipmentSlot.HAND));
        assertEquals(3, other.amount);
    }

    @Test void dropSlotSwitchAndLogoutSettleImmediatelyAndOnlyOnce() {
        kit.configure("meal", Application.BONE_MEAL, 0, MechanicLimits.NONE);
        Fake meal = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 5, "meal", "a");
        click(meal, EquipmentSlot.HAND);
        vanillaConsumes(EquipmentSlot.HAND, meal);
        listener.settleAll(kit.player); // PlayerQuit/Drop/Held/Swap/Click rufen dies auf
        assertEquals(5, kit.slots.get(EquipmentSlot.HAND).getAmount());
        kit.slots.get(EquipmentSlot.HAND).setAmount(4); // nachfolgende Spieleraktion
        runTasks(); // der geplante Abschluss ist erledigt und tut nichts mehr
        assertEquals(4, kit.slots.get(EquipmentSlot.HAND).getAmount());
    }

    @Test void creativeRecordsNothing() {
        kit.configure("meal", Application.BONE_MEAL, 0, MechanicLimits.NONE);
        Fake meal = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 2, "meal", "a");
        when(kit.player.getGameMode()).thenReturn(GameMode.CREATIVE);
        click(meal, EquipmentSlot.HAND);
        assertTrue(tasks.isEmpty());
    }

    @Test void twoExemplarsInBothHandsAreSettledSeparately() {
        MechanicLimits limits = uses(5, "keep");
        kit.configure("meal", Application.BONE_MEAL, 0, limits);
        Fake main = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 1, "meal", "main");
        Fake off = kit.hold(EquipmentSlot.OFF_HAND, Material.BONE_MEAL, 1, "meal", "off");
        // First event had no vanilla consumption and is completed before the next use.
        click(main, EquipmentSlot.HAND);
        runTasks();
        click(off, EquipmentSlot.OFF_HAND);
        vanillaConsumes(EquipmentSlot.OFF_HAND, off); // Vanilla nutzte nur die Nebenhand
        runTasks();
        assertSame(main.item, kit.slots.get(EquipmentSlot.HAND));
        assertEquals(4, limits.getUses(kit.slots.get(EquipmentSlot.OFF_HAND)));
        assertEquals(5, limits.getUses(main.item));
    }

    // ------------------------------------------------------------ Kessel

    @Test void cauldronUsesTheNativeBucketAdapterWithoutRecordingARefund() {
        MechanicLimits limits = uses(4, "keep");
        kit.configure("tap", Application.BUCKET, 0, limits);
        clicked = kit.block(Material.CAULDRON);
        Fake tap = kit.hold(EquipmentSlot.HAND, Material.WATER_BUCKET, 1, "tap", "a");
        click(tap, EquipmentSlot.HAND);
        assertTrue(tasks.isEmpty());
        runTasks();
        assertEquals(Material.WATER_BUCKET, kit.slots.get(EquipmentSlot.HAND).getType());
        assertEquals(4, limits.getUses(kit.slots.get(EquipmentSlot.HAND)));
    }

    @Test void fullCauldronThatKeepsTheBucketIsNotAUse() {
        MechanicLimits limits = uses(4, "keep");
        kit.configure("tap", Application.BUCKET, 0, limits);
        clicked = kit.block(Material.WATER_CAULDRON);
        Fake tap = kit.hold(EquipmentSlot.HAND, Material.WATER_BUCKET, 1, "tap", "a");
        click(tap, EquipmentSlot.HAND);
        runTasks();
        assertEquals(4, limits.getUses(kit.slots.get(EquipmentSlot.HAND)));
    }

    @Test void bucketOnNormalBlockLeavesPlacementToTheNativeBucketEvent() {
        kit.configure("tap", Application.BUCKET, 0, MechanicLimits.NONE);
        Fake tap = kit.hold(EquipmentSlot.HAND, Material.WATER_BUCKET, 1, "tap", "a");
        click(tap, EquipmentSlot.HAND);
        assertTrue(tasks.isEmpty());
    }

    @Test void emptySlotWithoutTheOriginalNativeBindingNeverRestoresAnItem() {
        listener = new InfiniteDeferredListener(kit.support, (p, action) -> tasks.add(action), (p, hand) -> () -> false);
        kit.configure("meal", Application.BONE_MEAL, 0, MechanicLimits.NONE);
        Fake meal = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 1, "meal", "a");
        click(meal, EquipmentSlot.HAND);
        kit.slots.remove(EquipmentSlot.HAND);
        runTasks();
        assertNull(kit.slots.get(EquipmentSlot.HAND));
    }

    @Test void cancellationAfterRecordNeverRecreatesItems() {
        kit.configure("meal", Application.BONE_MEAL, 0, MechanicLimits.NONE);
        Fake meal = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 1, "meal", "a");
        var event = click(meal, EquipmentSlot.HAND);
        event.setCancelled(true);
        runTasks();
        assertSame(meal.item, kit.slots.get(EquipmentSlot.HAND));
        assertEquals(1, meal.amount);
    }

    @Test void actualDropEventRollsBackTheSplitBeforeDeferredSettlement() {
        kit.configure("meal", Application.BONE_MEAL, 0, MechanicLimits.NONE);
        Fake meal = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 4, "meal", "a");
        click(meal, EquipmentSlot.HAND);
        vanillaConsumes(EquipmentSlot.HAND, meal);
        var drop = new org.bukkit.event.player.PlayerDropItemEvent(kit.player, mock(org.bukkit.entity.Item.class));
        listener.onDrop(drop);
        assertTrue(drop.isCancelled()); // native drop must undo its split, no blind slot refund here
        runTasks();
        assertEquals(4, kit.slots.get(EquipmentSlot.HAND).getAmount());
    }

    @Test void powderSnowUsesNativeBlockPlaceAndLastUseLeavesNoEmptyBucket() {
        kit.configure("snow", Application.BUCKET, 0, uses(1, "destroy"));
        Fake snow = kit.hold(EquipmentSlot.HAND, Material.POWDER_SNOW_BUCKET, 1, "snow", "a");
        click(snow, EquipmentSlot.HAND);
        var place = new org.bukkit.event.block.BlockPlaceEvent(clicked, mock(BlockState.class), clicked,
            snow.item, kit.player, true, EquipmentSlot.HAND);
        listener.onPowderPlace(place);
        Fake empty = kit.stack(Material.BUCKET, 1, null, "e");
        when(empty.item.hasItemMeta()).thenReturn(false);
        kit.slots.put(EquipmentSlot.HAND, empty.item);
        runTasks();
        assertEquals(Material.AIR, kit.slots.get(EquipmentSlot.HAND).getType());
    }

    @Test void handSwapCarriesTheCompletedStateIntoItsPreparedResultStacks() {
        var limits = uses(3, "keep");
        kit.configure("meal", Application.BONE_MEAL, 0, limits);
        Fake meal = kit.hold(EquipmentSlot.HAND, Material.BONE_MEAL, 1, "meal", "unique");
        Fake other = kit.hold(EquipmentSlot.OFF_HAND, Material.STONE, 1, null, "stone");
        click(meal, EquipmentSlot.HAND);
        vanillaConsumes(EquipmentSlot.HAND, meal);
        Fake air = kit.hold(EquipmentSlot.HAND, Material.AIR, 0, null, "air");
        var swap = new org.bukkit.event.player.PlayerSwapHandItemsEvent(kit.player, other.item.clone(), air.item.clone());
        listener.onSwap(swap);
        assertEquals(Material.BONE_MEAL, swap.getOffHandItem().getType());
        assertEquals(2, limits.getUses(swap.getOffHandItem()));
        assertEquals(Material.STONE, swap.getMainHandItem().getType());
    }
    @Test void tntNeedsAnAcceptedPlacementAndRestoresExactlyOneNativeUnit() {
        kit.configure("tnt", Application.PLACEABLE, 5, MechanicLimits.NONE);
        Fake tnt = kit.hold(EquipmentSlot.OFF_HAND, Material.TNT, 4, "tnt", "unique");
        when(clicked.getType()).thenReturn(Material.TNT);
        click(tnt, EquipmentSlot.OFF_HAND);
        var place = new org.bukkit.event.block.BlockPlaceEvent(clicked, mock(BlockState.class), clicked, tnt.item, kit.player, true, EquipmentSlot.OFF_HAND);
        listener.onPowderPlace(place); tnt.amount--; runTasks();
        assertEquals(4, kit.slots.get(EquipmentSlot.OFF_HAND).getAmount());
        assertEquals("unique", InfiniteTestKit.FAKES.get(kit.slots.get(EquipmentSlot.OFF_HAND)).tag);
        assertEquals(InfiniteSupport.Denial.COOLDOWN, kit.support.check(kit.player, tnt.item, kit.support.resolve(tnt.item, Application.PLACEABLE)));
    }
    @Test void cancelledTntAndMissingBindingNeverRestoreOldInventorySnapshots() {
        kit.configure("tnt", Application.PLACEABLE, 0, MechanicLimits.NONE);
        Fake tnt = kit.hold(EquipmentSlot.HAND, Material.TNT, 1, "tnt", "old");
        when(clicked.getType()).thenReturn(Material.TNT);
        click(tnt, EquipmentSlot.HAND);
        var place = new org.bukkit.event.block.BlockPlaceEvent(clicked, mock(BlockState.class), clicked, tnt.item, kit.player, true, EquipmentSlot.HAND);
        listener.onPowderPlace(place); place.setCancelled(true);
        Fake replacement = kit.hold(EquipmentSlot.HAND, Material.DIAMOND, 2, null, "new"); runTasks();
        assertSame(replacement.item, kit.slots.get(EquipmentSlot.HAND));
        listener = new InfiniteDeferredListener(kit.support, (p, action) -> tasks.add(action), (p, hand) -> () -> false);
        kit.hold(EquipmentSlot.HAND, Material.TNT, 1, "tnt", "old"); click(tnt, EquipmentSlot.HAND);
        var accepted = new org.bukkit.event.block.BlockPlaceEvent(clicked, mock(BlockState.class), clicked, tnt.item, kit.player, true, EquipmentSlot.HAND);
        listener.onPowderPlace(accepted); kit.slots.remove(EquipmentSlot.HAND); runTasks(); assertNull(kit.slots.get(EquipmentSlot.HAND));
    }

    @Test void sourceRemovedDuringInteractionNeverBindsTheEmptySlotForARefund() {
        kit.configure("tnt", Application.PLACEABLE, 0, MechanicLimits.NONE);
        Fake tnt = kit.hold(EquipmentSlot.HAND, Material.TNT, 1, "tnt", "source");
        var event = new PlayerInteractEvent(kit.player, Action.RIGHT_CLICK_BLOCK, tnt.item, clicked, BlockFace.UP, EquipmentSlot.HAND);
        listener.beforeInteract(event); listener.gate(event);
        kit.slots.remove(EquipmentSlot.HAND); // a callback took ownership before MONITOR
        listener.record(event); assertTrue(event.isCancelled());
        runTasks(); assertNull(kit.slots.get(EquipmentSlot.HAND));
    }

}
