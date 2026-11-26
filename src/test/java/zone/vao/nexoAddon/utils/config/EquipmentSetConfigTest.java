package zone.vao.nexoAddon.utils.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;

class EquipmentSetConfigTest {
    @Test void membershipsAreIndependentOfPassiveMechanicAndDefaultToEmpty() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        assertTrue(EquipmentSetConfig.memberships(config).isEmpty());
        config.loadFromString("Mechanics:\n  equipment_sets: [guardian, mage, guardian]\n");
        Mechanics item = new Mechanics("ring");
        item.setEquipmentSets(EquipmentSetConfig.memberships(config));
        assertEquals(Set.of("guardian", "mage"), item.getEquipmentSets());
        assertNull(item.getPassiveEffectMechanic());
        config.set("Mechanics.equipment_sets", "guardian");
        assertThrows(IllegalArgumentException.class, () -> EquipmentSetConfig.memberships(config));
    }

    @Test void omittedFieldsUseOneArmorPartAndRequiredPartsAreOptional() throws Exception {
        var config = new YamlConfiguration();
        assertTrue(EquipmentSetConfig.conditions(config, "sets").isEmpty());
        config.loadFromString("sets:\n  - set: guardian\n");
        var condition = EquipmentSetConfig.conditions(config, "sets").getFirst();
        assertEquals("guardian", condition.set());
        assertEquals(1, condition.minParts());
        assertEquals(Set.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET), condition.slots());
        assertTrue(condition.requiredParts().isEmpty());
    }

    @Test void explicitSlotNamesAndRequiredPartsLoadWithoutChangingIds() throws Exception {
        var config = new YamlConfiguration();
        config.loadFromString("""
            sets:
              - set: Guardian
                min_parts: 2
                slots: [MAINHAND, offhand, armor_head, armor_chest, armor_legs, armor_feet]
                required_parts: [Guardian_Helm, ring]
              - set: mage
            """);
        var conditions = EquipmentSetConfig.conditions(config, "sets");
        assertEquals(2, conditions.size());
        assertEquals("Guardian", conditions.getFirst().set());
        assertEquals(6, conditions.getFirst().slots().size());
        assertEquals(Set.of("Guardian_Helm", "ring"), conditions.getFirst().requiredParts());
    }

    @Test void invalidExplicitRequirementsAreRejectedRatherThanDropped() throws Exception {
        for (String yaml : List.of("sets: guardian", "sets: [guardian]", "sets: [{}]",
            "sets: [{set: ''}]", "sets: [{set: guardian, min_parts: 0}]",
            "sets: [{set: guardian, min_parts: -1}]", "sets: [{set: guardian, min_parts: 2.5}]",
            "sets: [{set: guardian, min_parts: two}]", "sets: [{set: guardian, min_parts: 4294967297}]",
            "sets: [{set: guardian, slots: []}]", "sets: [{set: guardian, slots: [any]}]",
            "sets: [{set: guardian, slots: [armor_head], min_parts: 2}]",
            "sets: [{set: guardian, slots: [armor_head, armor_head], min_parts: 2}]",
            "sets: [{set: guardian, required_parts: helm}]", "sets: [{set: guardian, required_parts: [5]}]",
            "sets: [{set: guardian, required_parts: [a, b, c, d, e]}]",
            "sets: [{set: guardian, min_part: 2}]")) {
            var config = new YamlConfiguration();
            config.loadFromString(yaml);
            assertThrows(IllegalArgumentException.class, () -> EquipmentSetConfig.conditions(config, "sets"), yaml);
        }
    }
}
