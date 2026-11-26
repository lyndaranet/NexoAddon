package zone.vao.nexoAddon.items.mechanics;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;

/** Validated, immutable per-item capture policy. Empty model allowlists never opt models in. */
public record MobCaptureMechanic(Set<String> entitiesAllow, Set<String> entitiesDeny,
    Set<String> modelsAllow, Set<String> modelsDeny, Set<String> mythicAllow, Set<String> mythicDeny,
    double chance, double health, double range, int cooldown, String owners, boolean bind,
    Set<String> captureWorlds, Set<String> captureWorldsDeny, Set<String> releaseWorlds, Set<String> releaseWorldsDeny,
    Set<String> captureServers, Set<String> captureServersDeny, Set<String> releaseServers, Set<String> releaseServersDeny,
    MechanicLimits limits) {

    public static MobCaptureMechanic parse(String item, ConfigurationSection s) {
        try {
            if (item.length()>128) throw invalid("profile","item ID exceeds SQL limit of 128 characters");
            Set<String> roots = Set.of("entities","models","mythic","chance","max_health_fraction","range","cooldown",
                "owners","bind_to_catcher","capture","release","uses","worlds","requires");
            for (String key : s.getKeys(false)) if (!roots.contains(key)) throw invalid(key,"unknown field");
            Set<String> leaves = new HashSet<>(List.of("chance","max_health_fraction","range","cooldown","owners","bind_to_catcher",
                "uses.max","uses.on_empty","uses.lore","requires.job","requires.min_level","requires.min_prestige","requires.message"));
            for (String prefix : List.of("entities","models","mythic","worlds","capture.worlds","release.worlds","capture.servers","release.servers")) {
                leaves.add(prefix+".allow"); leaves.add(prefix+".deny");
            }
            for (String key : s.getKeys(true)) {
                if (!leaves.contains(key) && leaves.stream().noneMatch(leaf -> leaf.startsWith(key+"."))) throw invalid(key,"unknown field");
            }
            for (String key : List.of("entities","models","mythic","capture","release","uses","worlds","requires")) {
                if (s.contains(key) && !s.isConfigurationSection(key)) throw invalid(key,"expected section");
            }
            // Other mechanics can independently mutate uses or transform this item. A capture ball owns its lifecycle.
            if (s.getParent()!=null) for (String sibling : s.getParent().getKeys(false)) {
                if (!sibling.equals("mob_capture")) throw invalid("profile","capture balls require a dedicated Mechanics section; found " + sibling);
            }
            for (String key : List.of("entities.allow", "entities.deny")) {
                for (String value : list(s, key)) {
                    EntityType type;
                    try { type = EntityType.valueOf(value.toUpperCase(Locale.ROOT)); }
                    catch (IllegalArgumentException e) { throw invalid(key, "unknown entity " + value); }
                    if (type.getEntityClass() == null || !Mob.class.isAssignableFrom(type.getEntityClass()))
                        throw invalid(key, "not a Mob: " + value);
                }
            }
            String owners = s.getString("owners", "self");
            if (!Set.of("self", "untamed", "any").contains(owners)) throw invalid("owners", "expected self|untamed|any");
            if (s.contains("bind_to_catcher") && !(s.get("bind_to_catcher") instanceof Boolean))
                throw invalid("bind_to_catcher", "expected boolean");
            if (s.contains("uses")) {
                if (!s.contains("uses.max")) throw invalid("uses.max","required when uses is configured");
                integer(s, "uses.max", 1, 1, Integer.MAX_VALUE);
                if (!Set.of("destroy", "keep", "consume").contains(s.getString("uses.on_empty", "destroy")))
                    throw invalid("uses.on_empty", "expected destroy|keep|consume");
            }
            if (s.contains("requires")) {
                if (!(s.get("requires.job") instanceof String job) || job.isBlank()) throw invalid("requires.job", "required string job name");
                String jobKey = zone.vao.nexoAddon.utils.hooks.JobSystemHook.normalize(job);
                if (Boolean.FALSE.equals(zone.vao.nexoAddon.utils.hooks.JobSystemHook.isKnownJob(jobKey)))
                    throw invalid("requires.job","unknown job " + jobKey);
                integer(s, "requires.min_level", 1, 1, Integer.MAX_VALUE);
                integer(s, "requires.min_prestige", 0, 0, Integer.MAX_VALUE);
            }
            list(s, "worlds.allow"); list(s, "worlds.deny");
            return new MobCaptureMechanic(list(s,"entities.allow"), list(s,"entities.deny"),
                list(s,"models.allow"), list(s,"models.deny"), list(s,"mythic.allow"), list(s,"mythic.deny"),
                number(s,"chance",1,0,1), number(s,"max_health_fraction",1,0,1),
                number(s,"range",5,0.01,32), integer(s,"cooldown",5,0,86400), owners, s.getBoolean("bind_to_catcher",false),
                list(s,"capture.worlds.allow"),list(s,"capture.worlds.deny"),list(s,"release.worlds.allow"),list(s,"release.worlds.deny"),
                list(s,"capture.servers.allow"),list(s,"capture.servers.deny"),list(s,"release.servers.allow"),list(s,"release.servers.deny"),
                MechanicLimits.fromSection(s));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Item '" + item + "', mob_capture." + e.getMessage(), e);
        }
    }

    public boolean accepts(EntityType type, Set<String> models, String mythic) {
        if (!allowed(type.name().toLowerCase(Locale.ROOT), entitiesAllow, entitiesDeny)) return false;
        if (!models.isEmpty() && (modelsAllow.isEmpty() || !models.stream().allMatch(m -> allowed(m, modelsAllow, modelsDeny)))) return false;
        return mythic == null || (!mythicAllow.isEmpty() && allowed(mythic, mythicAllow, mythicDeny));
    }

    public boolean at(boolean capture, String world, String server) {
        return allowed(world.toLowerCase(Locale.ROOT), capture ? captureWorlds : releaseWorlds,
            capture ? captureWorldsDeny : releaseWorldsDeny)
            && allowed(server.toLowerCase(Locale.ROOT), capture ? captureServers : releaseServers,
            capture ? captureServersDeny : releaseServersDeny);
    }

    private static boolean allowed(String value, Set<String> allow, Set<String> deny) {
        return !deny.contains(value) && (allow.isEmpty() || allow.contains(value));
    }

    private static Set<String> list(ConfigurationSection s, String key) {
        if (!s.contains(key)) return Set.of();
        if (!(s.get(key) instanceof List<?> values)) throw invalid(key,"expected string list");
        Set<String> result = new HashSet<>();
        for (Object value : values) {
            if (!(value instanceof String text) || text.isBlank()) throw invalid(key,"expected nonempty string entries");
            result.add(key.startsWith("models.") || key.startsWith("mythic.") ? text : text.toLowerCase(Locale.ROOT));
        }
        return Set.copyOf(result);
    }

    private static double number(ConfigurationSection s, String key, double def, double min, double max) {
        Object raw = s.get(key, def);
        if (!(raw instanceof Number n) || !Double.isFinite(n.doubleValue()) || n.doubleValue() < min || n.doubleValue() > max)
            throw invalid(key,"expected finite number in [" + min + "," + max + "]");
        return n.doubleValue();
    }
    private static int integer(ConfigurationSection s, String key, int def, int min, int max) {
        double n = number(s,key,def,min,max);
        if (n != Math.floor(n)) throw invalid(key,"expected integer");
        return (int)n;
    }
    private static IllegalArgumentException invalid(String field,String reason) { return new IllegalArgumentException(field + ": " + reason); }
}
