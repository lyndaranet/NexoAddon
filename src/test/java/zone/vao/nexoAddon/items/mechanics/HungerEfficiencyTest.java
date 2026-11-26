package zone.vao.nexoAddon.items.mechanics;

import static org.bukkit.event.entity.EntityExhaustionEvent.ExhaustionReason.ATTACK;
import static org.bukkit.event.entity.EntityExhaustionEvent.ExhaustionReason.BLOCK_MINED;
import static org.bukkit.event.entity.EntityExhaustionEvent.ExhaustionReason.JUMP;
import static org.bukkit.event.entity.EntityExhaustionEvent.ExhaustionReason.JUMP_SPRINT;
import static org.bukkit.event.entity.EntityExhaustionEvent.ExhaustionReason.SPRINT;
import static org.bukkit.event.entity.EntityExhaustionEvent.ExhaustionReason.SWIM;
import static org.bukkit.inventory.EquipmentSlot.CHEST;
import static org.bukkit.inventory.EquipmentSlot.FEET;
import static org.bukkit.inventory.EquipmentSlot.HAND;
import static org.bukkit.inventory.EquipmentSlot.HEAD;
import static org.bukkit.inventory.EquipmentSlot.OFF_HAND;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyFloat;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityExhaustionEvent;
import org.bukkit.event.entity.EntityExhaustionEvent.ExhaustionReason;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@SuppressWarnings({"removal", "deprecation"})
class HungerEfficiencyTest {
    static { var ignored = IncomingDamageListenerTest.EFFECT; }
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, HungerEfficiencyMechanic> configs = new HashMap<>();
    private final Map<String, Set<String>> memberships = new HashMap<>();
    private Player player;
    private World world;
    private HungerEfficiencyListener listener;

    @BeforeEach void setup() {
        player = mock(Player.class); when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        var inventory = mock(PlayerInventory.class); when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(c -> equipment.get(c.getArgument(0)));
        world = mock(World.class); when(world.getName()).thenReturn("world"); when(player.getWorld()).thenReturn(world);
        listener = new HungerEfficiencyListener(ids::get, configs::get, id -> memberships.getOrDefault(id, Set.of()));
    }
    private YamlConfiguration yaml(Object reduction) {
        var y = new YamlConfiguration(); y.set("slot", "armor_feet"); if (reduction != null) y.set("reduction", reduction); return y;
    }
    private HungerEfficiencyMechanic parse(YamlConfiguration y) { return HungerEfficiencyMechanic.fromSection(y); }
    private void equip(String id, EquipmentSlot slot, HungerEfficiencyMechanic m) {
        var item = mock(ItemStack.class); when(item.getAmount()).thenReturn(1); when(item.getType()).thenReturn(Material.LEATHER_BOOTS);
        ids.put(item, id); equipment.put(slot, item); if (m != null) configs.put(id, m);
    }
    private float fire(ExhaustionReason reason, float value) {
        var event = new EntityExhaustionEvent(player, reason, value); listener.onExhaustion(event); return event.getExhaustion();
    }

    @Test void unconfiguredPlayerAndUnrelatedItemsAreUntouched() {
        assertEquals(.1f, fire(SPRINT, .1f));
        equip("plain", FEET, null); assertEquals(.1f, fire(SPRINT, .1f));
    }
    @Test void zeroPercentChangesNothingAndHundredZeroesOnlyThisEvent() {
        equip("boots", FEET, parse(yaml(0))); assertEquals(.1f, fire(SPRINT, .1f));
        configs.put("boots", parse(yaml(100))); assertEquals(0f, fire(SPRINT, .1f));
        assertEquals(.1f, fire(SPRINT, .1f) + .1f, 1e-6); // 100% affects each event separately, never the player state
    }
    @Test void percentIsAppliedToCurrentEventValue() {
        equip("boots", FEET, parse(yaml(30))); assertEquals(.07f, fire(SPRINT, .1f), 1e-6); assertEquals(.35f, fire(ATTACK, .5f), 1e-6);
        configs.put("boots", parse(yaml("25%"))); assertEquals(.75f, fire(JUMP, 1f), 1e-6);
    }
    @Test void perCauseValuesOverrideGlobalIncludingExplicitZero() {
        var y = yaml(50); y.set("causes.sprint", 100); y.set("causes.jump", "0%"); y.set("causes.SWIM", 10);
        equip("boots", FEET, parse(y));
        assertEquals(0f, fire(SPRINT, .1f)); assertEquals(.2f, fire(JUMP, .2f)); assertEquals(.9f, fire(SWIM, 1f), 1e-6); assertEquals(.5f, fire(ATTACK, 1f), 1e-6);
    }
    @Test void everyPaperCauseIsConfigurableAndDistinct() {
        for (var reason : ExhaustionReason.values()) {
            var y = yaml(null); y.set("causes." + reason.name().toLowerCase(Locale.ROOT), 100); equip("boots", FEET, parse(y));
            for (var other : ExhaustionReason.values()) assertEquals(other == reason ? 0f : 1f, fire(other, 1f), reason + "/" + other);
        }
    }
    @Test void strongestSourceWinsWithoutMultiplying() {
        var y = yaml(30); y.set("slot", "any"); var both = parse(y);
        equip("a", HAND, both); equip("b", OFF_HAND, parse(yaml(null)));
        var chest = yaml(50); chest.set("slot", "armor_chest"); equip("c", CHEST, parse(chest)); equip("d", FEET, parse(yaml(20)));
        assertEquals(.5f, fire(SPRINT, 1f), 1e-6); // 50, not 1-(.7*.5*.8)
        configs.put("c", parse(yaml(10))); // chest item now configured for armor_feet: wrong slot, ignored; hand item (30) is next strongest
        assertEquals(.7f, fire(SPRINT, 1f), 1e-6);
    }
    @Test void invalidMatchDoesNotShadowWeakerValidSource() {
        var strong = yaml(90); strong.set("worlds.allow", List.of("elsewhere")); equip("strong", FEET, parse(strong));
        equip("weak", CHEST, null); var chest = yaml(10); chest.set("slot", "armor_chest"); configs.put("weak", parse(chest));
        assertEquals(.9f, fire(SPRINT, 1f), 1e-6);
    }
    @Test void equipmentChangesApplyToTheVeryNextEvent() {
        equip("boots", FEET, parse(yaml(30))); assertEquals(.7f, fire(SPRINT, 1f), 1e-6);
        equipment.remove(FEET); assertEquals(1f, fire(SPRINT, 1f)); equip("boots", FEET, null); assertEquals(.7f, fire(SPRINT, 1f), 1e-6);
        configs.put("boots", parse(yaml(60))); assertEquals(.4f, fire(SPRINT, 1f), 1e-6);
        configs.remove("boots"); assertEquals(1f, fire(SPRINT, 1f));
    }
    @Test void worldAndSetConditionsAreEvaluatedPerEvent() {
        var y = yaml(30); y.set("worlds.allow", List.of("world")); y.set("conditions.sets", List.of(Map.of("set", "wander", "min_parts", 2)));
        equip("boots", FEET, parse(y)); equip("hat", HEAD, null);
        memberships.put("boots", Set.of("wander")); memberships.put("hat", Set.of("wander"));
        assertEquals(.7f, fire(SPRINT, 1f), 1e-6);
        equipment.remove(HEAD); assertEquals(1f, fire(SPRINT, 1f));
        equip("hat", HEAD, null); assertEquals(.7f, fire(SPRINT, 1f), 1e-6);
        var other = mock(World.class); when(other.getName()).thenReturn("other"); when(player.getWorld()).thenReturn(other);
        assertEquals(1f, fire(SPRINT, 1f));
    }
    @Test void cancelledEventsAreRespectedAndPriorChangesScaled() {
        equip("boots", FEET, parse(yaml(50)));
        var cancelled = new EntityExhaustionEvent(player, SPRINT, 1f); cancelled.setCancelled(true);
        var handler = EntityExhaustionEvent.class; // ignoreCancelled is enforced by Bukkit; verify the declaration
        assertDoesNotThrow(() -> assertTrue(HungerEfficiencyListener.class.getMethod("onExhaustion", handler)
            .getAnnotation(org.bukkit.event.EventHandler.class).ignoreCancelled()));
        assertEquals(org.bukkit.event.EventPriority.HIGH, assertDoesNotThrow(() -> HungerEfficiencyListener.class.getMethod("onExhaustion", handler)
            .getAnnotation(org.bukkit.event.EventHandler.class).priority()));
        assertEquals(.25f, fire(SPRINT, .5f), 1e-6); // value already changed by another plugin: scale that value
        assertEquals(0f, fire(SPRINT, 0f)); // zero stays zero
        assertEquals(-.2f, fire(SPRINT, -.2f), 1e-6); // negative values from other plugins are left alone
        assertTrue(Float.isNaN(fire(SPRINT, Float.NaN)));
    }
    @Test void onlyPlayersAreAffectedAndFoodIsNeverWritten() {
        equip("boots", FEET, parse(yaml(50)));
        var zombie = mock(org.bukkit.entity.HumanEntity.class);
        var event = new EntityExhaustionEvent(zombie, SPRINT, 1f); listener.onExhaustion(event); assertEquals(1f, event.getExhaustion());
        fire(SPRINT, 1f);
        verify(player, never()).setFoodLevel(anyInt()); verify(player, never()).setSaturation(anyFloat()); verify(player, never()).setExhaustion(anyFloat());
    }
    @Test void inactiveListenerSkipsAfterReloadWithoutConfiguredItems() {
        equip("boots", FEET, parse(yaml(50)));
        listener.reload(List.of(new zone.vao.nexoAddon.items.Mechanics("none"))); assertEquals(1f, fire(SPRINT, 1f));
        var m = new zone.vao.nexoAddon.items.Mechanics("with"); m.setHungerEfficiencyMechanic(parse(yaml(50)));
        listener.reload(List.of(m)); assertEquals(.5f, fire(SPRINT, 1f), 1e-6);
    }
    @Test void strictConfiguration() {
        for (Object value : List.of(-1, 101, Double.NaN, "abc%", "150%", true, "30")) assertThrows(IllegalArgumentException.class, () -> parse(yaml(value)), String.valueOf(value));
        for (String key : List.of("typo", "uses.max2", "conditions.typo")) { var y = yaml(10); y.set(key, 1); assertThrows(IllegalArgumentException.class, () -> parse(y), key); }
        for (String cause : List.of("running", "walk_fast")) { var y = yaml(10); y.set("causes." + cause, 10); assertThrows(IllegalArgumentException.class, () -> parse(y), cause); }
        var bad = yaml(10); bad.set("causes.sprint", 120); assertThrows(IllegalArgumentException.class, () -> parse(bad));
        var slot = yaml(10); slot.set("slot", "tail"); assertThrows(IllegalArgumentException.class, () -> parse(slot));
        var notSection = yaml(10); notSection.set("causes", List.of("sprint")); assertThrows(IllegalArgumentException.class, () -> parse(notSection));
        assertEquals(0, parse(yaml(null)).reduction()); assertEquals(100, parse(yaml("100%")).reduction()); assertEquals(12.5, parse(yaml(12.5)).reduction());
    }
    @Test void shippedWanderschuheExample() throws Exception {
        try (var stream = getClass().getClassLoader().getResourceAsStream("examples/HUNGER_EFFICIENCY_CONFIG_EXAMPLE.yml")) {
            assertNotNull(stream); var sample = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
            var m = HungerEfficiencyMechanic.fromSection(sample.getConfigurationSection("wanderschuhe.Mechanics.hunger_efficiency"));
            equip("wanderschuhe", FEET, m);
            assertEquals(.7f, fire(SPRINT, 1f), 1e-6); assertEquals(.7f, fire(JUMP_SPRINT, 1f), 1e-6);
            assertEquals(1f, fire(JUMP, 1f)); assertEquals(1f, fire(SWIM, 1f)); assertEquals(1f, fire(BLOCK_MINED, 1f));
        }
    }
}
