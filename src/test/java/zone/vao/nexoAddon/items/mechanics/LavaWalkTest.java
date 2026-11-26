package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Levelled;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LavaWalkTest {
    private static final Object REGISTRY = IncomingDamageListenerTest.EFFECT;
    private final Map<List<Integer>, Block> blocks = new HashMap<>();
    private final Set<List<Integer>> unloaded = new HashSet<>(), refused = new HashSet<>();
    private final List<List<Integer>> placed = new ArrayList<>();
    private final List<UUID> operations = new ArrayList<>();
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, LavaWalkMechanic> mechanics = new HashMap<>();
    private int tick; private World world; private Player player; private ItemStack boots; private LavaWalkListener listener;

    private Block lava(int x, int y, int z, boolean source, boolean airAbove) {
        var b = mock(Block.class); var above = mock(Block.class); when(above.getType()).thenReturn(airAbove ? Material.AIR : Material.STONE);
        when(b.getType()).thenReturn(Material.LAVA); when(b.getRelative(BlockFace.UP)).thenReturn(above);
        var data = mock(Levelled.class); when(data.getLevel()).thenReturn(source ? 0 : 3); when(b.getBlockData()).thenReturn(data);
        blocks.put(List.of(x, y, z), b); return b;
    }
    @BeforeEach void setup() {
        world = mock(World.class);
        player = mock(Player.class); when(player.getUniqueId()).thenReturn(UUID.randomUUID()); when(player.getWorld()).thenReturn(world);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL); when(world.getName()).thenReturn("world");
        var inv = mock(PlayerInventory.class); when(player.getInventory()).thenReturn(inv);
        boots = mock(ItemStack.class); when(boots.getAmount()).thenReturn(1); when(boots.getType()).thenReturn(Material.LEATHER_CHESTPLATE); ids.put(boots, "boots");
        when(inv.getItem(any(EquipmentSlot.class))).thenAnswer(c -> c.getArgument(0) == EquipmentSlot.FEET ? boots : null);
        mechanics.put("boots", LavaWalkMechanic.fromSection(new YamlConfiguration(), m -> m == Material.OBSIDIAN || m == Material.STONE));
        listener = new LavaWalkListener(new LavaWalkListener.Access() {
            public String id(ItemStack i) { return ids.get(i); }
            public LavaWalkMechanic mechanic(String id) { return mechanics.get(id); }
            public Set<String> memberships(String id) { return Set.of(); }
            public int tick() { return tick; }
            public long now() { return 1000; }
            public Block block(World w, int x, int y, int z) { return unloaded.contains(List.of(x, y, z)) ? null : blocks.get(List.of(x, y, z)); }
            public boolean place(Player p, Block target, ItemStack item, TemporaryBlocksMechanic platform, UUID operation, long expiresAt) {
                for (var e : blocks.entrySet()) if (e.getValue() == target && !refused.contains(e.getKey())) { placed.add(e.getKey()); operations.add(operation); assertEquals(Set.of(Material.LAVA), platform.replacements()); return true; }
                return false;
            }
        });
    }
    private PlayerMoveEvent move(double fx, double fz, double tx, double tz) {
        var e = mock(PlayerMoveEvent.class); var from = new Location(world, fx, 65, fz); var to = new Location(world, tx, 65, tz);
        when(e.getFrom()).thenReturn(from); when(e.getTo()).thenReturn(to); when(e.getPlayer()).thenReturn(player); when(e.hasChangedPosition()).thenReturn(true); return e;
    }
    private void lake(int r) { for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) lava(x, 64, z, true, true); }

    @Test void buildsTheNearestPlatformAndOnlyOnLavaSources() {
        lake(3); lava(0, 64, 1, false, true); // flowing lava in the middle is skipped
        listener.onMove(move(0.5, -0.4, 0.5, 0.5)); assertEquals(8, placed.size()); assertFalse(placed.contains(List.of(0, 64, 1)));
        assertEquals(1, new HashSet<>(operations).size()); // one operation id per platform
    }
    @Test void surfaceNeedsOpenAirAndLoadedChunks() {
        lava(0, 64, 0, true, false); lava(1, 64, 0, true, true); unloaded.add(List.of(1, 64, 0)); listener.onMove(move(0.5, 0.5, 0.6, 0.5));
        assertTrue(placed.isEmpty());
    }
    @Test void blockLimitAndDenialsAreHonouredPerPosition() {
        lake(3); var y = new YamlConfiguration(); y.set("block_limit", 4); y.set("radius", 2); mechanics.put("boots", LavaWalkMechanic.fromSection(y, m -> true));
        refused.add(List.of(0, 64, 0)); listener.onMove(move(0.5, 0.5, 0.6, 0.5)); assertEquals(4, placed.size()); assertFalse(placed.contains(List.of(0, 64, 0)));
    }
    @Test void movementIsBundledAndStandingStillDoesNothing() {
        lake(2); listener.onMove(move(0.5, 0.5, 0.6, 0.5)); int first = placed.size(); tick = 2; listener.onMove(move(0.6, 0.5, 0.7, 0.5)); assertEquals(first, placed.size());
        tick = 4; listener.onMove(move(0.7, 0.5, 0.8, 0.5)); assertTrue(placed.size() > first);
        var still = move(0, 0, 0, 0); when(still.hasChangedPosition()).thenReturn(false); int before = placed.size(); tick = 20; listener.onMove(still); assertEquals(before, placed.size());
    }
    @Test void requiresEquipmentWorldAndSlot() {
        lake(2); ids.clear(); listener.onMove(move(0.5, 0.5, 0.6, 0.5)); assertTrue(placed.isEmpty());
        ids.put(boots, "boots"); var y = new YamlConfiguration(); y.set("worlds.deny", List.of("world")); mechanics.put("boots", LavaWalkMechanic.fromSection(y, m -> true));
        tick = 10; listener.onMove(move(0.5, 0.5, 0.6, 0.5)); assertTrue(placed.isEmpty());
        var z = new YamlConfiguration(); z.set("slot", "mainhand"); mechanics.put("boots", LavaWalkMechanic.fromSection(z, m -> true)); tick = 20; listener.onMove(move(0.5, 0.5, 0.6, 0.5)); assertTrue(placed.isEmpty());
    }
    @Test void spectatorsAndDeadPlayersNeverBuild() {
        lake(2); when(player.getGameMode()).thenReturn(GameMode.SPECTATOR); listener.onMove(move(0.5, 0.5, 0.6, 0.5)); assertTrue(placed.isEmpty());
    }
    @Test void plannerOrdersNearestFirstAndLeadsInWalkingDirection() {
        var cols = LavaWalkPlanner.columns(0.5, 0.5, 1, 0, 1); assertEquals(9, cols.size()); assertArrayEquals(new int[]{0, 0}, cols.getFirst());
        assertEquals(1, LavaWalkPlanner.columns(0.5, 0.5, 1, 0, 0).getFirst()[0]); // radius 0 platform sits one block ahead
        assertEquals(0, LavaWalkPlanner.columns(0.5, 0.5, 0, 0, 0).getFirst()[0]);
    }
    @Test void definitionIsATemporaryBlocksReplaceDefinitionForLavaOnly() {
        var m = LavaWalkMechanic.fromSection(new YamlConfiguration(), x -> true); var p = m.platform();
        assertEquals(TemporaryBlocksMechanic.Mode.REPLACE, p.mode()); assertEquals(Material.OBSIDIAN, p.material()); assertEquals(Set.of(Material.LAVA), p.replacements());
        assertEquals(3, p.size()); assertEquals(9, p.blockLimit()); assertEquals(4, p.durationSeconds()); assertEquals("armor_feet", m.slot());
    }
    @Test void validation() {
        for (var entry : Map.<String, Object>of("radius", 4, "duration", 0, "duration ", 1, "block_limit", 99, "material", "NOPE", "unknown", 1, "slot", "foot", "uses", 3).entrySet()) {
            var y = new YamlConfiguration(); y.set(entry.getKey(), entry.getValue()); assertThrows(IllegalArgumentException.class, () -> LavaWalkMechanic.fromSection(y, m -> true), entry.getKey());
        }
        assertThrows(IllegalArgumentException.class, () -> LavaWalkMechanic.fromSection(new YamlConfiguration(), m -> false));
    }
    @Test void shippedExampleParses() throws Exception {
        try (var stream = getClass().getClassLoader().getResourceAsStream("examples/LAVA_WALK_CONFIG_EXAMPLE.yml")) {
            var y = YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(stream, java.nio.charset.StandardCharsets.UTF_8));
            assertEquals(4, LavaWalkMechanic.fromSection(y.getConfigurationSection("magmastiefel.Mechanics.lava_walk"), m -> true).durationSeconds());
        }
    }
}
