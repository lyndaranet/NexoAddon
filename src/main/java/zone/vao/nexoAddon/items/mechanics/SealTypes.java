package zone.vao.nexoAddon.items.mechanics;

import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/** Registry of {@link SealType}s; new types are added with {@link #register} instead of a switch. */
public final class SealTypes {
    private static final Map<String, SealType> TYPES = new LinkedHashMap<>();

    static {
        register(new BreakGuardSeal());
        register(new SoulboundSeal());
    }

    private SealTypes() {}

    public static synchronized void register(SealType type) { TYPES.put(type.id(), type); }

    @Nullable
    public static synchronized SealType get(String id) { return TYPES.get(id); }

    public static synchronized Collection<SealType> all() { return java.util.List.copyOf(TYPES.values()); }
}
