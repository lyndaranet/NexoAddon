package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;

import java.util.Set;
import java.util.function.Function;

/** Nachschlagen der geladenen Mechanics zu einem Item oder einer Nexo-ID. */
final class ItemMechanics {
    private ItemMechanics() {
    }

    /** Die gewünschte Mechanic des Items, oder {@code null}, wenn es kein Nexo-Item ist oder sie nicht trägt. */
    @Nullable
    static <T> T of(@Nullable final ItemStack item, final Function<Mechanics, T> mechanic) {
        if (item == null || item.getType().isAir()) {
            return null;
        }
        return byId(NexoItems.idFromItem(item), mechanic);
    }

    @Nullable
    static <T> T byId(@Nullable final String id, final Function<Mechanics, T> mechanic) {
        if (id == null) {
            return null;
        }
        final Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(id);
        return mechanics == null ? null : mechanic.apply(mechanics);
    }

    /** Equipment-Sets, zu denen das Item mit dieser ID gehört. */
    static Set<String> memberships(final String id) {
        final Set<String> sets = byId(id, Mechanics::getEquipmentSets);
        return sets == null ? Set.of() : sets;
    }
}
