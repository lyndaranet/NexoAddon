package zone.vao.nexoAddon.utils;

import com.plotsquared.bukkit.util.BukkitUtil;
import com.plotsquared.core.plot.Plot;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Native PlotGUI owner-wide bee/copper-golem caps, including unloaded entities and bees inside hives. */
public final class LyndaraCaptureLimits {
    public static final NamespacedKey HOME=new NamespacedKey("plotgui","limit_home");
    private LyndaraCaptureLimits() {}
    public static boolean allowed(Player player,Mob mob,Location at,boolean release) {
        try {
            Plugin plots=Bukkit.getPluginManager().getPlugin("PlotGUI");
            if (plots==null) {
                if(mob.getPersistentDataContainer().has(HOME)) return false;
            } else {
                if(!plots.isEnabled()) return false;
                if(plots.getConfig().getBoolean("limits.enabled",true)) {
                    Object registry=plots.getClass().getMethod("getLimitRegistry").invoke(plots);
                    Object store=plots.getClass().getMethod("getLimitStore").invoke(plots);
                    if(registry==null || store==null || !Boolean.TRUE.equals(store.getClass().getMethod("ready").invoke(store))) return false;
                    String bee=plots.getConfig().getString("limits.types.bees.entity","BEE");
                    String type=mob.getType().name().equalsIgnoreCase(bee) ? "bees"
                        : mob.getType().name().equals("COPPER_GOLEM") ? "copper_golems" : null;
                    if(release && type!=null) {
                        Object plot=registry.getClass().getMethod("ownedPlotAt",Location.class).invoke(registry,at);
                        if(plot!=null) {
                            UUID owner=(UUID)registry.getClass().getMethod("ownerOf",Plot.class).invoke(null,plot);
                            Object result=registry.getClass().getMethod("check",String.class,UUID.class,int.class).invoke(registry,type,owner,1);
                            if(!Boolean.TRUE.equals(result.getClass().getMethod("allowed").invoke(result))) return false;
                        }
                    }
                }
            }
            Plugin world=Bukkit.getPluginManager().getPlugin("plotworld-system");
            if(world!=null) {
                if(!world.isEnabled()) return false;
                if(release && mob.getType().name().equals("COPPER_GOLEM")) {
                    Plot plot=BukkitUtil.adapt(at).getPlot();
                    if(plot==null || !plot.isOwner(player.getUniqueId())) return false;
                    long count=at.getWorld().getEntities().stream().filter(e -> e.getType()==mob.getType())
                        .filter(e -> {
                            Plot other=BukkitUtil.adapt(e.getLocation()).getPlot();
                            return other!=null && plot.getBasePlot(false).equals(other.getBasePlot(false));
                        }).count();
                    if(count>=world.getConfig().getInt("copper-golem-limit",10)) return false;
                }
            }
            return true;
        } catch(ReflectiveOperationException | RuntimeException | LinkageError error) { return false; }
    }
}
