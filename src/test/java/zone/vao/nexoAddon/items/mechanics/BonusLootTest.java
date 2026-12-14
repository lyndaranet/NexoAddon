package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Directional;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@SuppressWarnings({"removal", "deprecation"})
class BonusLootTest {
    static {
        var ignored = IncomingDamageListenerTest.EFFECT;
    }

    private final Map<NamespacedKey, long[]> chunkData = new HashMap<>();
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, BonusLootMechanic> configs = new HashMap<>();
    private final List<Runnable> nextTick = new ArrayList<>();
    private final World world = mock(World.class);
    private final Chunk chunk = mock(Chunk.class);
    private final PlacedBlockTracker tracker = new PlacedBlockTracker((block, task) -> nextTick.add(task));
    private long random;
    private long now;
    private final BonusLootListener listener = new BonusLootListener(tracker, ids::get, configs::get, id -> Set.of(),
        event -> false, (player, block) -> null, ref -> stack(), () -> random, () -> now);
    private Player player;

    @BeforeEach
    void setup() {
        player = mock(Player.class);
        final var inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(call -> equipment.get(call.getArgument(0)));
        final var hand = stack();
        when(inventory.getItemInMainHand()).thenReturn(hand);
        when(world.getName()).thenReturn("world");
        when(player.getWorld()).thenReturn(world);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);

        final var data = mock(PersistentDataContainer.class);
        when(chunk.getPersistentDataContainer()).thenReturn(data);
        when(data.get(any(), any())).thenAnswer(call -> {
            final long[] bits = chunkData.get(call.<NamespacedKey>getArgument(0));
            return bits == null ? null : bits.clone();
        });
        doAnswer(call -> {
            chunkData.put(call.getArgument(0), call.<long[]>getArgument(2).clone());
            return null;
        }).when(data).set(any(), any(), any());
        doAnswer(call -> chunkData.remove(call.<NamespacedKey>getArgument(0))).when(data).remove(any());
        tracker.track(Set.of(Material.STONE));
    }

    private static ItemStack stack() {
        final var item = mock(ItemStack.class);
        when(item.getAmount()).thenReturn(1);
        when(item.getType()).thenReturn(Material.DIAMOND_PICKAXE);
        when(item.getMaxStackSize()).thenReturn(64);
        when(item.clone()).thenReturn(item);
        return item;
    }

    private Block block(final int x, final int y) {
        final var block = mock(Block.class);
        when(block.getChunk()).thenReturn(chunk);
        when(block.getX()).thenReturn(x);
        when(block.getY()).thenReturn(y);
        when(block.getZ()).thenReturn(3);
        when(block.getWorld()).thenReturn(world);
        when(block.getType()).thenReturn(Material.STONE);
        when(block.getLocation()).thenReturn(mock(Location.class));
        return block;
    }

    private static BonusLootMechanic parse(final Object... pairs) {
        final var yaml = new YamlConfiguration();
        yaml.set("blocks", List.of("stone"));
        yaml.set("pool", List.of(Map.of("item", "diamond")));
        for (int i = 0; i < pairs.length; i += 2) {
            yaml.set((String) pairs[i], pairs[i + 1]);
        }
        return BonusLootMechanic.fromSection(yaml,
            key -> key.getKey().equals("logs") ? Set.of(Material.OAK_LOG) : null,
            material -> material != Material.DIAMOND,
            raw -> {
                if (!"diamond".equals(raw) && !"emerald".equals(raw)) {
                    throw new IllegalArgumentException("unknown item '" + raw + "'");
                }
                return new InventoryTransformMechanic.ItemRef(Material.DIAMOND, null);
            });
    }

    private void equip(final EquipmentSlot slot, final String id, final BonusLootMechanic mechanic) {
        final var item = stack();
        ids.put(item, id);
        equipment.put(slot, item);
        configs.put(id, mechanic);
        listener.reloadDefinitions(configs.values());
    }

    private void drops(final Block block) {
        final var event = mock(BlockDropItemEvent.class);
        final var state = mock(BlockState.class);
        when(state.getType()).thenReturn(Material.STONE);
        when(event.getBlockState()).thenReturn(state);
        when(event.getPlayer()).thenReturn(player);
        when(event.getBlock()).thenReturn(block);
        listener.onDrops(event);
    }

    private void verifyBonuses(final int count) {
        verify(world, times(count)).dropItemNaturally(any(Location.class), any(ItemStack.class));
    }

    @Test
    void defaultsAndInvalidValues() {
        final var mechanic = parse("blocks", List.of("#minecraft:logs", "STONE"));
        assertEquals("mainhand", mechanic.slot());
        assertEquals(0.05, mechanic.chance());
        assertEquals(Set.of(Material.OAK_LOG, Material.STONE), mechanic.blocks());
        assertEquals(1, mechanic.rolls());
        assertTrue(mechanic.ignorePlacedBlocks());
        assertEquals(6, mechanic.maxPerMinute());
        assertEquals(BonusLootMechanic.DropMode.DROP, mechanic.dropMode());
        assertEquals(List.of(), mechanic.toolTypes());
        for (final Object[] invalid : new Object[][] {{"chance", 1.1}, {"rolls", 4}, {"max_per_minute", 0},
                {"slot", "head"}, {"drop_mode", "ground"}, {"blocks", List.of()}, {"blocks", List.of("#nope")},
                {"blocks", List.of("air")}, {"blocks", List.of("diamond")}, {"pool", List.of()},
                {"pool", List.of(Map.of("item", "nope"))}, {"pool", List.of(Map.of("item", "diamond", "weight", 0))},
                {"pool", List.of(Map.of("item", "diamond", "amount", "3-1"))},
                {"pool", List.of(Map.of("item", "diamond", "amount", 65))},
                {"pool", List.of(Map.of("item", "diamond", "chance", 1))}, {"tool_types", "pickaxe"},
                {"ignore_placed_blocks", "yes"}, {"uses.max", 3}}) {
            assertThrows(IllegalArgumentException.class, () -> parse(invalid), invalid[0] + " " + invalid[1]);
        }
    }

    @Test
    void weightsSplitTheRangeExactly() {
        final var pool = parse("pool", List.of(Map.of("item", "diamond", "amount", 1),
            Map.of("item", "diamond", "amount", 2, "weight", 3),
            Map.of("item", "emerald", "amount", "3-5", "weight", 6))).pool();
        assertEquals(10, pool.totalWeight());
        final int[] expected = {1, 2, 2, 2, 3, 3, 3, 3, 3, 3};
        for (int value = 0; value < expected.length; value++) {
            assertEquals(expected[value], pool.pick(value).min(), "value " + value);
        }
    }

    @Test
    void limitCountsGrantedBonusesPerSlidingMinute() {
        equip(EquipmentSlot.HAND, "a", parse("chance", 1.0, "max_per_minute", 2));
        final var block = block(1, 70);
        drops(block);
        drops(block);
        now = 59_999;
        drops(block);
        verifyBonuses(2);
        now = 60_000;
        drops(block);
        verifyBonuses(3);
    }

    @Test
    void noBonusInCreativeOrWhenTheRollMisses() {
        equip(EquipmentSlot.HAND, "a", parse("chance", 0.5));
        random = -1L;
        drops(block(1, 70));
        random = 0;
        when(player.getGameMode()).thenReturn(GameMode.CREATIVE);
        drops(block(1, 70));
        verifyBonuses(0);
    }

    @Test
    void highestChanceAmongApplicableSourcesWins() {
        equip(EquipmentSlot.HAND, "weak", parse("chance", 0.1, "rolls", 2));
        equip(EquipmentSlot.HEAD, "strong", parse("chance", 0.9, "slot", "armor_head", "rolls", 3));
        equip(EquipmentSlot.OFF_HAND, "otherTool",
            parse("chance", 1.0, "slot", "offhand", "tool_types", List.of("shovel")));
        drops(block(1, 70));
        verifyBonuses(3);
    }

    @Test
    void placedBlockStaysExcludedUntilAfterTheDropEvent() {
        equip(EquipmentSlot.HAND, "a", parse("chance", 1.0));
        final var block = block(1, -5);
        place(block);
        final var breaking = mock(BlockBreakEvent.class);
        when(breaking.getBlock()).thenReturn(block);
        tracker.onBreak(breaking);
        drops(block);
        verifyBonuses(0);
        when(block.getType()).thenReturn(Material.AIR);
        nextTick.forEach(Runnable::run);
        assertFalse(tracker.isPlaced(block));
        assertTrue(chunkData.isEmpty());
        drops(block);
        verifyBonuses(1);
    }

    @Test
    void unlistedBlockTypesAreNotRemembered() {
        final var block = block(1, 70);
        when(block.getType()).thenReturn(Material.DIRT);
        place(block);
        assertTrue(chunkData.isEmpty());
    }

    @Test
    void pistonsCarryTheMarkAlong() {
        final var first = block(1, 70);
        final var second = block(2, 70);
        final var third = block(3, 70);
        when(first.getRelative(BlockFace.EAST)).thenReturn(second);
        when(second.getRelative(BlockFace.EAST)).thenReturn(third);
        place(first);
        place(second);
        final var piston = block(0, 70);
        final var facing = mock(Directional.class);
        when(facing.getFacing()).thenReturn(BlockFace.EAST);
        when(piston.getBlockData()).thenReturn(facing);
        final var event = mock(BlockPistonExtendEvent.class);
        when(event.getBlock()).thenReturn(piston);
        when(event.getBlocks()).thenReturn(List.of(first, second));
        tracker.onExtend(event);
        assertFalse(tracker.isPlaced(first));
        assertTrue(tracker.isPlaced(second));
        assertTrue(tracker.isPlaced(third));
    }

    private void place(final Block block) {
        final var event = mock(BlockPlaceEvent.class);
        when(event.canBuild()).thenReturn(true);
        when(event.getBlockPlaced()).thenReturn(block);
        tracker.onPlace(event);
    }
}
