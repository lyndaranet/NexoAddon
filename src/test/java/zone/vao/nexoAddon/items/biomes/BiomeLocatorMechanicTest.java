package zone.vao.nexoAddon.items.biomes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.util.List;
import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.biomes.BiomeLocatorMechanic.Mode;

class BiomeLocatorMechanicTest {

    private static final Set<String> KNOWN = Set.of("minecraft:plains", "minecraft:desert", "mypack:glacier");

    private static BiomeLocatorMechanic parse(final String yaml) {
        return BiomeLocatorMechanic.fromSection(YamlConfiguration.loadConfiguration(new StringReader(yaml)), KNOWN::contains);
    }

    @Test
    void defaultsAreConservative() {
        final BiomeLocatorMechanic mechanic = parse("{}");
        assertEquals(List.of(Mode.SEARCH, Mode.SCAN), mechanic.modes());
        assertEquals(2_000, mechanic.radius());
        assertEquals(64, mechanic.step());
        assertEquals(30, mechanic.cooldownSeconds());
        assertEquals(256, mechanic.positionsPerTick());
        assertEquals(2, mechanic.maxMsPerTick());
        assertFalse(mechanic.compass());
    }

    @Test
    void readsEverythingIncludingDatapackBiomes() {
        final BiomeLocatorMechanic mechanic = parse("""
            modes: [scan]
            radius: 500
            step: 32
            cooldown: 5
            positions_per_tick: 100
            max_ms_per_tick: 1
            compass: true
            biomes:
              allow: [plains, "mypack:glacier"]
              deny: [minecraft:desert]
            """);
        assertEquals(List.of(Mode.SCAN), mechanic.modes());
        assertTrue(mechanic.compass());
        assertTrue(mechanic.allows("minecraft:plains"));
        assertTrue(mechanic.allows("mypack:glacier"));
        assertFalse(mechanic.allows("minecraft:desert"));
        assertEquals(Mode.SCAN, mechanic.next(Mode.SCAN));
    }

    @Test
    void denyWinsAndAnEmptyAllowListMeansEverything() {
        final BiomeLocatorMechanic mechanic = parse("biomes:\n  deny: [desert]");
        assertTrue(mechanic.allows("minecraft:plains"));
        assertFalse(mechanic.allows("minecraft:desert"));
        assertTrue(parse("biomes:\n  allow: [desert]\n  deny: [desert]").allow().contains("minecraft:desert"));
        assertFalse(parse("biomes:\n  allow: [desert]\n  deny: [desert]").allows("minecraft:desert"));
    }

    @Test
    void togglingCyclesThroughTheModes() {
        final BiomeLocatorMechanic mechanic = parse("{}");
        assertEquals(Mode.SCAN, mechanic.next(Mode.SEARCH));
        assertEquals(Mode.SEARCH, mechanic.next(Mode.SCAN));
    }

    @Test
    void hardCapsAndStrictTypesFailClosed() {
        assertThrows(IllegalArgumentException.class, () -> parse("radius: 10001"));
        assertThrows(IllegalArgumentException.class, () -> parse("radius: 0"));
        assertThrows(IllegalArgumentException.class, () -> parse("step: 4"));
        assertThrows(IllegalArgumentException.class, () -> parse("cooldown: 86401"));
        assertThrows(IllegalArgumentException.class, () -> parse("cooldown: 1.5"));
        assertThrows(IllegalArgumentException.class, () -> parse("cooldown: soon"));
        assertThrows(IllegalArgumentException.class, () -> parse("positions_per_tick: 5000"));
        assertThrows(IllegalArgumentException.class, () -> parse("max_ms_per_tick: 11"));
        assertThrows(IllegalArgumentException.class, () -> parse("compass: yes please"));
        assertThrows(IllegalArgumentException.class, () -> parse("modes: []"));
        assertThrows(IllegalArgumentException.class, () -> parse("modes: [teleport]"));
        assertThrows(IllegalArgumentException.class, () -> parse("biomes:\n  allow: [nonexistent]"));
        assertThrows(IllegalArgumentException.class, () -> parse("biomes:\n  deny: not-a-list"));
    }

    @Test
    void tooManySamplesAreRejectedWithTheNumbers() {
        final IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
            () -> parse("radius: 10000\nstep: 8"));
        assertTrue(error.getMessage().contains("samples"));
        parse("radius: 10000\nstep: 64"); // 313 x 313 points, fine
    }
}
