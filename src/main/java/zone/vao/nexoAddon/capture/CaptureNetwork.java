package zone.vao.nexoAddon.capture;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import javax.sql.DataSource;
import java.util.UUID;

/** Runtime contracts verified against the local Lyndara DBM and HuskSync 3.9 source. */
final class CaptureNetwork {
    private final Plugin sync;
    CaptureNetwork() throws ReflectiveOperationException {
        sync = Bukkit.getPluginManager().getPlugin("HuskSync");
        if (sync == null || !sync.isEnabled()) throw new IllegalStateException("mob_capture requires HuskSync");
        verifySettings();
    }
    private void verifySettings() throws ReflectiveOperationException {
        Object settings = sync.getClass().getMethod("getSettings").invoke(sync);
        Object synchronization = settings.getClass().getMethod("getSynchronization").invoke(settings);
        if (!"LOCKSTEP".equals(synchronization.getClass().getMethod("getMode").invoke(synchronization).toString()))
            throw new IllegalStateException("mob_capture requires HuskSync LOCKSTEP");
        Class<?> identifier = Class.forName("net.william278.husksync.data.Identifier",true,sync.getClass().getClassLoader());
        if (!Boolean.TRUE.equals(synchronization.getClass().getMethod("isFeatureEnabled",identifier)
            .invoke(synchronization,identifier.getField("INVENTORY").get(null))))
            throw new IllegalStateException("HuskSync inventory synchronization disabled");
    }
    String server() throws ReflectiveOperationException {
        Object id = sync.getClass().getMethod("getServerName").invoke(sync);
        if (!(id instanceof String text) || text.isBlank() || text.length()>128 || text.equals("server"))
            throw new IllegalStateException("Set a unique HuskSync server.yml name");
        return text;
    }
    boolean ready(Player p) throws ReflectiveOperationException {
        if (!p.isOnline() || !sync.isEnabled()) return false;
        verifySettings();
        return Boolean.FALSE.equals(sync.getClass().getMethod("isLocked",UUID.class).invoke(sync,p.getUniqueId()))
            && Boolean.FALSE.equals(sync.getClass().getMethod("isDisabling").invoke(sync));
    }
    static DataSource database() throws ReflectiveOperationException {
        for (Plugin p : Bukkit.getPluginManager().getPlugins()) {
            if (!p.isEnabled()) continue;
            Class<?> type;
            try { type = Class.forName("net.lyndara.dbm.spigot.DbmPlugin",true,p.getClass().getClassLoader()); }
            catch (ClassNotFoundException e) { continue; }
            Object provider = type.getMethod("databaseProvider").invoke(null);
            if (!Boolean.TRUE.equals(provider.getClass().getMethod("connected").invoke(provider)))
                throw new IllegalStateException("Lyndara DBM disconnected");
            return (DataSource)provider.getClass().getMethod("source").invoke(provider);
        }
        throw new IllegalStateException("Lyndara DbmPlugin unavailable");
    }
}
