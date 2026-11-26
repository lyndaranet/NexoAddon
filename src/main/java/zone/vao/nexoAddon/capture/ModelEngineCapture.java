package zone.vao.nexoAddon.capture;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

/**
 * Optional ME4 adapter, using the plugin's own SavedData codec, never a list of model IDs alone.
 */
public class ModelEngineCapture {
    public record Saved(String version, Set<String> ids, String json) {
        public static final Saved NONE = new Saved("", Set.of(), "");
    }

    protected Plugin plugin() {
        Plugin p = Bukkit.getPluginManager().getPlugin("ModelEngine");
        if (p != null && !p.isEnabled()) {
            throw new IllegalStateException("ModelEngine disabled");
        }
        return p;
    }

    protected Class<?> type(String suffix) throws ReflectiveOperationException {
        Plugin p = Objects.requireNonNull(plugin(), "ModelEngine missing");
        if (!p.getPluginMeta().getVersion().matches("R?4\\..*")) {
            throw new IllegalStateException("Only ME4 is supported");
        }
        return Class.forName("com.ticxo.modelengine.api." + suffix, true, p.getClass().getClassLoader());
    }

    private Object api(String method, Class<?> arg, Object value) throws ReflectiveOperationException {
        return type("ModelEngineAPI").getMethod(method, arg).invoke(null, value);
    }

    private Object modeled(Entity e) throws ReflectiveOperationException {
        return api("getModeledEntity", UUID.class, e.getUniqueId());
    }

    private Object call(Object target, String method) throws ReflectiveOperationException {
        return target.getClass().getMethod(method).invoke(target);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> models(Object modeled) throws ReflectiveOperationException {
        return (Map<String, Object>) call(modeled, "getModels");
    }

    public Entity base(Entity clicked) throws ReflectiveOperationException {
        if (plugin() == null) {
            return clicked;
        }
        Object m = modeled(clicked);
        Object tracker = type("ModelEngineAPI").getMethod("getInteractionTracker").invoke(null);
        if (m == null) {
            Object hitbox = tracker.getClass().getMethod("getHitbox", UUID.class)
                .invoke(tracker, clicked.getUniqueId());
            if (hitbox != null) {
                m = call(call(call(hitbox, "getBone"), "getActiveModel"), "getModeledEntity");
            }
        }
        if (m == null) {
            Object relay = tracker.getClass().getMethod("getModelRelay", int.class)
                .invoke(tracker, clicked.getEntityId());
            if (relay != null) {
                m = call(relay, "getModeledEntity");
            }
        }
        if (m == null) {
            return clicked;
        }
        Object original = call(call(m, "getBase"), "getOriginal");
        if (!(original instanceof Entity entity)) {
            throw new IllegalStateException("Non-Bukkit model base");
        }
        return entity;
    }

    public Saved save(Entity entity) throws ReflectiveOperationException {
        if (plugin() == null) {
            if (entity.getPersistentDataContainer().getKeys().stream()
                .anyMatch(k -> k.getNamespace().contains("modelengine"))) {
                throw new IllegalStateException("Model data without ModelEngine");
            }
            return Saved.NONE;
        }
        Object m = modeled(entity);
        if (m == null) {
            if (entity.getPersistentDataContainer().getKeys().stream()
                .anyMatch(k -> k.getNamespace().contains("modelengine"))) {
                throw new IllegalStateException("Unresolved persisted model bindings");
            }
            return Saved.NONE;
        }
        Map<String, Object> bindings = models(m);
        if (bindings.isEmpty()) {
            throw new IllegalStateException("Empty modeled entity");
        }
        // Each binding must actually be serializable; ME can omit models from its aggregate save.
        for (Object model : bindings.values()) {
            if (!(((Optional<?>) call(model, "save")).isPresent())) {
                throw new IllegalStateException("Unsavable model binding");
            }
        }
        Optional<?> data = (Optional<?>) call(m, "save");
        String json = data.orElseThrow(() -> new IllegalStateException("Unsavable modeled entity")).toString();
        return new Saved(plugin().getPluginMeta().getVersion(), Set.copyOf(bindings.keySet()), json);
    }

    public void preflight(Saved saved) throws ReflectiveOperationException {
        if (saved.ids().isEmpty()) {
            return;
        }
        if (plugin() == null || !saved.version().equals(plugin().getPluginMeta().getVersion())) {
            throw new IllegalStateException("Missing or different ModelEngine version");
        }
        for (String id : saved.ids()) {
            if (api("getBlueprint", String.class, id) == null) {
                throw new IllegalStateException("Missing model: " + id);
            }
        }
        type("utils.data.io.SavedData").getMethod("parse", String.class).invoke(null, saved.json());
    }

    /**
     * Remove automatic load data on the detached base; attachment is owned by this operation.
     */
    public void detachAutomaticData(Entity e, Saved saved) throws ReflectiveOperationException {
        if (saved.ids().isEmpty()) {
            return;
        }
        NamespacedKey key = (NamespacedKey) type("utils.data.io.SavedData").getField("DATA_KEY").get(null);
        e.getPersistentDataContainer().remove(key);
    }

    public void restore(Entity e, Saved saved) throws ReflectiveOperationException {
        if (saved.ids().isEmpty()) {
            return;
        }
        preflight(saved);
        Object old = modeled(e);
        if (old != null) {
            throw new IllegalStateException("Unexpected automatic model attachment");
        }
        Object m = api("createModeledEntity", Entity.class, e);
        Class<?> dataType = type("utils.data.io.SavedData");
        Object data = dataType.getMethod("parse", String.class).invoke(null, saved.json());
        type("model.ModeledEntity").getMethod("load", dataType).invoke(m, data);
        if (!models(m).keySet().equals(saved.ids())) {
            throw new IllegalStateException("Model bindings incomplete");
        }
        // ME's native unload persistence must retain the restored settings on later chunk loads.
        type("model.ModeledEntity").getMethod("setSaved", boolean.class).invoke(m, true);
        if (!Boolean.TRUE.equals(call(m, "isInitialized")) || Boolean.TRUE.equals(call(m, "isDestroyed"))) {
            throw new IllegalStateException("Modeled entity not initialized");
        }
        for (Object model : models(m).values()) {
            if (Boolean.TRUE.equals(call(model, "isDestroyed"))
                || !Boolean.TRUE.equals(call(call(model, "getModelRenderer"), "isInitialized"))) {
                throw new IllegalStateException("Model renderer not initialized");
            }
        }
    }

    public void destroy(Entity e) throws ReflectiveOperationException {
        if (plugin() == null) {
            return;
        }
        Object m = modeled(e);
        if (m != null) {
            type("model.ModeledEntity").getMethod("destroy").invoke(m);
            api("removeModeledEntity", UUID.class, e.getUniqueId());
        }
    }
}
