package zone.vao.nexoAddon.capture;

import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.bukkit.event.entity.CreatureSpawnEvent;

/** Ordered world/SQL protocol; world methods are called on Paper's main thread. */
public final class CaptureService {
    public interface WorldActions {
        void removeSource() throws Exception;
        void spawn() throws Exception;
        void attach() throws Exception;
        void save() throws Exception;
        void cleanup() throws Exception;
        void activate() throws Exception;
    }
    private final CaptureStore store;
    public CaptureService(CaptureStore store) { this.store = store; }

    /** An ambiguous insert may have committed; never undo an intent on a connection exception. */
    public void capture(CaptureStore.Capture capture,WorldActions world) throws Exception {
        capture(capture,world,false);
    }
    public void capture(CaptureStore.Capture capture,WorldActions world,boolean bind) throws Exception {
        store.prepare(capture,bind);
        world.removeSource();
        world.save();
        store.captured(capture.id());
    }

    public boolean release(CaptureStore.Attempt attempt,WorldActions world) throws Exception {
        if (!store.reserve(attempt)) return false;
        try {
            world.spawn(); world.attach(); world.save();
        } catch (Exception | LinkageError error) {
            // A cleanup/save failure leaves RELEASING. It is never silently made available again.
            try { world.cleanup(); world.save(); store.failed(attempt.capture(),attempt.id()); }
            catch (Exception | LinkageError cleanup) { error.addSuppressed(cleanup); }
            throw error;
        }
        // Do NOT clean up after an ambiguous commit: RELEASED may already be durable.
        store.released(attempt.capture(),attempt.id());
        world.activate();
        return true;
    }

    public static WorldActions releaseWorld(Mob detached,Location at,CapturePayload data,ModelEngineCapture models,
                                           Runnable verify) {
        return new WorldActions() {
            public void removeSource() { throw new UnsupportedOperationException(); }
            public void spawn() {
                verify.run();
                CapturePayload.quarantine(detached);
                // SPAWNER_EGG intentionally goes through native PlotSquared and Lyndara spawn restrictions.
                if (!detached.spawnAt(at,CreatureSpawnEvent.SpawnReason.SPAWNER_EGG) || !detached.isValid() || detached.isDead())
                    throw new IllegalStateException("Spawn cancelled");
            }
            public void attach() throws Exception { models.restore(detached,data.models()); }
            public void save() { at.getWorld().save(); }
            public void cleanup() throws Exception {
                models.destroy(detached);
                detached.remove();
                if (detached.isValid()) throw new IllegalStateException("Spawn cleanup rejected");
            }
            public void activate() { data.activate(detached); }
        };
    }
}
