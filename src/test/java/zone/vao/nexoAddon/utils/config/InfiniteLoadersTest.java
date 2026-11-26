package zone.vao.nexoAddon.utils.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;

class InfiniteLoadersTest {
    private final List<String> warnings = new ArrayList<>();

    private Mechanics load(String yaml) throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(yaml);
        Mechanics mechanics = new Mechanics("item");
        InfiniteLoaders.load(config, mechanics, warnings::add);
        return mechanics;
    }

    @Test void newKeyLoads() throws Exception {
        assertNotNull(load("material: BONE_MEAL\nMechanics:\n  infinite:\n    cooldown: 2").getInfiniteMechanic());
    }

    @Test void legacyKeysStillLoadWithDeprecationWarning() throws Exception {
        assertNotNull(load("material: WATER_BUCKET\nMechanics:\n  infinite_bucket:\n    uses: 3").getInfiniteMechanic());
        assertNotNull(load("material: PAPER\nMechanics:\n  infinite_food: {}").getInfiniteMechanic());
        assertEquals(2, warnings.stream().filter(w -> w.contains("legacy")).count());
    }

    @Test void onlyOneInfiniteMechanicPerItem() throws Exception {
        Mechanics both = load("material: WATER_BUCKET\nMechanics:\n  infinite:\n    cooldown: 1\n  infinite_bucket:\n    uses: 3");
        assertEquals(1, both.getInfiniteMechanic().cooldownSeconds());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("one Infinite mechanic")));
    }

    @Test void invalidConfigIsNotLoaded() throws Exception {
        assertNull(load("material: STICK\nMechanics:\n  infinite: {}").getInfiniteMechanic());
    }

    @Test void instantNativeConsumablesCannotSkipTheInfiniteConsumptionContract() throws Exception {
        assertNull(load("material: PAPER\nComponents:\n  consumable: {consume_duration: 0s}\nMechanics:\n  infinite: {application: consumable}").getInfiniteMechanic());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("PlayerItemConsumeEvent")));
    }
}
