package zone.vao.nexoAddon.items.mechanics;

import static org.bukkit.inventory.EquipmentSlot.CHEST;
import static org.bukkit.inventory.EquipmentSlot.FEET;
import static org.bukkit.inventory.EquipmentSlot.HAND;
import static org.bukkit.inventory.EquipmentSlot.HEAD;
import static org.bukkit.inventory.EquipmentSlot.LEGS;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.papermc.paper.event.entity.EntityEquipmentChangedEvent;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityAirChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Fake player air: capacity, real drain/refill rules, ownership accounting and lifecycle. */
@SuppressWarnings({"removal", "deprecation"})
class AirSupplyTest {
    static { var ignored = IncomingDamageListenerTest.EFFECT; }
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, AirSupplyMechanic> configs = new HashMap<>();
    private final Map<String, Set<String>> memberships = new HashMap<>();
    private final List<int[]> markerWrites = new ArrayList<>();
    private int[] marker;
    private int maximum, remaining, tick;
    private int raisedRemaining;
    private Player player;
    private World world;
    private AirSupplyListener listener;

    @BeforeEach void setup() {
        maximum = 300; remaining = 300; tick = 100; marker = null; raisedRemaining = 0;
        player = mock(Player.class); when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        var inventory = mock(PlayerInventory.class); when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(c -> equipment.get(c.getArgument(0)));
        world = mock(World.class); when(world.getName()).thenReturn("world"); when(player.getWorld()).thenReturn(world);
        when(player.getMaximumAir()).thenAnswer(c -> maximum);
        doAnswer(c -> { maximum = c.getArgument(0); return null; }).when(player).setMaximumAir(anyInt());
        when(player.getRemainingAir()).thenAnswer(c -> remaining);
        doAnswer(c -> {
            int value = c.getArgument(0);
            if (value > remaining) raisedRemaining++; // the mechanic must never create air
            remaining = value;
            listener.onAirChange(new EntityAirChangeEvent(player, value)); // Paper fires this for every write
            return null;
        }).when(player).setRemainingAir(anyInt());
        listener = new AirSupplyListener(ids::get, configs::get, id -> memberships.getOrDefault(id, Set.of()), new AirSupplyListener.Marker() {
            @Override public int[] read(Player p) { return marker; }
            @Override public void write(Player p, int granted, int expected) { marker = new int[]{granted, expected}; markerWrites.add(marker); }
            @Override public void clear(Player p) { marker = null; }
        }, () -> tick);
    }

    private YamlConfiguration yaml(Object ticks) {
        var y = new YamlConfiguration(); y.set("slot", "armor_head"); if (ticks != null) y.set("ticks", ticks); return y;
    }
    private AirSupplyMechanic parse(YamlConfiguration y) { return AirSupplyMechanic.fromSection(y); }
    private void equip(String id, EquipmentSlot slot, AirSupplyMechanic m) {
        var item = mock(ItemStack.class); when(item.getAmount()).thenReturn(1); when(item.getType()).thenReturn(Material.TURTLE_HELMET);
        ids.put(item, id); equipment.put(slot, item); if (m != null) configs.put(id, m);
        changed();
    }
    private void unequip(EquipmentSlot slot) { equipment.remove(slot); changed(); }
    private void changed() { var event = mock(EntityEquipmentChangedEvent.class); when(event.getEntity()).thenReturn(player); listener.onEquipmentChanged(event); }
    private AirSupplyMechanic helmet(int ticks) { return parse(yaml(ticks)); }

    /** Vanilla LivingEntity#baseTick: submerged without breathing -1, otherwise +4 capped by the maximum (never lowering). */
    private void tick(boolean submerged, int times) {
        for (int i = 0; i < times; i++) {
            tick++;
            if (submerged) setAir(remaining - 1); else if (remaining < maximum) setAir(Math.min(remaining + 4, maximum));
        }
    }
    private void setAir(int value) { remaining = value; listener.onAirChange(new EntityAirChangeEvent(player, value)); }

    @Test void unconfiguredPlayersAndItemsAreCompletelyUntouched() {
        changed(); equip("plain", HEAD, null);
        assertEquals(300, maximum); verify(player, never()).setMaximumAir(anyInt()); verify(player, never()).setRemainingAir(anyInt());
        verify(player, never()).getPersistentDataContainer(); assertNull(marker);
    }
    @Test void capacityGrowsButRemainingAirDoesNot() {
        remaining = 180; equip("helm", HEAD, helmet(300));
        assertEquals(600, maximum); assertEquals(180, remaining); assertEquals(0, raisedRemaining);
        remaining = 300; changed(); assertEquals(300, remaining, "full vanilla air is not topped up");
    }
    @Test void extraCapacityIsFilledOnlyByBreathingAndDrainsOneTickAtATime() {
        equip("helm", HEAD, helmet(300)); tick(false, 74); assertEquals(596, remaining); tick(false, 5); assertEquals(600, remaining, "refill +4/tick, capped");
        tick(true, 599); assertEquals(1, remaining); assertEquals(0, raisedRemaining);
        tick(true, 1); assertEquals(0, remaining);
        // Vanilla only drowns when air is below zero: the mechanic adds no time past that and no immunity.
        tick(true, 20); assertEquals(-20, remaining); assertEquals(600, maximum);
    }
    @Test void withoutTheItemTheDrainBudgetIsVanilla() {
        tick(true, 299); assertEquals(1, remaining); assertEquals(0, raisedRemaining);
    }
    @Test void equippingOrSwappingUnderwaterNeverCreatesAir() {
        tick(true, 100); assertEquals(200, remaining);
        equip("helm", HEAD, helmet(300)); assertEquals(200, remaining); assertEquals(600, maximum);
        equip("other", HEAD, helmet(500)); assertEquals(200, remaining); assertEquals(800, maximum);
        equip("helm", HEAD, null); assertEquals(200, remaining); assertEquals(600, maximum);
        assertEquals(0, raisedRemaining);
    }
    @Test void removalCapsAirAtTheNewMaximumAndNeverRaisesLowerValues() {
        equip("helm", HEAD, helmet(300)); tick(false, 80); assertEquals(600, remaining);
        unequip(HEAD); assertEquals(300, maximum); assertEquals(300, remaining);
        equip("helm", HEAD, null); tick(true, 400); assertEquals(-100, remaining, "already negative");
        unequip(HEAD); assertEquals(300, maximum); assertEquals(-100, remaining, "negative air is not lifted to zero");
        equip("helm", HEAD, null); remaining = 120; unequip(HEAD); assertEquals(120, remaining);
        assertEquals(0, raisedRemaining);
    }
    @Test void strongestSourceWinsAndSourcesNeverAdd() {
        var both = yaml(200); both.set("slot", "any"); equip("a", HAND, parse(both));
        equip("b", HEAD, helmet(300)); assertEquals(600, maximum);
        var chest = yaml(250); chest.set("slot", "armor_chest"); equip("c", CHEST, parse(chest)); assertEquals(600, maximum);
        unequip(HEAD); assertEquals(550, maximum); unequip(CHEST); assertEquals(500, maximum); unequip(HAND); assertEquals(300, maximum);
    }
    @Test void invalidSourcesNeitherApplyNorShadowValidOnes() {
        var strong = yaml(900); strong.set("worlds.allow", List.of("elsewhere")); equip("strong", HEAD, parse(strong));
        assertEquals(300, maximum);
        var wrongSlot = yaml(900); wrongSlot.set("slot", "armor_feet"); equip("wrong", CHEST, parse(wrongSlot)); assertEquals(300, maximum);
        equip("weak", LEGS, null); var legs = yaml(100); legs.set("slot", "armor_legs"); configs.put("weak", parse(legs)); changed();
        assertEquals(400, maximum);
    }
    @Test void worldChangeReevaluatesConditions() {
        var y = yaml(300); y.set("worlds.allow", List.of("world")); equip("helm", HEAD, parse(y)); assertEquals(600, maximum);
        var other = mock(World.class); when(other.getName()).thenReturn("other"); when(player.getWorld()).thenReturn(other);
        remaining = 500; listener.onWorldChange(new PlayerChangedWorldEvent(player, world));
        assertEquals(300, maximum); assertEquals(300, remaining);
        when(player.getWorld()).thenReturn(world); listener.onWorldChange(new PlayerChangedWorldEvent(player, other));
        assertEquals(600, maximum); assertEquals(300, remaining);
    }
    @Test void setConditionsAreHonoured() {
        var y = yaml(300); y.set("conditions.sets", List.of(Map.of("set", "diver", "min_parts", 2)));
        memberships.put("helm", Set.of("diver")); memberships.put("boots", Set.of("diver"));
        equip("helm", HEAD, parse(y)); assertEquals(300, maximum, "set incomplete");
        equip("boots", FEET, null); assertEquals(600, maximum); unequip(FEET); assertEquals(300, maximum);
    }

    // --- foreign changes ---
    @Test void foreignRelativeIncreaseSurvivesReleaseAndIsNeverOverwrittenWithAStaleTotal() {
        equip("helm", HEAD, helmet(300)); maximum += 100; // another plugin: set(get()+100)
        equip("other", HEAD, helmet(500)); assertEquals(900, maximum, "recomputed from the live value, not 600+500");
        unequip(HEAD); assertEquals(400, maximum, "only our share leaves");
    }
    @Test void foreignAbsoluteResetDropsOurShareInsteadOfSubtractingFromVanilla() {
        equip("helm", HEAD, helmet(300)); maximum = 300; // a plugin resets to the default
        remaining = 250; changed(); assertEquals(600, maximum, "re-applied from the still-valid item on the next refresh");
        maximum = 300; unequip(HEAD); assertEquals(300, maximum, "never below what the foreign plugin set");
        assertNull(marker);
    }
    @Test void foreignDecreaseIsChargedToOurShareFirst() {
        equip("helm", HEAD, helmet(300)); maximum = 450; // foreign -150
        unequip(HEAD); assertEquals(300, maximum, "share 300-150 removed from 450");
        equip("helm", HEAD, helmet(300)); maximum = 100; unequip(HEAD); assertEquals(100, maximum, "never negative nor below the foreign value");
    }
    @Test void foreignWriteBetweenEquipAndQuitIsNotDestroyed() {
        equip("helm", HEAD, helmet(300)); maximum = 1000; listener.onQuit(quit()); assertEquals(700, maximum);
    }
    @Test void maximumIsCappedToTheShortRangeOfTheSavedAirTag() {
        maximum = 32_000; equip("helm", HEAD, helmet(2000)); assertEquals(Short.MAX_VALUE, maximum);
        unequip(HEAD); assertEquals(32_000, maximum);
        maximum = 40_000; equip("helm", HEAD, null); assertEquals(40_000, maximum, "foreign value above the limit is not touched");
        assertNull(marker);
    }

    // --- air change events ---
    @Test void airChangeEventsReloadConditionsOncePerSecondAndLowerThePendingAmount() {
        var y = yaml(300); y.set("worlds.allow", List.of("world")); equip("helm", HEAD, parse(y)); remaining = 450;
        var other = mock(World.class); when(other.getName()).thenReturn("other"); when(player.getWorld()).thenReturn(other);
        tick += 5; var early = new EntityAirChangeEvent(player, 449); listener.onAirChange(early);
        assertEquals(600, maximum, "within the throttle window nothing is re-read"); assertEquals(449, early.getAmount());
        tick += 20; var late = new EntityAirChangeEvent(player, 449); listener.onAirChange(late);
        assertEquals(300, maximum); assertEquals(300, late.getAmount(), "vanilla applies the event value afterwards");
        assertEquals(0, raisedRemaining);
    }
    @Test void ourOwnAirWritesDoNotRecurse() {
        equip("helm", HEAD, helmet(300)); remaining = 500; tick += 40; unequip(HEAD);
        assertEquals(300, remaining); verify(player, times(1)).setRemainingAir(anyInt());
    }
    @Test void airChangeEventsOfUnrelatedPlayersAreIgnored() {
        var event = new EntityAirChangeEvent(mock(org.bukkit.entity.Zombie.class), 100); listener.onAirChange(event); assertEquals(100, event.getAmount());
        event = new EntityAirChangeEvent(player, 100); listener.onAirChange(event); assertEquals(100, event.getAmount());
    }

    // --- lifecycle ---
    private PlayerQuitEvent quit() { var e = mock(PlayerQuitEvent.class); when(e.getPlayer()).thenReturn(player); return e; }
    @Test void quitReleasesOnlyOurShareAndCapsAir() {
        equip("helm", HEAD, helmet(300)); remaining = 580; listener.onQuit(quit());
        assertEquals(300, maximum); assertEquals(300, remaining); assertNull(marker);
        listener.onQuit(quit()); assertEquals(300, maximum); // idempotent
    }
    @Test void deathReleasesAndRespawnedPlayerKeepsNothing() {
        equip("helm", HEAD, helmet(300)); var death = mock(PlayerDeathEvent.class); when(death.getEntity()).thenReturn(player);
        listener.onDeath(death); assertEquals(300, maximum); assertNull(marker);
        // The respawned entity starts with vanilla values; its worn helmet is applied again by the equipment event, without a refill.
        equipment.clear(); changed(); assertEquals(300, maximum);
        remaining = 300; equip("helm", HEAD, null); assertEquals(600, maximum); assertEquals(300, remaining);
    }
    @Test void markerTracksTheShareAndIsWrittenOnlyOnChange() {
        equip("helm", HEAD, helmet(300)); assertArrayEquals(new int[]{300, 600}, marker);
        int writes = markerWrites.size(); changed(); changed(); assertEquals(writes, markerWrites.size());
        equip("other", HEAD, helmet(100)); assertArrayEquals(new int[]{100, 400}, marker);
        unequip(HEAD); assertNull(marker);
    }
    private PlayerJoinEvent join() { var e = mock(PlayerJoinEvent.class); when(e.getPlayer()).thenReturn(player); return e; }
    @Test void joinRecoversLeftoverShareAfterACrashWithoutRefilling() {
        maximum = 600; remaining = 450; marker = new int[]{300, 600}; // persisted by the previous session
        listener.onJoin(join()); assertEquals(300, maximum); assertEquals(300, remaining); assertNull(marker);
        assertEquals(0, raisedRemaining);
    }
    @Test void joinWithTheItemKeepsCapacityAndNeverTopsUpAir() {
        maximum = 600; remaining = 200; marker = new int[]{300, 600}; equip("helm", HEAD, helmet(300));
        listener.onJoin(join()); assertEquals(600, maximum); assertEquals(200, remaining);
        assertArrayEquals(new int[]{300, 600}, marker); assertEquals(0, raisedRemaining);
    }
    @Test void joinIgnoresStaleOrForeignMarkers() {
        maximum = 300; marker = new int[]{300, 600}; listener.onJoin(join()); assertEquals(300, maximum, "respawn copy of an old marker");
        assertNull(marker);
        maximum = 700; marker = new int[]{300, 600}; listener.onJoin(join()); assertEquals(700, maximum, "foreign value: untouched");
        maximum = 600; marker = new int[]{300}; listener.onJoin(join()); assertEquals(600, maximum); assertNull(marker);
        maximum = 300; marker = new int[]{0, 300}; listener.onJoin(join()); assertEquals(300, maximum);
    }
    @Test void reloadAppliesNewValuesAndReleasesRemovedMechanics() {
        equip("helm", HEAD, helmet(300)); var m = new zone.vao.nexoAddon.items.Mechanics("helm"); m.setAirSupplyMechanic(helmet(500));
        configs.put("helm", helmet(500)); listener.reload(List.of(m), List.of(player)); assertEquals(800, maximum);
        remaining = 700; configs.remove("helm"); listener.reload(List.of(new zone.vao.nexoAddon.items.Mechanics("none")), List.of(player));
        assertEquals(300, maximum); assertEquals(300, remaining); assertNull(marker);
        // inactive fast path: nothing is read for players without a share
        reset(player); when(player.getUniqueId()).thenReturn(UUID.randomUUID()); changed();
        verify(player, never()).getInventory(); verify(player, never()).getMaximumAir();
    }
    @Test void closeReleasesEveryoneAndStopsFurtherChanges() {
        equip("helm", HEAD, helmet(300)); remaining = 590; listener.close();
        assertEquals(300, maximum); assertEquals(300, remaining); assertNull(marker);
        changed(); assertEquals(300, maximum);
    }
    @Test void handlersDeclareTheIntendedPriorities() throws Exception {
        var air = AirSupplyListener.class.getMethod("onAirChange", EntityAirChangeEvent.class).getAnnotation(org.bukkit.event.EventHandler.class);
        assertEquals(org.bukkit.event.EventPriority.HIGHEST, air.priority()); assertTrue(air.ignoreCancelled());
        assertEquals(org.bukkit.event.EventPriority.MONITOR, AirSupplyListener.class.getMethod("onEquipmentChanged", EntityEquipmentChangedEvent.class)
            .getAnnotation(org.bukkit.event.EventHandler.class).priority());
    }

    // --- configuration ---
    @Test void strictConfiguration() {
        for (Object value : List.of(0, -5, 30_001, 12.5, Double.NaN, "300", true)) assertThrows(IllegalArgumentException.class, () -> parse(yaml(value)), String.valueOf(value));
        assertThrows(IllegalArgumentException.class, () -> parse(yaml(null)), "ticks is required");
        for (String key : List.of("typo", "uses.max2", "conditions.typo", "mode")) { var y = yaml(10); y.set(key, 1); assertThrows(IllegalArgumentException.class, () -> parse(y), key); }
        var slot = yaml(10); slot.set("slot", "tail"); assertThrows(IllegalArgumentException.class, () -> parse(slot));
        var uses = yaml(10); uses.set("uses.max", 3); assertThrows(IllegalArgumentException.class, () -> parse(uses));
        assertEquals(300, parse(yaml(300)).ticks()); assertEquals(30_000, parse(yaml(30_000.0)).ticks()); assertEquals("armor_head", parse(yaml(1)).slot());
        var defaults = new YamlConfiguration(); defaults.set("ticks", 5); assertEquals("armor_head", parse(defaults).slot());
    }
    @Test void shippedTaucherhelmExample() throws Exception {
        try (var stream = getClass().getClassLoader().getResourceAsStream("examples/AIR_SUPPLY_CONFIG_EXAMPLE.yml")) {
            assertNotNull(stream);
            var item = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8)).getConfigurationSection("taucherhelm");
            var m = AirSupplyMechanic.fromSection(item.getConfigurationSection("Mechanics.air_supply"));
            assertEquals(300, m.ticks()); assertEquals("armor_head", m.slot());
            assertNull(item.getConfigurationSection("Mechanics").getConfigurationSection("hunger_efficiency"));
        }
    }
}
