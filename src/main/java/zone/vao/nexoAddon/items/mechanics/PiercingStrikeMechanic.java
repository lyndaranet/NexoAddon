package zone.vao.nexoAddon.items.mechanics;

import java.util.List;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;

/**
 * Einstellungen von {@code Mechanics.piercing_strike}: Treffer holen einen Teil der Rüstungsabsorption zurück und
 * können zu einem verstärkten Krit werden.
 *
 * @param slot               Slot, in dem das Item liegen muss
 * @param armorIgnorePercent Anteil des von der Rüstung absorbierten Schadens, der wieder aufgeschlagen wird
 * @param critChance         Chance auf den verstärkten Krit, {@code 0} = aus
 * @param critMultiplier     Faktor auf den Endschaden
 * @param critMaxBonus       Deckel für den Zusatzschaden aus dem Krit
 * @param maxBonus           Deckel für den Zusatzschaden aus der Rüstungsdurchdringung
 * @param targets            Ziel-Filter, Syntax und Standards wie bei {@code lifesteal}
 * @param excludePets        gezähmte Tiere ausnehmen
 * @param meleeOnly          {@code false} lässt auch Projektile des Spielers zählen
 * @param sound              Sound beim Krit, {@code null} = aus
 * @param particle           Partikel beim Krit, {@code null} = aus
 * @param cooldownTicks      Sperre je Angreifer und Ziel, {@code 0} = aus
 * @param limits             Welt- und Job-Bedingungen
 * @param sets               Set-Bedingungen
 */
public record PiercingStrikeMechanic(String slot, double armorIgnorePercent, double critChance, double critMultiplier,
    double critMaxBonus, double maxBonus, CombatTargets targets, boolean excludePets, boolean meleeOnly,
    org.bukkit.Sound sound, ParticleSpec particle, int cooldownTicks, MechanicLimits limits,
    List<EquipmentSetCondition> sets) {

    private static final Set<String> KEYS = Set.of("slot", "armor_ignore_percent", "critical", "max_bonus_damage",
        "targets", "melee_only", "sound", "particle", "particle_color", "cooldown_ticks", "worlds", "requires",
        "conditions");

    public PiercingStrikeMechanic {
        sets = List.copyOf(sets);
    }

    /** Liest die Sektion; jeder Fehler wirft, damit ein Tippfehler die Mechanic nicht still verändert. */
    public static PiercingStrikeMechanic fromSection(final ConfigurationSection section) {
        StrictConfig.keys(section, KEYS);
        ConfigurationSection critical = StrictConfig.section(section, "critical");
        if (critical == null) {
            critical = new MemoryConfiguration();
        }
        for (final String key : critical.getKeys(false)) {
            if (!Set.of("chance", "multiplier", "max_bonus_damage").contains(key)) {
                throw new IllegalArgumentException("critical." + key + ": unknown field");
            }
        }
        final var targets = new MemoryConfiguration();
        targets.set("pvp", true);
        targets.set("exclude_bosses", false);
        boolean excludePets = false;
        final ConfigurationSection configured = StrictConfig.section(section, "targets");
        if (configured != null) {
            for (final String key : configured.getKeys(false)) {
                if (key.equals("exclude_pets")) {
                    excludePets = StrictConfig.bool(configured, key, false);
                } else {
                    targets.set(key, configured.get(key));
                }
            }
        }
        return new PiercingStrikeMechanic(
            StrictConfig.lower(section, "slot", "mainhand", JobBoostMechanic.SLOTS),
            number(section, "armor_ignore_percent", "armor_ignore_percent", 0, 0, 100),
            number(critical, "chance", "critical.chance", 0, 0, 1),
            number(critical, "multiplier", "critical.multiplier", 1.5, 1, 3),
            number(critical, "max_bonus_damage", "critical.max_bonus_damage", 12, 0, 1000),
            number(section, "max_bonus_damage", "max_bonus_damage", 10, 0, 1000),
            CombatTargets.parse(targets),
            excludePets,
            StrictConfig.bool(section, "melee_only", true),
            StrictConfig.sound(section, "sound"),
            StrictConfig.particle(section, "particle", null),
            StrictConfig.integer(section, "cooldown_ticks", 0, 0, Integer.MAX_VALUE),
            StrictConfig.limits(section),
            StrictConfig.sets(section));
    }

    private static double number(final ConfigurationSection section, final String key, final String path,
        final double fallback, final double min, final double max) {
        return IncomingDamageConfig.number(section.contains(key) ? section.get(key) : fallback, path, min, max);
    }

    boolean accepts(final Player owner, final LivingEntity target) {
        return !owner.getUniqueId().equals(target.getUniqueId()) && targets.matchesType(target)
            && !(excludePets && target instanceof Tameable pet && pet.isTamed());
    }

    /** Schaden nach der Vanilla-Rüstungsformel. */
    static double afterArmor(final double damage, final double armor, final double toughness) {
        final double effective = Math.min(20, Math.max(armor * 0.2, armor - damage / (2 + toughness / 4)));
        return damage * (1 - effective / 25);
    }

    /** Umkehrung von {@link #afterArmor}: welcher Rohschaden ergibt hinter der Rüstung {@code wanted}. */
    static double beforeArmor(final double wanted, final double armor, final double toughness) {
        double low = wanted;
        double high = wanted * 5; // Rüstung schluckt höchstens 80 %
        for (int i = 0; i < 40; i++) {
            final double middle = (low + high) / 2;
            if (afterArmor(middle, armor, toughness) < wanted) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return high;
    }

    /** Zuschlag der Rüstungsdurchdringung, gemessen hinter der Rüstung. */
    double armorBonus(final double damage, final double armor, final double toughness) {
        final double absorbed = damage - afterArmor(damage, armor, toughness);
        return Math.min(maxBonus, absorbed * armorIgnorePercent / 100);
    }

    /** Zuschlag des Krits auf den bereits erhöhten Schaden hinter der Rüstung. */
    double critBonus(final double afterBonus) {
        return Math.min(critMaxBonus, afterBonus * (critMultiplier - 1));
    }

    /** Erwarteter Zuschlag für diesen Treffer; die höchste Quelle gewinnt. */
    double expected(final double damage, final double armor, final double toughness) {
        final double bonus = armorBonus(damage, armor, toughness);
        return bonus + critChance * critBonus(afterArmor(damage, armor, toughness) + bonus);
    }
}
