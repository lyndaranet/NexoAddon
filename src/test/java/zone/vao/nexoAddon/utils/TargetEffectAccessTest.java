package zone.vao.nexoAddon.utils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.plotsquared.bukkit.util.BukkitEntityUtil;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TargetEffectAccessTest {
    private PluginManager plugins;
    private World world;
    private Player owner, target;
    private Mob mob;
    private Scoreboard board;

    @BeforeEach void setup() {
        plugins = mock(PluginManager.class); world = mock(World.class); when(world.getName()).thenReturn("rift"); when(world.getPVP()).thenReturn(true);
        owner = mock(Player.class); target = mock(Player.class); mob = mock(Mob.class);
        when(owner.getWorld()).thenReturn(world); when(target.getWorld()).thenReturn(world); when(mob.getWorld()).thenReturn(world);
        when(owner.getName()).thenReturn("owner"); when(target.getName()).thenReturn("target");
        when(owner.getUniqueId()).thenReturn(UUID.randomUUID()); when(mob.getUniqueId()).thenReturn(UUID.randomUUID());
        board = mock(Scoreboard.class); when(target.getScoreboard()).thenReturn(board);
        when(target.getGameMode()).thenReturn(GameMode.SURVIVAL);
    }
    @Test void unprotectedMobsAndPvpRespectWorldAndTeams() {
        try (var b = mockStatic(Bukkit.class)) {
            b.when(Bukkit::getPluginManager).thenReturn(plugins);
            assertTrue(TargetEffectAccess.mayAffect(owner, mob)); assertTrue(TargetEffectAccess.mayAffect(owner, target));
            when(world.getPVP()).thenReturn(false); assertFalse(TargetEffectAccess.mayAffect(owner, target)); when(world.getPVP()).thenReturn(true);
            var team = mock(Team.class); when(board.getEntryTeam("target")).thenReturn(team); when(team.hasEntry("owner")).thenReturn(true);
            assertFalse(TargetEffectAccess.mayAffect(owner, target)); when(team.allowFriendlyFire()).thenReturn(true); assertTrue(TargetEffectAccess.mayAffect(owner, target));
            when(target.getGameMode()).thenReturn(GameMode.SPECTATOR); assertFalse(TargetEffectAccess.mayAffect(owner, target));
            when(target.getGameMode()).thenReturn(GameMode.CREATIVE); assertFalse(TargetEffectAccess.mayAffect(owner, target));
        }
    }
    @Test void nativePlotEntityRulesAreRequiredForPlayersAndMobs() {
        var plot = mock(Plugin.class); when(plot.isEnabled()).thenReturn(true); when(plugins.getPlugin("PlotSquared")).thenReturn(plot);
        try (var b = mockStatic(Bukkit.class); var p = mockStatic(BukkitEntityUtil.class)) {
            b.when(Bukkit::getPluginManager).thenReturn(plugins);
            assertFalse(TargetEffectAccess.mayAffect(owner, mob)); assertFalse(TargetEffectAccess.mayAffect(owner, target));
            p.when(() -> BukkitEntityUtil.entityDamage(owner, mob)).thenReturn(true);
            p.when(() -> BukkitEntityUtil.entityDamage(owner, target)).thenReturn(true);
            assertTrue(TargetEffectAccess.mayAffect(owner, mob)); assertTrue(TargetEffectAccess.mayAffect(owner, target));
        }
    }
    @Test void unsupportedDisabledAndFailedProtectionQueriesDeny() {
        try (var b = mockStatic(Bukkit.class)) {
            b.when(Bukkit::getPluginManager).thenReturn(plugins);
            when(plugins.isPluginEnabled("Towny")).thenReturn(true); assertFalse(TargetEffectAccess.mayAffect(owner, mob));
            when(plugins.isPluginEnabled("Towny")).thenReturn(false);
            when(plugins.getPlugin("WorldGuard")).thenReturn(mock(Plugin.class)); assertFalse(TargetEffectAccess.mayAffect(owner, mob));
            when(plugins.getPlugin("WorldGuard")).thenThrow(new IllegalStateException("query failed")); assertFalse(TargetEffectAccess.mayAffect(owner, mob));
        }
    }
    @Test void brokenWorldGuardRuntimeCannotAuthorizeTarget() {
        var installed = mock(Plugin.class); when(installed.isEnabled()).thenReturn(true); when(plugins.getPlugin("WorldGuard")).thenReturn(installed);
        when(owner.getLocation()).thenReturn(new Location(world, 0, 64, 0));
        when(target.getLocation()).thenReturn(new Location(world, 20, 64, 0)); when(mob.getLocation()).thenReturn(new Location(world, 20, 64, 0));
        try (var b = mockStatic(Bukkit.class)) {
            b.when(Bukkit::getPluginManager).thenReturn(plugins);
            // Enabled plugin discovery without a usable WorldGuard runtime must fail closed.
            assertFalse(TargetEffectAccess.mayAffect(owner, target));
            assertFalse(TargetEffectAccess.mayAffect(owner, mob));
        }
    }
    @Test void actualRiftContractDeniesBossesAndNonParticipantsAndFailure() {
        var state = new MobPullAccessTest.RiftState(); var rift = mock(MobPullAccessTest.RiftPlugin.class);
        when(rift.isEnabled()).thenReturn(true); when(rift.getRunCache()).thenReturn(new MobPullAccessTest.RiftCache(state));
        when(plugins.getPlugin("MysticRifts")).thenReturn(rift);
        try (var b = mockStatic(Bukkit.class)) {
            b.when(Bukkit::getPluginManager).thenReturn(plugins);
            assertTrue(TargetEffectAccess.mayAffect(owner, mob)); state.boss = true; assertFalse(TargetEffectAccess.mayAffect(owner, mob));
            state.boss = false; state.member = false; assertFalse(TargetEffectAccess.mayAffect(owner, mob));
            state.member = true; when(rift.getRunCache()).thenThrow(new IllegalStateException("offline")); assertFalse(TargetEffectAccess.mayAffect(owner, mob));
        }
    }
}
