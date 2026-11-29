package zone.vao.nexoAddon.items.mechanics;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.utils.PlotActivation;
import zone.vao.nexoAddon.utils.config.ServerSettings;

/** Weltfilter mit exakten Weltnamen und expliziten, servergebundenen Gruppen wie {@code @farmwelt}. */
public record WorldFilter(Set<String> allow, Set<String> deny, boolean valid, boolean allowEverywhere) {
    public static final WorldFilter NONE = new WorldFilter(Set.of(), Set.of());
    public static final WorldFilter BLOCKED = new WorldFilter(Set.of(), Set.of(), false);

    public WorldFilter(final Set<String> allow, final Set<String> deny) {
        this(allow, deny, true, false);
    }

    public WorldFilter(final Set<String> allow, final Set<String> deny, final boolean valid) {
        this(allow, deny, valid, false);
    }

    public WorldFilter {
        allow = normalize(allow);
        deny = normalize(deny);
    }

    /** Liest ausschließlich den optionalen {@code worlds}-Abschnitt einer Mechanic. */
    public static WorldFilter fromSection(@Nullable final ConfigurationSection mechanic) {
        if (mechanic == null || !mechanic.contains("worlds")) return NONE;
        final ConfigurationSection worlds = mechanic.getConfigurationSection("worlds");
        if (worlds == null) throw new IllegalArgumentException("worlds: expected a section with allow/deny lists");
        final boolean allowEverywhere;
        try {
            StrictConfig.keys(worlds, Set.of("allow", "deny", "allow_everywhere"));
            allowEverywhere = StrictConfig.bool(worlds, "allow_everywhere", false);
        } catch (IllegalArgumentException failure) {
            throw new IllegalArgumentException("worlds." + failure.getMessage(), failure);
        }
        return new WorldFilter(readList(worlds, "allow"), readList(worlds, "deny"), true, allowEverywhere);
    }

    /** Verknüpft Verfügbarkeit mit dem standardmäßigen Owner-/Trusted-Schutz am Wirkungsort. */
    public boolean isAllowedAt(final Player player, final Location at) {
        return at != null && isAllowed(at.getWorld()) && PlotActivation.isAllowed(player, at, allowEverywhere);
    }

    public boolean isAllowedFor(final Player player) {
        return isAllowed(player.getWorld()) && PlotActivation.isAllowed(player, player.getLocation(), allowEverywhere);
    }

    /** Deny hat Vorrang; unbekannte Gruppen oder fehlerhafte Abfragen erteilen keine Freigabe. */
    public boolean isAllowed(@Nullable final World world) {
        if (!valid) return false;
        if (allow.isEmpty() && deny.isEmpty()) return true;
        if (world == null) return false;
        for (final String selector : deny) {
            final Match match = match(selector, world);
            if (match != Match.NO) return false;
        }
        boolean allowed = allow.isEmpty();
        for (final String selector : allow) {
            final Match match = match(selector, world);
            if (match == Match.UNAVAILABLE) return false;
            allowed |= match == Match.YES;
        }
        return allowed;
    }

    private enum Match { YES, NO, UNAVAILABLE }

    private static Match match(final String selector, final World world) {
        if (!selector.startsWith("@")) {
            // Eine ausdrücklich benannte Citybuild-Instanz kann direkt freigegeben werden.
            // Andere Einträge behalten ihre Bedeutung als exakte Weltordnernamen.
            if (selector.equals("citybuild") || selector.startsWith("citybuild-")) {
                final NexoAddon addon = NexoAddon.getInstance();
                final ServerSettings settings = addon == null ? null : addon.getServerSettings();
                if (settings == null || settings.serverName() == null) return Match.UNAVAILABLE;
                return selector.equals(settings.serverName()) ? Match.YES : Match.NO;
            }
            return selector.equalsIgnoreCase(world.getName()) ? Match.YES : Match.NO;
        }
        try {
            final NexoAddon plugin = NexoAddon.getInstance();
            if (plugin == null) return Match.UNAVAILABLE;
            final ConfigurationSection group = plugin.getGlobalConfig()
                .getConfigurationSection("world_groups." + selector.substring(1));
            if (group == null) return Match.UNAVAILABLE;
            StrictConfig.keys(group, Set.of("servers", "worlds"));
            final Set<String> servers = readList(group, "servers");
            final Set<String> names = readList(group, "worlds");
            if (servers.isEmpty() || servers.stream().anyMatch(name -> !ServerSettings.validName(name))
                || names.isEmpty() || names.stream().anyMatch(name -> name.startsWith("@"))) return Match.UNAVAILABLE;
            final ServerSettings settings = plugin.getServerSettings();
            final String server = settings == null ? null : settings.serverName();
            if (server == null) return Match.UNAVAILABLE;
            return servers.contains(server) && names.contains(world.getName().toLowerCase(Locale.ROOT))
                ? Match.YES : Match.NO;
        } catch (RuntimeException | LinkageError failure) {
            return Match.UNAVAILABLE;
        }
    }

    private static Set<String> readList(final ConfigurationSection section, final String key) {
        if (!section.contains(key)) return Set.of();
        if (!(section.get(key) instanceof java.util.List<?> values)) {
            throw new IllegalArgumentException("worlds." + key + ": expected a list of non-empty names");
        }
        final Set<String> names = new HashSet<>();
        for (final Object value : values) {
            if (!(value instanceof String name) || name.isBlank()) {
                throw new IllegalArgumentException("worlds." + key + ": expected non-empty string entries");
            }
            final String normalized = name.trim().toLowerCase(Locale.ROOT);
            if (normalized.startsWith("@") && !normalized.matches("@[a-z0-9_-]+")) {
                throw new IllegalArgumentException("worlds." + key + ": invalid group " + name);
            }
            names.add(normalized);
        }
        return Set.copyOf(names);
    }

    private static Set<String> normalize(final Set<String> names) {
        final Set<String> normalized = new HashSet<>();
        for (final String name : names) normalized.add(name.trim().toLowerCase(Locale.ROOT));
        return Set.copyOf(normalized);
    }
}
