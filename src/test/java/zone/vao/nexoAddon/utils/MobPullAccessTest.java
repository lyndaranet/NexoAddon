package zone.vao.nexoAddon.utils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MobPullAccessTest {
    private World world;
    private Player player;
    private Mob mob;
    private PluginManager plugins;
    private Location from;
    private Location to;

    @BeforeEach void setup() {
        plugins = mock(PluginManager.class);
        world = mock(World.class);
        when(world.getName()).thenReturn("rift_test");
        when(world.getMinHeight()).thenReturn(-64);
        when(world.getMaxHeight()).thenReturn(320);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        player = mock(Player.class);
        when(player.getWorld()).thenReturn(world);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        mob = mock(Mob.class);
        when(mob.getWorld()).thenReturn(world);
        when(mob.getUniqueId()).thenReturn(UUID.randomUUID());
        when(mob.getWidth()).thenReturn(.6);
        when(mob.getHeight()).thenReturn(1.8);
        from = new Location(world, 0, 64, 8);
        to = new Location(world, 0, 64, 2);
    }

    @Test void unprotectedLoadedWorldIsAllowed() {
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            assertTrue(MobPullAccess.mayPull(player, mob, from, to));
        }
    }
    @Test void unloadedPathAndFailedQueryBothDeny() {
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(false);
            assertFalse(MobPullAccess.mayPull(player, mob, from, to));
            when(world.isChunkLoaded(anyInt(), anyInt())).thenThrow(new IllegalStateException("World unavailable"));
            assertFalse(MobPullAccess.mayPull(player, mob, from, to));
        }
    }
    @Test void unsupportedProtectionProviderCannotGrantMovementViaBlockRights() {
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            when(plugins.isPluginEnabled("Towny")).thenReturn(true);
            assertFalse(MobPullAccess.mayPull(player, mob, from, to));
        }
    }
    @Test void disabledProtectionPluginWithoutRegisteredAdapterAlsoDenies() {
        Plugin towny = mock(Plugin.class);
        when(plugins.getPlugin("Towny")).thenReturn(towny);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            assertFalse(MobPullAccess.mayPull(player, mob, from, to));
        }
    }
    @Test void riftBossesAndNonParticipantsAreDeniedButOrdinaryParticipantMobsAreAllowed() {
        RiftState rift = new RiftState();
        RiftPlugin plugin = mock(RiftPlugin.class);
        when(plugin.isEnabled()).thenReturn(true);
        when(plugin.getRunCache()).thenReturn(new RiftCache(rift));
        when(plugins.getPlugin("MysticRifts")).thenReturn(plugin);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            rift.boss = true;
            assertFalse(MobPullAccess.mayPull(player, mob, from, to));
            rift.boss = false;
            rift.member = false;
            assertFalse(MobPullAccess.mayPull(player, mob, from, to));
            rift.member = true;
            assertTrue(MobPullAccess.mayPull(player, mob, from, to));
        }
    }
    @Test void failedRiftQueryDeniesInsteadOfSilentlyIgnoringBossRules() {
        RiftPlugin plugin = mock(RiftPlugin.class);
        when(plugin.isEnabled()).thenReturn(true);
        when(plugin.getRunCache()).thenThrow(new IllegalStateException("Cache unavailable"));
        when(plugins.getPlugin("MysticRifts")).thenReturn(plugin);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            assertFalse(MobPullAccess.mayPull(player, mob, from, to));
        }
    }

    /** Public contract doubles mirror the inspected MysticRifts methods, without a runtime plugin dependency. */
    public interface RiftPlugin extends Plugin { RiftCache getRunCache(); }
    public record RiftCache(RiftState rift) { public RiftState getRift(String world) { return rift; } }
    public static class RiftState {
        boolean boss;
        boolean member = true;
        public boolean isBoss(UUID id) { return boss; }
        public boolean hasPlayer(UUID id) { return member; }
    }
}
