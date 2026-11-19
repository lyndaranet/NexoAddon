package zone.vao.nexoAddon.capture;

import zone.vao.nexoAddon.database.NexoDatabase;

import javax.sql.DataSource;
import java.util.logging.Logger;

/** Legt das Schema wie im Betrieb über dbsetup.sql an. */
final class CaptureTestDb {
    private CaptureTestDb() {}

    static void init(DataSource source) {
        NexoDatabase.init(Logger.getLogger("test"), CaptureTestDb.class.getClassLoader(), source);
    }
}
