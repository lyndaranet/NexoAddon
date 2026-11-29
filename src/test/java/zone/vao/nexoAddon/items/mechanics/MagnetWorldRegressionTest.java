package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.plotsquared.core.plot.Plot;
import com.plotsquared.core.plot.PlotArea;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.ItemConfigUtil;
import zone.vao.nexoAddon.utils.config.ServerSettings;

class MagnetWorldRegressionTest {
    private final World world = mock(World.class);
    private final Player player = mock(Player.class);
    private final UUID uuid = UUID.randomUUID();
    private final PluginManager plugins = mock(PluginManager.class);
    private final Plugin plots = mock(Plugin.class);
    private final Plot plot = mock(Plot.class);
    private final PlotArea area = mock(PlotArea.class);
    private final Item drop = mock(Item.class);
    private final ExperienceOrb xp = mock(ExperienceOrb.class);
    private final PlayerInventory inventory = mock(PlayerInventory.class);
    private final Map<String, Mechanics> mechanics = new HashMap<>();
    private final Map<ItemStack, String> ids = new HashMap<>();
    private final com.plotsquared.core.location.Location plotLocation =
        mock(com.plotsquared.core.location.Location.class);
    private MockedStatic<NexoAddon> nexo;
    private MockedStatic<Bukkit> bukkit;
    private MockedStatic<com.plotsquared.core.location.Location> positions;
    private Magnet jade;
    private final YamlConfiguration serverFile = new YamlConfiguration();

    @BeforeEach void setup() throws Exception {
        final NexoAddon plugin = mock(NexoAddon.class);
        when(plugin.getName()).thenReturn("NexoAddon");
        when(plugin.namespace()).thenReturn("nexoaddon");
        when(plugin.getMechanics()).thenReturn(mechanics);
        try (final var reader = new InputStreamReader(getClass().getResourceAsStream("/config.yml"),
            StandardCharsets.UTF_8)) {
            final YamlConfiguration globalConfig = YamlConfiguration.loadConfiguration(reader);
            serverFile.set("server_name", "lobby");
            when(plugin.getGlobalConfig()).thenReturn(globalConfig);
            when(plugin.getServerSettings()).thenAnswer(call -> ServerSettings.fromSection(serverFile));
        }
        nexo = mockStatic(NexoAddon.class);
        nexo.when(NexoAddon::getInstance).thenReturn(plugin);
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
        positions = mockStatic(com.plotsquared.core.location.Location.class);
        positions.when(() -> com.plotsquared.core.location.Location.at(anyString(), anyInt(), anyInt(), anyInt()))
            .thenReturn(plotLocation);
        when(plots.isEnabled()).thenReturn(true);
        when(world.getName()).thenReturn("world");
        when(player.getWorld()).thenReturn(world);
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getInventory()).thenReturn(inventory);
        when(player.getLocation()).thenReturn(new Location(world, 4, 64, 0));
        when(drop.getType()).thenReturn(EntityType.ITEM);
        when(drop.getLocation()).thenReturn(new Location(world, 0, 64, 0));
        when(xp.getType()).thenReturn(EntityType.EXPERIENCE_ORB);
        when(xp.getLocation()).thenReturn(new Location(world, 0, 64, 0));
        when(xp.isValid()).thenReturn(true);
        when(xp.getExperience()).thenReturn(10);
        when(world.getNearbyEntities(any(Location.class), anyDouble(), anyDouble(), anyDouble()))
            .thenReturn(List.of(drop, xp));
        when(plot.hasOwner()).thenReturn(true);
        when(plot.getTrusted()).thenReturn(new HashSet<>());
        when(area.getPlot(plotLocation)).thenReturn(plot);
        try (final var reader = new InputStreamReader(getClass().getResourceAsStream("/magnet-world-regression.yml"),
            StandardCharsets.UTF_8)) {
            final var config = YamlConfiguration.loadConfiguration(reader);
            jade = load(config, "jubi_jade_magnet_talisman");
            load(config, "bp_talisman_magnet");
        }
    }

    private Magnet load(final YamlConfiguration config, final String id) throws Exception {
        final var definition = new Mechanics(id);
        final var method = ItemConfigUtil.class.getDeclaredMethod("loadMagnetMechanic",
            ConfigurationSection.class, Mechanics.class);
        method.setAccessible(true);
        method.invoke(null, config.getConfigurationSection(id), definition);
        mechanics.put(id, definition);
        assertNotNull(definition.getMagnet());
        return definition.getMagnet();
    }

    @AfterEach void close() {
        positions.close();
        bukkit.close();
        nexo.close();
    }

    private void carry(final String... itemIds) {
        final ItemStack[] slots = new ItemStack[itemIds.length];
        for (int i = 0; i < itemIds.length; i++) {
            slots[i] = mock(ItemStack.class);
            when(slots[i].hasItemMeta()).thenReturn(true);
            ids.put(slots[i], itemIds[i]);
        }
        when(inventory.getContents()).thenReturn(slots);
    }

    private void tick() { Magnet.MagnetListener.pullForPlayer(player, ids::get, item -> true); }

    private void onPlot() {
        serverFile.set("server_name", "citybuild");
        when(world.getName()).thenReturn("plotworld");
        when(plugins.getPlugin("PlotSquared")).thenReturn(plots);
        when(plotLocation.getPlotArea()).thenReturn(area);
    }

    @Test void jadeRunsOnFarmWorldButNotLobbyWithIdenticalWorldName() {
        carry("jubi_jade_magnet_talisman");
        tick();
        verify(drop, never()).setVelocity(any(Vector.class));
        serverFile.set("server_name", "farming");
        tick();
        verify(drop).setVelocity(new Vector(.4, 0, 0));
        verify(xp, never()).setVelocity(any(Vector.class));
        clearInvocations(drop);
        when(world.getName()).thenReturn("hub");
        tick();
        verify(drop, never()).setVelocity(any(Vector.class));
    }

    @Test void blockedJadeDoesNotHideGlutOnOwnedOrTrustedPlot() {
        carry("jubi_jade_magnet_talisman", "bp_talisman_magnet");
        onPlot();
        when(plot.isOwner(uuid)).thenReturn(true);
        tick();
        verify(drop).setVelocity(new Vector(.5, 0, 0));
        clearInvocations(drop);
        when(plot.isOwner(uuid)).thenReturn(false);
        plot.getTrusted().add(uuid);
        tick();
        verify(drop).setVelocity(new Vector(.5, 0, 0));
    }

    @Test void plotSquaredAndOwnerRightsDoNotOverrideTheConfiguredServer() {
        carry("jubi_jade_magnet_talisman", "bp_talisman_magnet");
        onPlot();
        when(plot.isOwner(uuid)).thenReturn(true);
        for (final String server : List.of("rifts", "lobby", "winter-quest", "farming", "")) {
            serverFile.set("server_name", server);
            tick();
        }
        serverFile.set("server_name", null);
        tick();
        verify(drop, never()).setVelocity(any(Vector.class));
        serverFile.set("server_name", "citybuild");
        tick();
        verify(drop).setVelocity(new Vector(.5, 0, 0));
    }

    @Test void blockedGlutDoesNotHideJadeOnFarmAndEffectsDoNotStack() {
        carry("bp_talisman_magnet", "jubi_jade_magnet_talisman");
        serverFile.set("server_name", "farming");
        tick();
        verify(drop, times(1)).setVelocity(new Vector(.4, 0, 0));
        verify(drop, never()).setVelocity(new Vector(.5, 0, 0));
    }

    @Test void foreignRoadAndUnclaimedPlotsPermitNeitherRing() {
        carry("jubi_jade_magnet_talisman", "bp_talisman_magnet");
        onPlot();
        tick();
        when(area.getPlot(plotLocation)).thenReturn(null);
        tick();
        when(area.getPlot(plotLocation)).thenReturn(plot);
        when(plot.hasOwner()).thenReturn(false);
        tick();
        verify(world, never()).getNearbyEntities(any(Location.class), anyDouble(), anyDouble(), anyDouble());
        verify(drop, never()).setVelocity(any(Vector.class));
    }

    @Test void farmWorldGroupCannotOverridePlotProtectionOrWildernessMode() {
        carry("jubi_jade_magnet_talisman");
        serverFile.set("server_name", "farming");
        when(plugins.getPlugin("PlotSquared")).thenReturn(plots);
        when(plotLocation.getPlotArea()).thenReturn(area);
        when(plot.isOwner(uuid)).thenReturn(true);
        tick();
        when(area.getPlot(plotLocation)).thenReturn(null);
        tick();
        verify(drop, never()).setVelocity(any(Vector.class));
        assertFalse(MagnetPlotAccess.mayUse(player, player.getLocation(), false, true, true));
    }

    @Test void sameLoadedRingIsRecheckedAfterWorldChange() {
        carry("jubi_jade_magnet_talisman");
        serverFile.set("server_name", "farming");
        tick();
        clearInvocations(drop);
        onPlot();
        when(plot.isOwner(uuid)).thenReturn(true);
        tick();
        verify(drop, never()).setVelocity(any(Vector.class));
    }

    @Test void xpMagnetsRespectTheSameWorldFilterAndDoNotAffectItems() {
        final var xpMagnet = new Magnet(true, 8, .4, "", 0, "", 0, 0, "", "",
            false, true, true, null, false, true, jade.worlds());
        final Mechanics definition = mock(Mechanics.class);
        when(definition.getMagnet()).thenReturn(xpMagnet);
        mechanics.put("xp", definition);
        carry("xp");
        tick();
        verify(xp, never()).setVelocity(any(Vector.class));
        serverFile.set("server_name", "farming");
        tick();
        verify(xp).setVelocity(new Vector(.4, 0, 0));
        verify(drop, never()).setVelocity(any(Vector.class));
        clearInvocations(xp);
        onPlot();
        when(plot.isOwner(uuid)).thenReturn(true);
        tick();
        verify(xp, never()).setVelocity(any(Vector.class));
    }

    @Test void generalItemAndXpMagnetDefaultsToOwnedOrTrustedWithoutAnyPlotFlags() throws Exception {
        final var config = new YamlConfiguration();
        config.loadFromString("general:\n  Mechanics:\n    magnet:\n      experience: true\n");
        load(config, "general");
        carry("general");
        onPlot();
        tick();
        verify(drop, never()).setVelocity(any(Vector.class));
        verify(xp, never()).setVelocity(any(Vector.class));
        plot.getTrusted().add(uuid);
        tick();
        verify(drop).setVelocity(any(Vector.class));
        verify(xp).setVelocity(any(Vector.class));
    }

    @Test void explicitExceptionWorksOnForeignPlotsButCannotOverrideServerFilter() throws Exception {
        final var config = new YamlConfiguration();
        config.loadFromString("exception:\n  Mechanics:\n    magnet:\n      experience: true\n"
            + "      worlds: {allow: [citybuild], allow_everywhere: true}\n");
        load(config, "exception");
        carry("exception");
        onPlot();
        tick();
        verify(drop).setVelocity(any(Vector.class));
        verify(xp).setVelocity(any(Vector.class));
        clearInvocations(drop, xp);
        when(area.getPlot(plotLocation)).thenReturn(null);
        tick();
        verify(drop).setVelocity(any(Vector.class));
        verify(xp).setVelocity(any(Vector.class));
        clearInvocations(drop, xp);
        serverFile.set("server_name", "farming");
        tick();
        verify(drop, never()).setVelocity(any(Vector.class));
        verify(xp, never()).setVelocity(any(Vector.class));
    }

    @Test void ownedEndpointsCannotPullAcrossAForeignPlotOrRoad() {
        carry("bp_talisman_magnet");
        onPlot();
        when(plot.isOwner(uuid)).thenReturn(true);
        final var crossing = mock(com.plotsquared.core.location.Location.class);
        final var foreign = mock(Plot.class);
        when(crossing.getPlotArea()).thenReturn(area);
        when(area.getPlot(crossing)).thenReturn(foreign);
        when(foreign.hasOwner()).thenReturn(true);
        when(foreign.getTrusted()).thenReturn(new HashSet<>());
        positions.when(() -> com.plotsquared.core.location.Location.at(anyString(), anyInt(), anyInt(), anyInt()))
            .thenAnswer(call -> (int) call.getArgument(1) == 2 ? crossing : plotLocation);
        tick();
        verify(drop, never()).setVelocity(any(Vector.class));
        when(area.getPlot(crossing)).thenReturn(null);
        tick();
        verify(drop, never()).setVelocity(any(Vector.class));
    }
}
