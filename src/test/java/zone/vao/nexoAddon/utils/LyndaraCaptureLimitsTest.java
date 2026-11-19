package zone.vao.nexoAddon.utils;

import com.plotsquared.core.plot.Plot;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.plugin.*;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LyndaraCaptureLimitsTest {
    @Test void missingPluginWithHomeMarkerAndUnavailableCountersFailClosed() {
        PluginManager manager=mock(PluginManager.class); Mob mob=mock(Mob.class);
        PersistentDataContainer pdc=mock(PersistentDataContainer.class); when(mob.getPersistentDataContainer()).thenReturn(pdc);
        when(mob.getType()).thenReturn(EntityType.BEE);
        Player player=mock(Player.class); Location at=new Location(mock(World.class),0,64,0);
        try(var bukkit=mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(manager);
            assertTrue(LyndaraCaptureLimits.allowed(player,mob,at,true));
            when(pdc.has(LyndaraCaptureLimits.HOME)).thenReturn(true);
            assertFalse(LyndaraCaptureLimits.allowed(player,mob,at,true));
            PlotGui plugin=mock(PlotGui.class); when(manager.getPlugin("PlotGUI")).thenReturn(plugin);
            assertFalse(LyndaraCaptureLimits.allowed(player,mob,at,true));
            when(plugin.isEnabled()).thenReturn(true); when(plugin.getConfig()).thenReturn(new YamlConfiguration());
            assertFalse(LyndaraCaptureLimits.allowed(player,mob,at,false));
        }
    }
    @Test void targetOwnersAggregateBeeLimitIsQueriedBeforeAnySpawn() {
        PluginManager manager=mock(PluginManager.class); PlotGui plugin=mock(PlotGui.class);
        when(manager.getPlugin("PlotGUI")).thenReturn(plugin); when(plugin.isEnabled()).thenReturn(true);
        when(plugin.getConfig()).thenReturn(new YamlConfiguration());
        Registry registry=new Registry(); Store store=new Store();
        when(plugin.getLimitRegistry()).thenReturn(registry); when(plugin.getLimitStore()).thenReturn(store);
        Mob mob=mock(Mob.class); when(mob.getType()).thenReturn(EntityType.BEE);
        Player player=mock(Player.class); when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        Location at=new Location(mock(World.class),0,64,0);
        try(var bukkit=mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(manager);
            assertFalse(LyndaraCaptureLimits.allowed(player,mob,at,true));
            assertEquals("bees",registry.type); assertEquals(Registry.OWNER,registry.owner); assertEquals(1,registry.additional);
            registry.allow=true; assertTrue(LyndaraCaptureLimits.allowed(player,mob,at,true));
            store.ready=false; assertFalse(LyndaraCaptureLimits.allowed(player,mob,at,true));
        }
    }
    public interface PlotGui extends Plugin { Registry getLimitRegistry(); Store getLimitStore(); }
    public static final class Store { boolean ready=true; public boolean ready() { return ready; } }
    public static final class Registry {
        static final UUID OWNER=UUID.randomUUID();
        boolean allow; String type; UUID owner; int additional;
        public Plot ownedPlotAt(Location at) { return mock(Plot.class); }
        public static UUID ownerOf(Plot plot) { return OWNER; }
        public Result check(String type,UUID owner,int additional) { this.type=type; this.owner=owner; this.additional=additional; return new Result(allow); }
    }
    public record Result(boolean allowed) {}
}
