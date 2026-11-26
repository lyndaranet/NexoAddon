package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static zone.vao.nexoAddon.items.mechanics.InfiniteTestKit.uses;

import com.destroystokyo.paper.event.player.PlayerElytraBoostEvent;
import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import com.destroystokyo.paper.event.player.PlayerReadyArrowEvent;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.InfiniteMechanic.Application;
import zone.vao.nexoAddon.items.mechanics.InfiniteTestKit.Fake;

/** Mockito-Fakes mit echten Event-Objekten; keine Bukkit-Server-Integration. */
@SuppressWarnings("removal")
class InfiniteUseListenerTest {
    private InfiniteTestKit kit;
    private InfiniteUseListener listener;

    @BeforeEach void setup() {
        kit = new InfiniteTestKit();
        listener = new InfiniteUseListener(kit.support);
    }

    /** Verhält sich wie Bukkit: MONITOR läuft nur für nicht abgebrochene Events (ignoreCancelled). */
    private PlayerItemConsumeEvent consume(Fake used, EquipmentSlot hand, boolean lateCancel) {
        kit.tick();
        var event = new PlayerItemConsumeEvent(kit.player, used.item, hand);
        listener.gateConsume(event);
        if (!event.isCancelled() && lateCancel) event.setCancelled(true);
        if (!event.isCancelled()) listener.commitConsume(event);
        return event;
    }

    private void boost(PlayerElytraBoostEvent event) {
        listener.commitBoost(event);
        listener.observeSpawn(new org.bukkit.event.entity.ProjectileLaunchEvent(event.getFirework()));
        kit.tick();
    }

    private void launch(PlayerLaunchProjectileEvent event) {
        listener.commitLaunch(event);
        listener.observeSpawn(new org.bukkit.event.entity.ProjectileLaunchEvent(event.getProjectile()));
        kit.tick();
    }

    private PlayerItemConsumeEvent consume(Fake used) {
        return consume(used, EquipmentSlot.HAND, false);
    }

    // ------------------------------------------------------------ Nahrung

    @Test void stackedFoodKeepsWholeStackWithoutExtraItems() {
        kit.configure("steak", Application.CONSUMABLE, 0, MechanicLimits.NONE);
        Fake steak = kit.hold(EquipmentSlot.HAND, Material.COOKED_BEEF, 5, "steak", "a");
        var event = consume(steak);
        assertFalse(event.isCancelled());
        assertEquals(5, event.getReplacement().getAmount());
        assertSame(Material.COOKED_BEEF, event.getReplacement().getType());
        assertEquals(5, steak.amount); // das Original wurde nie verändert
    }

    @Test void singleSoupWithNativeRemainderYieldsExemplarNotBowl() {
        kit.configure("soup", Application.CONSUMABLE, 0, MechanicLimits.NONE);
        kit.remainders.add("soup");
        Fake soup = kit.hold(EquipmentSlot.HAND, Material.MUSHROOM_STEW, 1, "soup", "a");
        var event = consume(soup);
        assertEquals(Material.MUSHROOM_STEW, event.getReplacement().getType());
        assertEquals(1, event.getReplacement().getAmount());
    }

    @Test void stackWithNativeRemainderIsRefusedBeforeEatingSoNoBowlCanDuplicate() {
        kit.configure("soup", Application.CONSUMABLE, 0, MechanicLimits.NONE);
        kit.remainders.add("soup");
        Fake soup = kit.hold(EquipmentSlot.HAND, Material.MUSHROOM_STEW, 3, "soup", "a");
        var event = consume(soup);
        assertTrue(event.isCancelled());
        assertNull(event.getReplacement());
        assertEquals("infinite.stack", kit.messages.get(0));
    }

    @Test void usesAreChargedOnReplacementAndLastUseLeavesNothing() {
        MechanicLimits limits = uses(2, "destroy");
        kit.configure("apple", Application.CONSUMABLE, 0, limits);
        Fake apple = kit.hold(EquipmentSlot.HAND, Material.GOLDEN_APPLE, 1, "apple", "a");
        var first = consume(apple);
        assertEquals(1, limits.getUses(first.getReplacement()));
        assertEquals(2, limits.getUses(apple.item)); // Abrechnung nur auf der Kopie
        Fake second = kit.hold(EquipmentSlot.HAND, Material.GOLDEN_APPLE, 1, "apple", "a");
        second.meta = first.getReplacement().getItemMeta();
        kit.slots.put(EquipmentSlot.HAND, second.item);
        var last = consume(second);
        assertEquals(Material.AIR, last.getReplacement().getType()); // keine Wiederbelebung, auch kein Rest
    }

    @Test void keepModeEndsEmptyAndRefusesNextUse() {
        MechanicLimits limits = uses(1, "keep");
        kit.configure("apple", Application.CONSUMABLE, 0, limits);
        Fake apple = kit.hold(EquipmentSlot.HAND, Material.GOLDEN_APPLE, 1, "apple", "a");
        var last = consume(apple);
        assertEquals(0, limits.getUses(last.getReplacement()));
        Fake empty = kit.hold(EquipmentSlot.HAND, Material.GOLDEN_APPLE, 1, "apple", "a");
        empty.meta = last.getReplacement().getItemMeta();
        var refused = consume(empty);
        assertTrue(refused.isCancelled());
        assertNull(refused.getReplacement());
        assertEquals("infinite.empty", kit.messages.get(0));
    }

    @Test void usesRequireSingleItemInsteadOfSilentlyChangingAStack() {
        kit.configure("apple", Application.CONSUMABLE, 0, uses(3, "destroy"));
        Fake apple = kit.hold(EquipmentSlot.HAND, Material.GOLDEN_APPLE, 4, "apple", "a");
        assertTrue(consume(apple).isCancelled());
        assertEquals(4, apple.amount);
    }

    @Test void offHandConsumeChargesOnlyThatExemplarNotTheSameIdInMainHand() {
        MechanicLimits limits = uses(5, "keep");
        kit.configure("milk", Application.CONSUMABLE, 0, limits);
        Fake main = kit.hold(EquipmentSlot.HAND, Material.MILK_BUCKET, 1, "milk", "main");
        Fake off = kit.hold(EquipmentSlot.OFF_HAND, Material.MILK_BUCKET, 1, "milk", "off");
        var event = consume(off, EquipmentSlot.OFF_HAND, false);
        assertEquals(4, limits.getUses(event.getReplacement()));
        assertEquals(5, limits.getUses(main.item));
        assertEquals(5, limits.getUses(off.item));
    }

    @Test void replacementIsNotSetWhenSlotNoLongerHoldsTheExemplar() {
        kit.configure("steak", Application.CONSUMABLE, 0, MechanicLimits.NONE);
        Fake steak = kit.stack(Material.COOKED_BEEF, 2, "steak", "a");
        kit.hold(EquipmentSlot.HAND, Material.COOKED_BEEF, 2, "steak", "other");
        assertTrue(consume(steak).isCancelled());
    }

    @Test void lateCancellationNeitherReplacesNorBooksCooldown() {
        kit.configure("steak", Application.CONSUMABLE, 30, MechanicLimits.NONE);
        Fake steak = kit.hold(EquipmentSlot.HAND, Material.COOKED_BEEF, 1, "steak", "a");
        var cancelled = consume(steak, EquipmentSlot.HAND, true);
        assertNull(cancelled.getReplacement());
        assertFalse(consume(steak).isCancelled()); // kein Cooldown gebucht
    }

    @Test void cooldownBlocksUntilExactBoundaryAndDeniedAttemptsDoNotBook() {
        kit.configure("steak", Application.CONSUMABLE, 10, MechanicLimits.NONE);
        Fake steak = kit.hold(EquipmentSlot.HAND, Material.COOKED_BEEF, 1, "steak", "a");
        assertFalse(consume(steak).isCancelled());
        kit.now += 9_999;
        var denied = consume(steak);
        assertTrue(denied.isCancelled());
        assertNull(denied.getReplacement());
        assertEquals("infinite.cooldown:1", kit.messages.get(0));
        kit.now += 1; // genau 10 Sekunden nach der gebuchten Anwendung
        assertFalse(consume(steak).isCancelled());
    }

    @Test void blockedWorldAndCreativeNeverChargeOrRefund() {
        kit.configure("steak", Application.CONSUMABLE, 0, InfiniteTestKit.limits("worlds:\n  deny: [event]"));
        Fake steak = kit.hold(EquipmentSlot.HAND, Material.COOKED_BEEF, 1, "steak", "a");
        kit.worldName = "event";
        assertTrue(consume(steak).isCancelled());
        assertEquals("infinite.world", kit.messages.get(0));
        kit.worldName = "farmwelt";
        when(kit.player.getGameMode()).thenReturn(GameMode.CREATIVE);
        assertNull(consume(steak).getReplacement()); // Vanilla verbraucht im Creative nichts
    }

    @Test void nonInfiniteAndOtherPathsAreIgnored() {
        Fake plain = kit.hold(EquipmentSlot.HAND, Material.COOKED_BEEF, 1, null, "a");
        assertNull(consume(plain).getReplacement());
        kit.configure("rocket", Application.ROCKET, 0, MechanicLimits.NONE);
        Fake rocket = kit.hold(EquipmentSlot.HAND, Material.FIREWORK_ROCKET, 1, "rocket", "a");
        assertNull(consume(rocket).getReplacement());
    }

    // -------------------------------------------------------------- Raketen

    @Test void elytraBoostConsumesNothingAndKeepsStackAndMetadata() {
        kit.configure("rocket", Application.ROCKET, 0, MechanicLimits.NONE);
        Fake rocket = kit.hold(EquipmentSlot.HAND, Material.FIREWORK_ROCKET, 16, "rocket", "a");
        var event = new PlayerElytraBoostEvent(kit.player, rocket.item, mock(Firework.class), EquipmentSlot.HAND);
        listener.gateBoost(event);
        boost(event);
        assertFalse(event.isCancelled());
        assertFalse(event.shouldConsume());
        assertEquals(16, rocket.amount);
    }

    @Test void boostWithUsesChargesTheMirrorInPlaceAndConsumesOnlyOnLastUse() {
        MechanicLimits limits = uses(2, "destroy");
        kit.configure("rocket", Application.ROCKET, 0, limits);
        Fake rocket = kit.hold(EquipmentSlot.HAND, Material.FIREWORK_ROCKET, 1, "rocket", "a");
        var first = new PlayerElytraBoostEvent(kit.player, rocket.item, mock(Firework.class), EquipmentSlot.HAND);
        listener.gateBoost(first);
        boost(first);
        assertFalse(first.shouldConsume());
        assertEquals(1, limits.getUses(rocket.item));
        var last = new PlayerElytraBoostEvent(kit.player, rocket.item, mock(Firework.class), EquipmentSlot.HAND);
        listener.gateBoost(last);
        boost(last);
        assertFalse(last.shouldConsume()); // native consumption stays suppressed; settlement removes it once
        assertEquals(0, rocket.amount);
    }

    @Test void cancelledBoostNeverChargesAndRefusedBoostStaysCancelled() {
        MechanicLimits limits = uses(3, "keep");
        kit.configure("rocket", Application.ROCKET, 5, limits);
        Fake rocket = kit.hold(EquipmentSlot.HAND, Material.FIREWORK_ROCKET, 1, "rocket", "a");
        var event = new PlayerElytraBoostEvent(kit.player, rocket.item, mock(Firework.class), EquipmentSlot.HAND);
        listener.gateBoost(event);
        event.setCancelled(true); // spätes Plugin; MONITOR läuft nicht (ignoreCancelled)
        assertEquals(3, limits.getUses(rocket.item));
        kit.tick(); // the cancelled event releases its reservation after final dispatch
        var ok = new PlayerElytraBoostEvent(kit.player, rocket.item, mock(Firework.class), EquipmentSlot.HAND);
        listener.gateBoost(ok);
        boost(ok);
        var second = new PlayerElytraBoostEvent(kit.player, rocket.item, mock(Firework.class), EquipmentSlot.HAND);
        listener.gateBoost(second);
        assertTrue(second.isCancelled()); // Cooldown
        assertEquals(2, limits.getUses(rocket.item));
    }

    @Test void blockLaunchAndThrowsUseShouldConsumeAndChargeTheMirror() {
        MechanicLimits limits = uses(3, "keep");
        kit.configure("rocket", Application.ROCKET, 0, limits);
        kit.configure("snow", Application.THROWN, 0, MechanicLimits.NONE);
        Fake rocket = kit.hold(EquipmentSlot.HAND, Material.FIREWORK_ROCKET, 1, "rocket", "a");
        var launch = new PlayerLaunchProjectileEvent(kit.player, rocket.item, mock(Projectile.class));
        listener.gateLaunch(launch);
        launch(launch);
        assertFalse(launch.shouldConsume());
        assertEquals(2, limits.getUses(rocket.item));
        Fake snow = kit.hold(EquipmentSlot.OFF_HAND, Material.SNOWBALL, 16, "snow", "a");
        var throwing = new PlayerLaunchProjectileEvent(kit.player, snow.item, mock(Projectile.class));
        listener.gateLaunch(throwing);
        launch(throwing);
        assertFalse(throwing.shouldConsume());
        assertEquals(16, snow.amount);
    }

    @Test void refusedLaunchIsCancelledSoNoProjectileOrConsumptionHappens() {
        kit.configure("pearl", Application.THROWN, 0, InfiniteTestKit.limits("worlds:\n  deny: [event]"));
        Fake pearl = kit.hold(EquipmentSlot.HAND, Material.ENDER_PEARL, 4, "pearl", "a");
        kit.worldName = "event";
        var event = new PlayerLaunchProjectileEvent(kit.player, pearl.item, mock(Projectile.class));
        listener.gateLaunch(event);
        assertTrue(event.isCancelled());
    }

    // ------------------------------------------------------------- Armbrust

    @Test void crossbowAmmoSelectionAndLoadedShotAreRejectedForInfiniteRockets() {
        kit.configure("rocket", Application.ROCKET, 0, MechanicLimits.NONE);
        Fake rocket = kit.hold(EquipmentSlot.OFF_HAND, Material.FIREWORK_ROCKET, 8, "rocket", "a");
        Fake crossbow = kit.stack(Material.CROSSBOW, 1, null, "c");
        var ready = new PlayerReadyArrowEvent(kit.player, crossbow.item, rocket.item);
        listener.rejectCrossbowAmmo(ready);
        assertTrue(ready.isCancelled());
        var shot = new EntityShootBowEvent(kit.player, crossbow.item, rocket.item, mock(org.bukkit.entity.Entity.class),
            EquipmentSlot.HAND, 1f, true);
        listener.rejectCrossbowShot(shot);
        assertTrue(shot.isCancelled());
        assertEquals(8, rocket.amount);
    }

    @Test void crossbowWithPlainAmmoIsUntouched() {
        kit.configure("rocket", Application.ROCKET, 0, MechanicLimits.NONE);
        Fake arrow = kit.stack(Material.ARROW, 8, null, "a");
        Fake plainRocket = kit.stack(Material.FIREWORK_ROCKET, 8, null, "p");
        Fake crossbow = kit.stack(Material.CROSSBOW, 1, null, "c");
        var ready = new PlayerReadyArrowEvent(kit.player, crossbow.item, arrow.item);
        listener.rejectCrossbowAmmo(ready);
        var plain = new PlayerReadyArrowEvent(kit.player, crossbow.item, plainRocket.item);
        listener.rejectCrossbowAmmo(plain);
        assertFalse(ready.isCancelled());
        assertFalse(plain.isCancelled());
    }

    // ------------------------------------------------- Bukkit-Registrierung

    @Test void adaptersCommitOnlyAtMonitorAndOnlyForNonCancelledEvents() throws Exception {
        check(InfiniteUseListener.class.getMethod("commitConsume", PlayerItemConsumeEvent.class));
        check(InfiniteUseListener.class.getMethod("commitBoost", PlayerElytraBoostEvent.class));
        check(InfiniteUseListener.class.getMethod("commitLaunch", PlayerLaunchProjectileEvent.class));
    }

    @Test void everyThrownProfileUsesNativeConsumptionControl() {
        for (Material material : InfiniteMechanic.THROWABLES) {
            kit.configure(material.name(), Application.THROWN, 0, MechanicLimits.NONE);
            Fake item = kit.hold(EquipmentSlot.OFF_HAND, material, 9, material.name(), "unique");
            var event = new PlayerLaunchProjectileEvent(kit.player, item.item, mock(Projectile.class));
            listener.gateLaunch(event);
            launch(event);
            assertFalse(event.isCancelled(), material.name());
            assertFalse(event.shouldConsume(), material.name());
            assertEquals(9, item.amount, material.name());
        }
    }

    @Test void laterSpawnCancellationDoesNotChargeOrStartCooldown() {
        var limits = uses(1, "destroy");
        kit.configure("pearl", Application.THROWN, 10, limits);
        Fake pearl = kit.hold(EquipmentSlot.HAND, Material.ENDER_PEARL, 1, "pearl", "unique");
        var projectile = mock(Projectile.class);
        var event = new PlayerLaunchProjectileEvent(kit.player, pearl.item, projectile);
        listener.gateLaunch(event);
        listener.commitLaunch(event);
        var spawn = new org.bukkit.event.entity.ProjectileLaunchEvent(projectile);
        listener.observeSpawn(spawn);
        spawn.setCancelled(true); // after player launch AND our spawn observer
        kit.tick();
        assertEquals(1, limits.getUses(pearl.item));
        assertEquals(1, pearl.amount);
        var retry = new PlayerLaunchProjectileEvent(kit.player, pearl.item, mock(Projectile.class));
        listener.gateLaunch(retry);
        assertFalse(retry.isCancelled());
    }

    @Test void cancellationAfterOurMonitorDoesNotChargeOrBook() {
        var limits = uses(2, "keep");
        kit.configure("food", Application.CONSUMABLE, 10, limits);
        Fake food = kit.hold(EquipmentSlot.HAND, Material.COOKED_BEEF, 1, "food", "unique");
        var event = consume(food);
        event.setCancelled(true); // even a later MONITOR handler is respected by deferred accounting
        kit.tick();
        assertEquals(2, limits.getUses(food.item));
        assertFalse(consume(food).isCancelled());
    }

    @Test void pendingLastUseIsReservedAndSameEventCannotChargeTwice() {
        var limits = uses(1, "destroy");
        kit.configure("pearl", Application.THROWN, 0, limits);
        Fake pearl = kit.hold(EquipmentSlot.HAND, Material.ENDER_PEARL, 1, "pearl", "unique");
        var event = new PlayerLaunchProjectileEvent(kit.player, pearl.item, mock(Projectile.class));
        listener.gateLaunch(event);
        listener.commitLaunch(event);
        listener.commitLaunch(event);
        var other = new PlayerLaunchProjectileEvent(kit.player, pearl.item, mock(Projectile.class));
        listener.gateLaunch(other);
        assertTrue(other.isCancelled());
        listener.observeSpawn(new org.bukkit.event.entity.ProjectileLaunchEvent(event.getProjectile()));
        kit.tick();
        assertEquals(0, pearl.amount);
    }

    @Test void legacyUsageCounterAndForeignDataArePreserved() {
        var limits = uses(12, "keep");
        kit.configure("food", Application.CONSUMABLE, 0, limits);
        Fake food = kit.hold(EquipmentSlot.HAND, Material.COOKED_BEEF, 1, "food", "unique");
        var meta = food.item.getItemMeta();
        var foreign = new org.bukkit.NamespacedKey("otherplugin", "state");
        meta.getPersistentDataContainer().set(foreign, org.bukkit.persistence.PersistentDataType.STRING, "persist-me");
        meta.getPersistentDataContainer().set(new org.bukkit.NamespacedKey("nexoaddon", "infinite_food_uses"),
            org.bukkit.persistence.PersistentDataType.INTEGER, 3);
        food.item.setItemMeta(meta);
        var result = consume(food).getReplacement();
        assertEquals(2, limits.getUses(result));
        assertEquals("persist-me", result.getItemMeta().getPersistentDataContainer()
            .get(foreign, org.bukkit.persistence.PersistentDataType.STRING));
        assertEquals(12, limits.getMax(result));
    }

    @Test void missingJobRequirementCancelsBeforeConsumableEffectsAndPreservesItem() {
        try (var jobs = org.mockito.Mockito.mockStatic(zone.vao.nexoAddon.utils.hooks.JobSystemHook.class)) {
            jobs.when(() -> zone.vao.nexoAddon.utils.hooks.JobSystemHook.normalize("miner")).thenReturn("miner");
            jobs.when(() -> zone.vao.nexoAddon.utils.hooks.JobSystemHook.isKnownJob("miner")).thenReturn(true);
            kit.configure("food", Application.CONSUMABLE, 0,
                InfiniteTestKit.limits("requires: {job: miner, min_level: 20}"));
            Fake food = kit.hold(EquipmentSlot.HAND, Material.COOKED_BEEF, 1, "food", "unique");
            assertTrue(consume(food).isCancelled());
            assertEquals(1, food.amount);
        }
    }

    @Test void dropAfterThrowChargesTheBoundDroppedExemplarWithoutRevivingTheHand() {
        var limits = uses(2, "keep");
        kit.configure("pearl", Application.THROWN, 0, limits);
        Fake pearl = kit.hold(EquipmentSlot.HAND, Material.ENDER_PEARL, 1, "pearl", "unique");
        var event = new PlayerLaunchProjectileEvent(kit.player, pearl.item, mock(Projectile.class));
        listener.gateLaunch(event);
        listener.commitLaunch(event);
        listener.observeSpawn(new org.bukkit.event.entity.ProjectileLaunchEvent(event.getProjectile()));
        ItemStackHolder holder = new ItemStackHolder(pearl.item.clone());
        var dropped = mock(org.bukkit.entity.Item.class);
        when(dropped.getItemStack()).thenAnswer(call -> holder.item);
        org.mockito.Mockito.doAnswer(call -> { holder.item = call.getArgument(0); return null; })
            .when(dropped).setItemStack(org.mockito.ArgumentMatchers.any());
        pearl.amount = 0;
        kit.slots.remove(EquipmentSlot.HAND);
        listener.onDrop(new org.bukkit.event.player.PlayerDropItemEvent(kit.player, dropped));
        kit.tick(); // native drop decision has finished
        assertEquals(1, limits.getUses(holder.item));
        assertNull(kit.slots.get(EquipmentSlot.HAND));
        kit.tick();
        assertEquals(1, limits.getUses(holder.item));
    }

    private static class ItemStackHolder {
        org.bukkit.inventory.ItemStack item;
        ItemStackHolder(org.bukkit.inventory.ItemStack item) { this.item = item; }
    }

    @Test void lateCancelledDropDebitsOnlyTheReturnedTokenBoundExemplar() {
        var limits = uses(1, "destroy");
        kit.configure("pearl", Application.THROWN, 0, limits);
        Fake pearl = kit.hold(EquipmentSlot.HAND, Material.ENDER_PEARL, 1, "pearl", "unique");
        var event = new PlayerLaunchProjectileEvent(kit.player, pearl.item, mock(Projectile.class));
        listener.gateLaunch(event); listener.commitLaunch(event);
        listener.observeSpawn(new org.bukkit.event.entity.ProjectileLaunchEvent(event.getProjectile()));
        var returned = pearl.item.clone();
        var dropped = mock(org.bukkit.entity.Item.class);
        when(dropped.getItemStack()).thenReturn(returned);
        var drop = new org.bukkit.event.player.PlayerDropItemEvent(kit.player, dropped);
        listener.onDrop(drop);
        drop.setCancelled(true);
        pearl.amount = 0;
        kit.slots.put(EquipmentSlot.HAND, returned); // native rollback AFTER all drop handlers
        kit.tick();
        assertEquals(0, returned.getAmount());
        org.mockito.Mockito.verify(dropped, org.mockito.Mockito.never()).remove();
    }

    @Test void consumingLastUseAlsoWorksWithOnEmptyConsume() {
        var limits = uses(1, "consume");
        kit.configure("milk", Application.CONSUMABLE, 0, limits);
        Fake milk = kit.hold(EquipmentSlot.HAND, Material.MILK_BUCKET, 1, "milk", "unique");
        assertEquals(Material.AIR, consume(milk).getReplacement().getType());
    }

    @Test void logoutReleasesACancelledGateEvenWhenTheEntitySchedulerRetires() {
        kit.configure("pearl", Application.THROWN, 0, uses(1, "keep"));
        Fake pearl = kit.hold(EquipmentSlot.HAND, Material.ENDER_PEARL, 1, "pearl", "unique");
        var cancelled = new PlayerLaunchProjectileEvent(kit.player, pearl.item, mock(Projectile.class));
        listener.gateLaunch(cancelled);
        cancelled.setCancelled(true);
        kit.completions.clear(); // retired player scheduler never runs the queued reservation cleanup
        listener.onQuit(new org.bukkit.event.player.PlayerQuitEvent(kit.player, net.kyori.adventure.text.Component.empty()));
        var relogged = new PlayerLaunchProjectileEvent(kit.player, pearl.item, mock(Projectile.class));
        listener.gateLaunch(relogged);
        assertFalse(relogged.isCancelled());
    }

    private static void check(java.lang.reflect.Method method) {
        EventHandler handler = method.getAnnotation(EventHandler.class);
        assertEquals(EventPriority.MONITOR, handler.priority(), method.getName());
        assertTrue(handler.ignoreCancelled(), method.getName());
    }
}
