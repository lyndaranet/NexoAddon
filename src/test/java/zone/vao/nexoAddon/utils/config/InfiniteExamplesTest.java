package zone.vao.nexoAddon.utils.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.ConsumableMechanic;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Hält die Beispiel-Testsuite synchron mit dem Loader: t_/legacy_ laden, neg_ nicht. */
class InfiniteExamplesTest {
    @Test void everyExampleLoadsOrIsRejectedAsLabelled() throws Exception {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new InputStreamReader(
            getClass().getResourceAsStream("/examples/INFINITE_TESTSUITE_EXAMPLE.yml"), StandardCharsets.UTF_8));
        int loaded = 0;
        for (String id : config.getKeys(false)) {
            ConfigurationSection item = config.getConfigurationSection(id);
            Mechanics mechanics = new Mechanics(id);
            ConfigurationSection consumable = item.getConfigurationSection("Mechanics.consumable");
            if (consumable != null) {
                mechanics.setConsumableMechanic(consumable.getString("trigger", "right_click"), 0,
                    consumable.getBoolean("consume_item", false), consumable.getDouble("instant_heal", 0), 0,
                    List.of(), List.of(), null, null, null, null, null);
            }
            List<String> warnings = new ArrayList<>();
            InfiniteLoaders.load(item, mechanics, warnings::add);
            if (id.startsWith("neg_")) {
                assertNull(mechanics.getInfiniteMechanic(), id);
                assertFalse(warnings.isEmpty(), id);
            } else {
                assertNotNull(mechanics.getInfiniteMechanic(), id + " " + warnings);
                loaded++;
            }
        }
        assertTrue(loaded >= 25);
    }
    @Test void shippedMilkAndTntExamplesLoadThroughTheExistingInfiniteLoader() throws Exception {
        var resource = getClass().getResourceAsStream("/examples/INFINITE_CONFIG_EXAMPLE.yml");
        assertNotNull(resource);
        try (var reader = new InputStreamReader(resource, StandardCharsets.UTF_8)) {
            var config = YamlConfiguration.loadConfiguration(reader);
            for (String id : List.of("infinite_milk", "infinite_tnt")) {
                var mechanic = new Mechanics(id); var warnings = new ArrayList<String>();
                InfiniteLoaders.load(config.getConfigurationSection(id), mechanic, warnings::add);
                assertNotNull(mechanic.getInfiniteMechanic(), warnings.toString());
                assertEquals(id.equals("infinite_milk") ? zone.vao.nexoAddon.items.mechanics.InfiniteMechanic.Application.CONSUMABLE
                    : zone.vao.nexoAddon.items.mechanics.InfiniteMechanic.Application.PLACEABLE, mechanic.getInfiniteMechanic().application());
                assertEquals(1, config.getInt(id + ".Components.max_stack_size"));
            }
        }
    }

}
