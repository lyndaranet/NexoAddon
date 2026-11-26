package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.papermc.paper.event.entity.EntityMoveEvent;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wolf;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.MobPullMechanic.MobPullListener;
import zone.vao.nexoAddon.items.mechanics.MobPullMechanic.MobPullListener.Result;
import zone.vao.nexoAddon.utils.config.CombatLoaders;

class MobPullMechanicTest {
    private Player player;
    private PlayerInventory inventory;
    private World world;
    private Mob mob;
    private ItemStack held;
    private ItemStack used;
    private final AtomicReference<Vector> velocity = new AtomicReference<>(new Vector());

    @BeforeEach void setup() {
        world = mock(World.class);
        when(world.getName()).thenReturn("farmwelt");
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenAnswer(call -> new Location(world, 0, 64, 0));
        when(player.getEyeLocation()).thenAnswer(call -> new Location(world, 0, 65.6, 0));
        when(player.isOnline()).thenReturn(true);
        inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        held = mock(ItemStack.class);
        used = mock(ItemStack.class);
        when(held.clone()).thenReturn(used);
        when(inventory.getItemInMainHand()).thenReturn(held);
        mob = mock(Mob.class);
        when(mob.getUniqueId()).thenReturn(UUID.randomUUID());
        when(mob.getType()).thenReturn(EntityType.ZOMBIE);
        when(mob.getWorld()).thenReturn(world);
        when(mob.getLocation()).thenAnswer(call -> new Location(world, 0, 64, 8));
        when(mob.isValid()).thenReturn(true);
        when(mob.getHealth()).thenReturn(20.0);
        when(mob.hasAI()).thenReturn(true);
        when(mob.getPassengers()).thenReturn(List.of());
        when(mob.getScoreboardTags()).thenReturn(Set.of());
        when(mob.getWidth()).thenReturn(.6);
        when(mob.getHeight()).thenReturn(1.8);
        when(mob.getVelocity()).thenAnswer(call -> velocity.get().clone());
        doAnswer(call -> { velocity.set(((Vector) call.getArgument(0)).clone()); return null; }).when(mob).setVelocity(any());
    }

    private MobPullMechanic mechanic(MechanicLimits limits) {
        return new MobPullMechanic(16, 1.2, 2, 2, Set.of(EntityType.ZOMBIE), 5, limits);
    }
    private Result activate(MobPullListener listener, MobPullMechanic mechanic, int tick, long now) {
        return listener.activate(player, "wand", held, mechanic, mob, tick, now);
    }
    private static MechanicLimits limits() throws Exception {
        YamlConfiguration section = new YamlConfiguration();
        section.loadFromString("uses:\n  max: 3\n  on_empty: keep");
        return MechanicLimits.fromSection(section);
    }
    private static void usesOn(ItemStack stack, Map<NamespacedKey, Object> values) {
        ItemMeta meta = mock(ItemMeta.class);
        PersistentDataContainer pdc = mock(PersistentDataContainer.class, call -> switch (call.getMethod().getName()) {
            case "getOrDefault" -> values.getOrDefault(call.getArgument(0), call.getArgument(2));
            case "set" -> { values.put(call.getArgument(0), call.getArgument(2)); yield null; }
            default -> RETURNS_DEFAULTS.answer(call);
        });
        when(meta.getPersistentDataContainer()).thenReturn(pdc);
        when(stack.getItemMeta()).thenReturn(meta);
        when(stack.getType()).thenReturn(Material.STICK);
    }

    @Test void successBooksExactlyOneUseAndCooldownAndDuplicateTickDoesNotReenter() throws Exception {
        Map<NamespacedKey, Object> original = new HashMap<>(), staged = new HashMap<>();
        usesOn(held, original);
        usesOn(used, staged);
        MechanicLimits limits = limits();
        MobPullListener listener = new MobPullListener((p, m, f, t) -> true);
        assertEquals(Result.SUCCESS, activate(listener, mechanic(limits), 10, 1000));
        assertEquals(2, limits.getUses(used));
        assertTrue(original.isEmpty());
        verify(inventory).setItemInMainHand(used);
        verify(mob).setVelocity(new Vector(0, 0, -1.2));
        assertEquals(Result.DUPLICATE, activate(listener, mechanic(limits), 10, 1001));
        assertEquals(Result.COOLDOWN, activate(listener, mechanic(limits), 11, 1001));
        verify(mob, times(1)).setVelocity(any());
    }
    @Test void deniedOrThrowingProtectionDoesNotBookUseOrCooldown() throws Exception {
        for (boolean throwsError : new boolean[]{false, true}) {
            usesOn(held, new HashMap<>());
            Map<NamespacedKey, Object> staged = new HashMap<>();
            usesOn(used, staged);
            boolean[] allow = {false};
            MobPullListener listener = new MobPullListener((p, m, f, t) -> {
                if (allow[0]) return true;
                if (throwsError) throw new IllegalStateException("Provider failed");
                return false;
            });
            assertEquals(Result.DENIED, activate(listener, mechanic(limits()), 1, 1000));
            verify(inventory, never()).setItemInMainHand(any());
            verify(mob, never()).setVelocity(any());
            allow[0] = true;
            assertEquals(Result.SUCCESS, activate(listener, mechanic(limits()), 2, 1001));
            clearInvocations(inventory, mob);
        }
    }
    @Test void failedVelocitySetterDoesNotBookUseOrCooldown() throws Exception {
        usesOn(held, new HashMap<>());
        usesOn(used, new HashMap<>());
        MobPullListener listener = new MobPullListener((p, m, f, t) -> true);
        doThrow(new IllegalStateException("Move rejected")).when(mob).setVelocity(any());
        assertEquals(Result.FAILED, activate(listener, mechanic(limits()), 1, 1000));
        verify(inventory, never()).setItemInMainHand(any());
        doAnswer(call -> { velocity.set(call.getArgument(0)); return null; }).when(mob).setVelocity(any());
        assertEquals(Result.SUCCESS, activate(listener, mechanic(limits()), 2, 1001));
    }
    @Test void ignoredImpulseIsNotCharged() throws Exception {
        usesOn(held, new HashMap<>());
        usesOn(used, new HashMap<>());
        MobPullListener listener = new MobPullListener((p, m, f, t) -> true);
        doNothing().when(mob).setVelocity(any());
        assertEquals(Result.FAILED, activate(listener, mechanic(limits()), 1, 1000));
        verify(inventory, never()).setItemInMainHand(any());
    }

    @Test void evenTinyIgnoredImpulseNearMinimumDoesNotCountAsSuccess() {
        MobPullListener listener = new MobPullListener((p, m, f, t) -> true);
        when(mob.getLocation()).thenReturn(new Location(world, 0, 64, 2.00001));
        doNothing().when(mob).setVelocity(any());
        assertEquals(Result.FAILED, activate(listener, mechanic(MechanicLimits.NONE), 1, 1000));
        verify(inventory, never()).setItemInMainHand(any());
    }
    @Test void rangeMinimumAndAllowlistRejectWithoutImpulse() {
        MobPullListener listener = new MobPullListener((p, m, f, t) -> true);
        when(mob.getLocation()).thenReturn(new Location(world, 0, 64, 16.01));
        assertEquals(Result.NO_TARGET, activate(listener, mechanic(MechanicLimits.NONE), 1, 1000));
        when(mob.getLocation()).thenReturn(new Location(world, 0, 64, 2));
        assertEquals(Result.NO_TARGET, activate(listener, mechanic(MechanicLimits.NONE), 2, 1001));
        when(mob.getLocation()).thenReturn(new Location(world, 0, 64, 8));
        when(mob.getType()).thenReturn(EntityType.SKELETON);
        assertEquals(Result.NO_TARGET, activate(listener, mechanic(MechanicLimits.NONE), 3, 1002));
        verify(mob, never()).setVelocity(any());
    }
    @Test void foreignPlotInMiddleOfPathPreventsImpulse() {
        MobPullListener listener = new MobPullListener((p, m, from, to) -> MobPullPlanner.corridor(from.toVector(), to.toVector(),
            m.getWidth(), m.getHeight()).stream().noneMatch(cell -> cell.z() == 4));
        assertEquals(Result.DENIED, activate(listener, mechanic(MechanicLimits.NONE), 1, 1000));
        verify(mob, never()).setVelocity(any());
    }
    @Test void protectedTamedNamedStackedAndSpecialMobsAreExcluded() {
        Wolf wolf = mock(Wolf.class);
        when(wolf.isValid()).thenReturn(true);
        when(wolf.getHealth()).thenReturn(20.0);
        when(wolf.hasAI()).thenReturn(true);
        when(wolf.getScoreboardTags()).thenReturn(Set.of());
        when(wolf.getPassengers()).thenReturn(List.of());
        when(wolf.isTamed()).thenReturn(true);
        assertFalse(MobPullMechanic.eligible(wolf));
        when(mob.isInvulnerable()).thenReturn(true);
        assertFalse(MobPullMechanic.eligible(mob));
        when(mob.isInvulnerable()).thenReturn(false);
        when(mob.getScoreboardTags()).thenReturn(Set.of("stacked"));
        assertFalse(MobPullMechanic.eligible(mob));
        when(mob.getScoreboardTags()).thenReturn(Set.of());
        when(mob.customName()).thenReturn(net.kyori.adventure.text.Component.text("Pet"));
        assertFalse(MobPullMechanic.eligible(mob));
        when(mob.customName()).thenReturn(null);
        when(mob.getType()).thenReturn(EntityType.WITHER);
        assertFalse(MobPullMechanic.eligible(mob));
    }
    @Test void rayCannotSelectEntityBehindBlock() {
        var block = mock(org.bukkit.block.Block.class);
        when(world.rayTrace(any(Location.class), any(), anyDouble(), any(), anyBoolean(), anyDouble(), any()))
            .thenReturn(new RayTraceResult(new Vector(0, 65, 3), block, org.bukkit.block.BlockFace.NORTH));
        assertNull(MobPullListener.selectTarget(player, 16));
    }
    @Test void rayReturnsExactlyOneMobAndDoesNotLookThroughPlayers() {
        when(world.rayTrace(any(Location.class), any(), anyDouble(), any(), anyBoolean(), anyDouble(), any()))
            .thenReturn(new RayTraceResult(new Vector(0, 65, 8), mob));
        assertSame(mob, MobPullListener.selectTarget(player, 16));
        when(world.rayTrace(any(Location.class), any(), anyDouble(), any(), anyBoolean(), anyDouble(), any()))
            .thenAnswer(call -> {
                Predicate<Entity> filter = call.getArgument(6);
                assertFalse(filter.test(player));
                assertTrue(filter.test(mob));
                return new RayTraceResult(new Vector(0, 65, 3), mock(Player.class));
            });
        assertNull(MobPullListener.selectTarget(player, 16));
    }
    @Test void forbiddenWorldAndEmptyUsesPreventImpulse() throws Exception {
        YamlConfiguration section = new YamlConfiguration();
        section.loadFromString("worlds:\n  deny: [farmwelt]");
        MobPullListener listener = new MobPullListener((p, m, f, t) -> true);
        assertEquals(Result.DENIED, activate(listener, mechanic(MechanicLimits.fromSection(section)), 1, 1000));
        Map<NamespacedKey, Object> empty = new HashMap<>();
        empty.put(new NamespacedKey("nexoaddon", "limits_uses"), 0);
        usesOn(held, empty);
        assertEquals(Result.EMPTY, activate(listener, mechanic(limits()), 2, 1001));
        verify(mob, never()).setVelocity(any());
    }
    @Test void actualYamlLoadsThroughExistingLoader() throws Exception {
        YamlConfiguration config;
        try (var reader = new InputStreamReader(getClass().getResourceAsStream("/mob-pull.yml"), StandardCharsets.UTF_8)) {
            config = YamlConfiguration.loadConfiguration(reader);
        }
        var load = CombatLoaders.class.getDeclaredMethod("loadMobPullMechanic",
            org.bukkit.configuration.ConfigurationSection.class, Mechanics.class);
        load.setAccessible(true);
        Mechanics mechanics = new Mechanics("mob_pull_wand");
        load.invoke(null, config.getConfigurationSection("mob_pull_wand"), mechanics);
        MobPullMechanic mechanic = mechanics.getMobPullMechanic();
        assertNotNull(mechanic);
        assertEquals(16, mechanic.range());
        assertEquals(1.2, mechanic.strength());
        assertEquals(2, mechanic.minDistance());
        assertEquals(2, mechanic.maxVelocity());
        assertEquals(5, mechanic.cooldownSeconds());
        assertEquals(Set.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.COW), mechanic.entities());
        assertTrue(mechanic.limits().hasUses());
    }

    @Test void movementGuardStopsDeniedBoundaryCrossingAndProtectionErrors() {
        for (boolean throwsError : new boolean[]{false, true}) {
            boolean[] allowed = {true};
            MobPullListener listener = new MobPullListener((p, m, f, t) -> {
                if (allowed[0]) return true;
                if (throwsError) throw new IllegalStateException("Provider unavailable");
                return false;
            });
            assertEquals(Result.SUCCESS, activate(listener, mechanic(MechanicLimits.NONE), 10, 1000));
            allowed[0] = false;
            EntityMoveEvent event = new EntityMoveEvent(mob, new Location(world, 0, 64, 8), new Location(world, 0, 64, 7));
            try (var bukkit = mockStatic(Bukkit.class)) {
                bukkit.when(Bukkit::getCurrentTick).thenReturn(11);
                bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(player)).thenReturn(true);
                listener.onMove(event);
            }
            assertTrue(event.isCancelled());
            assertEquals(new Vector(), velocity.get());
        }
    }

    @Test void movementGuardStopsOvershootAcrossMinimumDistance() {
        MobPullListener listener = new MobPullListener((p, m, f, t) -> true);
        assertEquals(Result.SUCCESS, activate(listener, mechanic(MechanicLimits.NONE), 10, 1000));
        EntityMoveEvent event = new EntityMoveEvent(mob, new Location(world, 0, 64, 3), new Location(world, 0, 64, -3));
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getCurrentTick).thenReturn(11);
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(player)).thenReturn(true);
            listener.onMove(event);
        }
        assertTrue(event.isCancelled());
        assertEquals(new Vector(), velocity.get());
    }

    @Test void authorizedMovementContinuesWithoutAdditionalUse() {
        MobPullListener listener = new MobPullListener((p, m, f, t) -> true);
        assertEquals(Result.SUCCESS, activate(listener, mechanic(MechanicLimits.NONE), 10, 1000));
        EntityMoveEvent event = new EntityMoveEvent(mob, new Location(world, 0, 64, 8), new Location(world, 0, 64, 7));
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getCurrentTick).thenReturn(11);
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(player)).thenReturn(true);
            listener.onMove(event);
        }
        assertFalse(event.isCancelled());
        assertEquals(new Vector(0, 0, -1.2), velocity.get());
        verify(inventory, never()).setItemInMainHand(any());
    }

    @Test void rejectedStopKeepsGuardActiveForFollowingMovement() {
        boolean[] allow = {true};
        MobPullListener listener = new MobPullListener((p, m, f, t) -> allow[0]);
        assertEquals(Result.SUCCESS, activate(listener, mechanic(MechanicLimits.NONE), 10, 1000));
        allow[0] = false;
        doNothing().when(mob).setVelocity(any());
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getCurrentTick).thenReturn(11);
            bukkit.when(() -> Bukkit.isOwnedByCurrentRegion(player)).thenReturn(true);
            for (int i = 0; i < 2; i++) {
                var event = new EntityMoveEvent(mob, new Location(world, 0, 64, 8), new Location(world, 0, 64, 7));
                listener.onMove(event);
                assertTrue(event.isCancelled());
            }
        }
    }
}
