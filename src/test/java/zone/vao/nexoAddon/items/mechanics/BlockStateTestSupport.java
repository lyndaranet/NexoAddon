package zone.vao.nexoAddon.items.mechanics;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import org.bukkit.Axis;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;

/** Stateful Bukkit property doubles: clones are independent and serialize every property for exact comparisons. */
final class BlockStateTestSupport {
    static final class Data implements Answer<Object> {
        final Class<? extends BlockData> type;
        final Material material;
        final Map<String, Object> properties = new TreeMap<>();
        Set<BlockFace> faces = Set.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST);
        Set<Axis> axes = Set.of(Axis.X, Axis.Y, Axis.Z);
        Data(Class<? extends BlockData> type, Material material) { this.type = type; this.material = material; }
        BlockData make() { return mock(type, this); }
        public Object answer(InvocationOnMock call) throws Throwable {
            String method = call.getMethod().getName();
            return switch (method) {
                case "getMaterial" -> material;
                case "getAsString" -> material.name() + properties;
                case "clone" -> {
                    Data copy = new Data(type, material);
                    copy.properties.putAll(properties);
                    copy.faces = faces;
                    copy.axes = axes;
                    yield copy.make();
                }
                case "getFaces" -> faces;
                case "getAxes" -> axes;
                case "getFacing", "getAxis", "getHalf", "getShape", "getHinge" -> properties.get(method.substring(3));
                case "isOpen", "isWaterlogged", "isPowered" -> properties.getOrDefault(method.substring(2), false);
                case "setFacing", "setAxis", "setHalf", "setShape", "setHinge", "setOpen", "setWaterlogged", "setPowered" -> {
                    properties.put(method.substring(3), call.getArgument(0));
                    yield null;
                }
                default -> RETURNS_DEFAULTS.answer(call);
            };
        }
    }

    static Data stairs() {
        Data data = new Data(Stairs.class, Material.OAK_STAIRS);
        data.properties.putAll(Map.of("Facing", BlockFace.NORTH, "Half", Bisected.Half.TOP,
            "Shape", Stairs.Shape.INNER_LEFT, "Waterlogged", true));
        return data;
    }
    static Data log() {
        Data data = new Data(Orientable.class, Material.OAK_LOG);
        data.properties.put("Axis", Axis.Y);
        return data;
    }
    static Data trapdoor() {
        Data data = new Data(TrapDoor.class, Material.OAK_TRAPDOOR);
        data.properties.putAll(Map.of("Facing", BlockFace.WEST, "Half", Bisected.Half.TOP,
            "Waterlogged", true, "Powered", true, "Open", false));
        return data;
    }
    static Data door(Bisected.Half half) {
        Data data = new Data(Door.class, Material.OAK_DOOR);
        data.properties.putAll(Map.of("Facing", BlockFace.NORTH, "Half", half, "Hinge", Door.Hinge.RIGHT,
            "Powered", false, "Open", false));
        return data;
    }
    static BlockData defaults(Material material) {
        return switch (material) {
            case OAK_STAIRS -> stairs().make();
            case OAK_LOG -> log().make();
            case OAK_DOOR -> door(Bisected.Half.BOTTOM).make();
            case OAK_TRAPDOOR -> trapdoor().make();
            case STONE -> new Data(BlockData.class, material).make();
            default -> throw new IllegalArgumentException("not a supported Vanilla block");
        };
    }

    static final class Cell {
        final Block block = mock(Block.class);
        final AtomicReference<BlockData> state;
        Cell(World world, int y, BlockData initial) {
            state = new AtomicReference<>(initial);
            when(block.getWorld()).thenReturn(world);
            when(block.getY()).thenReturn(y);
            when(block.getType()).thenAnswer(call -> state.get().getMaterial());
            when(block.getLocation()).thenAnswer(call -> new Location(world, 0, y, 0));
            when(block.getBlockData()).thenAnswer(call -> state.get().clone());
            when(block.getState()).thenAnswer(call -> {
                BlockData captured = state.get().clone();
                BlockState snapshot = mock(BlockState.class);
                when(snapshot.getBlockData()).thenReturn(captured);
                when(snapshot.update(false, false)).thenAnswer(update -> {
                    state.set(captured.clone());
                    return true;
                });
                return snapshot;
            });
            doAnswer(call -> { state.set(((BlockData) call.getArgument(0)).clone()); return null; })
                .when(block).setBlockData(any(BlockData.class), eq(false));
        }
        void above(Cell upper) {
            when(block.getRelative(BlockFace.UP)).thenReturn(upper.block);
            when(upper.block.getRelative(BlockFace.DOWN)).thenReturn(block);
        }
    }

    /** Real value equality and detached PDC copies, without starting the server's item factory. */
    static final class Stack extends ItemStack {
        final Map<NamespacedKey, Object> values = new HashMap<>();
        final ItemMeta meta;
        int amount = 1;
        boolean acceptMeta = true;
        Stack() {
            super();
            meta = mock(ItemMeta.class);
            PersistentDataContainer pdc = mock(PersistentDataContainer.class, call -> switch (call.getMethod().getName()) {
                case "getOrDefault" -> values.getOrDefault(call.getArgument(0), call.getArgument(2));
                case "get" -> values.get(call.getArgument(0));
                case "set" -> { values.put(call.getArgument(0), call.getArgument(2)); yield null; }
                case "has" -> values.containsKey(call.getArgument(0));
                default -> RETURNS_DEFAULTS.answer(call);
            });
            when(meta.getPersistentDataContainer()).thenReturn(pdc);
        }
        @Override public Material getType() { return Material.STICK; }
        @Override public int getAmount() { return amount; }
        @Override public void setAmount(int amount) { this.amount = amount; }
        @Override public ItemMeta getItemMeta() { return meta; }
        @Override public boolean setItemMeta(ItemMeta meta) { return acceptMeta; }
        @Override public Stack clone() {
            Stack copy = new Stack();
            copy.values.putAll(values);
            copy.amount = amount;
            copy.acceptMeta = acceptMeta;
            return copy;
        }
        @Override public boolean equals(Object other) {
            return other instanceof Stack stack && stack.amount == amount && stack.values.equals(values);
        }
        @Override public int hashCode() { return values.hashCode() * 31 + amount; }
        @Override public String toString() { return "TestStack[" + amount + "," + values + "]"; }
    }
}
