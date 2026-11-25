package zone.vao.nexoAddon.utils.placement;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoItems;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * What a placement costs in the inventory: a plain Vanilla item (no item metadata) or an exact Nexo item ID.
 * A Nexo item never counts as its carrier material and vice versa.
 */
public record BlockRef(@Nullable Material material, @Nullable String nexoId) {
    public BlockRef {
        if ((material == null) == (nexoId == null)) throw new IllegalArgumentException("exactly one of material / nexoId");
    }

    public static BlockRef vanilla(Material material) { return new BlockRef(material, null); }
    public static BlockRef nexo(String id) { return new BlockRef(null, id); }

    /** Reference for the block standing in the world, or null if it has no item form. */
    @Nullable
    public static BlockRef of(Block block) {
        var mechanic = NexoBlocks.customBlockMechanic(block);
        if (mechanic != null) return nexo(mechanic.getItemID());
        if (NexoBlocks.isCustomBlock(block)) return null;
        Material type = block.getType();
        return type.isItem() && !type.isAir() ? vanilla(type) : null;
    }

    public boolean isNexo() { return nexoId != null; }

    public boolean matches(@Nullable ItemStack stack) {
        if (stack == null || stack.getAmount() < 1 || stack.getType().isAir()) return false;
        String id = NexoItems.idFromItem(stack);
        if (nexoId != null) return nexoId.equals(id);
        return id == null && stack.getType() == material && !stack.hasItemMeta();
    }

    /** {@code STONE}, {@code minecraft:stone} or {@code nexo:<id>}; null if the text is no valid reference. */
    @Nullable
    public static BlockRef parse(String text, java.util.function.Predicate<String> knownNexoBlock) {
        if (text == null || text.isBlank() || !text.equals(text.trim())) return null;
        if (text.startsWith("nexo:")) {
            String id = text.substring(5);
            return id.isEmpty() || !knownNexoBlock.test(id) ? null : nexo(id);
        }
        String name = text.startsWith("minecraft:") ? text.substring(10) : text;
        try {
            Material material = Material.valueOf(name.toUpperCase(Locale.ROOT));
            return material.isLegacy() || material.isAir() || !material.isItem() ? null : vanilla(material);
        } catch (IllegalArgumentException error) {
            return null;
        }
    }

    public ItemStack toItem() {
        if (nexoId != null) {
            var builder = NexoItems.itemFromId(nexoId);
            return builder == null ? new ItemStack(Material.AIR) : builder.build();
        }
        return new ItemStack(material);
    }

    @Override public String toString() { return nexoId != null ? "nexo:" + nexoId : material.name().toLowerCase(Locale.ROOT); }
}
