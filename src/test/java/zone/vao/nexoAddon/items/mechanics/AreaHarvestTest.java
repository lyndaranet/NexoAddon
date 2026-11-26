package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.utils.config.BlockLoaders;

class AreaHarvestTest {
    private static final Object REGISTRIES = IncomingDamageListenerTest.EFFECT;
    private World world;
    private Player player;
    private PlayerInventory inventory;
    private ItemStack tool, loot;
    private AreaHarvestMechanic mechanic;
    private AreaHarvestListener listener;
    private final Map<String, Block> blocks = new HashMap<>();
    private final Set<Block> denied = new HashSet<>(), cancelled = new HashSet<>();
    private final List<HarvestContext> completed = new ArrayList<>();
    private final Map<NamespacedKey, Object> persisted = new HashMap<>();
    private Consumer<Event> callback = event -> {};
    private int durability, breakAfter = Integer.MAX_VALUE, rolls, attempts;
    private boolean loaded = true, vanilla = true;
    private long now = 1000;

    @BeforeEach void setup() {
        world = mock(World.class); when(world.getName()).thenReturn("farm");
        player = mock(Player.class); when(player.getWorld()).thenReturn(world); when(player.isOnline()).thenReturn(true);
        inventory = mock(PlayerInventory.class); when(player.getInventory()).thenReturn(inventory);
        tool = mock(ItemStack.class); when(tool.getType()).thenReturn(Material.DIAMOND_HOE); when(tool.getAmount()).thenAnswer(c -> durability < breakAfter ? 1 : 0);
        when(tool.clone()).thenReturn(tool); when(inventory.getItemInMainHand()).thenReturn(tool); when(inventory.getItem(EquipmentSlot.HAND)).thenReturn(tool);
        doAnswer(c -> { durability++; return null; }).when(tool).damage(1, player);
        loot = mock(ItemStack.class); when(loot.getType()).thenReturn(Material.WHEAT); when(loot.getAmount()).thenReturn(1); when(loot.clone()).thenReturn(loot);
        when(inventory.addItem(any(ItemStack[].class))).thenReturn(new HashMap<>());
        PersistentDataContainer pdc = mock(PersistentDataContainer.class, c -> switch (c.getMethod().getName()) {
            case "get" -> persisted.get(c.getArgument(0));
            case "set" -> { persisted.put(c.getArgument(0), c.getArgument(2)); yield null; }
            case "remove" -> { persisted.remove(c.getArgument(0)); yield null; }
            default -> RETURNS_DEFAULTS.answer(c);
        });
        when(player.getPersistentDataContainer()).thenReturn(pdc);
        mechanic = config(1, 9, 3);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) crop(x, z, Material.WHEAT, 7, 7);
        when(world.getBlockAt(anyInt(), eq(70), anyInt())).thenAnswer(c -> blocks.get(c.getArgument(0) + ":" + c.getArgument(2)));
        listener = new AreaHarvestListener(new AreaHarvestListener.Access() {
            public String itemId(ItemStack item) { return item == tool ? "sickle" : null; }
            public AreaHarvestMechanic mechanic(String id) { return mechanic; }
            public Set<String> memberships(String id) { return Set.of(); }
            public Object identity(ItemStack item) { return item; }
            public boolean owns(World w, int x, int z) { return loaded && x >= 0; }
            public boolean vanilla(Block b) { return vanilla; }
            public boolean mayBreak(Player p, Block b) { return !denied.contains(b); }
            public Telekinesis telekinesis(ItemStack tool) { return telekinesis; }
            public void event(Event event) {
                if (event instanceof HarvestContext.BreakAttempt attempt) { attempts++; if (cancelled.contains(attempt.getBlock())) attempt.setCancelled(true); }
                if (event instanceof AreaHarvestEvent harvest) completed.add(harvest.context());
                callback.accept(event);
            }
            public long now() { return now; }
        });
    }
    private Telekinesis telekinesis;
    private AreaHarvestMechanic config(int radius, int max, int cooldown) {
        return new AreaHarvestMechanic("mainhand", radius, max, AreaHarvestMechanic.DEFAULT_CROPS, true, cooldown, MechanicLimits.NONE, List.of());
    }
    private Block crop(int x, int z, Material material, int age, int max) {
        Block block = mock(Block.class); Material[] current = {material};
        when(block.getType()).thenAnswer(c -> current[0]); when(block.getWorld()).thenReturn(world);
        when(block.getX()).thenReturn(x); when(block.getY()).thenReturn(70); when(block.getZ()).thenReturn(z);
        when(block.getLocation()).thenReturn(new Location(world, x, 70, z));
        Ageable data = mock(Ageable.class); when(data.getAge()).thenReturn(age); when(data.getMaximumAge()).thenReturn(max);
        when(block.getBlockData()).thenReturn(data);
        BlockState state = mock(BlockState.class); when(state.getType()).thenReturn(material); when(state.getBlockData()).thenReturn(data); when(state.getBlock()).thenReturn(block);
        when(block.getState()).thenReturn(state);
        when(block.getDrops(tool, player)).thenAnswer(c -> { rolls++; return List.of(loot); });
        doAnswer(c -> { current[0] = c.getArgument(0); return null; }).when(block).setType(any(Material.class), eq(false));
        blocks.put(x + ":" + z, block); return block;
    }
    private PlayerInteractEvent click() {
        var event = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, tool, blocks.get("0:0"), BlockFace.UP, EquipmentSlot.HAND);
        listener.onInteract(event); return event;
    }

    @Test void defaultPlaneAndHardBounds() {
        var yaml = new YamlConfiguration();
        var parsed = AreaHarvestMechanic.fromSection(yaml, m -> mock(Ageable.class));
        assertEquals(9, parsed.offsets().size()); assertEquals(1, parsed.radius());
        var max = config(4, 81, 0); assertEquals(81, max.offsets().size());
        assertTrue(max.offsets().stream().allMatch(p -> Math.abs(p[0]) <= 4 && Math.abs(p[1]) <= 4));
        for (Object bad : List.of(-1, 5, Integer.MAX_VALUE, 1.5, "2")) {
            yaml.set("radius", bad); assertThrows(IllegalArgumentException.class, () -> AreaHarvestMechanic.fromSection(yaml, m -> mock(Ageable.class)));
        }
    }
    @Test void allFourCropsRequireExactMaximumAge() {
        for (Material material : AreaHarvestMechanic.DEFAULT_CROPS) {
            int max = material == Material.BEETROOTS ? 3 : 7;
            Ageable data = mock(Ageable.class); when(data.getMaximumAge()).thenReturn(max);
            for (int age = 0; age <= max; age++) { when(data.getAge()).thenReturn(age); assertEquals(age == max, mechanic.mature(material, data)); }
        }
        assertFalse(mechanic.mature(Material.STONE, mock(Ageable.class)));
        assertFalse(mechanic.mature(Material.WHEAT, mock(BlockData.class)));
    }
    @Test void mixedProtectionImmaturityCancellationAndUnloadedPositions() {
        denied.add(blocks.get("0:1")); cancelled.add(blocks.get("1:0")); crop(1, 1, Material.BEETROOTS, 2, 3);
        click(); assertEquals(3, completed.size()); assertEquals(3, rolls); assertEquals(3, durability);
        assertEquals(Material.WHEAT, blocks.get("0:1").getType()); assertEquals(Material.WHEAT, blocks.get("1:0").getType());
        verify(world, never()).getBlockAt(eq(-1), anyInt(), anyInt());
    }
    @Test void successfulLimitCountsHarvestsNotAttempts() {
        mechanic = config(1, 2, 0); denied.add(blocks.get("0:0")); click();
        assertEquals(2, completed.size()); assertEquals(2, rolls); assertEquals(2, durability);
    }
    @Test void noSuccessNoCostsOrCooldown() {
        cancelled.addAll(blocks.values()); click(); assertTrue(completed.isEmpty()); assertEquals(0, rolls); assertEquals(0, durability); assertTrue(persisted.isEmpty());
        cancelled.clear(); click(); assertEquals(6, completed.size()); assertFalse(persisted.isEmpty());
    }
    @Test void allUnloadedOrCustomAreSkipped() {
        loaded = false; click(); assertEquals(0, attempts); loaded = true; vanilla = false; click(); assertEquals(0, attempts);
    }
    @Test void fullInventoryTelekinesisKeepsOverflowAndRollsOnce() {
        mechanic = config(0, 1, 0); telekinesis = new Telekinesis(true, List.of(), List.of(), null);
        var overflow = new HashMap<Integer, ItemStack>(); overflow.put(0, loot);
        when(inventory.addItem(any(ItemStack[].class))).thenReturn(overflow);
        click(); assertEquals(1, rolls); verify(inventory, times(1)).addItem(any(ItemStack[].class));
        verify(world, times(1)).dropItemNaturally(any(Location.class), same(loot));
    }
    @Test void noTelekinesisDropsOnlyIntoWorld() {
        mechanic = config(0, 1, 0); click(); assertEquals(1, rolls);
        verify(inventory, never()).addItem(any(ItemStack[].class)); verify(world).dropItemNaturally(any(Location.class), same(loot));
    }
    @Test void suppressDropsHonorsEventWithoutReroll() {
        callback = e -> { if (e instanceof HarvestContext.BreakAttempt a) a.setDropItems(false); };
        click(); assertEquals(6, completed.size()); assertEquals(0, rolls); verify(world, never()).dropItemNaturally(any(), any());
    }
    @Test void nativeToolBreakStopsImmediately() {
        breakAfter = 1; click(); assertEquals(1, rolls); assertEquals(1, durability); assertEquals(1, completed.size());
    }
    @Test void recursiveInteractionsAndRedispatchedEventsDoNotDoubleCount() {
        callback = e -> { if (e instanceof AreaHarvestEvent) click(); };
        var event = click(); listener.onInteract(event);
        assertEquals(6, completed.size()); assertEquals(6, rolls);
    }
    @Test void cancelledInteractionAndOffhandNeverActivate() {
        var event = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, tool, blocks.get("0:0"), BlockFace.UP, EquipmentSlot.HAND);
        event.setCancelled(true); listener.onInteract(event);
        listener.onInteract(new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, tool, blocks.get("0:0"), BlockFace.UP, EquipmentSlot.OFF_HAND));
        assertEquals(0, attempts);
    }
    @Test void changedToolOrCropDuringEventDoesNotHarvest() {
        callback = e -> { if (e instanceof HarvestContext.BreakAttempt a) a.getBlock().setType(Material.AIR, false); };
        click(); assertEquals(0, rolls); assertTrue(completed.isEmpty()); assertEquals(0, durability);
    }
    @Test void protectionRevokedDuringEventDoesNotHarvest() {
        callback = e -> { if (e instanceof HarvestContext.BreakAttempt a) denied.add(a.getBlock()); };
        click(); assertEquals(0, rolls); assertEquals(0, durability);
    }
    @Test void ownershipIsExplicitAndConflictFailsClosed() {
        var yaml = new YamlConfiguration(); yaml.createSection("Mechanics.area_harvest");
        assertDoesNotThrow(() -> BlockLoaders.validateAreaHarvestOwnership(yaml));
        yaml.createSection("Mechanics.harvesting");
        assertThrows(IllegalArgumentException.class, () -> BlockLoaders.validateAreaHarvestOwnership(yaml));
    }
    @Test void configuredListNeverFallsBackAfterTypoOrEmptyList() {
        var yaml = new YamlConfiguration();
        for (Object invalid : List.of(List.of(), List.of("WHAT"), "WHEAT", List.of("STONE"))) {
            yaml.set("crops", invalid);
            assertThrows(IllegalArgumentException.class, () -> AreaHarvestMechanic.fromSection(yaml, m -> mock(BlockData.class)));
        }
    }

    @Test void worldAndSetPrerequisitesUseSharedEquipmentChecks() {
        var yaml = new YamlConfiguration(); yaml.set("worlds.deny", List.of("farm"));
        mechanic = AreaHarvestMechanic.fromSection(yaml, m -> mock(Ageable.class)); click(); assertEquals(0, attempts);
        yaml.set("worlds", null); yaml.set("conditions.sets", List.of(Map.of("set", "farmer", "min_parts", 1)));
        mechanic = AreaHarvestMechanic.fromSection(yaml, m -> mock(Ageable.class)); click(); assertEquals(0, attempts);
    }

    @Test void invalidCostsSlotsAndConditionsFailClosed() {
        for (var entry : Map.<String, Object>of("uses.max", 0, "uses.on_empty", "typo", "worlds.allow", "farm",
            "slot", "offhand", "conditions.other", true, "max_blocks", 10, "consume_durability", "true").entrySet()) {
            var yaml = new YamlConfiguration(); yaml.set(entry.getKey(), entry.getValue());
            assertThrows(IllegalArgumentException.class, () -> AreaHarvestMechanic.fromSection(yaml, m -> mock(Ageable.class)), entry.getKey());
        }
    }

    @Test void toolReplacementDuringBreakAttemptStopsWithoutDebiting() {
        callback = e -> { if (e instanceof HarvestContext.BreakAttempt) when(inventory.getItemInMainHand()).thenReturn(mock(ItemStack.class)); };
        click(); assertEquals(0, rolls); assertEquals(0, durability);
    }

    @Test void failedRemovalNeverProducesReceiptLootOrCost() {
        mechanic = config(0, 1, 3);
        doNothing().when(blocks.get("0:0")).setType(Material.AIR, false);
        click(); assertEquals(1, rolls); assertTrue(completed.isEmpty()); assertEquals(0, durability); assertTrue(persisted.isEmpty());
        verify(world, never()).dropItemNaturally(any(), any());
    }
}
