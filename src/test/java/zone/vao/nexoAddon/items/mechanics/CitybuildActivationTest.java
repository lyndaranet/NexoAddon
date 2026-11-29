package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.plotsquared.core.database.DBFunc;
import com.plotsquared.core.plot.Plot;
import com.plotsquared.core.plot.PlotArea;
import java.util.HashSet;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.utils.config.ServerSettings;

class CitybuildActivationTest {
    private final NexoAddon addon = mock(NexoAddon.class);
    private final Player player = mock(Player.class);
    private final World world = mock(World.class);
    private final UUID uuid = UUID.randomUUID();
    private final PluginManager plugins = mock(PluginManager.class);
    private final Plugin plots = mock(Plugin.class);
    private final Plot plot = mock(Plot.class);
    private final PlotArea area = mock(PlotArea.class);
    private final com.plotsquared.core.location.Location position =
        mock(com.plotsquared.core.location.Location.class);
    private MockedStatic<NexoAddon> nexo;
    private MockedStatic<Bukkit> bukkit;
    private MockedStatic<com.plotsquared.core.location.Location> positions;

    @BeforeEach void setup() {
        nexo = mockStatic(NexoAddon.class);
        nexo.when(NexoAddon::getInstance).thenReturn(addon);
        when(addon.getServerSettings()).thenReturn(new ServerSettings("citybuild"));
        when(addon.getLogger()).thenReturn(mock(java.util.logging.Logger.class));
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
        when(plugins.getPlugin("PlotSquared")).thenReturn(plots);
        when(plots.isEnabled()).thenReturn(true);
        positions = mockStatic(com.plotsquared.core.location.Location.class);
        positions.when(() -> com.plotsquared.core.location.Location.at(anyString(), anyInt(), anyInt(), anyInt()))
            .thenReturn(position);
        when(world.getName()).thenReturn("plotworld");
        when(player.getWorld()).thenReturn(world);
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getLocation()).thenReturn(new Location(world, 4, 64, 0));
        when(position.getPlotArea()).thenReturn(area);
        when(area.getPlot(position)).thenReturn(plot);
        when(plot.hasOwner()).thenReturn(true);
        when(plot.getTrusted()).thenReturn(new HashSet<>());
    }

    @AfterEach void close() {
        positions.close();
        bukkit.close();
        nexo.close();
    }

    private YamlConfiguration config(final String yaml) throws Exception {
        final var config = new YamlConfiguration();
        config.loadFromString(yaml);
        return config;
    }

    @Test void defaultAppliesWithoutAnyItemSettingAndRechecksRevokedTrust() {
        assertFalse(MechanicLimits.NONE.isAllowedFor(player));
        when(plot.isOwner(uuid)).thenReturn(true);
        assertTrue(MechanicLimits.NONE.isAllowedFor(player));
        when(plot.isOwner(uuid)).thenReturn(false);
        plot.getTrusted().add(uuid);
        assertTrue(MechanicLimits.NONE.isAllowedFor(player));
        plot.getTrusted().clear();
        assertFalse(MechanicLimits.NONE.isAllowedFor(player));
        plot.getTrusted().add(DBFunc.EVERYONE);
        assertTrue(MechanicLimits.NONE.isAllowedFor(player));
        when(plot.isDenied(uuid)).thenReturn(true);
        assertFalse(MechanicLimits.NONE.isAllowedFor(player));
    }

    @Test void serverSelectorNeedsNoGroupOrExtraPlotFlags() throws Exception {
        final var limits = MechanicLimits.fromSection(config("worlds: {allow: [citybuild]}"));
        when(plot.isOwner(uuid)).thenReturn(true);
        assertTrue(limits.isAllowedFor(player));
        when(addon.getServerSettings()).thenReturn(new ServerSettings("lobby"));
        when(world.getName()).thenReturn("citybuild");
        assertFalse(limits.isAllowedFor(player));
        when(addon.getServerSettings()).thenReturn(ServerSettings.UNCONFIGURED);
        assertFalse(limits.isAllowedFor(player));
    }

    @Test void membersVisitorsAdminsRoadsUnclaimedAndNonPlotAreasAreBlockedByDefault() {
        when(plot.isAdded(uuid)).thenReturn(true); // Membership alone is not Trusted.
        when(player.hasPermission(anyString())).thenReturn(true);
        assertFalse(MechanicLimits.NONE.isAllowedFor(player));
        when(area.getPlot(position)).thenReturn(null);
        assertFalse(MechanicLimits.NONE.isAllowedFor(player));
        when(area.getPlot(position)).thenReturn(plot);
        when(plot.hasOwner()).thenReturn(false);
        assertFalse(MechanicLimits.NONE.isAllowedFor(player));
        when(position.getPlotArea()).thenReturn(null);
        assertFalse(MechanicLimits.NONE.isAllowedFor(player));
    }

    @Test void citybuildWithoutWorkingPlotSquaredCannotSilentlyBecomeUnrestricted() {
        when(plugins.getPlugin("PlotSquared")).thenReturn(null);
        assertFalse(MechanicLimits.NONE.isAllowedFor(player));
        when(addon.getServerSettings()).thenReturn(new ServerSettings("citybuild-dev"));
        assertFalse(MechanicLimits.NONE.isAllowedFor(player));
        when(plugins.getPlugin("PlotSquared")).thenReturn(plots);
        when(plots.isEnabled()).thenReturn(false);
        assertFalse(MechanicLimits.NONE.isAllowedFor(player));
        when(addon.getServerSettings()).thenReturn(new ServerSettings("farming"));
        assertTrue(MechanicLimits.NONE.isAllowedFor(player));
    }

    @Test void exceptionSkipsOnlyPlotActivationAndKeepsWorldAllowAndDeny() throws Exception {
        final var exception = MechanicLimits.fromSection(config(
            "worlds: {allow: [citybuild], allow_everywhere: true}"));
        assertTrue(exception.isAllowedFor(player));
        when(area.getPlot(position)).thenReturn(null);
        assertTrue(exception.isAllowedFor(player));
        when(plugins.getPlugin("PlotSquared")).thenReturn(null);
        assertTrue(exception.isAllowedFor(player));
        when(addon.getServerSettings()).thenReturn(new ServerSettings("farming"));
        assertFalse(exception.isAllowedFor(player));
        when(addon.getServerSettings()).thenReturn(new ServerSettings("citybuild"));
        assertFalse(MechanicLimits.fromSection(config(
            "worlds: {allow: [citybuild], deny: [plotworld], allow_everywhere: true}"
        )).isAllowedFor(player));
        assertFalse(MechanicLimits.fromSection(config(
            "worlds: {allow: [citybuild], allow_everywhere: 'true'}"
        )).isAllowedFor(player));
    }

    @Test void exceptionWithoutWorldListsIsNotLostWhenLimitsAreCollapsed() throws Exception {
        final var limits = MechanicLimits.fromSection(config("worlds: {allow_everywhere: true}"));
        assertTrue(limits.isAllowedFor(player));
        assertFalse(MechanicLimits.NONE.isAllowedFor(player));
    }

    @Test void sharedRulesApplyToHelmetsAndBootsThroughTheirActualLoaders() throws Exception {
        final var item = config("Mechanics:\n  damage_guard:\n    slot: armor_head\n"
            + "    causes: [FALL]\n    multiplier: 0.5\n    worlds: {allow: [citybuild]}\n");
        final var guard = DamageGuardMechanic.load(item, "helmet", message -> { throw new AssertionError(message); });
        final var bootsConfig = config("worlds: {allow: [citybuild]}");
        final var boots = ExtraJumpMechanic.fromSection(bootsConfig);
        assertNotNull(guard);
        assertFalse(guard.limits().isAllowedFor(player));
        assertFalse(boots.limits().isAllowedFor(player));
        plot.getTrusted().add(uuid);
        assertTrue(guard.limits().isAllowedFor(player));
        assertTrue(boots.limits().isAllowedFor(player));
        plot.getTrusted().clear();
        item.set("Mechanics.damage_guard.worlds.allow_everywhere", true);
        bootsConfig.set("worlds.allow_everywhere", true);
        assertTrue(DamageGuardMechanic.load(item, "helmet", message -> { throw new AssertionError(message); })
            .limits().isAllowedFor(player));
        assertTrue(ExtraJumpMechanic.fromSection(bootsConfig).limits().isAllowedFor(player));
        bootsConfig.set("worlds.allow_everywhere", "yes");
        assertThrows(IllegalArgumentException.class, () -> ExtraJumpMechanic.fromSection(bootsConfig));
    }
}
