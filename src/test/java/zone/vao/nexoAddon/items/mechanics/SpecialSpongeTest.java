package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.SpongePlanner.Cell;
import zone.vao.nexoAddon.items.mechanics.SpongePlanner.Fluid;
import zone.vao.nexoAddon.items.mechanics.SpongePlanner.Grid;
import zone.vao.nexoAddon.items.mechanics.SpongePlanner.Kind;
import zone.vao.nexoAddon.items.mechanics.SpongePlanner.Options;

class SpecialSpongeTest {
    private static final Object REGISTRY = IncomingDamageListenerTest.EFFECT;
    /** A tiny world: cells not in the map are solid. */
    private final Map<List<Integer>, Kind> world = new HashMap<>();
    private final Set<List<Integer>> denied = new HashSet<>();
    private final List<List<Integer>> loaded = new ArrayList<>();
    private final Grid grid = new Grid() {
        public Kind kind(int x, int y, int z) { return world.getOrDefault(List.of(x, y, z), Kind.NONE); }
        public boolean allowed(int x, int y, int z) { return !denied.contains(List.of(x, y, z)); }
    };
    private void line(int from, int to, Kind kind) { for (int x = from; x <= to; x++) world.put(List.of(x, 0, 0), kind); }
    private Options options(Set<Fluid> fluids, int radius, int max) { return new Options(fluids, radius, max, 4 * max + 16, true, true, false); }
    private static final Set<Fluid> WATER = Set.of(Fluid.WATER), LAVA = Set.of(Fluid.LAVA), BOTH = Set.of(Fluid.WATER, Fluid.LAVA);

    @Test void collectsOnlyConnectedFluidAndStopsAtWalls() {
        line(0, 3, Kind.WATER_SOURCE); line(5, 8, Kind.WATER_SOURCE); // gap at x=4 is a solid wall
        var result = SpongePlanner.plan(grid, 0, 0, 0, options(WATER, 12, 100));
        assertEquals(4, result.cells().size()); assertTrue(result.cells().stream().allMatch(c -> c.x() <= 3));
    }
    @Test void radiusAndBlockLimitAreHard() {
        line(0, 30, Kind.WATER_SOURCE);
        assertEquals(6, SpongePlanner.plan(grid, 0, 0, 0, options(WATER, 5, 100)).cells().size());
        var limited = SpongePlanner.plan(grid, 0, 0, 0, options(WATER, 12, 3)); assertEquals(3, limited.cells().size());
        assertEquals(List.of(0, 1, 2), limited.cells().stream().map(Cell::x).toList()); // nearest first
        assertEquals(4, SpongePlanner.plan(grid, 0, 0, 0, new Options(WATER, 12, 100, 4, true, true, false)).checked());
    }
    @Test void deniedCellsAreNeitherAbsorbedNorUsedAsABridge() {
        line(0, 5, Kind.WATER_SOURCE); denied.add(List.of(2, 0, 0));
        assertEquals(List.of(0, 1), SpongePlanner.plan(grid, 0, 0, 0, options(WATER, 12, 100)).cells().stream().map(Cell::x).toList());
    }
    @Test void fluidSelectionAndSourceFlowSplit() {
        line(0, 1, Kind.WATER_SOURCE); world.put(List.of(2, 0, 0), Kind.LAVA_SOURCE); world.put(List.of(3, 0, 0), Kind.LAVA_FLOW); world.put(List.of(4, 0, 0), Kind.LAVA_SOURCE);
        assertEquals(2, SpongePlanner.plan(grid, 0, 0, 0, options(WATER, 12, 100)).cells().size());
        assertEquals(0, SpongePlanner.plan(grid, 2, 0, 0, options(WATER, 12, 100)).cells().size());   // lava origin, water-only sponge
        assertEquals(3, SpongePlanner.plan(grid, 2, 0, 0, options(LAVA, 12, 100)).cells().size());
        assertEquals(5, SpongePlanner.plan(grid, 0, 0, 0, options(BOTH, 12, 100)).cells().size());
        var sourcesOnly = new Options(LAVA, 12, 100, 500, true, false, false);
        assertEquals(List.of(2, 4), SpongePlanner.plan(grid, 2, 0, 0, sourcesOnly).cells().stream().map(Cell::x).toList()); // flowing traversed, not removed
        assertEquals(List.of(3), SpongePlanner.plan(grid, 2, 0, 0, new Options(LAVA, 12, 100, 500, false, true, false)).cells().stream().map(Cell::x).toList());
    }
    @Test void waterloggedBlocksOnlyWithTheOption() {
        line(0, 1, Kind.WATER_SOURCE); world.put(List.of(2, 0, 0), Kind.WATERLOGGED);
        assertEquals(2, SpongePlanner.plan(grid, 0, 0, 0, options(WATER, 12, 100)).cells().size());
        assertEquals(3, SpongePlanner.plan(grid, 0, 0, 0, new Options(WATER, 12, 100, 500, true, true, true)).cells().size());
    }
    @Test void solidOriginYieldsNothing() { assertTrue(SpongePlanner.plan(grid, 9, 9, 9, options(BOTH, 12, 10)).cells().isEmpty()); }

    // ------------------------------------------------------------------ config

    private YamlConfiguration yaml() { var y = new YamlConfiguration(); y.set("fluids", List.of("lava")); y.set("cooldown", "5s"); return y; }
    @Test void defaultsAndValidation() {
        var m = SpecialSpongeMechanic.fromSection(new YamlConfiguration());
        assertEquals(Set.of(Fluid.WATER), m.fluids()); assertEquals(6, m.radius()); assertEquals(256, m.maxBlocks()); assertTrue(m.sources() && m.flowing());
        assertFalse(m.drainWaterlogged()); assertFalse(m.limited()); assertEquals("mainhand", m.slot()); assertEquals(1024, m.maxChecked());
        assertEquals(BOTH, SpecialSpongeMechanic.fromSection(withFluids("both")).fluids());
        for (var entry : Map.<String, Object>of("radius", 13, "max_blocks", 1025, "fluids", List.of("mud"), "mode", "infinite", "unknown", 1,
            "sources", "yes", "slot", "foot", "uses", Map.of("max", 3)).entrySet()) {
            var y = yaml(); y.set(entry.getKey(), entry.getValue()); assertThrows(IllegalArgumentException.class, () -> SpecialSpongeMechanic.fromSection(y), entry.getKey());
        }
        var none = yaml(); none.set("sources", false); none.set("flowing", false); assertThrows(IllegalArgumentException.class, () -> SpecialSpongeMechanic.fromSection(none));
        var logged = yaml(); logged.set("drain_waterlogged", true); assertThrows(IllegalArgumentException.class, () -> SpecialSpongeMechanic.fromSection(logged)); // lava only
        var limited = new YamlConfiguration(); limited.set("mode", "limited"); assertThrows(IllegalArgumentException.class, () -> SpecialSpongeMechanic.fromSection(limited));
        limited.set("uses.max", 4); assertTrue(SpecialSpongeMechanic.fromSection(limited).limited());
        limited.set("cooldown", 5); assertThrows(IllegalArgumentException.class, () -> SpecialSpongeMechanic.fromSection(limited));
    }
    private YamlConfiguration withFluids(Object v) { var y = new YamlConfiguration(); y.set("fluids", v); return y; }
    @Test void shippedExamplesParse() throws Exception {
        try (var stream = getClass().getClassLoader().getResourceAsStream("examples/SPECIAL_SPONGE_CONFIG_EXAMPLE.yml")) {
            var y = YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(stream, java.nio.charset.StandardCharsets.UTF_8));
            for (String item : List.of("lavaschwamm", "universalschwamm")) {
                var section = y.getConfigurationSection(item + ".Mechanics.special_sponge"); section.set("particle", null); section.set("sound", null);
                assertNotNull(SpecialSpongeMechanic.fromSection(section));
            }
        }
    }

    // ---------------------------------------------------------------- listener

    private final Map<String, SpecialSpongeMechanic> mechanics = new HashMap<>();
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<Object, Object> data = new HashMap<>();
    private int drained, tick, events, effects; private long now = 1000; private boolean cancelEvent; private final List<String> messages = new ArrayList<>();
    private Player player; private ItemStack item; private Block origin;
    private Runnable eventCallback = () -> {};
    private java.util.function.Function<List<Cell>, List<Cell>> eventFilter = cells -> cells;

    private SpecialSpongeListener listener() {
        return new SpecialSpongeListener(new SpecialSpongeListener.Access() {
            public String id(ItemStack i) { return ids.get(i); }
            public SpecialSpongeMechanic mechanic(String id) { return mechanics.get(id); }
            public Set<String> memberships(String id) { return Set.of(); }
            public int tick() { return tick; }
            public long now() { return now; }
            public Block target(Player p) { return origin; }
            public Grid grid(Player p, SpecialSpongeMechanic m) { return grid; }
            public List<Cell> absorbEvent(Block o, List<Cell> cells) { events++; eventCallback.run(); return cancelEvent ? List.of() : eventFilter.apply(cells); }
            public boolean drain(org.bukkit.World w, Cell c) { world.put(List.of(c.x(), c.y(), c.z()), Kind.NONE); drained++; return true; }
            public void effects(Player p, Block o, SpecialSpongeMechanic m) { effects++; }
            public void message(Player p, String key, Object... args) { messages.add(key); }
        });
    }
    private PlayerInteractEvent click() {
        var e = mock(PlayerInteractEvent.class); when(e.getAction()).thenReturn(Action.RIGHT_CLICK_AIR); when(e.getHand()).thenReturn(EquipmentSlot.HAND);
        when(e.getItem()).thenReturn(item); when(e.useItemInHand()).thenReturn(Event.Result.DEFAULT); when(e.getPlayer()).thenReturn(player); return e;
    }
    @BeforeEach void setupListener() {
        player = mock(Player.class); when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        var inventory = mock(org.bukkit.inventory.PlayerInventory.class); when(player.getInventory()).thenReturn(inventory);
        item = mock(ItemStack.class); when(item.getAmount()).thenReturn(1); when(item.getType()).thenReturn(Material.LEATHER_CHESTPLATE); ids.put(item, "sponge");
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(c -> c.getArgument(0) == EquipmentSlot.HAND ? item : null);
        when(player.getPersistentDataContainer()).thenReturn(mock(PersistentDataContainer.class, c -> switch (c.getMethod().getName()) {
            case "get" -> data.get(c.getArgument(0)); case "set" -> { data.put(c.getArgument(0), c.getArgument(2)); yield null; }
            case "remove" -> { data.remove(c.getArgument(0)); yield null; } default -> RETURNS_DEFAULTS.answer(c); }));
        var w = mock(org.bukkit.World.class); when(w.getName()).thenReturn("world"); when(player.getWorld()).thenReturn(w);
        origin = mock(Block.class); when(origin.getWorld()).thenReturn(w); when(origin.getX()).thenReturn(0); when(origin.getY()).thenReturn(0); when(origin.getZ()).thenReturn(0);
        line(0, 4, Kind.LAVA_SOURCE); mechanics.put("sponge", SpecialSpongeMechanic.fromSection(yaml()));
    }
    @Test void successAbsorbsOnceChargesCooldownAndBlocksReuse() {
        var l = listener(); var e = click(); l.onInteract(e); verify(e).setCancelled(true);
        assertEquals(5, drained); assertEquals(1, events); assertEquals(1, effects); assertEquals(List.of("success"), messages);
        tick++; line(0, 1, Kind.LAVA_SOURCE); l.onInteract(click()); assertEquals(5, drained); assertEquals("cooldown", messages.getLast()); // too early
        tick++; now += 5000; line(0, 1, Kind.LAVA_SOURCE); l.onInteract(click()); assertEquals(7, drained);
    }
    @Test void sameTickDuplicateActivationIsIgnored() {
        var l = listener(); l.onInteract(click()); var second = mock(PlayerInteractEvent.class); when(second.getAction()).thenReturn(Action.RIGHT_CLICK_AIR);
        when(second.getHand()).thenReturn(EquipmentSlot.OFF_HAND); when(second.getItem()).thenReturn(item); when(second.useItemInHand()).thenReturn(Event.Result.DEFAULT); when(second.getPlayer()).thenReturn(player);
        l.onInteract(second); assertEquals(1, events);
    }
    @Test void noCostWhenNothingWasRemoved() {
        denied.add(List.of(0, 0, 0)); var l = listener(); l.onInteract(click()); assertEquals(0, drained); assertEquals(List.of("nothing"), messages);
        assertFalse(PersistentCooldowns.active(player, PersistentCooldowns.key("special_sponge", "sponge"), now));
        denied.clear(); cancelEvent = true; tick++; l.onInteract(click()); assertEquals(0, drained); assertFalse(PersistentCooldowns.active(player, PersistentCooldowns.key("special_sponge", "sponge"), now));
    }
    @Test void nonFluidTargetsAndDeniedUseKeepNormalBehaviour() {
        world.clear(); var l = listener(); var e = click(); l.onInteract(e); verify(e, never()).setCancelled(true); assertEquals(0, events);
        line(0, 2, Kind.LAVA_SOURCE); var denial = click(); when(denial.useItemInHand()).thenReturn(Event.Result.DENY); l.onInteract(denial); assertEquals(0, events);
    }
    @Test void limitedSourceIsDebitedOnceOnlyOnSuccessfulRemoval() {
        var kit = new InfiniteTestKit(); player = kit.player;
        item = kit.hold(EquipmentSlot.HAND, Material.WET_SPONGE, 1, "sponge", "native-source").item; ids.put(item, "sponge");
        var config = new YamlConfiguration(); config.set("fluids", "lava"); config.set("mode", "limited");
        config.set("uses.max", 2); config.set("uses.on_empty", "keep");
        var m = SpecialSpongeMechanic.fromSection(config); mechanics.put("sponge", m);
        var l = listener(); cancelEvent = true; l.onInteract(click()); assertEquals(2, m.limits().getUses(item)); assertEquals(0, drained);
        tick++; cancelEvent = false; l.onInteract(click()); assertEquals(1, m.limits().getUses(item)); assertEquals(5, drained);
        tick++; line(0, 1, Kind.LAVA_SOURCE); l.onInteract(click()); assertEquals(0, m.limits().getUses(item)); assertEquals(7, drained);
        tick++; line(0, 1, Kind.LAVA_SOURCE); l.onInteract(click()); assertEquals(7, drained); assertEquals("empty", messages.getLast());
        verify(player.getInventory(), never()).setItem(any(EquipmentSlot.class), any(ItemStack.class));
    }
    @Test void protectionVetoInAbsorbEventAlsoBlocksTraversal() {
        eventFilter = cells -> cells.stream().filter(c -> c.x() != 1).toList();
        listener().onInteract(click()); assertEquals(1, drained);
    }
    @Test void callbackSlotReplacementNeverGetsOverwrittenOrCharged() {
        var original = item;
        eventCallback = () -> { item = mock(ItemStack.class); when(item.getAmount()).thenReturn(1); when(item.getType()).thenReturn(Material.STONE); };
        listener().onInteract(click()); assertEquals(0, drained);
        verify(player.getInventory(), never()).setItem(any(EquipmentSlot.class), any(ItemStack.class));
        verify(original, never()).setAmount(anyInt());
    }
    @Test void reentrantAndInjectedEventCellsCannotBypassThePlan() {
        var l = listener(); eventCallback = () -> l.onInteract(click());
        eventFilter = cells -> { var changed = new ArrayList<>(cells); changed.add(cells.getFirst()); changed.add(new Cell(100, 0, 0, Kind.LAVA_SOURCE)); return changed; };
        l.onInteract(click()); assertEquals(1, events); assertEquals(5, drained);
    }
    @Test void protectionChangedByAbsorbCallbackIsRechecked() {
        eventCallback = () -> denied.add(List.of(1, 0, 0));
        listener().onInteract(click()); assertEquals(1, drained);
    }
    @Test void spongeItemIsNeverPlacedAsABlock() {
        var e = mock(org.bukkit.event.block.BlockPlaceEvent.class); when(e.getItemInHand()).thenReturn(item);
        listener().onPlace(e); verify(e).setCancelled(true); verify(e).setBuild(false);
    }
    @Test void foreignBlockPlacementIsUntouched() {
        var other = mock(ItemStack.class); var e = mock(org.bukkit.event.block.BlockPlaceEvent.class); when(e.getItemInHand()).thenReturn(other);
        listener().onPlace(e); verify(e, never()).setCancelled(true);
        ids.put(other, "unrelated"); listener().onPlace(e); verify(e, never()).setCancelled(true);
    }
    @Test void foreignItemsAreIgnored() { ids.clear(); var l = listener(); l.onInteract(click()); assertEquals(0, events); }
}
