package zone.vao.nexoAddon.items.mechanics;

import java.util.List;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;

/**
 * Einstellungen von {@code Mechanics.food_regen}: füllt in festen Intervallen Hunger auf.
 *
 * @param slot               Slot, in dem das Item liegen muss
 * @param intervalTicks      Ticks zwischen zwei Auffüllungen
 * @param amount             Hungerpunkte je Auffüllung
 * @param saturation         zusätzliche Sättigung je Auffüllung
 * @param untilFoodLevel     ab diesem Food-Level wird nicht mehr aufgefüllt
 * @param pauseInCombatTicks Pause nach erlittenem oder ausgeteiltem Schaden, {@code 0} = aus
 * @param limits             Welt- und Job-Bedingungen
 * @param sets               Set-Bedingungen
 */
public record FoodRegenMechanic(String slot, int intervalTicks, int amount, double saturation, int untilFoodLevel,
    int pauseInCombatTicks, MechanicLimits limits, List<EquipmentSetCondition> sets) {

    private static final Set<String> KEYS = Set.of("slot", "interval_ticks", "amount", "saturation",
        "until_food_level", "pause_in_combat_ticks", "worlds", "requires", "conditions");

    public FoodRegenMechanic {
        sets = List.copyOf(sets);
    }

    /** Liest die Sektion; jeder Fehler wirft, damit ein Tippfehler die Mechanic nicht still verändert. */
    public static FoodRegenMechanic fromSection(final ConfigurationSection section) {
        StrictConfig.keys(section, KEYS);
        return new FoodRegenMechanic(
            StrictConfig.lower(section, "slot", "any", JobBoostMechanic.SLOTS),
            StrictConfig.integer(section, "interval_ticks", 100, 20, Integer.MAX_VALUE),
            StrictConfig.integer(section, "amount", 1, 1, 4),
            IncomingDamageConfig.number(section.get("saturation", 0.0), "saturation", 0.0, 2.0),
            StrictConfig.integer(section, "until_food_level", 18, 1, 20),
            StrictConfig.integer(section, "pause_in_combat_ticks", 0, 0, Integer.MAX_VALUE),
            StrictConfig.limits(section),
            StrictConfig.sets(section));
    }
}
