package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@SuppressWarnings({"removal", "deprecation"})
class FoodRegenTest {
    static {
        var ignored = IncomingDamageListenerTest.EFFECT;
    }

    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, FoodRegenMechanic> configs = new HashMap<>();
    private boolean eventCancelled;
    private int now;
    private final FoodRegenListener listener = new FoodRegenListener(ids::get, configs::get, id -> Set.of(),
        (FoodLevelChangeEvent event) -> !eventCancelled, () -> now);
    private Player player;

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
        when(player.getFoodLevel()).thenReturn(10);
    }

    private static FoodRegenMechanic parse(final Object... pairs) {
        final var yaml = new YamlConfiguration();
        for (int i = 0; i < pairs.length; i += 2) {
            yaml.set((String) pairs[i], pairs[i + 1]);
        }
        return FoodRegenMechanic.fromSection(yaml);
    }

    private void equip(final EquipmentSlot slot, final String id, final FoodRegenMechanic mechanic) {
        final var item = mock(ItemStack.class);
        when(item.getAmount()).thenReturn(1);
        when(item.getType()).thenReturn(Material.PAPER);
        ids.put(item, id);
        equipment.put(slot, item);
        configs.put(id, mechanic);
    }

    private void steps(final int count) {
        for (int i = 0; i < count; i++) {
            listener.step(player);
        }
    }

    @Test
    void defaultsAndInvalidValues() {
        final var mechanic = parse();
        assertEquals("any", mechanic.slot());
        assertEquals(100, mechanic.intervalTicks());
        assertEquals(1, mechanic.amount());
        assertEquals(0.0, mechanic.saturation());
        assertEquals(18, mechanic.untilFoodLevel());
        assertEquals(0, mechanic.pauseInCombatTicks());
        for (final Object[] invalid : new Object[][] {{"slot", "head"}, {"interval_ticks", 19}, {"amount", 0},
            {"amount", 5}, {"amount", 1.5}, {"saturation", 2.1}, {"saturation", -0.1}, {"until_food_level", 0},
            {"until_food_level", 21}, {"pause_in_combat_ticks", -1}, {"uses.max", 3}}) {
            assertThrows(IllegalArgumentException.class, () -> parse(invalid), (String) invalid[0]);
        }
    }

    @Test
    void refillsOncePerIntervalAndCapsSaturationAtTheNewLevel() {
        equip(EquipmentSlot.CHEST, "a", parse("slot", "armor_chest", "amount", 2, "saturation", 2.0));
        when(player.getSaturation()).thenReturn(11f);
        steps(4);
        verify(player, never()).setFoodLevel(anyInt());
        steps(1);
        verify(player).setFoodLevel(12);
        verify(player).setSaturation(12f);
    }

    @Test
    void strongestSourceWinsAndSourcesDoNotStack() {
        equip(EquipmentSlot.HAND, "weak", parse("interval_ticks", 40));
        equip(EquipmentSlot.OFF_HAND, "strong", parse("interval_ticks", 40, "amount", 3));
        steps(2);
        verify(player, times(1)).setFoodLevel(anyInt());
        verify(player).setFoodLevel(13);
    }

    @Test
    void noRefillAtTheThresholdInCreativeOrWhenTheEventIsCancelled() {
        equip(EquipmentSlot.HAND, "a", parse("interval_ticks", 20, "saturation", 1.0));
        when(player.getFoodLevel()).thenReturn(18);
        steps(1);
        when(player.getFoodLevel()).thenReturn(10);
        when(player.getGameMode()).thenReturn(GameMode.CREATIVE);
        steps(1);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        eventCancelled = true;
        steps(1);
        verify(player, never()).setFoodLevel(anyInt());
        verify(player, never()).setSaturation(anyFloat());
    }

    @Test
    void damagePausesTheRefillButStarvationDoesNot() {
        equip(EquipmentSlot.HAND, "a", parse("interval_ticks", 20, "pause_in_combat_ticks", 100));
        damage(EntityDamageEvent.DamageCause.STARVATION);
        steps(1);
        verify(player).setFoodLevel(11);
        damage(EntityDamageEvent.DamageCause.FALL);
        now = 99;
        steps(1);
        verify(player, times(1)).setFoodLevel(anyInt());
        now = 100;
        steps(1);
        verify(player, times(2)).setFoodLevel(11);
    }

    private void damage(final EntityDamageEvent.DamageCause cause) {
        final var event = mock(EntityDamageEvent.class);
        when(event.getEntity()).thenReturn(player);
        when(event.getCause()).thenReturn(cause);
        when(event.getFinalDamage()).thenReturn(1.0);
        listener.onDamage(event);
    }
}
