package zone.vao.nexoAddon.items.biomes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.biomes.BiomeLocatorListener.Start;
import zone.vao.nexoAddon.items.biomes.BiomeLocatorMechanic.Mode;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;

/** Flow of a search/scan: time slices, billing only for a displayed result, cooldown and cancelling. */
class BiomeLocatorListenerTest {
    private Player player;
    private PlayerInventory inventory;
    private World world;
    private ItemStack held, used;
    private BiomeLocatorListener listener;
    private FakeAccess access;
    private final Map<NamespacedKey, Object> originalData = new HashMap<>(), usedData = new HashMap<>();
    private BiomeScan.Sampler world2d = (x, z) -> "minecraft:plains";

    private record Message(String key, List<Object> args) {}
    private record Gui(BiomeGui.Kind kind, List<BiomeGui.Entry> entries) {}

    private class FakeAccess implements BiomeLocatorListener.Access {
        final Deque<Runnable> tasks = new ArrayDeque<>();
        final List<Message> messages = new ArrayList<>();
        final List<Gui> guis = new ArrayList<>();
        final List<int[]> compass = new ArrayList<>();
        boolean display = true, guiOpens = true;
        long now = 1000, nano;
        int samplesInTask, maxSamplesInTask;
        public void playerLater(Player p, Runnable action, Runnable retired) { tasks.add(action); }
        public BiomeScan.Sampler sampler(World w, int y) {
            return (x, z) -> { samplesInTask++; return world2d.biomeAt(x, z); };
        }
        public List<String> worldBiomes(World w) { return List.of("minecraft:plains", "minecraft:desert"); }
        public boolean message(Player p, String key, Object... args) {
            messages.add(new Message(key, Arrays.asList(args)));
            return display;
        }
        public boolean chat(Player p, String key, Object... args) { return message(p, key, args); }
        public long nanoTime() { return nano; }
        public long now() { return now; }
        public void compass(Player p, int x, int z) { compass.add(new int[] {x, z}); }
        public String biomeName(Player p, String key) { return key; }
        public String direction(Player p, double dx, double dz) { return dx > 0 ? "east" : "west"; }
        public String modeName(Player p, Mode mode) { return mode.name(); }
        public boolean openGui(Player p, BiomeGui.Kind kind, List<BiomeGui.Entry> entries) {
            guis.add(new Gui(kind, entries));
            return guiOpens;
        }
        void drain() {
            int guard = 0;
            while (!tasks.isEmpty()) {
                assertTrue(guard++ < 5_000, "search must complete");
                samplesInTask = 0;
                tasks.remove().run();
                maxSamplesInTask = Math.max(maxSamplesInTask, samplesInTask);
            }
        }
        long count(String key) { return messages.stream().filter(m -> m.key().equals(key)).count(); }
        Message first(String key) { return messages.stream().filter(m -> m.key().equals(key)).findFirst().orElseThrow(); }
    }

    @BeforeEach void setup() {
        originalData.clear();
        usedData.clear();
        access = new FakeAccess();
        listener = new BiomeLocatorListener(access);
        world = mock(World.class);
        when(world.getMinHeight()).thenReturn(-64);
        when(world.getMaxHeight()).thenReturn(320);
        when(world.getName()).thenReturn("farmwelt");
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenReturn(new Location(world, 0.5, 64.5, 0.5));
        inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        held = item(originalData);
        used = item(usedData);
        when(held.clone()).thenReturn(held, used);
        when(inventory.getItemInMainHand()).thenReturn(held);
    }

    private ItemStack item(Map<NamespacedKey, Object> values) {
        ItemStack item = mock(ItemStack.class);
        ItemMeta meta = mock(ItemMeta.class);
        PersistentDataContainer pdc = mock(PersistentDataContainer.class, call -> switch (call.getMethod().getName()) {
            case "getOrDefault" -> values.getOrDefault(call.getArgument(0), call.getArgument(2));
            case "set" -> { values.put(call.getArgument(0), call.getArgument(2)); yield null; }
            default -> RETURNS_DEFAULTS.answer(call);
        });
        when(meta.getPersistentDataContainer()).thenReturn(pdc);
        when(item.getType()).thenReturn(Material.COMPASS);
        when(item.getItemMeta()).thenReturn(meta);
        when(item.setItemMeta(meta)).thenReturn(true);
        return item;
    }

    private BiomeLocatorMechanic mechanic(boolean compass) {
        var section = new YamlConfiguration();
        section.set("uses.max", 3);
        section.set("uses.on_empty", "keep");
        section.set("worlds.allow", List.of("farmwelt"));
        section.set("radius", 200);
        section.set("step", 50);
        section.set("cooldown", 10);
        section.set("positions_per_tick", 3);
        section.set("compass", compass);
        return BiomeLocatorMechanic.fromSection(section, key -> true);
    }

    private Start search(String biome) { return listener.start(player, "locator", mechanic(true), Mode.SEARCH, biome); }
    private Start scan() { return listener.start(player, "locator", mechanic(false), Mode.SCAN, null); }

    @Test void foundBiomeIsShownWithDirectionAndDistanceThenChargedOnce() {
        world2d = (x, z) -> x == 100 && z == 0 ? "minecraft:desert" : "minecraft:plains";
        assertEquals(Start.STARTED, search("minecraft:desert"));
        verify(inventory, never()).setItemInMainHand(used);
        assertEquals(Start.BUSY, search("minecraft:desert"));
        access.drain();
        assertEquals(1, access.count("found"));
        assertEquals(List.of("minecraft:desert", "east", "100", "100 0"), access.first("found").args());
        assertEquals(2, mechanic(false).limits().getUses(used));
        verify(inventory, times(1)).setItemInMainHand(used);
        assertEquals(1, access.compass.size());
        assertEquals(100, access.compass.get(0)[0]);
        assertEquals(Start.COOLDOWN, search("minecraft:desert"));
    }

    @Test void workIsSlicedByPositionsPerTick() {
        world2d = (x, z) -> "minecraft:plains";
        search("minecraft:desert");
        access.drain();
        assertTrue(access.maxSamplesInTask <= 3, "at most positions_per_tick samples per task, saw " + access.maxSamplesInTask);
        assertTrue(access.count("not_found") == 1);
    }

    @Test void nothingFoundCostsNoUseButStillStartsTheCooldown() {
        assertEquals(Start.STARTED, search("minecraft:desert"));
        access.drain();
        assertEquals(1, access.count("not_found"));
        verify(inventory, never()).setItemInMainHand(used);
        assertEquals(Start.COOLDOWN, search("minecraft:desert"));
        access.now += 10_001;
        assertEquals(Start.STARTED, search("minecraft:desert"));
    }

    @Test void failedDisplayDoesNotChargeAndSetsNoCompass() {
        world2d = (x, z) -> x == 50 ? "minecraft:desert" : "minecraft:plains";
        access.display = false;
        search("minecraft:desert");
        access.drain();
        verify(inventory, never()).setItemInMainHand(used);
        assertTrue(access.compass.isEmpty());
    }

    @Test void scanShowsNearestPerBiomeSortedAndChargesOnlyWhenTheMenuOpens() {
        world2d = (x, z) -> x >= 100 ? "minecraft:desert" : "minecraft:plains";
        assertEquals(Start.STARTED, scan());
        access.drain();
        assertEquals(1, access.guis.size());
        assertEquals(BiomeGui.Kind.RESULTS, access.guis.get(0).kind());
        assertEquals(List.of("minecraft:plains", "minecraft:desert"),
            access.guis.get(0).entries().stream().map(BiomeGui.Entry::biome).toList());
        verify(inventory, times(1)).setItemInMainHand(used);
    }

    @Test void scanWithoutAMenuIsNotCharged() {
        access.guiOpens = false;
        scan();
        access.drain();
        verify(inventory, never()).setItemInMainHand(used);
    }

    @Test void scanOnlyKeepsAllowedBiomes() {
        var section = new YamlConfiguration();
        section.set("radius", 100);
        section.set("step", 50);
        section.set("biomes.deny", List.of("minecraft:desert"));
        world2d = (x, z) -> x > 0 ? "minecraft:desert" : "minecraft:plains";
        listener.start(player, "locator", BiomeLocatorMechanic.fromSection(section, key -> true), Mode.SCAN, null);
        access.drain();
        assertEquals(List.of("minecraft:plains"),
            access.guis.get(0).entries().stream().map(BiomeGui.Entry::biome).toList());
    }

    @Test void changingTheWorldAbortsTheSearchWithoutAResult() {
        world2d = (x, z) -> x == 100 && z == 0 ? "minecraft:desert" : "minecraft:plains";
        search("minecraft:desert");
        access.tasks.remove().run();
        listener.onWorldChange(new PlayerChangedWorldEvent(player, mock(World.class)));
        access.drain();
        assertEquals(0, access.count("found"));
        assertEquals(0, access.count("not_found"));
        verify(inventory, never()).setItemInMainHand(used);
    }

    @Test void heldItemChangeBetweenSlicesCancelsAndSaysSo() {
        search("minecraft:desert");
        access.tasks.remove().run();
        when(inventory.getItemInMainHand()).thenReturn(mock(ItemStack.class));
        access.drain();
        assertEquals(1, access.count("cancelled"));
        assertEquals(0, access.count("not_found"));
    }

    @Test void aSearchAbortedByLimitsLeavesNothingActive() {
        var section = new YamlConfiguration();
        section.set("worlds.allow", List.of("elsewhere"));
        var mechanic = BiomeLocatorMechanic.fromSection(section, key -> true);
        assertEquals(Start.DENIED, listener.start(player, "locator", mechanic, Mode.SCAN, null));
        assertFalse(access.tasks.size() > 0);
    }
}
