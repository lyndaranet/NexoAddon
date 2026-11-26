package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static zone.vao.nexoAddon.items.mechanics.InfiniteTestKit.uses;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.InfiniteMechanic.Application;
import zone.vao.nexoAddon.items.mechanics.InfiniteTestKit.Fake;

/** Mockito-Fakes mit echten Event-Objekten; keine Bukkit-Server-Integration. */
class InfiniteBucketListenerTest {
    private InfiniteTestKit kit;
    private InfiniteBucketListener listener;
    private Block target;

    @BeforeEach void setup() {
        kit = new InfiniteTestKit();
        listener = new InfiniteBucketListener(kit.support);
        target = kit.block(Material.AIR);
    }

    /** Verhält sich wie Bukkit: MONITOR läuft nur für nicht abgebrochene Events (ignoreCancelled). */
    private PlayerBucketEmptyEvent pour(Material bucket, EquipmentSlot hand, boolean lateCancel) {
        var event = new PlayerBucketEmptyEvent(kit.player, target, target, BlockFace.UP, bucket,
            kit.stack(Material.BUCKET, 1, null, "empty").item, hand);
        listener.gate(event);
        if (!event.isCancelled() && lateCancel) event.setCancelled(true);
        if (!event.isCancelled()) listener.commit(event);
        kit.tick(); // Entity-Scheduler des nächsten Ticks: Abschluss, Freigabe der Reservierung, Resync
        return event;
    }

    @Test void everySupportedBucketReturnsTheSameExemplarAndNoEmptyBucket() {
        kit.configure("tap", Application.BUCKET, 0, MechanicLimits.NONE);
        for (Material bucket : new Material[]{Material.WATER_BUCKET, Material.LAVA_BUCKET, Material.POWDER_SNOW_BUCKET}) {
            Fake tap = kit.hold(EquipmentSlot.HAND, bucket, 1, "tap", "a");
            var event = pour(bucket, EquipmentSlot.HAND, false);
            assertFalse(event.isCancelled());
            assertEquals(bucket, event.getItemStack().getType());
            assertEquals(1, event.getItemStack().getAmount());
            assertEquals("tap", InfiniteTestKit.FAKES.get(event.getItemStack()).id);
            assertSame(tap.item, kit.slots.get(EquipmentSlot.HAND));
        }
    }

    @Test void inventoryIsResentSoTheClientPredictionOfAnEmptyBucketIsCorrected() {
        kit.configure("tap", Application.BUCKET, 0, MechanicLimits.NONE);
        kit.hold(EquipmentSlot.HAND, Material.WATER_BUCKET, 1, "tap", "a");
        pour(Material.WATER_BUCKET, EquipmentSlot.HAND, false);
        verify(kit.player).updateInventory();
    }

    @Test void cancelledPourNeverResyncsOrBooks() {
        kit.configure("tap", Application.BUCKET, 60, MechanicLimits.NONE);
        kit.hold(EquipmentSlot.HAND, Material.WATER_BUCKET, 1, "tap", "a");
        assertTrue(pour(Material.WATER_BUCKET, EquipmentSlot.HAND, true).isCancelled());
        verify(kit.player, never()).updateInventory();
        assertFalse(pour(Material.WATER_BUCKET, EquipmentSlot.HAND, false).isCancelled()); // kein Cooldown
    }

    @Test void usesAreChargedAndLastUseLeavesNoBucketAtAll() {
        MechanicLimits limits = uses(2, "destroy");
        kit.configure("tap", Application.BUCKET, 0, limits);
        kit.hold(EquipmentSlot.HAND, Material.WATER_BUCKET, 1, "tap", "a");
        var first = pour(Material.WATER_BUCKET, EquipmentSlot.HAND, false);
        assertEquals(1, limits.getUses(first.getItemStack()));
        Fake last = kit.hold(EquipmentSlot.HAND, Material.WATER_BUCKET, 1, "tap", "a");
        last.meta = first.getItemStack().getItemMeta();
        assertEquals(Material.AIR, pour(Material.WATER_BUCKET, EquipmentSlot.HAND, false).getItemStack().getType());
    }

    @Test void offHandBucketChargesOnlyTheOffHandExemplar() {
        MechanicLimits limits = uses(3, "keep");
        kit.configure("tap", Application.BUCKET, 0, limits);
        Fake main = kit.hold(EquipmentSlot.HAND, Material.WATER_BUCKET, 1, "tap", "main");
        kit.hold(EquipmentSlot.OFF_HAND, Material.WATER_BUCKET, 1, "tap", "off");
        var event = pour(Material.WATER_BUCKET, EquipmentSlot.OFF_HAND, false);
        assertEquals(2, limits.getUses(event.getItemStack()));
        assertEquals(3, limits.getUses(main.item));
    }

    @Test void hardenedProtectionDenialCancelsWithoutLosingTheBucket() {
        kit.configure("tap", Application.BUCKET, 0, uses(3, "destroy"));
        kit.hold(EquipmentSlot.HAND, Material.WATER_BUCKET, 1, "tap", "a");
        kit.protectionAllows = false;
        assertTrue(pour(Material.WATER_BUCKET, EquipmentSlot.HAND, false).isCancelled());
        assertEquals("infinite.denied", kit.messages.get(0));
    }

    @Test void entityBucketsAndOtherApplicationsAreNotCovered() {
        kit.configure("tap", Application.BUCKET, 0, MechanicLimits.NONE);
        kit.hold(EquipmentSlot.HAND, Material.WATER_BUCKET, 1, "tap", "a");
        var fish = pour(Material.TROPICAL_FISH_BUCKET, EquipmentSlot.HAND, false);
        assertFalse(fish.isCancelled());
        assertNotEquals(Material.WATER_BUCKET, fish.getItemStack().getType());
        kit.configure("rocket", Application.ROCKET, 0, MechanicLimits.NONE);
        kit.hold(EquipmentSlot.HAND, Material.WATER_BUCKET, 1, "rocket", "a");
        assertNotEquals(Material.WATER_BUCKET, pour(Material.WATER_BUCKET, EquipmentSlot.HAND, false).getItemStack().getType());
    }

    @Test void cooldownIsBookedOnceAndRefusalKeepsTheItem() {
        kit.configure("tap", Application.BUCKET, 5, MechanicLimits.NONE);
        kit.hold(EquipmentSlot.HAND, Material.WATER_BUCKET, 1, "tap", "a");
        assertFalse(pour(Material.WATER_BUCKET, EquipmentSlot.HAND, false).isCancelled());
        assertTrue(pour(Material.WATER_BUCKET, EquipmentSlot.HAND, false).isCancelled());
        kit.now += 5_000;
        assertFalse(pour(Material.WATER_BUCKET, EquipmentSlot.HAND, false).isCancelled());
    }

    @Test void creativeIsLeftToVanilla() {
        kit.configure("tap", Application.BUCKET, 0, uses(3, "keep"));
        kit.hold(EquipmentSlot.HAND, Material.WATER_BUCKET, 1, "tap", "a");
        when(kit.player.getGameMode()).thenReturn(GameMode.CREATIVE);
        assertEquals(Material.BUCKET, pour(Material.WATER_BUCKET, EquipmentSlot.HAND, false).getItemStack().getType());
        verify(kit.player, never()).updateInventory();
    }

    @Test void commitRunsOnlyAtMonitorForNonCancelledEvents() throws Exception {
        EventHandler handler = InfiniteBucketListener.class.getMethod("commit", PlayerBucketEmptyEvent.class)
            .getAnnotation(EventHandler.class);
        assertEquals(EventPriority.MONITOR, handler.priority());
        assertTrue(handler.ignoreCancelled());
    }
}
