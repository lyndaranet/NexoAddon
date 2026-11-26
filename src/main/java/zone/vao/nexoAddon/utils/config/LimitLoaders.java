package zone.vao.nexoAddon.utils.config;

import com.nexomc.nexo.api.NexoItems;
import com.nexomc.nexo.items.ItemBuilder;
import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;

/**
 * Überträgt {@code uses} aus der Item-Config auf die Nexo-Vorlage.
 *
 * <p>Items mit Nutzungslimit zeigen so von Anfang an {@code Nutzungen: max/max} in der Lore, nicht erst nach der
 * ersten Benutzung. Hat ein Item mehrere Mechanics mit {@code uses}, bestimmt die erste das Limit.
 */
public final class LimitLoaders {
    private LimitLoaders() {}

    public static void applyUsesLore(final String itemId, final ConfigurationSection item, final Mechanics mechanic) {
        // Mob-Capture-Bälle führen ihren Zustand selbst (CaptureItems).
        if (mechanic.getMobCaptureMechanic() != null) return;
        final ConfigurationSection mechanics = item.getConfigurationSection("Mechanics");
        if (mechanics == null) return;
        final ItemBuilder builder = NexoItems.itemFromId(itemId);
        if (builder == null) return;
        for (final String key : mechanics.getKeys(false)) {
            final ConfigurationSection section = mechanics.getConfigurationSection(key);
            if (section == null || !section.isConfigurationSection("uses")) continue;
            final MechanicLimits limits = MechanicLimits.fromSection(section);
            if (!limits.hasUses()) continue;
            limits.applyDefaults(builder);
            return;
        }
    }
}
