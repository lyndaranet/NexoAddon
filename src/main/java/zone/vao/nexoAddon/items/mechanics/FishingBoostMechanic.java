package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.bukkit.GameMode;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

/**
 * Einstellungen von {@code Mechanics.fishing_boost}: verkürzt die Wartezeit bis zum Anbiss.
 *
 * @param slot               Slot, in dem das Item liegen muss
 * @param waitTimeMultiplier Faktor auf die Wartezeit, kleiner = schneller
 * @param minWaitTicks       darunter drückt die Mechanic die Wartezeit nicht
 * @param limits             Welt- und Job-Bedingungen
 * @param sets               Set-Bedingungen
 */
public record FishingBoostMechanic(String slot, double waitTimeMultiplier, int minWaitTicks, MechanicLimits limits,
    List<EquipmentSetCondition> sets) {

    private static final Set<String> KEYS =
        Set.of("slot", "wait_time_multiplier", "min_wait_ticks", "worlds", "requires", "conditions");

    public FishingBoostMechanic {
        sets = List.copyOf(sets);
    }

    /** Liest die Sektion; jeder Fehler wirft, damit ein Tippfehler die Mechanic nicht still verändert. */
    public static FishingBoostMechanic fromSection(final ConfigurationSection section) {
        StrictConfig.keys(section, KEYS);
        return new FishingBoostMechanic(
            StrictConfig.lower(section, "slot", "offhand", JobBoostMechanic.SLOTS),
            IncomingDamageConfig.number(section.get("wait_time_multiplier", 0.7), "wait_time_multiplier", 0.2, 1.0),
            StrictConfig.integer(section, "min_wait_ticks", 20, 1, 600),
            StrictConfig.limits(section),
            StrictConfig.sets(section));
    }

    /**
     * Öffentliche Abfrage, auch für andere Angel-Systeme: der wirksame Faktor auf die Wartezeit dieses Spielers,
     * {@code 1.0} ohne Boost.
     */
    public static double multiplierFor(final Player player) {
        final FishingBoostMechanic best = strongestFor(player);
        return best == null ? 1.0 : best.waitTimeMultiplier();
    }

    /** Die wirksame Quelle (kleinster Faktor) oder {@code null}. Quellen stapeln nicht. */
    public static FishingBoostMechanic strongestFor(final Player player) {
        return strongestFor(player, NexoItems::idFromItem, id -> {
            final var item = NexoAddon.getInstance().getMechanics().get(id);
            return item == null ? null : item.getFishingBoostMechanic();
        }, ItemMechanics::memberships);
    }

    static FishingBoostMechanic strongestFor(final Player player, final Function<ItemStack, String> ids,
        final Function<String, FishingBoostMechanic> mechanics, final Function<String, Set<String>> memberships) {
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
            return null;
        }
        final var equipment = EquipmentSetEvaluator.snapshot(player, ids);
        FishingBoostMechanic best = null;
        for (final EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            final String itemId = equipment.get(slot);
            final FishingBoostMechanic mechanic = itemId == null ? null : mechanics.apply(itemId);
            if (mechanic == null || best != null && mechanic.waitTimeMultiplier >= best.waitTimeMultiplier) {
                continue;
            }
            if (EquipmentConditions.matches(player, mechanic.slot, slot, mechanic.limits, mechanic.sets,
                equipment, memberships)) {
                best = mechanic;
            }
        }
        return best;
    }

    /**
     * Neues Min/Max der Wartezeit. Lure zieht der Server erst nach dem Würfeln ab, deshalb liegt die Untergrenze um
     * {@code lureTicks} höher; verlängert wird nie über das ursprüngliche Maximum hinaus.
     */
    int[] scaled(final int min, final int max, final int lureTicks) {
        final int floor = minWaitTicks + lureTicks;
        final int newMax = (int) Math.max(Math.round(max * waitTimeMultiplier), Math.min(floor, max));
        final int newMin = (int) Math.min(Math.max(Math.round(min * waitTimeMultiplier), floor), newMax);
        return new int[] {newMin, newMax};
    }
}
