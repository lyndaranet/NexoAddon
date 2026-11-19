package zone.vao.nexoAddon.items.mechanics;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/** Position ownership and write-ahead recovery protocol. All Access calls belong to the owning region. */
public final class TemporaryBlockRegistry {
    public record Position(UUID world, int x, int y, int z) {}
    public record Entry(UUID operation, Position position, String original, String expected, long expiresAt,
                        int jobMark) {
        public Entry {
            if (operation == null || position == null || position.world() == null || original == null
                || expected == null || original.isBlank() || expected.isBlank() || original.equals(expected)
                || original.contains("\n") || expected.contains("\n") || expiresAt <= 0
                || jobMark < -1 || jobMark > 1) throw new IllegalArgumentException("invalid temporary block entry");
        }
        public String encode() {
            return String.join("\n", "1", operation.toString(), position.world().toString(),
                "" + position.x(), "" + position.y(), "" + position.z(), "" + expiresAt, "" + jobMark,
                original, expected);
        }
        public static Entry decode(String value) {
            String[] fields = value.split("\n", -1);
            if (fields.length != 10 || !fields[0].equals("1")) throw new IllegalArgumentException("unknown temporary block record");
            return new Entry(UUID.fromString(fields[1]), new Position(UUID.fromString(fields[2]),
                Integer.parseInt(fields[3]), Integer.parseInt(fields[4]), Integer.parseInt(fields[5])),
                fields[8], fields[9], Long.parseLong(fields[6]), Integer.parseInt(fields[7]));
        }
    }

    public interface Access {
        String stored(Position position);
        void store(Entry entry);
        void clear(Entry entry);
        String current(Position position);
        void set(Position position, String data);
        boolean vanilla(Position position);
        void restoreJobMark(Entry entry);
    }
    private final Access access;
    private final Map<Position, Entry> active = new ConcurrentHashMap<>();
    public TemporaryBlockRegistry(Access access) { this.access = access; }
    public boolean contains(Position position) { return active.containsKey(position); }
    public Entry get(Position position) { return active.get(position); }
    public List<Entry> entries() { return List.copyOf(active.values()); }
    public void forget(Position position) { active.remove(position); }
    public void clearIndex() { active.clear(); }

    /** Metadata is stored BEFORE the world write. The event callback sees a reserved temporary block. */
    public boolean place(Entry entry, BooleanSupplier approve) {
        Position at = entry.position();
        if (active.size() >= 16384 || active.putIfAbsent(at, entry) != null) return false;
        try {
            if (access.stored(at) != null || !entry.original().equals(access.current(at)) || !access.vanilla(at)) {
                active.remove(at, entry);
                return false;
            }
            access.store(entry);
            if (!owns(entry)) throw new IllegalStateException("temporary block metadata write not confirmed");
            access.set(at, entry.expected());
            if (entry.expected().equals(access.current(at)) && approve.getAsBoolean() && owns(entry)
                && access.vanilla(at) && entry.expected().equals(access.current(at))) return true;
        } catch (RuntimeException | LinkageError error) {
            // Keep an owned record if rollback cannot finish; the expiry/recovery path retries it.
        }
        try { settle(entry, Long.MAX_VALUE); } catch (RuntimeException | LinkageError ignored) { }
        if (!ownsSafely(entry)) active.remove(at, entry);
        return false;
    }

    /** Called for records discovered in a loaded chunk, including interrupted writes before confirmation. */
    public boolean recover(Entry entry, long now) {
        active.putIfAbsent(entry.position(), entry);
        if (active.get(entry.position()) != entry) return false;
        return settle(entry, now);
    }

    /** true = finished; false = owned and still waiting, or a failed restore to retry. */
    public boolean settle(Entry entry, long now) {
        Position at = entry.position();
        if (active.get(at) != entry) return true;
        if (!owns(entry)) { active.remove(at, entry); return true; }
        String current = access.current(at);
        if (current.equals(entry.original())) {
            access.restoreJobMark(entry); // crash between reservation and world write, or previous restore
            release(entry);
            return true;
        }
        if (!current.equals(entry.expected()) || !access.vanilla(at)) {
            release(entry); // foreign state: never overwrite it or its external job ownership
            return true;
        }
        if (now < entry.expiresAt()) return false;
        access.restoreJobMark(entry); // while the temporary material is still visible to external trackers
        access.set(at, entry.original());
        if (!entry.original().equals(access.current(at))) return false;
        access.restoreJobMark(entry);
        release(entry);
        return true;
    }

    private boolean owns(Entry entry) { return entry.encode().equals(access.stored(entry.position())); }
    private boolean ownsSafely(Entry entry) {
        try { return owns(entry); } catch (RuntimeException | LinkageError error) { return true; }
    }
    private void release(Entry entry) {
        access.clear(entry); // clear only if the persisted token still belongs to this operation
        if (owns(entry)) throw new IllegalStateException("temporary block metadata removal not confirmed");
        active.remove(entry.position(), entry);
    }
}
