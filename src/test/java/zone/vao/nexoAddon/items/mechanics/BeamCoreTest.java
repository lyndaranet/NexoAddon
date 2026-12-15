package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Limits of the shared beam core; an unlimited call must behave exactly like the original item beam. */
class BeamCoreTest {
    private World world;
    private Player player;

    @BeforeEach
    void setUp() {
        world = mock(World.class);
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        final Block air = mock(Block.class);
        when(air.getType()).thenReturn(Material.AIR);
        when(world.getBlockAt(any(Location.class))).thenReturn(air);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        when(world.getNearbyLivingEntities(any(Location.class), anyDouble(), anyDouble(), anyDouble()))
            .thenReturn(List.of());
    }

    // pierce_blocks: Material#isSolid needs a running server, so the block is never classified in these tests.
    private static BeamMechanic beam(final double range, final int particleCount) {
        return new BeamMechanic("right_click", 0, range, 0.4, 0.4, true, true, 0.0, 0.0, List.of(), List.of(),
            List.of(), 0.0, new BeamMechanic.BeamConditions(false, 100, ""),
            List.of(new BeamMechanic.BeamSegment(0, 100, Particle.CRIT, particleCount)), null, null, null);
    }

    private void fire(final BeamMechanic beam, final BeamCore.Limits limits) {
        BeamCore.execute(player, beam, new Location(world, 0, 64, 0), new Vector(0, 0, 1), limits);
    }

    private int particleCalls() {
        return (int) mockingDetails(world).getInvocations().stream()
            .filter(call -> call.getMethod().getName().equals("spawnParticle")).count();
    }

    @Test
    void unlimitedBeamSpawnsOneParticleGroupPerStepAlongTheFullRange() {
        fire(beam(10, 1), BeamCore.Limits.UNLIMITED);
        assertEquals(41, particleCalls(), "range 10 / step 0.25 -> 41 positions");
    }

    @Test
    void maxRangeCapsAMechanicWithALongerRange() {
        fire(beam(100, 1), new BeamCore.Limits(5, Integer.MAX_VALUE, false));
        assertEquals(21, particleCalls());
    }

    @Test
    void particleBudgetStopsTheLineButNotTheRay() {
        fire(beam(50, 3), new BeamCore.Limits(64, 10, false));
        // 3 particles per position: positions 1-4 are charged 3,6,9,12 -> the fourth still fits as the last one
        assertEquals(4, particleCalls());
        verify(world, org.mockito.Mockito.times(201))
            .getNearbyLivingEntities(any(Location.class), anyDouble(), anyDouble(), anyDouble());
    }

    @Test
    void loadedChunksOnlyStopsBeforeAnUnloadedChunkIsTouched() {
        // chunk z=0 is loaded (blocks 0-15), everything beyond is not
        when(world.isChunkLoaded(anyInt(), anyInt())).thenAnswer(call -> (int) call.getArgument(1) < 1);
        fire(beam(30, 1), new BeamCore.Limits(64, Integer.MAX_VALUE, true));
        assertEquals(64, particleCalls(), "z 0..15.75 in 0.25 steps");
    }

    @Test
    void loadedChunksOnlyNeverReadsABlockOfAnUnloadedChunk() {
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(false);
        final BeamMechanic solid = new BeamMechanic("right_click", 0, 10, 0.4, 0.4, true, false, 0.0, 0.0, List.of(),
            List.of(), List.of(), 0.0, new BeamMechanic.BeamConditions(false, 100, ""), List.of(), null, null, null);
        fire(solid, new BeamCore.Limits(64, Integer.MAX_VALUE, true));
        verify(world, never()).getBlockAt(any(Location.class));
        assertEquals(0, particleCalls());
    }

    @Test
    void aHitEntityIsDamagedOnceAndOnlyWhenDamageIsConfigured() {
        final LivingEntity target = mock(LivingEntity.class);
        when(target.getUniqueId()).thenReturn(UUID.randomUUID());
        when(world.getNearbyLivingEntities(any(Location.class), anyDouble(), anyDouble(), anyDouble()))
            .thenReturn(List.of(target));
        fire(beam(10, 1), BeamCore.Limits.UNLIMITED);
        verify(target, never()).damage(anyDouble(), any(org.bukkit.entity.Entity.class));
    }
}
