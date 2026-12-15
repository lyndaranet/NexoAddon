package zone.vao.nexoAddon.items.furniture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import zone.vao.nexoAddon.items.mechanics.BeamCore;
import zone.vao.nexoAddon.items.mechanics.BeamMechanic;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;
import zone.vao.nexoAddon.utils.ItemProtection;
import zone.vao.nexoAddon.utils.Messages;

class FurnitureAbilityTest {
    private static final BeamMechanic BEAM = new BeamMechanic("right_click", 0, 12, 0.4, 0.4, true, false, 0.0, 0.0,
        List.of(), List.of(), List.of(), 0.0, new BeamMechanic.BeamConditions(false, 100, ""),
        List.of(new BeamMechanic.BeamSegment(0, 100, Particle.CRIT, 1)), null, null, null);

    private static FurnitureAbilityTrigger trigger(final int cooldown, final FurnitureAbilityTrigger.Origin from,
                                                   final FurnitureAbilityTrigger.Offset offset) {
        return new FurnitureAbilityTrigger(FurnitureAbilityTrigger.Ability.BEAM,
            FurnitureAbilityTrigger.Click.RIGHT_CLICK, cooldown, from, offset, 20, 100, null, MechanicLimits.NONE, BEAM);
    }

    private static Player player() {
        final Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        return player;
    }

    private static ItemDisplay furniture(final World world, final double yaw) {
        final ItemDisplay display = mock(ItemDisplay.class);
        when(display.getUniqueId()).thenReturn(UUID.randomUUID());
        when(display.getLocation()).thenReturn(new Location(world, 10, 64, 10, (float) yaw, 0));
        return display;
    }

    // ----------------------------------------------------------------- Geometrie

    @Test
    void frontFollowsMinecraftYaw() {
        assertEquals(1.0, FurnitureGeometry.front(0).z(), 1e-9);
        assertEquals(-1.0, FurnitureGeometry.front(90).x(), 1e-9);
        assertEquals(-1.0, FurnitureGeometry.front(180).z(), 1e-9);
        assertEquals(1.0, FurnitureGeometry.front(270).x(), 1e-9);
    }

    @Test
    void offsetRotatesWithTheFurnitureYaw() {
        final var south = FurnitureGeometry.start(10, 64, 10, 0, 1, 2, 3);
        assertEquals(9, south.x(), 1e-9);  // right of a south-facing furniture is -X
        assertEquals(66, south.y(), 1e-9);
        assertEquals(13, south.z(), 1e-9); // forward is +Z
        final var west = FurnitureGeometry.start(10, 64, 10, 90, 1, 2, 3);
        assertEquals(7, west.x(), 1e-9);   // forward is -X
        assertEquals(9, west.z(), 1e-9);   // right of a west-facing furniture is -Z
        final var none = FurnitureGeometry.start(10, 64, 10, 123, 0, 0, 0);
        assertEquals(10, none.x(), 1e-9);
        assertEquals(10, none.z(), 1e-9);
    }

    // ------------------------------------------------------------ Cooldown & Start

    private interface Run { void run(FurnitureAbilityListener listener, MockedStatic<BeamCore> core); }

    private static void withMocks(final Run run) {
        try (MockedStatic<BeamCore> core = mockStatic(BeamCore.class);
             MockedStatic<ItemProtection> protection = mockStatic(ItemProtection.class);
             MockedStatic<Messages> messages = mockStatic(Messages.class)) {
            protection.when(() -> ItemProtection.canInteract(any(Player.class), any(Location.class))).thenReturn(true);
            core.when(() -> BeamCore.conditionsMet(any(Player.class), any(BeamMechanic.class))).thenReturn(true);
            run.run(new FurnitureAbilityListener(), core);
        }
    }

    private static void verifyExecuted(final MockedStatic<BeamCore> core, final int times) {
        core.verify(() -> BeamCore.execute(any(Player.class), any(BeamMechanic.class), any(Location.class),
            any(Vector.class), any(BeamCore.Limits.class)), times(times));
    }

    @Test
    void cooldownIsKeptPerPlayerAndPerFurnitureInstance() {
        withMocks((listener, core) -> {
            final World world = mock(World.class);
            final Player alice = player();
            final Player bob = player();
            final ItemDisplay lamp = furniture(world, 0);
            final ItemDisplay other = furniture(world, 0);
            final var config = trigger(60, FurnitureAbilityTrigger.Origin.FURNITURE_FRONT,
                FurnitureAbilityTrigger.Offset.NONE);

            listener.trigger(alice, lamp, config);
            listener.trigger(alice, lamp, config);  // same player, same instance: cooling down
            verifyExecuted(core, 1);
            listener.trigger(alice, other, config); // same player, other instance: independent
            listener.trigger(bob, lamp, config);    // other player, same instance: independent
            verifyExecuted(core, 3);
        });
    }

    @Test
    void quittingClearsThePlayersCooldowns() {
        withMocks((listener, core) -> {
            final World world = mock(World.class);
            final Player alice = player();
            final ItemDisplay lamp = furniture(world, 0);
            final var config = trigger(60, FurnitureAbilityTrigger.Origin.FURNITURE_FRONT,
                FurnitureAbilityTrigger.Offset.NONE);
            listener.trigger(alice, lamp, config);
            listener.onQuit(new PlayerQuitEvent(alice, net.kyori.adventure.text.Component.empty(),
                PlayerQuitEvent.QuitReason.DISCONNECTED));
            listener.trigger(alice, lamp, config);
            verifyExecuted(core, 2);
        });
    }

    @Test
    void zeroCooldownNeverBlocks() {
        withMocks((listener, core) -> {
            final Player alice = player();
            final ItemDisplay lamp = furniture(mock(World.class), 0);
            final var config = trigger(0, FurnitureAbilityTrigger.Origin.FURNITURE_FRONT,
                FurnitureAbilityTrigger.Offset.NONE);
            listener.trigger(alice, lamp, config);
            listener.trigger(alice, lamp, config);
            verifyExecuted(core, 2);
        });
    }

    @Test
    void startUsesTheRotatedOffsetAndTheCapsAreHandedToTheCore() {
        withMocks((listener, core) -> {
            final World world = mock(World.class);
            final ItemDisplay lamp = furniture(world, 90);
            listener.trigger(player(), lamp, trigger(0, FurnitureAbilityTrigger.Origin.FURNITURE_FRONT,
                new FurnitureAbilityTrigger.Offset(0, 1, 2)));
            final var start = ArgumentCaptor.forClass(Location.class);
            final var direction = ArgumentCaptor.forClass(Vector.class);
            final var limits = ArgumentCaptor.forClass(BeamCore.Limits.class);
            core.verify(() -> BeamCore.execute(any(Player.class), eq(BEAM), start.capture(), direction.capture(),
                limits.capture()));
            assertEquals(8, start.getValue().getX(), 1e-9);
            assertEquals(65, start.getValue().getY(), 1e-9);
            assertEquals(10, start.getValue().getZ(), 1e-9);
            assertEquals(-1, direction.getValue().getX(), 1e-9);
            assertEquals(new BeamCore.Limits(20, 100, true), limits.getValue());
        });
    }

    @Test
    void eyeOfPlayerAimsAlongThePlayersLook() {
        withMocks((listener, core) -> {
            final Player alice = player();
            final Location eye = new Location(mock(World.class), 0, 65, 0, 0, 0);
            when(alice.getEyeLocation()).thenReturn(eye);
            listener.trigger(alice, furniture(mock(World.class), 0), trigger(0,
                FurnitureAbilityTrigger.Origin.EYE_OF_PLAYER, FurnitureAbilityTrigger.Offset.NONE));
            final var direction = ArgumentCaptor.forClass(Vector.class);
            core.verify(() -> BeamCore.execute(any(Player.class), any(BeamMechanic.class), any(Location.class),
                direction.capture(), any(BeamCore.Limits.class)));
            assertEquals(eye.getDirection(), direction.getValue());
        });
    }

    @Test
    void protectionDenialAndFailedConditionsStopBeforeAnyCostOrBeam() {
        withMocks((listener, core) -> {
            final Player alice = player();
            final ItemDisplay lamp = furniture(mock(World.class), 0);
            final var config = trigger(60, FurnitureAbilityTrigger.Origin.FURNITURE_FRONT,
                FurnitureAbilityTrigger.Offset.NONE);
            core.when(() -> BeamCore.conditionsMet(any(Player.class), any(BeamMechanic.class))).thenReturn(false);
            listener.trigger(alice, lamp, config);
            verifyExecuted(core, 0);
            core.when(() -> BeamCore.conditionsMet(any(Player.class), any(BeamMechanic.class))).thenReturn(true);
            listener.trigger(alice, lamp, config); // failed attempt did not start a cooldown
            verifyExecuted(core, 1);
        });
    }

    // ------------------------------------------------------------------ Config

    private static FurnitureAbilityTrigger parse(final String yaml) throws Exception {
        final YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(yaml);
        return FurnitureAbilityTrigger.fromSection(config, (ConfigurationSection section) -> BEAM);
    }

    @Test
    void defaultsAreSafe() throws Exception {
        final var parsed = parse("beam: {range: 10}\n");
        assertEquals(FurnitureAbilityTrigger.Click.RIGHT_CLICK, parsed.click());
        assertEquals(FurnitureAbilityTrigger.Origin.FURNITURE_FRONT, parsed.from());
        assertEquals(FurnitureAbilityTrigger.DEFAULT_MAX_RANGE, parsed.maxRange());
        assertEquals(FurnitureAbilityTrigger.DEFAULT_MAX_PARTICLES, parsed.maxParticles());
        assertEquals(0, parsed.cooldownSeconds());
        assertEquals(FurnitureAbilityTrigger.Offset.NONE, parsed.offset());
    }

    @Test
    void readsAllKeys() throws Exception {
        final var parsed = parse("""
            trigger: shift_right_click
            cooldown: 5
            from: eye_of_player
            offset: {x: 0.5, y: 1.2, z: -0.4}
            max_range: 16
            max_particles_per_trigger: 50
            permission: lyndara.lamp
            beam: {range: 10}
            """);
        assertEquals(FurnitureAbilityTrigger.Click.SHIFT_RIGHT_CLICK, parsed.click());
        assertEquals(5, parsed.cooldownSeconds());
        assertEquals(new FurnitureAbilityTrigger.Offset(0.5, 1.2, -0.4), parsed.offset());
        assertEquals(16, parsed.maxRange());
        assertEquals(50, parsed.maxParticles());
        assertEquals("lyndara.lamp", parsed.permission());
    }

    @Test
    void absurdLimitsAndUnsupportedKeysAreRejected() {
        for (final String bad : List.of("max_range: 500", "max_range: 0", "max_range: abc",
            "max_particles_per_trigger: 100000", "trigger: left_click", "from: ceiling", "ability: teleport",
            "offset: {x: 99}", "uses: {max: 3}")) {
            final var error = assertThrows(IllegalArgumentException.class,
                () -> parse(bad + "\nbeam: {range: 10}\n"), bad);
            assertTrue(error.getMessage().length() > 5, bad);
        }
        assertThrows(IllegalArgumentException.class, () -> parse("cooldown: 5\n"), "beam block is required");
    }
}
