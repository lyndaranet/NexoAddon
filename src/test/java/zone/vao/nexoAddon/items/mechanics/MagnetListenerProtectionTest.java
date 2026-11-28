package zone.vao.nexoAddon.items.mechanics;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.plotsquared.core.plot.Plot;
import com.plotsquared.core.plot.PlotArea;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.NexoAddon;

class MagnetListenerProtectionTest {
    @Test void actualPullLoopAppliesSameOwnerTrustedAndForeignProtectionToItemsAndXp() throws Exception {
        World world = mock(World.class);
        when(world.getName()).thenReturn("plots");
        Player player = mock(Player.class);
        UUID uuid = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getWorld()).thenReturn(world);
        Location destination = new Location(world, 4, 64, 0);
        when(player.getLocation()).thenReturn(destination);
        Item item = mock(Item.class);
        when(item.getType()).thenReturn(EntityType.ITEM);
        when(item.getLocation()).thenReturn(new Location(world, 0, 64, 0));
        ExperienceOrb xp = mock(ExperienceOrb.class);
        when(xp.getType()).thenReturn(EntityType.EXPERIENCE_ORB);
        when(xp.getLocation()).thenReturn(new Location(world, 0, 64, 0));
        when(xp.isValid()).thenReturn(true);
        when(xp.getExperience()).thenReturn(10);
        when(world.getNearbyEntities(destination, 5, 5, 5)).thenReturn(List.of(item, xp));
        PluginManager plugins = mock(PluginManager.class);
        when(plugins.isPluginEnabled("PlotSquared")).thenReturn(true);
        Plot plot = mock(Plot.class);
        when(plot.hasOwner()).thenReturn(true);
        when(plot.getTrusted()).thenReturn(new HashSet<>());
        PlotArea area = mock(PlotArea.class);
        var location = mock(com.plotsquared.core.location.Location.class);
        when(location.getPlotArea()).thenReturn(area);
        when(area.getPlot(location)).thenReturn(plot);
        NexoAddon plugin = mock(NexoAddon.class);
        when(plugin.getName()).thenReturn("NexoAddon");
        when(plugin.namespace()).thenReturn("nexoaddon");
        var pull = Magnet.MagnetListener.class.getDeclaredMethod("pullItemsToPlayer", Player.class, Magnet.class);
        pull.setAccessible(true);
        try (var bukkit = mockStatic(Bukkit.class); var nexo = mockStatic(NexoAddon.class);
             var locations = mockStatic(com.plotsquared.core.location.Location.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            nexo.when(NexoAddon::getInstance).thenReturn(plugin);
            locations.when(() -> com.plotsquared.core.location.Location.at(eq("plots"), anyInt(), anyInt(), anyInt()))
                .thenReturn(location);
            var magnet = new Magnet(true, 5, .3, "", 0, "", 0, 0, "", "", false, true, false, null, true, true);
            Vector velocity = new Vector(.3, 0, 0);
            pull.invoke(null, player, magnet); // Visitor: the whole magnet is blocked.
            verify(item, never()).setVelocity(velocity);
            verify(xp, never()).setVelocity(velocity);
            when(plot.isOwner(uuid)).thenReturn(true);
            pull.invoke(null, player, magnet);
            verify(item).setVelocity(velocity);
            verify(xp).setVelocity(velocity);
            clearInvocations(item, xp);
            when(plot.isOwner(uuid)).thenReturn(false);
            plot.getTrusted().add(uuid);
            pull.invoke(null, player, magnet);
            verify(item).setVelocity(velocity);
            verify(xp).setVelocity(velocity);
            clearInvocations(item, xp);
            var foreign = mock(com.plotsquared.core.location.Location.class);
            when(foreign.getPlotArea()).thenReturn(area);
            Plot foreignPlot = mock(Plot.class);
            when(foreignPlot.hasOwner()).thenReturn(true);
            when(foreignPlot.getTrusted()).thenReturn(new HashSet<>());
            when(area.getPlot(foreign)).thenReturn(foreignPlot);
            locations.when(() -> com.plotsquared.core.location.Location.at(eq("plots"), eq(0), anyInt(), anyInt()))
                .thenReturn(foreign);
            pull.invoke(null, player, magnet); // Allowed player, foreign drops.
            verify(item, never()).setVelocity(velocity);
            verify(xp, never()).setVelocity(velocity);
        }
    }
}
