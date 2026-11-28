package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.config.InventoryLoaders;

class CraftingProtectionConfigTest {
    @Test void emptyMechanicProtectsAndExplicitFalseOptsOut() {
        var section = new YamlConfiguration();
        assertTrue(CraftingProtectionMechanic.fromSection(section).enabled());
        section.set("enabled", false);
        assertFalse(CraftingProtectionMechanic.fromSection(section).enabled());
    }

    @Test void wrongTypesAndUnknownFieldsAreRejected() {
        var section = new YamlConfiguration();
        section.set("enabled", "no");
        assertThrows(IllegalArgumentException.class, () -> CraftingProtectionMechanic.fromSection(section));
        section.set("enabled", true);
        section.set("allow_vanila", true);
        assertThrows(IllegalArgumentException.class, () -> CraftingProtectionMechanic.fromSection(section));
    }

    @Test void loaderRegistersMechanicOnlyWhenConfigured() throws Exception {
        var config = new YamlConfiguration();
        var item = new Mechanics("wand");
        InventoryLoaders.loadCraftingProtectionMechanic(config, item);
        assertNull(item.getCraftingProtectionMechanic());
        config.loadFromString("Mechanics:\n  crafting_protection: {}\n");
        InventoryLoaders.loadCraftingProtectionMechanic(config, item);
        assertTrue(item.getCraftingProtectionMechanic().enabled());
    }

    @Test void invalidMechanicLogsReasonAndKeepsItemProtected() throws Exception {
        var config = new YamlConfiguration();
        config.loadFromString("Mechanics:\n  crafting_protection:\n    enabled: maybe\n");
        NexoAddon plugin = mock(NexoAddon.class);
        Logger logger = mock(Logger.class);
        when(plugin.getLogger()).thenReturn(logger);
        try (var nexo = mockStatic(NexoAddon.class)) {
            nexo.when(NexoAddon::getInstance).thenReturn(plugin);
            var item = new Mechanics("wand");
            InventoryLoaders.loadCraftingProtectionMechanic(config, item);
            assertTrue(item.getCraftingProtectionMechanic().enabled());
            verify(logger).warning(contains("item remains protected"));
        }
    }
}
