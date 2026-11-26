package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.nullable;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockCanBuildEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.utils.config.BlockLoaders;

class AutoReplantTest {
    private static final Object REGISTRIES = IncomingDamageListenerTest.EFFECT;
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<Integer, ItemStack> storage = new HashMap<>();
    private final List<Runnable> later = new ArrayList<>();
    private final List<ItemStack> delivered = new ArrayList<>();
    private Player player;
    private World world;
    private Block target, soil;
    private BlockState original;
    private BlockData current, air, mature;
    private Material soilType;
    private ItemStack tool;
    private AutoReplantMechanic mechanic;
    private AutoReplantListener listener;
    private SingleHarvestListener single;
    private Consumer<Event> callback = event -> {};
    private int placements, completions;
    private boolean permit = true, owns = true, duplicate;

    @BeforeEach void setup() {
        world = mock(World.class); when(world.getUID()).thenReturn(UUID.randomUUID()); when(world.getName()).thenReturn("farm"); when(world.getMinHeight()).thenReturn(-64);
        player = mock(Player.class); when(player.isOnline()).thenReturn(true); when(player.getWorld()).thenReturn(world); when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        PlayerInventory inventory = mock(PlayerInventory.class); when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItemInMainHand()).thenAnswer(c -> storage.get(0));
        when(inventory.getItem(anyInt())).thenAnswer(c -> storage.get(c.getArgument(0)));
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(c -> c.getArgument(0) == EquipmentSlot.HAND ? storage.get(0) : null);
        doAnswer(c -> { storage.put(c.getArgument(0), c.getArgument(1)); return null; }).when(inventory).setItem(anyInt(), nullable(ItemStack.class));
        tool = stack(Material.IRON_HOE, 1, "sickle", true); storage.put(0, tool);
        target = mock(Block.class); soil = mock(Block.class); soilType = Material.FARMLAND;
        when(target.getWorld()).thenReturn(world); when(soil.getWorld()).thenReturn(world); when(target.getY()).thenReturn(70);
        when(target.getRelative(BlockFace.DOWN)).thenReturn(soil); when(soil.getType()).thenAnswer(c -> soilType);
        air = mock(BlockData.class); when(air.getMaterial()).thenReturn(Material.AIR);
        mature = age(7, true); current = air;
        when(target.getType()).thenAnswer(c -> current.getMaterial()); when(target.getBlockData()).thenAnswer(c -> current);
        when(target.getState()).thenAnswer(c -> snapshot(current));
        doAnswer(c -> { current = c.getArgument(0); return null; }).when(target).setBlockData(any(BlockData.class), eq(false));
        original = snapshot(mature);
        mechanic = parsed(new YamlConfiguration());
        listener = new AutoReplantListener(new AutoReplantListener.Access() {
            public String itemId(ItemStack stack) { return ids.get(stack); }
            public AutoReplantMechanic mechanic(String id) { return mechanic; }
            public Set<String> memberships(String id) { return Set.of(); }
            public boolean owns(Block b) { return owns; }
            public boolean vanilla(Block b) { return true; }
            public boolean mayPlant(Player p, Block b) { return permit; }
            public void event(Event event) { if (event instanceof BlockPlaceEvent) placements++; callback.accept(event); }
        });
        single = new SingleHarvestListener(new SingleHarvestListener.Access() {
            public String itemId(ItemStack stack) { return ids.get(stack); }
            public AutoReplantMechanic mechanic(String id) { return mechanic; }
            public Set<String> memberships(String id) { return Set.of(); }
            public boolean owns(Block b) { return owns; }
            public boolean vanilla(Block b) { return true; }
            public void later(Player p, Runnable task) { later.add(task); }
            public void event(Event event) { dispatch((AreaHarvestEvent) event); }
        });
    }
    @AfterEach void close() { single.close(); }
    private BlockData age(int initial, boolean clone) {
        Ageable data = mock(Ageable.class); int[] value = {initial};
        when(data.getMaterial()).thenReturn(Material.WHEAT); when(data.getMaximumAge()).thenReturn(7); when(data.getAge()).thenAnswer(c -> value[0]);
        doAnswer(c -> { value[0] = c.getArgument(0); return null; }).when(data).setAge(anyInt());
        when(data.clone()).thenAnswer(c -> clone ? age(value[0], false) : data); return data;
    }
    private BlockState snapshot(BlockData data) {
        Material material = data.getMaterial();
        BlockState snapshot = mock(BlockState.class); when(snapshot.getBlock()).thenReturn(target);
        when(snapshot.getBlockData()).thenReturn(data); when(snapshot.getType()).thenReturn(material); return snapshot;
    }
    private ItemStack stack(Material material, int amount, String id, boolean meta) {
        ItemStack stack = mock(ItemStack.class); int[] count = {amount}; ids.put(stack, id);
        when(stack.getType()).thenReturn(material); when(stack.getAmount()).thenAnswer(c -> count[0]); when(stack.hasItemMeta()).thenReturn(meta);
        doAnswer(c -> { count[0] = c.getArgument(0); return null; }).when(stack).setAmount(anyInt());
        when(stack.clone()).thenAnswer(c -> stack(material, count[0], id, meta));
        when(stack.isSimilar(any(ItemStack.class))).thenAnswer(c -> {
            ItemStack other = c.getArgument(0); return other.getType() == material && Objects.equals(ids.get(other), id) && other.hasItemMeta() == meta;
        });
        return stack;
    }
    private AutoReplantMechanic parsed(YamlConfiguration yaml) { return AutoReplantMechanic.fromSection(yaml, Set.of("magic_seed", "WHEAT_SEEDS")::contains, m -> !Set.of(Material.AIR, Material.STONE).contains(m)); }
    private void inventoryFallback() { var yaml = new YamlConfiguration(); yaml.set("inventory_fallback", true); mechanic = parsed(yaml); }
    private void customSeed() { var yaml = new YamlConfiguration(); yaml.set("crops.WHEAT", "nexo:magic_seed"); yaml.set("inventory_fallback", true); mechanic = parsed(yaml); }
    private HarvestContext harvest(ItemStack... drops) {
        var context = new HarvestContext(player, original, tool, List.of(drops));
        context.finish(this::dispatch, delivered::addAll); return context;
    }
    private void dispatch(AreaHarvestEvent event) { completions++; listener.onHarvest(event); if (duplicate) listener.onHarvest(event); }
    private int amount(List<ItemStack> stacks) { return stacks.stream().mapToInt(ItemStack::getAmount).sum(); }
    private Item entity(ItemStack stack) {
        Item entity = mock(Item.class); ItemStack[] current = {stack}; when(entity.getItemStack()).thenAnswer(c -> current[0]);
        doAnswer(c -> { current[0] = c.getArgument(0); return null; }).when(entity).setItemStack(any(ItemStack.class)); return entity;
    }

    @Test void defaultsAndExplicitTypedMapping() {
        assertEquals(4, mechanic.seeds().size()); assertFalse(mechanic.inventoryFallback());
        var y = new YamlConfiguration(); y.set("crops.minecraft:WHEAT", "nexo:WHEAT_SEEDS");
        var custom = parsed(y); assertEquals("WHEAT_SEEDS", custom.seeds().get(Material.WHEAT).nexoId());
        y.set("crops.minecraft:WHEAT", "minecraft:WHEAT_SEEDS"); assertEquals(Material.WHEAT_SEEDS, parsed(y).seeds().get(Material.WHEAT).material());
    }

    @Test void shippedCombinedExampleParsesAllFourCropMappings() {
        var resource = getClass().getClassLoader().getResourceAsStream("examples/AUTO_REPLANT_CONFIG_EXAMPLE.yml");
        assertNotNull(resource);
        var yaml = YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(resource, java.nio.charset.StandardCharsets.UTF_8));
        var item = yaml.getConfigurationSection("erntesichel_mit_nachpflanzen");
        assertNotNull(item);
        var replant = parsed((YamlConfiguration) copy(item.getConfigurationSection("Mechanics.auto_replant")));
        assertEquals(AutoReplantMechanic.DEFAULT_SEEDS, replant.seeds()); assertTrue(replant.inventoryFallback());
        assertDoesNotThrow(() -> BlockLoaders.validateAutoReplantOwnership(item));
        assertDoesNotThrow(() -> BlockLoaders.validateAreaHarvestOwnership(item));
    }
    private YamlConfiguration copy(org.bukkit.configuration.ConfigurationSection section) {
        var y = new YamlConfiguration(); section.getValues(true).forEach((key, value) -> { if (!(value instanceof org.bukkit.configuration.ConfigurationSection)) y.set(key, value); }); return y;
    }
    @Test void invalidConfigAndNexoOwnershipFailClosed() {
        for (var pair : Map.<String,Object>of("crops", List.of(), "crops.FIRE", "WHEAT_SEEDS", "crops.nexo:crop", "WHEAT_SEEDS",
            "crops.WHEAT", "magic_seed", "inventory_fallback", "yes", "uses.max", 2, "slot", "offhand", "conditions.typo", true).entrySet()) {
            var y = new YamlConfiguration(); y.set(pair.getKey(), pair.getValue()); assertThrows(IllegalArgumentException.class, () -> parsed(y), pair.getKey());
        }
        var y = new YamlConfiguration(); y.createSection("Mechanics.harvesting");
        assertThrows(IllegalArgumentException.class, () -> BlockLoaders.validateAutoReplantOwnership(y));
    }
    @Test void consumeOneDropBeforeInventoryFallback() {
        inventoryFallback(); storage.put(12, stack(Material.WHEAT_SEEDS, 8, null, false));
        harvest(stack(Material.WHEAT_SEEDS, 4, null, false));
        assertEquals(3, amount(delivered)); assertEquals(8, storage.get(12).getAmount()); assertEquals(0, ((Ageable) current).getAge()); assertEquals(1, placements);
    }
    @Test void inventoryFallbackIncludesHotbarAndStorage() {
        inventoryFallback(); storage.put(2, stack(Material.WHEAT_SEEDS, 1, null, false)); storage.put(25, stack(Material.WHEAT_SEEDS, 3, null, false));
        harvest(); assertNull(storage.get(2)); assertEquals(3, storage.get(25).getAmount()); assertEquals(1, placements);
        current = air; harvest(); assertEquals(2, storage.get(25).getAmount()); assertEquals(2, placements);
    }
    @Test void missingSeedsAndDisabledFallbackLeavePositionEmpty() {
        storage.put(12, stack(Material.WHEAT_SEEDS, 4, null, false)); harvest();
        assertSame(air, current); assertEquals(4, storage.get(12).getAmount()); assertEquals(0, placements);
        inventoryFallback(); storage.clear(); harvest(); assertSame(air, current);
    }
    @Test void customSameBaseMaterialIsNeverVanillaSeed() {
        inventoryFallback(); storage.put(3, stack(Material.WHEAT_SEEDS, 4, "magic_seed", true));
        harvest(stack(Material.WHEAT_SEEDS, 5, "magic_seed", true));
        assertSame(air, current); assertEquals(5, amount(delivered)); assertEquals(4, storage.get(3).getAmount());
    }
    @Test void metadataOnlyCustomItemsAreNotVanillaSeeds() {
        harvest(stack(Material.WHEAT_SEEDS, 4, null, true)); assertSame(air, current); assertEquals(4, amount(delivered));
    }
    @Test void exactCustomSeedPreservesMetadataAndReturnsOnFailure() {
        customSeed(); callback = e -> { if (e instanceof BlockPlaceEvent p) p.setCancelled(true); };
        harvest(stack(Material.WHEAT_SEEDS, 2, "magic_seed", true));
        assertSame(air, current); assertEquals(2, amount(delivered)); assertTrue(delivered.stream().allMatch(s -> s.hasItemMeta() && "magic_seed".equals(ids.get(s))));
    }
    @Test void customSeedDoesNotConsumePlainOrOtherNexoSeeds() {
        customSeed(); storage.put(3, stack(Material.WHEAT_SEEDS, 3, "other_seed", true));
        harvest(stack(Material.WHEAT_SEEDS, 4, null, false)); assertSame(air, current); assertEquals(4, amount(delivered));
    }
    @Test void customSeedFromInventoryConsumesExactlyOne() {
        customSeed(); storage.put(3, stack(Material.CARROT, 3, "magic_seed", true)); harvest();
        assertEquals(2, storage.get(3).getAmount()); assertEquals("magic_seed", ids.get(storage.get(3))); assertEquals(1, placements);
    }
    @Test void deniedPlantRightsLeaveSeedAtOriginalSource() {
        permit = false; inventoryFallback(); storage.put(3, stack(Material.WHEAT_SEEDS, 4, null, false));
        harvest(stack(Material.WHEAT_SEEDS, 3, null, false)); assertEquals(3, amount(delivered)); assertEquals(4, storage.get(3).getAmount()); assertSame(air, current);
    }
    @Test void revokedRightsAndCanBuildFalseRestoreDrops() {
        callback = e -> { if (e instanceof BlockPlaceEvent) permit = false; };
        harvest(stack(Material.WHEAT_SEEDS, 2, null, false)); assertSame(air, current); assertEquals(2, amount(delivered));
    }
    @Test void blockPlaceCancellationAndBuildFalseAreHonored() {
        callback = e -> { if (e instanceof BlockPlaceEvent p) p.setBuild(false); };
        harvest(stack(Material.WHEAT_SEEDS, 2, null, false)); assertSame(air, current); assertEquals(2, amount(delivered));
    }
    @Test void blockCanBuildDenialNeverReservesSeed() {
        callback = e -> { if (e instanceof BlockCanBuildEvent b) b.setBuildable(false); };
        harvest(stack(Material.WHEAT_SEEDS, 2, null, false)); assertSame(air, current); assertEquals(2, amount(delivered)); assertEquals(0, placements);
    }
    @Test void changedPositionBeforePlantIsPreserved() {
        BlockData foreign = mock(BlockData.class); current = foreign;
        harvest(stack(Material.WHEAT_SEEDS, 2, null, false)); assertSame(foreign, current); assertEquals(2, amount(delivered));
    }
    @Test void callbackReplacementNeverGetsRolledBackOverForeignBlock() {
        BlockData foreign = mock(BlockData.class); callback = e -> { if (e instanceof BlockPlaceEvent) current = foreign; };
        harvest(stack(Material.WHEAT_SEEDS, 2, null, false)); assertSame(foreign, current); assertEquals(2, amount(delivered));
    }
    @Test void soilMustBeValidBeforeAndAfterCallbacks() {
        soilType = Material.DIRT; harvest(stack(Material.WHEAT_SEEDS, 2, null, false)); assertEquals(0, placements);
        soilType = Material.FARMLAND; delivered.clear(); callback = e -> { if (e instanceof BlockPlaceEvent) soilType = Material.STONE; };
        harvest(stack(Material.WHEAT_SEEDS, 2, null, false)); assertSame(air, current); assertEquals(Material.STONE, soilType); assertEquals(2, amount(delivered));
    }
    @Test void failedPlantLeavesStagedInventoryUntouched() {
        inventoryFallback(); storage.put(15, stack(Material.WHEAT_SEEDS, 4, null, false)); ItemStack source = storage.get(15);
        callback = e -> { if (e instanceof BlockPlaceEvent p) p.setCancelled(true); };
        harvest(); assertSame(source, storage.get(15)); assertEquals(4, source.getAmount()); assertSame(air, current);
    }
    @Test void changedInventorySourceAbortsWithoutOverwritingIt() {
        inventoryFallback(); storage.put(15, stack(Material.WHEAT_SEEDS, 4, null, false)); ItemStack foreign = stack(Material.DIAMOND, 3, null, false);
        callback = e -> { if (e instanceof BlockPlaceEvent) storage.put(15, foreign); };
        harvest(); assertSame(foreign, storage.get(15)); assertSame(air, current);
    }
    @Test void failedWriteRestoresSeed() {
        doNothing().when(target).setBlockData(any(BlockData.class), eq(false));
        harvest(stack(Material.WHEAT_SEEDS, 2, null, false)); assertSame(air, current); assertEquals(2, amount(delivered));
    }
    @Test void brokenHarvestToolCanStillReplantOnceAndDuplicateListenerCannotConsumeTwice() {
        storage.remove(0); duplicate = true; harvest(stack(Material.WHEAT_SEEDS, 3, null, false));
        assertEquals(1, placements); assertEquals(1, completions); assertEquals(2, amount(delivered));
    }
    @Test void changedToolWorldAndSetConditionsDenyReplant() {
        storage.put(0, stack(Material.DIAMOND_HOE, 1, "other", true)); harvest(stack(Material.WHEAT_SEEDS, 2, null, false)); assertEquals(0, placements);
        storage.put(0, tool); var y = new YamlConfiguration(); y.set("worlds.deny", List.of("farm")); mechanic = parsed(y);
        harvest(stack(Material.WHEAT_SEEDS, 2, null, false)); assertEquals(0, placements);
        y.set("worlds", null); y.set("conditions.sets", List.of(Map.of("set", "farmer", "min_parts", 1))); mechanic = parsed(y);
        harvest(stack(Material.WHEAT_SEEDS, 2, null, false)); assertEquals(0, placements);
    }
    @Test void nativeSingleUsesFinalDropsAndCompletesOnlyOnce() {
        current = mature; var attempt = new BlockBreakEvent(target, player); single.onBreak(attempt); current = air;
        var items = new ArrayList<>(List.of(entity(stack(Material.WHEAT_SEEDS, 4, null, false))));
        var event = new BlockDropItemEvent(target, original, player, items);
        assertTrue(SingleHarvestListener.defers(event)); single.onDrops(event); single.onDrops(event); later.forEach(Runnable::run);
        assertEquals(1, placements); assertEquals(1, completions); assertEquals(3, items.getFirst().getItemStack().getAmount()); assertTrue(HarvestContext.confirmed(attempt));
    }
    @Test void cancelledHarvestDoesNotReplantOrConsumeInventory() {
        inventoryFallback(); storage.put(15, stack(Material.WHEAT_SEEDS, 4, null, false)); current = mature;
        var attempt = new BlockBreakEvent(target, player); single.onBreak(attempt); attempt.setCancelled(true); single.onCancelled(attempt); current = air;
        later.forEach(Runnable::run); assertEquals(0, placements); assertEquals(0, completions); assertEquals(4, storage.get(15).getAmount());
    }
    @Test void nativeDropSuppressionUsesInventoryWithoutRerollingLoot() {
        inventoryFallback(); storage.put(15, stack(Material.WHEAT_SEEDS, 4, null, false)); current = mature;
        var attempt = new BlockBreakEvent(target, player); attempt.setDropItems(false); single.onBreak(attempt); current = air;
        later.forEach(Runnable::run); assertEquals(1, placements); assertEquals(1, completions); assertEquals(3, storage.get(15).getAmount());
        verify(target, never()).getDrops(any(ItemStack.class), any(Player.class));
    }
    @Test void nativeCancelledDropsCannotSupplySeeds() {
        current = mature; var attempt = new BlockBreakEvent(target, player); single.onBreak(attempt); current = air;
        var event = new BlockDropItemEvent(target, original, player, new ArrayList<>(List.of(entity(stack(Material.WHEAT_SEEDS, 4, null, false)))));
        event.setCancelled(true); single.onDrops(event); assertEquals(1, completions); assertEquals(0, placements);
    }
    @Test void unremovedNativeCropAndStaleDefinitionNeverComplete() {
        current = mature; single.onBreak(new BlockBreakEvent(target, player)); later.forEach(Runnable::run); assertEquals(0, completions);
        later.clear(); single.onBreak(new BlockBreakEvent(target, player)); current = air; mechanic = parsed(new YamlConfiguration());
        later.forEach(Runnable::run); assertEquals(0, completions);
    }
    @Test void nativeEntityReconciliationKeepsCustomMetadataAndDoesNotMergeIdentities() {
        var items = new ArrayList<>(List.of(entity(stack(Material.WHEAT_SEEDS, 2, "magic_seed", true)), entity(stack(Material.WHEAT_SEEDS, 3, null, false))));
        SingleHarvestListener.reconcile(items, List.of(stack(Material.WHEAT_SEEDS, 2, "magic_seed", true), stack(Material.WHEAT_SEEDS, 2, null, false)));
        assertEquals(2, items.size()); assertEquals("magic_seed", ids.get(items.getFirst().getItemStack())); assertEquals(2, items.get(1).getItemStack().getAmount());
    }
}
