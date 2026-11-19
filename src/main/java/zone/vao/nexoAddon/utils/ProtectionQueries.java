package zone.vao.nexoAddon.utils;

import com.nexomc.protectionlib.ProtectionCompatibility;
import com.nexomc.protectionlib.ProtectionLib;
import org.bukkit.Bukkit;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Shared fail-closed discovery; ProtectionLib's public query methods swallow provider failures. */
final class ProtectionQueries {
    private ProtectionQueries() {}
    private static final Set<String> PROVIDERS = Set.of("CrashClaim", "HuskTowns", "HuskClaims", "Towny",
        "Factions", "Lands", "Residence", "BentoBox", "NoBuildPlus", "GriefPrevention");

    static List<ProtectionCompatibility<?>> providers() throws ReflectiveOperationException {
        var field = ProtectionLib.class.getDeclaredField("compatibilities");
        field.setAccessible(true);
        Object value = field.get(null);
        if (!(value instanceof Collection<?> providers)) throw new IllegalStateException("ProtectionLib adapters unavailable");
        Set<String> registered = new HashSet<>();
        List<ProtectionCompatibility<?>> result = new ArrayList<>();
        for (Object object : providers) {
            if (!(object instanceof ProtectionCompatibility<?> provider)) throw new IllegalStateException("Unknown ProtectionLib adapter");
            if (!provider.getPlugin().isEnabled()) throw new IllegalStateException("Disabled protection adapter");
            registered.add(provider.getPlugin().getName());
            result.add(provider);
        }
        for (String name : PROVIDERS) {
            var installed = Bukkit.getPluginManager().getPlugin(name);
            if (installed != null && !installed.isEnabled()) throw new IllegalStateException(name + " is disabled");
            if ((installed != null || Bukkit.getPluginManager().isPluginEnabled(name)) && !registered.contains(name)) {
                throw new IllegalStateException("Missing ProtectionLib adapter for " + name);
            }
        }
        return result;
    }
}
