package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static zone.vao.nexoAddon.items.mechanics.BlockStateMechanic.Operation.CYCLE_AXIS;
import static zone.vao.nexoAddon.items.mechanics.BlockStateMechanic.Operation.ROTATE_FACING;
import static zone.vao.nexoAddon.items.mechanics.BlockStateMechanic.Operation.TOGGLE_OPEN;
import static zone.vao.nexoAddon.items.mechanics.BlockStateTestSupport.Cell;
import static zone.vao.nexoAddon.items.mechanics.BlockStateTestSupport.Stack;
import static zone.vao.nexoAddon.items.mechanics.BlockStateTestSupport.door;
import static zone.vao.nexoAddon.items.mechanics.BlockStateTestSupport.stairs;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Stairs;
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

class BlockStateListenerTest {
    private Player player;
    private PlayerInventory inventory;
    private World world;
    private Cell cell;
    private Stack held;
    private BlockStateListener listener;
    private FakeAccess access;
    private class FakeAccess implements BlockStateListener.Access {
        final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        final List<String> messages = new ArrayList<>();
        BlockStateMechanic mechanic;
        boolean vanilla = true, owns = true, failFeedback;
        int tick = 10, queries;
        long now = 1000;
        BiPredicate<Player, List<Block>> authorize = (p, b) -> true;
        public String itemId(ItemStack item) { return "wand"; }
        public BlockStateMechanic mechanic(String id) { return mechanic; }
        public Object identity(ItemStack item) { return item; }
        public void later(Player p, Runnable action) { tasks.add(action); }
        public boolean vanilla(Block block) { return vanilla; }
        public boolean mayModify(Player p, List<Block> blocks) { queries++; return authorize.test(p, blocks); }
        public boolean owns(Block block) { return owns; }
        public int tick() { return tick; }
        public long now() { return now; }
        public void message(Player p, String key, Object... args) {
            messages.add(key);
            if (failFeedback) throw new IllegalStateException("feedback unavailable");
        }
        void finish() { while (!tasks.isEmpty()) tasks.remove().run(); }
        void nextClick() { tick++; now++; }
    }

    @BeforeEach void setup() {
        world = mock(World.class);
        when(world.getName()).thenReturn("plots");
        when(world.getMinHeight()).thenReturn(-64);
        when(world.getMaxHeight()).thenReturn(320);
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getWorld()).thenReturn(world);
        when(player.isOnline()).thenReturn(true);
        inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        held = new Stack();
        when(inventory.getItemInMainHand()).thenReturn(held);
        cell = new Cell(world, 64, stairs().make());
        access = new FakeAccess();
        configure(ROTATE_FACING, Set.of(Material.OAK_STAIRS), limits());
        listener = new BlockStateListener(access);
    }

    private MechanicLimits limits() {
        var yaml = new YamlConfiguration();
        yaml.set("uses.max", 3);
        yaml.set("uses.on_empty", "keep");
        return MechanicLimits.fromSection(yaml);
    }
    private void configure(BlockStateMechanic.Operation op, Set<Material> materials, MechanicLimits limits) {
        access.mechanic = new BlockStateMechanic(op, materials, 5, limits);
    }
    private PlayerInteractEvent event(Action action, EquipmentSlot hand) {
        return new PlayerInteractEvent(player, action, held, action == Action.RIGHT_CLICK_AIR ? null : cell.block,
            BlockFace.UP, hand);
    }
    private PlayerInteractEvent click() {
        var event = event(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.HAND);
        listener.onInteract(event);
        return event;
    }
    private void uncharged() {
        verify(inventory, never()).setItemInMainHand(any());
        assertTrue(held.values.isEmpty());
        assertFalse(access.messages.contains("success"));
    }
    private void assertSuccess() {
        assertEquals(BlockFace.EAST, ((Stairs) cell.state.get()).getFacing());
        var written = org.mockito.ArgumentCaptor.forClass(ItemStack.class);
        verify(inventory).setItemInMainHand(written.capture());
        assertEquals(2, access.mechanic.limits().getUses(written.getValue()));
        assertTrue(held.values.isEmpty());
        assertTrue(access.messages.contains("success"));
    }

    @Test void oneClickChangesOnceAfterDispatchAndBooksOneUseAndCooldown() {
        var event = click();
        assertEquals(Event.Result.DENY, event.useInteractedBlock());
        assertEquals(Event.Result.DENY, event.useItemInHand());
        verify(cell.block, never()).setBlockData(any(), anyBoolean());
        uncharged();
        listener.onInteract(event);
        listener.onInteract(event(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.HAND));
        var offhand = event(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.OFF_HAND);
        listener.onInteract(offhand);
        var air = event(Action.RIGHT_CLICK_AIR, EquipmentSlot.HAND);
        listener.onInteract(air);
        assertEquals(Event.Result.DENY, offhand.useInteractedBlock());
        assertEquals(Event.Result.DENY, air.useItemInHand());
        assertEquals(1, access.tasks.size());
        access.finish();
        assertSuccess();
        assertEquals(2, access.queries);
        access.nextClick();
        click();
        assertTrue(access.tasks.isEmpty());
        assertTrue(access.messages.contains("cooldown"));
        verify(cell.block, times(1)).setBlockData(any(), eq(false));
    }

    @Test void eitherEventDenialBeforeFinalBoundaryPreventsWorldChangeAndDebit() {
        for (boolean itemDenial : new boolean[]{true, false}) {
            var event = event(Action.RIGHT_CLICK_BLOCK, EquipmentSlot.HAND);
            if (itemDenial) event.setUseItemInHand(Event.Result.DENY);
            else event.setUseInteractedBlock(Event.Result.DENY);
            listener.onInteract(event); // represents a HIGH/HIGHEST or earlier MONITOR refusal
        }
        assertTrue(access.tasks.isEmpty());
        uncharged();
        verify(cell.block, never()).setBlockData(any(), anyBoolean());
    }

    @Test void deniedProtectionDoesNotStartCooldownAndRetryCanSucceed() {
        access.authorize = (p, b) -> false;
        click();
        uncharged();
        assertTrue(access.tasks.isEmpty());
        access.authorize = (p, b) -> true;
        access.nextClick();
        click();
        access.finish();
        assertSuccess();
    }

    @Test void protectionIsRecheckedAfterDispatchAndFailuresDoNotCharge() {
        click();
        access.authorize = (p, b) -> { throw new IllegalStateException("protection failed"); };
        access.finish();
        uncharged();
        verify(cell.block, never()).setBlockData(any(), anyBoolean());
        access.authorize = (p, b) -> true;
        access.nextClick();
        click();
        access.finish();
        assertSuccess();
    }

    @Test void staleBlockOrNewSameIdExemplarDoesNotChargeOrOverwrite() {
        click();
        ((Stairs) cell.state.get()).setFacing(BlockFace.SOUTH);
        access.finish();
        uncharged();
        access.nextClick();
        cell.state.set(stairs().make());
        click();
        Stack replacement = held.clone(); // value equal, different concrete instance
        when(inventory.getItemInMainHand()).thenReturn(replacement);
        access.finish();
        uncharged();
        verify(cell.block, never()).setBlockData(any(), anyBoolean());
    }

    @Test void materialFilterCustomCarriersAndWrongPropertyAreNotCharged() {
        configure(ROTATE_FACING, Set.of(Material.OAK_LOG), limits());
        click();
        assertTrue(access.tasks.isEmpty());
        configure(ROTATE_FACING, Set.of(Material.OAK_STAIRS), limits());
        access.vanilla = false;
        click();
        access.vanilla = true;
        configure(CYCLE_AXIS, Set.of(Material.OAK_STAIRS), limits());
        click();
        assertTrue(access.tasks.isEmpty());
        uncharged();
    }

    @Test void ignoredWriteDoesNotBookCooldownAndRetrySucceeds() {
        doNothing().when(cell.block).setBlockData(any(), eq(false));
        click();
        access.finish();
        uncharged();
        doAnswer(call -> { cell.state.set(call.getArgument(0)); return null; })
            .when(cell.block).setBlockData(any(), eq(false));
        access.nextClick();
        click();
        access.finish();
        assertSuccess();
    }

    @Test void bothDoorHalvesMustBeAuthorizedBeforeAndAfterDispatch() {
        cell = new Cell(world, 64, door(Bisected.Half.BOTTOM).make());
        Cell upper = new Cell(world, 65, door(Bisected.Half.TOP).make());
        cell.above(upper);
        configure(TOGGLE_OPEN, Set.of(Material.OAK_DOOR), limits());
        access.authorize = (p, blocks) -> {
            assertEquals(List.of(cell.block, upper.block), blocks);
            return access.queries < 2;
        };
        click();
        access.finish();
        uncharged();
        assertFalse(((Door) cell.state.get()).isOpen());
        assertFalse(((Door) upper.state.get()).isOpen());
        access.authorize = (p, blocks) -> true;
        access.nextClick();
        click();
        access.finish();
        assertTrue(((Door) cell.state.get()).isOpen());
        assertTrue(((Door) upper.state.get()).isOpen());
        verify(inventory).setItemInMainHand(any());
    }

    @Test void emptyItemWorldFilterAndFailedRequirementDoNotChangeOrCharge() {
        var yaml = new YamlConfiguration();
        yaml.set("worlds.allow", List.of("farmwelt"));
        configure(ROTATE_FACING, Set.of(Material.OAK_STAIRS), MechanicLimits.fromSection(yaml));
        click();
        assertTrue(access.tasks.isEmpty());
        access.nextClick();
        MechanicLimits one = limits();
        for (int i = 0; i < 3; i++) one.tryUse(held);
        configure(ROTATE_FACING, Set.of(Material.OAK_STAIRS), one);
        click();
        assertTrue(access.tasks.isEmpty());
        assertTrue(access.messages.contains("empty"));
        held.values.clear();
        access.nextClick();
        yaml = new YamlConfiguration();
        yaml.set("requires.job", "baumeister");
        yaml.set("requires.min_level", 20);
        try (var jobs = mockStatic(JobSystemHook.class)) {
            jobs.when(() -> JobSystemHook.normalize("baumeister")).thenReturn("baumeister");
            jobs.when(() -> JobSystemHook.isKnownJob("baumeister")).thenReturn(true);
            configure(ROTATE_FACING, Set.of(Material.OAK_STAIRS), MechanicLimits.fromSection(yaml));
            click();
            assertTrue(access.tasks.isEmpty());
        }
        uncharged();
        verify(cell.block, never()).setBlockData(any(), anyBoolean());
    }

    @Test void reloadLogoutAndRegionLossInvalidateDeferredWork() {
        click();
        access.mechanic = null;
        access.finish();
        uncharged();
        configure(ROTATE_FACING, Set.of(Material.OAK_STAIRS), limits());
        access.nextClick();
        click();
        PlayerQuitEvent quit = mock(PlayerQuitEvent.class);
        when(quit.getPlayer()).thenReturn(player);
        listener.onQuit(quit);
        access.finish();
        uncharged();
        access.nextClick();
        click();
        access.owns = false;
        access.finish();
        uncharged();
    }

    @Test void successFeedbackFailureCannotUndoAlreadyChargedState() {
        click();
        access.failFeedback = true;
        access.finish();
        assertSuccess();
    }

    @Test void lastUseRespectsKeepDestroyAndConsumeWithoutTouchingOriginalStackBeforeSuccess() {
        for (String mode : List.of("keep", "destroy", "consume")) {
            setup();
            var yaml = new YamlConfiguration();
            yaml.set("uses.max", 1);
            yaml.set("uses.on_empty", mode);
            MechanicLimits limits = MechanicLimits.fromSection(yaml);
            configure(ROTATE_FACING, Set.of(Material.OAK_STAIRS), limits);
            held.amount = 3;
            click();
            uncharged();
            access.finish();
            var written = org.mockito.ArgumentCaptor.forClass(ItemStack.class);
            verify(inventory).setItemInMainHand(written.capture());
            assertEquals(mode.equals("destroy") ? 0 : mode.equals("consume") ? 2 : 3, written.getValue().getAmount());
            if (!mode.equals("destroy")) assertEquals(mode.equals("keep") ? 0 : 1, limits.getUses(written.getValue()));
            assertEquals(3, held.amount);
            assertTrue(held.values.isEmpty());
            assertEquals(BlockFace.EAST, ((Stairs) cell.state.get()).getFacing());
        }
    }

    @Test void unlimitedMechanicChangesStateWithoutInventoryWrite() {
        configure(ROTATE_FACING, Set.of(Material.OAK_STAIRS), MechanicLimits.NONE);
        click();
        access.finish();
        assertEquals(BlockFace.EAST, ((Stairs) cell.state.get()).getFacing());
        assertTrue(access.messages.contains("success"));
        verify(inventory, never()).setItemInMainHand(any());
    }

    @Test void failureOnSecondDoorHalfRollsBackAndDoesNotCharge() {
        cell = new Cell(world, 64, door(Bisected.Half.BOTTOM).make());
        Cell upper = new Cell(world, 65, door(Bisected.Half.TOP).make());
        cell.above(upper);
        configure(TOGGLE_OPEN, Set.of(Material.OAK_DOOR), limits());
        doThrow(new IllegalStateException("rejected")).when(upper.block).setBlockData(any(), eq(false));
        click();
        access.finish();
        uncharged();
        assertFalse(((Door) cell.state.get()).isOpen());
        assertFalse(((Door) upper.state.get()).isOpen());
    }

    @Test void worldChangeAndLateReenableOfVanillaInvalidatePendingActivation() {
        var event = click();
        event.setUseInteractedBlock(Event.Result.ALLOW);
        access.finish();
        uncharged();
        access.nextClick();
        click();
        when(player.getWorld()).thenReturn(mock(World.class));
        access.finish();
        uncharged();
        verify(cell.block, never()).setBlockData(any(), anyBoolean());
    }
}
