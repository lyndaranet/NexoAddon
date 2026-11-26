package zone.vao.nexoAddon.items.conditions;

import static org.bukkit.inventory.EquipmentSlot.CHEST;
import static org.bukkit.inventory.EquipmentSlot.FEET;
import static org.bukkit.inventory.EquipmentSlot.HAND;
import static org.bukkit.inventory.EquipmentSlot.HEAD;
import static org.bukkit.inventory.EquipmentSlot.LEGS;
import static org.bukkit.inventory.EquipmentSlot.OFF_HAND;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.Test;

class EquipmentSetEvaluatorTest {
    private static final Set<EquipmentSlot> ARMOR = Set.of(HEAD, CHEST, LEGS, FEET);
    private final Map<String, Set<String>> memberships = Map.of(
        "helm", Set.of("guardian"), "chest", Set.of("guardian"),
        "legs", Set.of("guardian"), "boots", Set.of("guardian"),
        "staff", Set.of("mage"), "ring", Set.of("mage", "guardian"));

    private boolean matches(Map<EquipmentSlot, String> equipment, EquipmentSetCondition... requirements) {
        return EquipmentSetEvaluator.matches(List.of(requirements), equipment, memberships::get);
    }

    @Test void partialSetCountsOnlyMatchingAllowedSlots() {
        var two = new EquipmentSetCondition("guardian", 2, ARMOR, Set.of());
        assertFalse(matches(Map.of(HEAD, "helm", HAND, "chest"), two));
        assertFalse(matches(Map.of(HEAD, "helm", CHEST, "staff"), two));
        assertTrue(matches(Map.of(HEAD, "helm", CHEST, "chest", LEGS, "unknown"), two));
    }

    @Test void fullSetRequiresEveryNamedPartAndDoesNotAcceptCopiesInstead() {
        var full = new EquipmentSetCondition("guardian", 4, ARMOR, Set.of("helm", "chest", "legs", "boots"));
        assertTrue(matches(Map.of(HEAD, "helm", CHEST, "chest", LEGS, "legs", FEET, "boots"), full));
        assertFalse(matches(Map.of(HEAD, "helm", CHEST, "chest", LEGS, "legs"), full));
        assertFalse(matches(Map.of(HEAD, "helm", CHEST, "chest", LEGS, "boots", FEET, "boots"), full));
    }

    @Test void mixedSetsAndOverlappingMembershipsAreIndependentAndAllRequirementsMustPass() {
        var guardian = new EquipmentSetCondition("guardian", 2, ARMOR, Set.of("helm"));
        var mage = new EquipmentSetCondition("mage", 2, Set.of(HAND, OFF_HAND), Set.of());
        assertTrue(matches(Map.of(HEAD, "helm", CHEST, "chest", HAND, "staff", OFF_HAND, "ring"), guardian, mage));
        assertFalse(matches(Map.of(HEAD, "helm", CHEST, "chest", HAND, "staff"), guardian, mage));
        assertFalse(matches(Map.of(HEAD, "helm", HAND, "staff", OFF_HAND, "ring"), guardian, mage));
        assertTrue(matches(Map.of(OFF_HAND, "ring"), new EquipmentSetCondition("guardian", 1, Set.of(OFF_HAND), Set.of()),
            new EquipmentSetCondition("mage", 1, Set.of(OFF_HAND), Set.of())));
    }

    @Test void requiredPartMustBelongToSetAndBeInAllowedSlot() {
        assertFalse(matches(Map.of(HAND, "staff", HEAD, "helm"),
            new EquipmentSetCondition("guardian", 1, Set.of(HEAD, HAND), Set.of("staff"))));
        assertFalse(matches(Map.of(HAND, "helm", CHEST, "chest"),
            new EquipmentSetCondition("guardian", 1, ARMOR, Set.of("helm"))));
    }

    @Test void emptyRequirementsKeepLegacyBehaviorAndUnknownSetsFailClosed() {
        assertTrue(matches(Map.of()));
        assertFalse(matches(Map.of(HEAD, "helm"), new EquipmentSetCondition("missing", 1, ARMOR, Set.of())));
    }
}
