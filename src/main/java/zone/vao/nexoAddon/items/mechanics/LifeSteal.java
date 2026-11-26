package zone.vao.nexoAddon.items.mechanics;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.utils.config.EquipmentSetConfig;

/** Original values retain units, defaults, numeric coercion and positive-bound semantics. */
public record LifeSteal(double percentage, double minHeal, double maxHeal, boolean affectUndead, Options options) {
    public record Options(double chance, int cooldownSeconds, boolean melee, boolean projectiles, String slot,
                          CombatTargets targets, boolean excludePets, MechanicLimits limits, List<EquipmentSetCondition> sets) {
        public Options { sets = List.copyOf(sets); }
    }
    public LifeSteal(double percentage, double minHeal, double maxHeal, boolean affectUndead) {
        this(percentage, minHeal, maxHeal, affectUndead, new Options(1, 0, true, false, "mainhand",
            new CombatTargets(true, false, Set.of(), Set.of()), false, MechanicLimits.NONE, List.of()));
    }
    public static LifeSteal fromSection(ConfigurationSection section) {
        double percentage = section.getDouble("percentage", 10), min = section.getDouble("min_heal", 0), max = section.getDouble("max_heal", 0);
        Object rawSlot = section.get("slot", "mainhand");
        if (!(rawSlot instanceof String slot) || !JobBoostMechanic.SLOTS.contains(slot.toLowerCase(Locale.ROOT)))
            throw new IllegalArgumentException("slot: expected equipment slot");
        var targetCopy = new MemoryConfiguration();
        targetCopy.set("pvp", true); targetCopy.set("exclude_bosses", false);
        boolean pets = false;
        if (section.contains("targets")) {
            var targets = section.getConfigurationSection("targets");
            if (targets == null) throw new IllegalArgumentException("targets: expected section");
            for (String key : targets.getKeys(false)) {
                if (key.equals("exclude_pets")) pets = flag(targets, key, false);
                else targetCopy.set(key, targets.get(key));
            }
        }
        if (section.contains("conditions") && !section.isConfigurationSection("conditions")) throw new IllegalArgumentException("conditions: expected section");
        var conditions = section.getConfigurationSection("conditions");
        if (conditions != null) for (String key : conditions.getKeys(false)) if (!key.equals("sets")) throw new IllegalArgumentException("conditions." + key + ": unknown field");
        var limits = new MemoryConfiguration();
        for (String key : List.of("worlds", "requires")) if (section.contains(key)) limits.set(key, section.get(key));
        IncomingDamageConfig.validateLimits(limits);
        return new LifeSteal(percentage, min, max, section.getBoolean("affect_undead", false), new Options(
            IncomingDamageConfig.number(section.get("chance", 1), "chance", 0, 1), IncomingDamageConfig.cooldown(section.get("cooldown", 0)),
            flag(section, "melee", true), flag(section, "projectiles", false), slot.toLowerCase(Locale.ROOT),
            CombatTargets.parse(targetCopy), pets, MechanicLimits.fromSection(limits), EquipmentSetConfig.conditions(section, "conditions.sets")));
    }
    private static boolean flag(ConfigurationSection section, String key, boolean fallback) {
        if (!(section.get(key, fallback) instanceof Boolean value)) throw new IllegalArgumentException(key + ": expected boolean");
        return value;
    }
    double healing(double loss) {
        if (!Double.isFinite(loss) || loss <= 0) return 0;
        double amount = loss * percentage / 100;
        if (minHeal > 0) amount = Math.max(amount, Math.min(minHeal, loss));
        if (maxHeal > 0) amount = Math.min(amount, maxHeal);
        return Double.isFinite(amount) && amount > 0 ? amount : 0;
    }
    boolean accepts(Player owner, LivingEntity target) {
        return !owner.getUniqueId().equals(target.getUniqueId()) && options.targets().matchesType(target)
            && (!options.excludePets() || !(target instanceof Tameable pet && pet.isTamed()))
            && (affectUndead || !UNDEAD.contains(target.getType()));
    }
    // Preserve the historical list, including its omissions.
    private static final Set<EntityType> UNDEAD = Set.of(EntityType.ZOMBIE, EntityType.ZOMBIE_VILLAGER, EntityType.HUSK,
        EntityType.DROWNED, EntityType.SKELETON, EntityType.STRAY, EntityType.WITHER_SKELETON, EntityType.PHANTOM,
        EntityType.WITHER, EntityType.ZOGLIN, EntityType.ZOMBIFIED_PIGLIN);
    public static class LifeStealListener extends zone.vao.nexoAddon.items.mechanics.LifeStealListener {
        public LifeStealListener() { super(); }
        public LifeStealListener(DamageGuardListener guard) { super(guard); }
    }
}
