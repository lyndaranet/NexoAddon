package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;

class FishingBoostTest {
    static {
        var ignored = IncomingDamageListenerTest.EFFECT;
    }


    private static FishingBoostMechanic parse(final Object... pairs) {
        final var yaml = new YamlConfiguration();
        for (int i = 0; i < pairs.length; i += 2) {
            yaml.set((String) pairs[i], pairs[i + 1]);
        }
        return FishingBoostMechanic.fromSection(yaml);
    }

    @Test
    void defaultsAndFailClosedValues() {
        assertEquals("offhand", parse().slot());
        assertEquals(0.7, parse().waitTimeMultiplier());
        assertEquals(20, parse().minWaitTicks());
        assertThrows(IllegalArgumentException.class, () -> parse("wait_time_multiplier", 0.1));
        assertThrows(IllegalArgumentException.class, () -> parse("wait_time_multiplier", 1.5));
        assertThrows(IllegalArgumentException.class, () -> parse("min_wait_ticks", 0));
        assertThrows(IllegalArgumentException.class, () -> parse("wait_multiplier", 0.5));
    }

    @Test
    void scalesBothBoundsAndKeepsTheFloorAboveLure() {
        assertArrayEquals(new int[] {70, 420}, parse().scaled(100, 600, 0));
        assertArrayEquals(new int[] {50, 300}, parse("wait_time_multiplier", 0.5).scaled(100, 600, 0));
        // Lure III: ohne Untergrenze läge das Maximum bei 300 und der Biss käme nach einem Tick.
        assertArrayEquals(new int[] {320, 320}, parse("wait_time_multiplier", 0.5).scaled(100, 600, 300));
        // Nie länger als vorher.
        assertArrayEquals(new int[] {10, 10}, parse().scaled(10, 10, 0));
    }

    @Test
    void smallestMultiplierWinsAndCreativeGetsNothing() {
        final var player = mock(Player.class);
        final var inventory = mock(PlayerInventory.class);
        final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
        final Map<ItemStack, String> ids = new IdentityHashMap<>();
        final Map<String, FishingBoostMechanic> configs = new HashMap<>();
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(call -> equipment.get(call.getArgument(0)));
        final var world = mock(World.class);
        when(world.getName()).thenReturn("world");
        when(player.getWorld()).thenReturn(world);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        final var strong = parse("wait_time_multiplier", 0.5, "slot", "any");
        for (final var entry : Map.of(EquipmentSlot.HAND, strong,
            EquipmentSlot.OFF_HAND, parse("wait_time_multiplier", 0.9)).entrySet()) {
            final var item = mock(ItemStack.class);
            when(item.getAmount()).thenReturn(1);
            when(item.getType()).thenReturn(Material.PAPER);
            equipment.put(entry.getKey(), item);
            ids.put(item, entry.getKey().name());
            configs.put(entry.getKey().name(), entry.getValue());
        }
        assertSame(strong, FishingBoostMechanic.strongestFor(player, ids::get, configs::get, id -> Set.of()));
        when(player.getGameMode()).thenReturn(GameMode.CREATIVE);
        assertNull(FishingBoostMechanic.strongestFor(player, ids::get, configs::get, id -> Set.of()));
    }

    @Test
    void castingShortensTheHook() {
        final var player = mock(Player.class);
        final var inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        final var rod = mock(ItemStack.class);
        when(inventory.getItem(EquipmentSlot.HAND)).thenReturn(rod);
        final var hook = mock(FishHook.class);
        when(hook.getMinWaitTime()).thenReturn(100);
        when(hook.getMaxWaitTime()).thenReturn(600);
        final var event = mock(PlayerFishEvent.class);
        when(event.getState()).thenReturn(PlayerFishEvent.State.FISHING);
        when(event.getPlayer()).thenReturn(player);
        when(event.getHook()).thenReturn(hook);
        new FishingBoostListener(ignored -> parse("wait_time_multiplier", 0.5)).onFish(event);
        verify(hook).setWaitTime(50, 300);
    }
}
