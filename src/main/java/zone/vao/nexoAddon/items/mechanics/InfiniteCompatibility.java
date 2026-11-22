package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.Plugin;
import zone.vao.nexoAddon.NexoAddon;

/** Takes over the existing Lyndara infinite schema without leaving its old refund listener active. */
public final class InfiniteCompatibility implements Listener {
    private static final String LEGACY = "net.lyndara.extension.nexo.mechanic.infinite.InfiniteMechanicListener";

    public InfiniteCompatibility(NexoAddon addon) {
        for (Plugin plugin : addon.getServer().getPluginManager().getPlugins()) removeLegacy(plugin, addon);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEnable(PluginEnableEvent event) { removeLegacy(event.getPlugin(), NexoAddon.getInstance()); }

    static void removeLegacy(Plugin plugin, NexoAddon addon) {
        java.util.Set<Listener> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (var registered : HandlerList.getRegisteredListeners(plugin)) {
            Listener listener = registered.getListener();
            if (!listener.getClass().getName().equals(LEGACY) || !seen.add(listener)) continue;
            HandlerList.unregisterAll(listener);
            addon.getLogger().info("Disabled legacy Infinite refund listener in " + plugin.getName()
                + "; NexoAddon handles Mechanics.infinite (other mechanics remain active)");
        }
    }
}
