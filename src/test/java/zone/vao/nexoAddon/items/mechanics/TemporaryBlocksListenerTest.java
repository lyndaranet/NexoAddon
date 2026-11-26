package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static zone.vao.nexoAddon.items.mechanics.BlockStateTestSupport.Stack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.utils.hooks.JobSystemHook;

class TemporaryBlocksListenerTest {
    private World world;
    private Player player;
    private PlayerInventory inventory;
    private Stack held;
    private Block clicked;
    private FakeAccess access;
    private TemporaryBlocksListener listener;
    private final Map<String, Block> cells = new HashMap<>();

    private final class FakeAccess implements TemporaryBlocksListener.Access {
        final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        final Set<Block> changed = new HashSet<>();
        final List<String> messages = new ArrayList<>();
        TemporaryBlocksMechanic config;
        Predicate<Block> allow = block -> true;
        boolean confirm = true, owns = true;
        int tick = 10, attempts, rollbacks;
        long now = 1000, expiresAt;
        Block water;
        UUID operation;
        public String id(ItemStack item) { return "wand"; }
        public TemporaryBlocksMechanic mechanic(String id) { return config; }
        public Object identity(ItemStack item) { return item; }
        public void later(Player p, Runnable action) { tasks.add(action); }
        public boolean owns(Block block) { return owns; }
        public Block waterTarget(Player p) { return water; }
        public boolean place(Player p, Block block, Block against, ItemStack item, TemporaryBlocksMechanic mechanic,
                             UUID operation, long expiry) {
            attempts++;
            this.operation = operation;
            this.expiresAt = expiry;
            if (!allow.test(block)) return false;
            return changed.add(block);
        }
        public void rollback(UUID id) { rollbacks++; changed.clear(); }
        public boolean confirms(Block block, UUID id) { return confirm && changed.contains(block); }
        public int tick() { return tick; }
        public long now() { return now; }
        public void message(Player p, String key, Object... args) { messages.add(key); }
        void finish() { while (!tasks.isEmpty()) tasks.remove().run(); }
        void next() { tick++; now++; }
    }

    @BeforeEach void setup() {
        cells.clear();
        world = mock(World.class);
        when(world.getUID()).thenReturn(UUID.randomUUID());
        when(world.getName()).thenReturn("farmwelt");
        when(world.getMinHeight()).thenReturn(-64);
        when(world.getMaxHeight()).thenReturn(320);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenAnswer(call -> cell(call.getArgument(0), call.getArgument(1), call.getArgument(2)));
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.getWorld()).thenReturn(world);
        when(player.getFacing()).thenReturn(BlockFace.NORTH);
        inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        held = new Stack();
        when(inventory.getItemInMainHand()).thenReturn(held);
        clicked = cell(0, 64, 0);
        access = new FakeAccess();
        configure(TemporaryBlocksMechanic.Mode.REPLACE, 3, 4, limits());
        listener = new TemporaryBlocksListener(access);
    }
    private Block cell(int x, int y, int z) {
        String key = x + "/" + y + "/" + z;
        if (cells.containsKey(key)) return cells.get(key);
        Block block = mock(Block.class);
        cells.put(key, block);
        when(block.getWorld()).thenReturn(world);
        when(block.getX()).thenReturn(x);
        when(block.getY()).thenReturn(y);
        when(block.getZ()).thenReturn(z);
        when(block.getRelative(any(BlockFace.class))).thenAnswer(call -> {
            BlockFace face = call.getArgument(0);
            return cell(x + face.getModX(), y + face.getModY(), z + face.getModZ());
        });
        return block;
    }
    private MechanicLimits limits() {
        var config = new YamlConfiguration();
        config.set("uses.max", 3);
        config.set("uses.on_empty", "keep");
        return MechanicLimits.fromSection(config);
    }
    private void configure(TemporaryBlocksMechanic.Mode mode, int size, int limit, MechanicLimits limits) {
        access.config = new TemporaryBlocksMechanic(mode, Material.ICE, mode == TemporaryBlocksMechanic.Mode.REPLACE
            ? Set.of(Material.STONE) : Set.of(), TemporaryBlocksMechanic.Shape.PLATFORM, size, limit, 10, 5, limits);
    }
    private PlayerInteractEvent event(Action action, EquipmentSlot slot) {
        return new PlayerInteractEvent(player, action, held, action == Action.RIGHT_CLICK_BLOCK ? clicked : null, BlockFace.UP, slot);
    }
    private PlayerInteractEvent click() {
        var event = event(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.HAND);
        listener.onInteract(event);
        return event;
    }
    private void noDebit() {
        verify(inventory, never()).setItemInMainHand(any());
        assertTrue(held.values.isEmpty());
        assertFalse(access.messages.contains("success"));
    }
    @Test void boundedActivationCostsOneUseRegardlessOfNumberOfSuccessfulPositions() {
        var event = click();
        assertEquals(Event.Result.DENY, event.useItemInHand());
        assertTrue(access.changed.isEmpty());
        noDebit();
        access.finish();
        assertEquals(4, access.changed.size());
        assertEquals(11000, access.expiresAt);
        var written = org.mockito.ArgumentCaptor.forClass(ItemStack.class);
        verify(inventory).setItemInMainHand(written.capture());
        assertEquals(2, access.config.limits().getUses(written.getValue()));
        assertTrue(held.values.isEmpty());
        access.next();
        click();
        assertTrue(access.tasks.isEmpty());
        assertTrue(access.messages.contains("cooldown"));
    }
    @Test void protectedOrUnchangedPositionsAreSkippedAndZeroSuccessDoesNotStartCooldown() {
        access.allow = block -> false;
        click();
        access.finish();
        assertEquals(9, access.attempts);
        noDebit();
        access.next();
        access.allow = block -> true;
        click();
        access.finish();
        assertEquals(4, access.changed.size());
        verify(inventory).setItemInMainHand(any());
    }
    @Test void partialSuccessContinuesPastRejectedCandidatesUntilBlockLimit() {
        access.allow = block -> block.getX() >= 0;
        click();
        access.finish();
        assertEquals(4, access.changed.size());
        assertTrue(access.changed.stream().allMatch(block -> block.getX() >= 0));
        verify(inventory).setItemInMainHand(any());
    }
    @Test void lostWorldConfirmationDoesNotCharge() {
        access.confirm = false;
        click();
        access.finish();
        noDebit();
    }
    @Test void sameTickBlockAirAndOffhandDuplicatesDoNotQueueASecondActivation() {
        var first = click();
        listener.onInteract(first);
        listener.onInteract(event(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.OFF_HAND));
        listener.onInteract(event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND));
        assertEquals(1, access.tasks.size());
        access.finish();
        assertEquals(4, access.attempts);
        verify(inventory).setItemInMainHand(any());
    }
    @Test void placeModeStartsOnAdjacentAirLayerAndNeverTheClickedSupport() {
        configure(TemporaryBlocksMechanic.Mode.PLACE, 3, 9, limits());
        click();
        access.finish();
        assertEquals(9, access.changed.size());
        assertTrue(access.changed.stream().allMatch(block -> block.getY() == 65));
        assertFalse(access.changed.contains(clicked));
    }
    @Test void replacementWaterRaytraceCanStartOnAirInteraction() {
        access.config = new TemporaryBlocksMechanic(TemporaryBlocksMechanic.Mode.REPLACE, Material.ICE, Set.of(Material.WATER),
            TemporaryBlocksMechanic.Shape.PLATFORM, 1, 1, 10, 0, limits());
        access.water = cell(4, 63, 4);
        var event = event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND);
        event.setUseItemInHand(Event.Result.DEFAULT);
        listener.onInteract(event);
        access.finish();
        assertEquals(Set.of(access.water), access.changed);
    }
    @Test void emptyUsesWorldFilterAndPreDeniedInteractionsCostNothing() {
        var denied = event(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.HAND);
        denied.setUseInteractedBlock(Event.Result.DENY);
        listener.onInteract(denied);
        assertTrue(access.tasks.isEmpty());
        MechanicLimits limits = limits();
        for (int i = 0; i < 3; i++) limits.tryUse(held);
        configure(TemporaryBlocksMechanic.Mode.PLACE, 3, 9, limits);
        click();
        assertTrue(access.tasks.isEmpty());
        held.values.clear();
        access.next();
        var yaml = new YamlConfiguration();
        yaml.set("worlds.deny", List.of("farmwelt"));
        configure(TemporaryBlocksMechanic.Mode.PLACE, 3, 9, MechanicLimits.fromSection(yaml));
        click();
        assertTrue(access.tasks.isEmpty());
        noDebit();
    }
    @Test void changedItemAfterFirstWriteRollsBackTheActivationAndNeverChargesAReplacement() {
        Stack replacement = held.clone();
        access.allow = block -> {
            when(inventory.getItemInMainHand()).thenReturn(replacement);
            return true;
        };
        click();
        access.finish();
        assertEquals(1, access.attempts);
        assertEquals(1, access.rollbacks);
        assertTrue(access.changed.isEmpty());
        noDebit();
    }
    @Test void logoutOrReloadBeforeCommitDoesNotPlaceAnything() {
        click();
        PlayerQuitEvent quit = mock(PlayerQuitEvent.class);
        when(quit.getPlayer()).thenReturn(player);
        listener.onQuit(quit);
        access.finish();
        assertEquals(0, access.attempts);
        access.next();
        click();
        access.config = null;
        access.finish();
        assertEquals(0, access.attempts);
        noDebit();
    }
    @Test void unloadedAndUnownedPositionsAreSkippedWithoutForcingLoads() {
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(false);
        click();
        access.finish();
        assertEquals(0, access.attempts);
        noDebit();
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        access.owns = false;
        access.next();
        click();
        access.finish();
        assertEquals(0, access.attempts);
        noDebit();
    }
    @Test void lateVanillaReenableDiscardsPendingActivation() {
        var event = click();
        event.setUseItemInHand(Event.Result.ALLOW);
        access.finish();
        assertEquals(0, access.attempts);
        noDebit();
    }

    @Test void jobRequirementIsRecheckedBeforeAnyPlacement() {
        var yaml = new YamlConfiguration();
        yaml.set("uses.max", 3);
        yaml.set("requires.job", "baumeister");
        yaml.set("requires.min_level", 20);
        try (var jobs = mockStatic(JobSystemHook.class)) {
            jobs.when(() -> JobSystemHook.normalize("baumeister")).thenReturn("baumeister");
            jobs.when(() -> JobSystemHook.isKnownJob("baumeister")).thenReturn(true);
            jobs.when(() -> JobSystemHook.meets(player, "baumeister", 0, 20)).thenReturn(true);
            configure(TemporaryBlocksMechanic.Mode.PLACE, 3, 9, MechanicLimits.fromSection(yaml));
            click();
            assertEquals(1, access.tasks.size());
            jobs.when(() -> JobSystemHook.meets(player, "baumeister", 0, 20)).thenReturn(false);
            access.finish();
            assertEquals(0, access.attempts);
            noDebit();
        }
    }
}
