package zone.vao.nexoAddon.capture;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.util.UUID;
import java.util.logging.Logger;
import javax.sql.DataSource;
import net.lyndara.dbm.database.DatabaseInteraction;
import zone.vao.nexoAddon.database.NexoDatabase;

/**
 * Shared SQL journal. No lease, time-based takeover, or JVM lock participates in correctness.
 */
public final class CaptureStore extends DatabaseInteraction {
    public enum State {PREPARED, CAPTURED, RELEASING, RELEASED}

    public record Ball(String id, String profile, int generation, int remaining, int maximum, String onEmpty,
                       String boundOwner, String capture, long nextUse) {
    }

    public record Capture(String id, String source, String ball, int generation, String owner, String server,
                          String world, int x, int z, State state, String operation, byte[] payload) {
    }

    public record Attempt(String id, String capture, String target, String server, String world, int x, int z,
                          String state) {
    }

    private static final String[] TABLES = {"mob_capture_balls", "mob_captures", "mob_capture_attempts"};

    public CaptureStore(DataSource source, Logger logger) {
        super(source, logger);
    }

    public CaptureStore(DataSource source) {
        this(source, Logger.getLogger(NexoDatabase.SCHEMA));
    }

    /** Schlägt fehl, wenn dbsetup.sql nicht vollständig lief oder die Tabellen nicht transaktional sind. */
    public void verify() throws SQLException {
        try (Connection c = conn(); Statement s = c.createStatement()) {
            if (!c.getMetaData().supportsTransactions()) {
                throw new SQLException("Capture journal requires transactions");
            }
            s.setQueryTimeout(2);
            for (String table : TABLES) {
                s.executeQuery("SELECT 1 FROM " + NexoDatabase.SCHEMA + "." + table + " WHERE 1=0").close();
            }
            String product = c.getMetaData().getDatabaseProductName();
            if (product.equals("H2")) {
                return;
            }
            if (!product.equals("MySQL") && !product.equals("MariaDB")) {
                throw new SQLException("MySQL/MariaDB required");
            }
            try (ResultSet r = s.executeQuery("SELECT ENGINE FROM information_schema.TABLES WHERE TABLE_SCHEMA='"
                + NexoDatabase.SCHEMA + "' AND TABLE_NAME IN ('mob_capture_balls','mob_captures','mob_capture_attempts')")) {
                while (r.next()) {
                    if (!"InnoDB".equalsIgnoreCase(r.getString(1))) {
                        throw new SQLException("Nontransactional capture table");
                    }
                }
            }
        }
    }

    public Ball createBall(String profile, int uses, String empty, String owner) throws SQLException {
        return createBall(profile, uses, uses, empty, owner);
    }

    public Ball createBall(String profile, int uses, int maximum, String empty, String owner) throws SQLException {
        String id = UUID.randomUUID().toString();
        try (Connection c = conn()) {
            update(c, "INSERT INTO nexoaddon.mob_capture_balls VALUES (?,?,0,?,?,?, ?,NULL,0)", id, profile, uses,
                maximum, empty, owner);
        }
        return ball(id);
    }

    public Ball ball(String id) throws SQLException {
        try (Connection c = conn()) {
            return ball(c, id, false);
        }
    }

    private Ball ball(Connection c, String id, boolean lock) throws SQLException {
        try (PreparedStatement s = statement(c,
            "SELECT * FROM nexoaddon.mob_capture_balls WHERE id=?" + (lock ? " FOR UPDATE" : ""), id);
            ResultSet r = s.executeQuery()) {
            return r.next() ? new Ball(r.getString("id"), r.getString("profile"), r.getInt("generation"),
                r.getInt("remaining"),
                r.getInt("maximum"), r.getString("on_empty"), r.getString("bound_owner"), r.getString("capture_id"),
                r.getLong("next_use")) : null;
        }
    }

    /**
     * Ball-wide network cooldown; a failed chance also counts as an attempt.
     */
    public boolean cooldown(Ball ball, int seconds, long now) throws SQLException {
        try (Connection c = conn()) {
            String condition = ball.capture() == null ? "capture_id IS NULL" : "capture_id=?";
            String sql =
                "UPDATE nexoaddon.mob_capture_balls SET next_use=? WHERE id=? AND generation=? AND next_use<=? AND "
                + condition;
            return (ball.capture() == null
                ? update(c, sql, now + seconds * 1000L, ball.id(), ball.generation(), now)
                : update(c, sql, now + seconds * 1000L, ball.id(), ball.generation(), now, ball.capture())) == 1;
        }
    }

    public Capture capture(String id) throws SQLException {
        return findCapture("id", id);
    }

    public Capture source(String uuid) throws SQLException {
        return findCapture("source_uuid", uuid);
    }

    private Capture findCapture(String column, String value) throws SQLException {
        try (Connection c = conn(); PreparedStatement s = statement(c,
            "SELECT * FROM nexoaddon.mob_captures WHERE " + column + "=?", value);
            ResultSet r = s.executeQuery()) {
            return r.next() ? new Capture(r.getString("id"), r.getString("source_uuid"), r.getString("ball_id"),
                r.getInt("generation"),
                r.getString("owner_uuid"), r.getString("source_server"), r.getString("source_world"),
                r.getInt("source_x"), r.getInt("source_z"),
                State.valueOf(r.getString("state")), r.getString("operation_id"), r.getBytes("payload")) : null;
        }
    }

    /**
     * The source UUID and the ball generation can each acquire exactly one capture intent.
     */
    public void prepare(Capture capture) throws SQLException {
        prepare(capture, false);
    }

    public void prepare(Capture capture, boolean bind) throws SQLException {
        transaction(c -> {
            Ball b = ball(c, capture.ball(), true);
            if (b == null || b.capture() != null || b.generation() != capture.generation() || b.remaining() == 0) {
                throw new SQLException("Ball generation unavailable");
            }
            if (b.boundOwner() != null && !b.boundOwner().equals(capture.owner())) {
                throw new SQLException("Ball bound to another catcher");
            }
            update(c, "INSERT INTO nexoaddon.mob_captures VALUES (?,?,?,?,?,?,?,?,?,'PREPARED',NULL,?)",
                capture.id(), capture.source(), capture.ball(), capture.generation(), capture.owner(), capture.server(),
                capture.world(),
                capture.x(), capture.z(), capture.payload());
            update(c, "UPDATE nexoaddon.mob_capture_balls SET capture_id=?,bound_owner=? WHERE id=?", capture.id(),
                b.boundOwner() != null ? b.boundOwner() : bind ? capture.owner() : null, b.id());
        });
    }

    public void captured(String id) throws SQLException {
        try (Connection c = conn()) {
            update(c, "UPDATE nexoaddon.mob_captures SET state='CAPTURED' WHERE id=? AND state='PREPARED'", id);
        }
    }

    /**
     * false also covers an already known request: callers MUST NOT spawn when false.
     */
    public boolean reserve(Attempt a) throws SQLException {
        try {
            transaction(c -> {
                if (update(c,
                    "UPDATE nexoaddon.mob_captures SET state='RELEASING',operation_id=? WHERE id=? AND state='CAPTURED'",
                    a.id(), a.capture()) != 1) {
                    throw new Conflict();
                }
                update(c, "INSERT INTO nexoaddon.mob_capture_attempts VALUES (?,?,?,?,?,?,?, 'RELEASING')",
                    a.id(), a.capture(), a.target(), a.server(), a.world(), a.x(), a.z());
            });
            return true;
        } catch (Conflict | SQLIntegrityConstraintViolationException e) {
            return false;
        }
    }

    /**
     * Only after confirmed spawn + plugin attachment + world save. Debit and terminal state are ONE commit.
     */
    public void released(String id, String operation) throws SQLException {
        transaction(c -> {
            // Serialize with ball mutations too, then use the operation as a fencing token.
            String ballId;
            try (PreparedStatement s = statement(c, "SELECT ball_id FROM nexoaddon.mob_captures WHERE id=?",
                id); ResultSet r = s.executeQuery()) {
                if (!r.next()) {
                    throw new Conflict();
                }
                ballId = r.getString(1);
            }
            Ball b = ball(c, ballId, true);
            if (update(c,
                "UPDATE nexoaddon.mob_captures SET state='RELEASED' WHERE id=? AND state='RELEASING' AND operation_id=?",
                id, operation) != 1) {
                throw new Conflict();
            }
            if (b == null || !id.equals(b.capture()) || b.remaining() == 0) {
                throw new Conflict();
            }
            update(c,
                "UPDATE nexoaddon.mob_capture_balls SET generation=generation+1,remaining=?,capture_id=NULL WHERE id=?",
                b.remaining() < 0 ? -1 : b.remaining() - 1, b.id());
            update(c, "UPDATE nexoaddon.mob_capture_attempts SET state='RELEASED' WHERE id=? AND capture_id=?",
                operation, id);
        });
    }

    /**
     * Only after proven cleanup, including save. Never called merely because a lock is old.
     */
    public void failed(String id, String operation) throws SQLException {
        transaction(c -> {
            if (update(c,
                "UPDATE nexoaddon.mob_captures SET state='CAPTURED',operation_id=NULL WHERE id=? AND state='RELEASING' AND operation_id=?",
                id, operation) != 1) {
                throw new Conflict();
            }
            update(c, "UPDATE nexoaddon.mob_capture_attempts SET state='FAILED' WHERE id=? AND capture_id=?", operation,
                id);
        });
    }

    public Attempt target(String uuid) throws SQLException {
        return attempt("target_uuid", uuid);
    }

    public Attempt operation(String id) throws SQLException {
        return attempt("id", id);
    }

    private Attempt attempt(String column, String value) throws SQLException {
        try (Connection c = conn(); PreparedStatement s = statement(c,
            "SELECT * FROM nexoaddon.mob_capture_attempts WHERE " + column + "=?", value);
            ResultSet r = s.executeQuery()) {
            return r.next() ? new Attempt(r.getString("id"), r.getString("capture_id"), r.getString("target_uuid"),
                r.getString("target_server"),
                r.getString("target_world"), r.getInt("target_x"), r.getInt("target_z"), r.getString("state")) : null;
        }
    }

    private interface Work {
        void run(Connection c) throws SQLException;
    }

    private void transaction(Work work) throws SQLException {
        try (Connection c = conn()) {
            c.setAutoCommit(false);
            try {
                work.run(c);
                c.commit();
            } catch (SQLException | RuntimeException e) {
                try {
                    c.rollback();
                } catch (SQLException rollback) {
                    e.addSuppressed(rollback);
                }
                throw e;
            }
        }
    }

    private static PreparedStatement statement(Connection c, String sql, Object... values) throws SQLException {
        PreparedStatement s = c.prepareStatement(sql);
        s.setQueryTimeout(2);
        for (int i = 0; i < values.length; i++) {
            if (values[i] instanceof byte[] bytes) {
                s.setBytes(i + 1, bytes);
            } else {
                s.setObject(i + 1, values[i]);
            }
        }
        return s;
    }

    private static int update(Connection c, String sql, Object... values) throws SQLException {
        try (PreparedStatement s = statement(c, sql, values)) {
            return s.executeUpdate();
        }
    }

    private static final class Conflict extends SQLException {
        private Conflict() {
            super("Capture state conflict");
        }
    }
}
