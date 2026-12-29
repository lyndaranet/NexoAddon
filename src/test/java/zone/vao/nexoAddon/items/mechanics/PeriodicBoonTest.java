package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

@SuppressWarnings({"removal", "deprecation"})
class PeriodicBoonTest {
    static {
        var ignored = IncomingDamageListenerTest.EFFECT;
    }

    private final PotionEffectType haste = effect(PotionEffectType.Category.BENEFICIAL);
    private final PotionEffectType speed = effect(PotionEffectType.Category.BENEFICIAL);
    private final Map<String, PotionEffectType> types = Map.of("haste", haste, "speed", speed,
        "poison", effect(PotionEffectType.Category.HARMFUL), "glowing", effect(PotionEffectType.Category.NEUTRAL));
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, PeriodicBoonMechanic> configs = new HashMap<>();
    private final Map<String, Set<String>> sets = new HashMap<>();
    private final List<PotionEffect> granted = new ArrayList<>();
    private boolean rejected;
    private final PeriodicBoonListener listener = new PeriodicBoonListener(ids::get, configs::get,
        id -> sets.getOrDefault(id, Set.of()), new Random(1), (target, effect) -> !rejected && granted.add(effect));
    private Player player;

    private static PotionEffectType effect(final PotionEffectType.Category category) {
        final var type = mock(PotionEffectType.class);
        when(type.getEffectCategory()).thenReturn(category);
        when(type.translationKey()).thenReturn("effect.test");
        return type;
    }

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
    }

    private PeriodicBoonMechanic parse(final Object... pairs) {
        final var yaml = new YamlConfiguration();
        yaml.set("effects", List.of(Map.of("effect", "haste")));
        for (int i = 0; i < pairs.length; i += 2) {
            yaml.set((String) pairs[i], pairs[i + 1]);
        }
        return PeriodicBoonMechanic.fromSection(yaml, types::get);
    }

    private void equip(final EquipmentSlot slot, final String id, final PeriodicBoonMechanic mechanic) {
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
    void defaultsAndFailClosedValues() {
        final var mechanic = parse();
        assertEquals("any", mechanic.slot());
        assertEquals(600, mechanic.intervalSeconds());
        assertEquals(1, mechanic.pickCount());
        assertTrue(mechanic.noRepeat());
        assertFalse(mechanic.immediate());
        assertEquals(new PeriodicBoonMechanic.Boon(haste, 0, 60, 1), mechanic.effects().getFirst());
        for (final Object[] invalid : new Object[][] {{"slot", "head"}, {"interval_seconds", 29}, {"pick_count", 0},
            {"pick_count", 4}, {"start_delay", "now"}, {"uses.max", 3}, {"effects", List.of()},
            {"effects", List.of(Map.of("effect", "haste"), Map.of("effect", "poison"))},
            {"effects", List.of(Map.of("effect", "glowing"))}, {"effects", List.of(Map.of("effect", "nope"))},
            {"effects", List.of(Map.of("effect", "haste", "amplifier", 5))},
            {"effects", List.of(Map.of("effect", "haste", "duration_seconds", 301))},
            {"effects", List.of(Map.of("effect", "haste", "weight", 0))},
            {"effects", List.of(Map.of("effect", "haste", "typo", 1))}}) {
            assertThrows(IllegalArgumentException.class, () -> parse(invalid), invalid[0] + " " + invalid[1]);
        }
    }

    @Test
    void grantsAfterAFullIntervalWithQuietParticles() {
        equip(EquipmentSlot.HAND, "a", parse("interval_seconds", 30,
            "effects", List.of(Map.of("effect", "haste", "amplifier", 2, "duration_seconds", 20))));
        steps(29);
        assertTrue(granted.isEmpty());
        steps(1);
        final var effect = granted.getFirst();
        assertEquals(400, effect.getDuration());
        assertEquals(2, effect.getAmplifier());
        assertFalse(effect.isAmbient());
        assertFalse(effect.hasParticles());
        assertTrue(effect.hasIcon());
    }

    @Test
    void progressPausesWithoutConditionsOrInCreativeAndIsDroppedOnQuit() {
        final var mechanic = parse("interval_seconds", 30);
        equip(EquipmentSlot.HAND, "a", mechanic);
        steps(20);
        final var item = equipment.remove(EquipmentSlot.HAND);
        steps(100);
        equipment.put(EquipmentSlot.HAND, item);
        when(player.getGameMode()).thenReturn(GameMode.CREATIVE);
        steps(100);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(player.isDead()).thenReturn(true);
        steps(100);
        when(player.isDead()).thenReturn(false);
        steps(9);
        assertTrue(granted.isEmpty());
        steps(1);
        assertEquals(1, granted.size());

        steps(20);
        final var quit = mock(PlayerQuitEvent.class);
        when(quit.getPlayer()).thenReturn(player);
        listener.onQuit(quit);
        steps(29);
        assertEquals(1, granted.size());
        steps(1);
        assertEquals(2, granted.size());
    }

    @Test
    void immediateGrantsOnceAndThenWaits() {
        equip(EquipmentSlot.HAND, "a", parse("interval_seconds", 30, "start_delay", "immediate"));
        steps(1);
        assertEquals(1, granted.size());
        steps(29);
        assertEquals(1, granted.size());
        steps(1);
        assertEquals(2, granted.size());
    }

    @Test
    void shortestIntervalWinsAndSourcesDoNotStack() {
        equip(EquipmentSlot.HAND, "slow", parse("interval_seconds", 40));
        equip(EquipmentSlot.OFF_HAND, "fast",
            parse("interval_seconds", 30, "effects", List.of(Map.of("effect", "speed"))));
        steps(60);
        assertEquals(List.of(speed, speed), granted.stream().map(PotionEffect::getType).toList());
    }

    @Test
    void strongerOrLongerRunningEffectIsKept() {
        equip(EquipmentSlot.HAND, "a", parse("interval_seconds", 30,
            "effects", List.of(Map.of("effect", "haste", "amplifier", 1, "duration_seconds", 20))));
        for (final var running : List.of(new PotionEffect(haste, 100, 2), new PotionEffect(haste, 401, 0),
            new PotionEffect(haste, PotionEffect.INFINITE_DURATION, 0))) {
            when(player.getPotionEffect(haste)).thenReturn(running);
            steps(30);
        }
        assertTrue(granted.isEmpty());
        when(player.getPotionEffect(haste)).thenReturn(new PotionEffect(haste, 100, 1));
        steps(30);
        assertEquals(1, granted.size());
    }

    @Test
    void messageAndSoundOnlyForAcceptedEffects() {
        // Sound liest beim Initialisieren die Registry; ohne Stub hinge der Test an der Reihenfolge der Testklassen.
        doAnswer(call -> mock(Sound.class)).when(Registry.SOUNDS).getOrThrow(any(Key.class));
        final var sound = mock(Sound.class);
        final var parsed = parse("interval_seconds", 30, "message", "Boon: {effect}");
        equip(EquipmentSlot.HAND, "a", new PeriodicBoonMechanic(parsed.slot(), parsed.intervalSeconds(),
            parsed.effects(), 1, true, parsed.message(), sound, false, parsed.limits(), parsed.sets()));
        rejected = true;
        steps(30);
        verify(player, never()).sendMessage(any(Component.class));
        rejected = false;
        steps(30);
        final var sent = ArgumentCaptor.forClass(Component.class);
        verify(player).sendMessage(sent.capture());
        assertTrue(sent.getValue().toString().contains("effect.test"));
        verify(player).playSound((Location) null, sound, 1f, 1f);
    }

    @Test
    void noRepeatAlternatesAndPickCountNeverDuplicates() {
        final var pool = List.of(Map.of("effect", "haste", "weight", 100), Map.of("effect", "speed"));
        equip(EquipmentSlot.HAND, "a", parse("interval_seconds", 30, "effects", pool));
        steps(30 * 6);
        for (int i = 1; i < granted.size(); i++) {
            assertFalse(granted.get(i).getType() == granted.get(i - 1).getType());
        }
        assertEquals(6, granted.size());

        granted.clear();
        configs.put("a", parse("interval_seconds", 30, "effects", pool, "pick_count", 3));
        steps(60);
        assertEquals(4, granted.size());
        assertEquals(Set.of(haste, speed), Set.of(granted.get(2).getType(), granted.get(3).getType()));
    }

    @Test
    void fourPieceArmorSetNeedsAllFourParts() {
        final var armor = List.of("helm", "chest", "legs", "boots");
        final var mechanic = parse("slot", "armor_head", "interval_seconds", 30, "conditions.sets",
            List.of(Map.of("set", "boon", "min_parts", 4, "required_parts", armor)));
        armor.forEach(id -> sets.put(id, Set.of("boon")));
        equip(EquipmentSlot.HEAD, "helm", mechanic);
        equip(EquipmentSlot.CHEST, "chest", null);
        equip(EquipmentSlot.LEGS, "legs", null);
        steps(30);
        assertTrue(granted.isEmpty());
        // Vier Set-Mitglieder reichen nicht, solange ein Pflichtteil fehlt.
        sets.put("other_chest", Set.of("boon"));
        equip(EquipmentSlot.CHEST, "other_chest", null);
        equip(EquipmentSlot.FEET, "boots", null);
        steps(30);
        assertTrue(granted.isEmpty());
        equip(EquipmentSlot.CHEST, "chest", null);
        steps(30);
        assertEquals(1, granted.size());
    }
}
