package zone.vao.nexoAddon.items.mechanics;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;

/** Shared target policy for directed combat effects; never infer bosses from names or metadata. */
public record CombatTargets(boolean pvp, boolean excludeBosses, Set<EntityType> allow, Set<EntityType> deny) {
    public CombatTargets { allow = Set.copyOf(allow); deny = Set.copyOf(deny); }

    static CombatTargets parse(ConfigurationSection section) {
        if (section == null) return new CombatTargets(false, true, Set.of(), Set.of());
        for (String key : section.getKeys(false)) if (!Set.of("pvp", "exclude_bosses", "allow", "deny").contains(key))
            throw new IllegalArgumentException("targets." + key + ": unknown field");
        for (String key : List.of("pvp", "exclude_bosses")) if (section.contains(key) && !section.isBoolean(key))
            throw new IllegalArgumentException("targets." + key + ": expected boolean");
        return new CombatTargets(section.getBoolean("pvp", false), section.getBoolean("exclude_bosses", true),
            types(section, "allow"), types(section, "deny"));
    }

    private static Set<EntityType> types(ConfigurationSection section, String key) {
        if (section.contains(key) && !section.isList(key)) throw new IllegalArgumentException("targets." + key + ": expected list");
        Set<EntityType> result = new HashSet<>();
        for (Object raw : section.getList(key, List.of())) {
            if (!(raw instanceof String name)) throw new IllegalArgumentException("targets." + key + ": expected entity names");
            EntityType type = EntityType.valueOf(name.toUpperCase(Locale.ROOT));
            if (type.getEntityClass() == null || !LivingEntity.class.isAssignableFrom(type.getEntityClass()))
                throw new IllegalArgumentException("targets." + key + ": expected living entity: " + name);
            result.add(type);
        }
        return result;
    }

    public boolean accepts(Player owner, LivingEntity target) {
        return target != null && !owner.getUniqueId().equals(target.getUniqueId()) && target.isValid()
            && !target.isDead() && target.getHealth() > 0 && !target.isInvulnerable()
            && (!(target instanceof Player player) || (pvp && player.isOnline()))
            && !(target instanceof Tameable animal && animal.isTamed())
            && matchesType(target);
    }

    /** Type policy without live-state/pet assumptions, also usable for confirmed lethal hits. */
    public boolean matchesType(LivingEntity target) {
        return (!(target instanceof Player) || pvp)
            && (!excludeBosses || (target.getType() != EntityType.WITHER && target.getType() != EntityType.ENDER_DRAGON))
            && (allow.isEmpty() || allow.contains(target.getType())) && !deny.contains(target.getType());
    }
}
