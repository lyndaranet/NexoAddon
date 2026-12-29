package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.key.Key;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.config.CombatLoaders;

class PiercingStrikeTest {
    static {
        var ignored = IncomingDamageListenerTest.EFFECT;
        // Attribute liest beim Initialisieren die Registry; ohne Stub hinge der Test an der Reihenfolge der Testklassen.
        doAnswer(call -> mock(Attribute.class)).when(Registry.ATTRIBUTE).getOrThrow(any(Key.class));
    }

    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, PiercingStrikeMechanic> configs = new HashMap<>();
    private double roll = 0.99;
    private int now = 1000;
    private final PiercingStrikeListener listener =
        new PiercingStrikeListener(ids::get, configs::get, id -> Set.of(), () -> roll, () -> now);
    private Player player;
    private LivingEntity target;

    @BeforeEach
    void setup() {
        player = mock(Player.class);
        final var inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(call -> equipment.get(call.getArgument(0)));
        final var world = mock(World.class);
        when(world.getName()).thenReturn("world");
        when(player.getWorld()).thenReturn(world);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        target = mock(LivingEntity.class);
        when(target.getType()).thenReturn(org.bukkit.entity.EntityType.ZOMBIE);
        when(target.getUniqueId()).thenReturn(UUID.randomUUID());
        when(target.getWorld()).thenReturn(world);
        when(target.getLocation()).thenReturn(new Location(world, 0, 0, 0));
        final var armor = attribute(20);
        final var toughness = attribute(8);
        when(target.getAttribute(Attribute.ARMOR)).thenReturn(armor);
        when(target.getAttribute(Attribute.ARMOR_TOUGHNESS)).thenReturn(toughness);
    }

    private static AttributeInstance attribute(final double value) {
        final var instance = mock(AttributeInstance.class);
        when(instance.getValue()).thenReturn(value);
        return instance;
    }

    private static PiercingStrikeMechanic parse(final Object... pairs) {
        final var yaml = new YamlConfiguration();
        for (int i = 0; i < pairs.length; i += 2) {
            yaml.set((String) pairs[i], pairs[i + 1]);
        }
        return PiercingStrikeMechanic.fromSection(yaml);
    }

    private void equip(final EquipmentSlot slot, final String id, final PiercingStrikeMechanic mechanic) {
        final var item = mock(ItemStack.class);
        when(item.getAmount()).thenReturn(1);
        when(item.getType()).thenReturn(Material.PAPER);
        ids.put(item, id);
        equipment.put(slot, item);
        configs.put(id, mechanic);
    }

    private EntityDamageByEntityEvent hit(final double damage) {
        final var event = mock(EntityDamageByEntityEvent.class);
        when(event.getEntity()).thenReturn(target);
        when(event.getDamager()).thenReturn(player);
        when(event.getCause()).thenReturn(EntityDamageEvent.DamageCause.ENTITY_ATTACK);
        when(event.getDamage()).thenReturn(damage);
        when(event.getFinalDamage()).thenReturn(damage);
        return event;
    }

    /** Schaden hinter der Rüstung, den der gesetzte Rohschaden ergibt. */
    private double dealt(final EntityDamageByEntityEvent event) {
        final var raised = ArgumentCaptor.forClass(Double.class);
        verify(event).setDamage(raised.capture());
        return PiercingStrikeMechanic.afterArmor(raised.getValue(), 20, 8);
    }

    @Test
    void vanillaArmorFormulaAndItsInverse() {
        assertEquals(3, PiercingStrikeMechanic.afterArmor(10, 20, 8), 1.0E-9);
        assertEquals(10, PiercingStrikeMechanic.beforeArmor(3, 20, 8), 1.0E-6);
        assertEquals(7, PiercingStrikeMechanic.beforeArmor(7, 0, 0), 1.0E-6);
    }

    @Test
    void defaultsAndFailClosedValues() {
        final var defaults = parse();
        assertEquals("mainhand", defaults.slot());
        assertEquals(1.5, defaults.critMultiplier());
        assertEquals(12, defaults.critMaxBonus());
        assertEquals(10, defaults.maxBonus());
        assertThrows(IllegalArgumentException.class, () -> parse("armor_ignore_percent", 101));
        assertThrows(IllegalArgumentException.class, () -> parse("critical.chance", 1.1));
        assertThrows(IllegalArgumentException.class, () -> parse("critical.multiplier", 0.5));
        assertThrows(IllegalArgumentException.class, () -> parse("critical.chanse", 0.5));
        assertThrows(IllegalArgumentException.class, () -> parse("uses", 3));
    }

    @Test
    void invalidConfigWarnsAndIsNotLoaded() {
        final var plugin = mock(NexoAddon.class);
        final var logger = mock(Logger.class);
        when(plugin.getLogger()).thenReturn(logger);
        final var yaml = new YamlConfiguration();
        yaml.set("Mechanics.piercing_strike.armor_ignore_percent", 500);
        yaml.set("Mechanics.fishing_boost.wait_time_multiplier", 0.1);
        final var mechanics = new Mechanics("broken");
        try (var singleton = mockStatic(NexoAddon.class)) {
            singleton.when(NexoAddon::getInstance).thenReturn(plugin);
            CombatLoaders.loadPiercingStrikeMechanic(yaml, mechanics);
            CombatLoaders.loadFishingBoostMechanic(yaml, mechanics);
        }
        assertNull(mechanics.getPiercingStrikeMechanic());
        assertNull(mechanics.getFishingBoostMechanic());
        final var warnings = ArgumentCaptor.forClass(String.class);
        verify(logger, org.mockito.Mockito.times(2)).warning(warnings.capture());
        warnings.getAllValues().forEach(text -> org.junit.jupiter.api.Assertions.assertTrue(
            text.contains("'broken'") && text.contains("at Mechanics.") && text.contains("not loaded"), text));
    }

    @Test
    void ignoredArmorIsAddedBackBehindTheArmor() {
        equip(EquipmentSlot.HAND, "spear", parse("armor_ignore_percent", 30));
        final var event = hit(10);
        listener.onDamage(event);
        assertEquals(3 + 0.3 * 7, dealt(event), 1.0E-4);
    }

    @Test
    void critMultipliesTheRaisedDamageAndBothCapsApply() {
        equip(EquipmentSlot.HAND, "spear", parse("armor_ignore_percent", 100, "max_bonus_damage", 2,
            "critical.chance", 1.0, "critical.multiplier", 3.0, "critical.max_bonus_damage", 4));
        roll = 0;
        final var event = hit(10);
        listener.onDamage(event);
        assertEquals(3 + 2 + 4, dealt(event), 1.0E-4);
    }

    @Test
    void confirmationIsOnlyRequestedForHolders() {
        assertNull(listener.capture(player, target, hit(10)));
        equip(EquipmentSlot.HAND, "spear", parse("armor_ignore_percent", 30));
        org.junit.jupiter.api.Assertions.assertNotNull(listener.capture(player, target, hit(10)));
    }

    @Test
    void creativeAndOtherSlotsChangeNothing() {
        equip(EquipmentSlot.OFF_HAND, "spear", parse("armor_ignore_percent", 30));
        final var offhand = hit(10);
        listener.onDamage(offhand);
        verify(offhand, never()).setDamage(org.mockito.Mockito.anyDouble());
        equip(EquipmentSlot.HAND, "spear2", parse("armor_ignore_percent", 30));
        when(player.getGameMode()).thenReturn(GameMode.CREATIVE);
        final var creative = hit(10);
        listener.onDamage(creative);
        verify(creative, never()).setDamage(org.mockito.Mockito.anyDouble());
    }

    @Test
    void cooldownStartsOnlyAfterConfirmationAndIsPerTarget() {
        equip(EquipmentSlot.HAND, "spear", parse("armor_ignore_percent", 30, "cooldown_ticks", 40));
        final var unconfirmed = hit(10);
        listener.onDamage(unconfirmed);
        final var first = hit(10);
        listener.onDamage(first);
        verify(first).setDamage(org.mockito.Mockito.anyDouble());
        listener.confirmed(Boolean.TRUE, new ConfirmedMeleeHits.Hit(player, target, first, 1));
        final var blocked = hit(10);
        listener.onDamage(blocked);
        verify(blocked, never()).setDamage(org.mockito.Mockito.anyDouble());
        now += 40;
        final var again = hit(10);
        listener.onDamage(again);
        verify(again).setDamage(org.mockito.Mockito.anyDouble());
    }
}
