package zone.vao.nexoAddon.items.mechanics;

import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;

/** Per-item override for the addon's protection against accidental crafting. */
public record CraftingProtectionMechanic(boolean enabled) {
    public static CraftingProtectionMechanic fromSection(ConfigurationSection section) {
        if (section == null) throw new IllegalArgumentException("expected a section");
        StrictConfig.keys(section, Set.of("enabled"));
        return new CraftingProtectionMechanic(StrictConfig.bool(section, "enabled", true));
    }
}
