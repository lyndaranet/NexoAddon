package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.BlockLocatorListener.Start;
import zone.vao.nexoAddon.items.mechanics.BlockLocatorScan.Position;

class BlockLocatorListenerTest {
    private Player player;
    private PlayerInventory inventory;
    private World world;
    private ItemStack held, used;
    private BlockLocatorListener listener;
    private FakeAccess access;
    private final Map<NamespacedKey, Object> originalData = new HashMap<>(), usedData = new HashMap<>();
    private final Set<Position> targets = new HashSet<>();

    private record Task(boolean block, Runnable action, Runnable retired) {}
    private record Message(String key, List<Object> args) {}
    private class FakeAccess implements BlockLocatorListener.Access {
        final Deque<Task> tasks = new ArrayDeque<>();
        final List<Message> messages = new ArrayList<>();
        boolean blockThread, display = true;
        int reads, maxReads;
        long now = 1000;
        public void playerLater(Player p, Runnable action, Runnable retired) {
            tasks.add(new Task(false, action, retired));
        }
        public void blockLater(Location location, Runnable action) {
            assertFalse(blockThread, "chunk task must be dispatched by the player coordinator");
            tasks.add(new Task(true, action, null));
        }
        public boolean matches(BlockLocatorMechanic mechanic, Block block) {
            assertTrue(blockThread, "block matching must run on the owning region");
            return targets.contains(new Position(block.getX(), block.getY(), block.getZ()));
        }
        public boolean message(Player p, String key, Object... args) {
            assertFalse(blockThread, "display/inventory operations belong to the entity scheduler");
            messages.add(new Message(key, Arrays.asList(args)));
            return display;
        }
        public long now() { return now; }
        void next() {
            Task task = tasks.remove();
            blockThread = task.block();
            reads = 0;
            task.action().run();
            maxReads = Math.max(reads, maxReads);
            blockThread = false;
        }
        void drain() {
            int count = 0;
            while (!tasks.isEmpty()) {
                assertTrue(count++ < 500, "scan must complete");
                next();
            }
        }
        /** Ergebnisnachrichten ohne die reinen Statushinweise (Suche läuft / abgebrochen). */
        List<Message> results() {
            return messages.stream().filter(m -> !m.key().equals("searching") && !m.key().equals("cancelled")).toList();
        }
        long count(String key) { return messages.stream().filter(m -> m.key().equals(key)).count(); }
    }

    @BeforeEach void setup() {
        originalData.clear();
        usedData.clear();
        targets.clear();
        access = new FakeAccess();
        listener = new BlockLocatorListener(access);
        world = mock(World.class);
        when(world.getName()).thenReturn("farmwelt");
        when(world.getMinHeight()).thenReturn(-64);
        when(world.getMaxHeight()).thenReturn(320);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenAnswer(call -> {
            assertTrue(access.blockThread, "world read outside owning region");
            access.reads++;
            Block block = mock(Block.class);
            when(block.getX()).thenReturn(call.getArgument(0));
            when(block.getY()).thenReturn(call.getArgument(1));
            when(block.getZ()).thenReturn(call.getArgument(2));
            return block;
        });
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
        doAnswer(call -> {
            assertFalse(access.blockThread, "inventory write outside entity scheduler");
            return null;
        }).when(inventory).setItemInMainHand(any());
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

    private MechanicLimits limits() {
        var section = new YamlConfiguration();
        section.set("uses.max", 3);
        section.set("uses.on_empty", "keep");
        section.set("worlds.allow", List.of("farmwelt"));
        return MechanicLimits.fromSection(section);
    }
    private BlockLocatorMechanic mechanic(MechanicLimits limits) {
        return new BlockLocatorMechanic(2, 0, 3, 10, Set.of(Material.AMETHYST_BLOCK), Set.of(), limits);
    }
    private Start start() { return listener.start(player, "locator", mechanic(limits())); }
    private void assertNoCharge() { verify(inventory, never()).setItemInMainHand(used); }

    @Test void confirmedFoundIsShownWithDirectionDistanceAndHeightThenChargedOnce() {
        targets.add(new Position(1, 64, 0));
        assertEquals(Start.STARTED, start());
        assertNoCharge();
        assertEquals(Start.BUSY, start());
        access.drain();
        assertEquals(1, access.count("found"));
        assertEquals(List.of("east", "1.0", "+0.0"), access.results().getFirst().args().subList(0, 3));
        assertEquals(2, limits().getUses(used));
        assertEquals(3, limits().getUses(held));
        verify(inventory, times(1)).setItemInMainHand(used);
        assertTrue(access.maxReads <= 3);
        assertEquals(Start.COOLDOWN, start());
    }

    @Test void exhaustedScanReportsNoHitAndStillHasStartCooldownWithoutCharging() {
        assertEquals(Start.STARTED, start());
        access.drain();
        assertEquals(1, access.count("not_found"));
        assertEquals(0, access.count("found"));
        assertNoCharge();
        assertEquals(Start.COOLDOWN, start());
        access.now += 10001;
        assertEquals(Start.STARTED, start());
    }

    @Test void unloadedChunksAreNeverScheduledOrRead() {
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(false);
        assertEquals(Start.STARTED, start());
        access.drain();
        verify(world, never()).getBlockAt(anyInt(), anyInt(), anyInt());
        verify(world, never()).getChunkAt(anyInt(), anyInt());
        assertEquals(1, access.count("not_found"));
        assertNoCharge();
    }

    @Test void chunkUnloadBetweenDispatchAndExecutionPreventsWorldRead() {
        start();
        access.next(); // entity dispatches owning-chunk work
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(false);
        access.drain();
        verify(world, never()).getBlockAt(anyInt(), anyInt(), anyInt());
        assertEquals(1, access.count("not_found"));
        assertNoCharge();
    }

    @Test void vanishedTargetIsRecheckedBeforeDisplayAndDoesNotCharge() {
        targets.add(new Position(1, 64, 0));
        start();
        // Wait until the final verification has been scheduled (a second read of the selected coordinate).
        while (true) {
            long readCount = mockingDetails(world).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals("getBlockAt")
                    && Arrays.equals(i.getArguments(), new Object[]{1, 64, 0})).count();
            if (readCount == 1 && access.tasks.size() == 1 && access.tasks.peek().block()) break;
            access.next();
        }
        targets.clear();
        access.drain();
        assertEquals(0, access.count("found"));
        assertEquals(1, access.count("changed"));
        assertNoCharge();
    }

    @Test void failedResultDisplayDoesNotCharge() {
        targets.add(new Position(1, 64, 0));
        access.display = false;
        start();
        access.drain();
        assertEquals(1, access.count("found"));
        assertNoCharge();
        assertEquals(3, limits().getUses(held));
    }

    @Test void logoutWorldChangeSlotAndSameIdItemReplacementAbortBeforeWorldWork() {
        for (String condition : List.of("logout", "world", "slot", "item")) {
            setup();
            start();
            switch (condition) {
                case "logout" -> when(player.isOnline()).thenReturn(false);
                case "world" -> when(player.getWorld()).thenReturn(mock(World.class));
                case "slot" -> when(inventory.getHeldItemSlot()).thenReturn(1);
                case "item" -> {
                    ItemStack replacement = item(new HashMap<>());
                    when(inventory.getItemInMainHand()).thenReturn(replacement);
                }
            }
            access.drain();
            verify(world, never()).getBlockAt(anyInt(), anyInt(), anyInt());
            assertTrue(access.results().isEmpty(), condition);
            assertNoCharge();
        }
    }

    @Test void lifecycleEventsInvalidateEvenQueuedRegionWorkAndKeepCooldown() {
        for (String event : List.of("quit", "world", "held", "swap", "drop", "click", "drag")) {
            setup();
            start();
            access.next(); // a region callback is already queued
            switch (event) {
                case "quit" -> {
                    var e = mock(PlayerQuitEvent.class); when(e.getPlayer()).thenReturn(player); listener.onQuit(e);
                }
                case "world" -> {
                    var e = mock(PlayerChangedWorldEvent.class); when(e.getPlayer()).thenReturn(player); listener.onWorldChange(e);
                }
                case "held" -> {
                    var e = mock(PlayerItemHeldEvent.class); when(e.getPlayer()).thenReturn(player); listener.onHeld(e);
                }
                case "swap" -> {
                    var e = mock(PlayerSwapHandItemsEvent.class); when(e.getPlayer()).thenReturn(player); listener.onSwap(e);
                }
                case "drop" -> {
                    var e = mock(PlayerDropItemEvent.class); when(e.getPlayer()).thenReturn(player); listener.onDrop(e);
                }
                case "click" -> {
                    var e = mock(InventoryClickEvent.class); when(e.getWhoClicked()).thenReturn(player); listener.onInventoryClick(e);
                }
                case "drag" -> {
                    var e = mock(InventoryDragEvent.class); when(e.getWhoClicked()).thenReturn(player); listener.onInventoryDrag(e);
                }
            }
            access.drain();
            verify(world, never()).getBlockAt(anyInt(), anyInt(), anyInt());
            assertNoCharge();
            assertEquals(Start.COOLDOWN, start(), event);
        }
    }

    @Test void retiredEntityCallbackReleasesSearchWithoutDisplayOrBilling() {
        start();
        access.tasks.remove().retired().run();
        access.now += 10001;
        assertEquals(Start.STARTED, start());
        assertTrue(access.results().isEmpty());
        assertNoCharge();
    }

    @Test void programmaticSameSlotReplacementCannotSwitchBackToResumeTheOldSearch() {
        start();
        access.next();
        var event = mock(PlayerInventorySlotChangeEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getSlot()).thenReturn(0);
        when(event.getNewItemStack()).thenReturn(mock(ItemStack.class));
        listener.onSlotChange(event);
        // Inventory now returns the original item again; the slot-change event must still have invalidated the scan.
        access.drain();
        assertTrue(access.results().isEmpty());
        assertNoCharge();
        verify(world, never()).getBlockAt(anyInt(), anyInt(), anyInt());
    }

    @Test void forbiddenWorldMissingRequirementAndEmptyUsesDoNotStartCooldown() {
        var denied = mock(MechanicLimits.class);
        when(denied.isAllowedFor(player)).thenReturn(false);
        assertEquals(Start.DENIED, listener.start(player, "locator", mechanic(denied)));
        when(world.getName()).thenReturn("plots");
        assertEquals(Start.DENIED, start());
        when(world.getName()).thenReturn("farmwelt");
        originalData.put(new NamespacedKey("nexoaddon", "limits_uses"), 0);
        assertEquals(Start.EMPTY, start());
        originalData.clear();
        assertEquals(Start.STARTED, start());
    }
}
