package zone.vao.nexoAddon.items.mechanics;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.ItemConfigUtil;

class MagnetConfigTest {
    private void assertTrusted(String options, boolean expected) throws Exception {
        var config = new YamlConfiguration();
        config.loadFromString("Mechanics:\n  magnet:\n    radius: 5\n" + options);
        var mechanics = mock(Mechanics.class);
        var loader = ItemConfigUtil.class.getDeclaredMethod("loadMagnetMechanic", ConfigurationSection.class, Mechanics.class);
        loader.setAccessible(true);
        loader.invoke(null, config, mechanics);
        verify(mechanics).setMagnet(anyBoolean(), anyInt(), anyDouble(), anyString(), anyInt(), anyString(),
            anyFloat(), anyFloat(), anyString(), anyString(), anyBoolean(), eq(expected), anyBoolean(),
            isNull(), anyBoolean(), anyBoolean());
    }

    @Test void trustedPlotsAreEnabledByDefaultForItemsAndXp() throws Exception {
        assertTrusted("", true);
        assertTrusted("    items: false\n    experience: true\n", true);
    }

    @Test void explicitPerItemChoiceStillApplies() throws Exception {
        assertTrusted("    trusted_plots: false\n", false);
        assertTrusted("    trusted_plots: true\n", true);
    }
}
