package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;

import java.util.Set;

/**
 * A kind of seal that {@code item_seal} can write into a target item. The type decides which items it fits, which
 * extra config keys it knows and registers the listener that makes the stored charges take effect.
 */
public interface SealType {
    /** Config value of {@code Mechanics.item_seal.type}. */
    String id();

    /** Type-specific config keys besides the shared ones (for example {@code leave_durability}). */
    default Set<String> ownKeys() { return Set.of(); }

    /** Whether charges of this type make sense on that item. */
    boolean canTarget(ItemStack target);

    /** Language key (without prefix) of the default target lore line. */
    String loreKey();

    /** Language key (without prefix) of the message shown when the seal takes effect. */
    String triggeredKey();

    /** Listener that applies the effect; registered once with the plugin. */
    Listener listener();
}
