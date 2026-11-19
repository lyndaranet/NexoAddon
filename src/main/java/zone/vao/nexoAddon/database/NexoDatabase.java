package zone.vao.nexoAddon.database;

import net.lyndara.dbm.database.DatabaseProvider;
import net.lyndara.dbm.database.DatabaseSetup;
import net.lyndara.dbm.spigot.DbmPlugin;
import org.bukkit.plugin.Plugin;

import javax.sql.DataSource;
import java.util.logging.Logger;

/**
 * Einziger Zugang zu Lyndaras DBM. Alle Tabellen liegen im Schema {@value #SCHEMA} und werden aus
 * {@code dbsetup.sql} angelegt; neue Features ergänzen nur diese Datei und ein Repository.
 */
public final class NexoDatabase {
    public static final String SCHEMA = "nexoaddon";

    private NexoDatabase() {}

    /** Verbindet mit dem DBM, legt das Schema an und liefert die gemeinsame Datenquelle. */
    public static DataSource connect(Plugin plugin) {
        DatabaseProvider provider = DbmPlugin.databaseProvider();
        if (provider == null || !provider.connected()) throw new IllegalStateException("Lyndara DBM disconnected");
        DataSource source = provider.source();
        init(plugin.getLogger(), plugin.getClass().getClassLoader(), source);
        return source;
    }

    /** Führt {@code dbsetup.sql} aus dem Classpath aus (idempotent). */
    public static void init(Logger logger, ClassLoader loader, DataSource source) {
        DatabaseSetup.initDatabase(logger, loader, source);
    }
}
