package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoItems;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.utils.placement.BlockRef;
import zone.vao.nexoAddon.utils.placement.PlacementOptions;
import zone.vao.nexoAddon.utils.placement.PlacementService;

/** Registry of {@link PaletteSource}s: {@code hotbar}, {@code row}, {@code fixed}. */
public final class PaletteSources {
    private static final Map<String, PaletteSource> SOURCES = new LinkedHashMap<>();

    static {
        register(new Slots("hotbar", 0, Set.of("weight")));
        register(new Slots("row", 9, Set.of("row", "weight")));
        register(new Fixed());
    }

    private PaletteSources() {}

    public static synchronized void register(PaletteSource source) { SOURCES.put(source.id(), source); }
    @Nullable public static synchronized PaletteSource get(String id) { return SOURCES.get(id); }
    public static synchronized Set<String> ids() { return new LinkedHashSet<>(SOURCES.keySet()); }

    /** The block an inventory item stands for: plain Vanilla block item or Nexo block item; null otherwise. */
    @Nullable
    static BlockRef refOf(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getAmount() < 1) return null;
        String id = NexoItems.idFromItem(stack);
        if (id != null) return NexoBlocks.isCustomBlock(id) ? BlockRef.nexo(id) : null;
        return !stack.hasItemMeta() && stack.getType().isBlock() && stack.getType().isItem() ? BlockRef.vanilla(stack.getType()) : null;
    }

    /** Hotbar (slots 0-8) or one storage row (9-17, 18-26, 27-35); the same block in several slots is one entry. */
    private static final class Slots implements PaletteSource {
        private final String id;
        private final int firstSlot;
        private final Set<String> keys;

        Slots(String id, int firstSlot, Set<String> keys) { this.id = id; this.firstSlot = firstSlot; this.keys = keys; }

        @Override public String id() { return id; }
        @Override public Set<String> keys() { return keys; }

        @Override public List<Candidate> candidates(Player player, int heldSlot, Palette palette) {
            int from = "row".equals(id) ? 9 * palette.row() : 0;
            Map<BlockRef, Integer> amounts = new LinkedHashMap<>();
            for (int slot = from; slot < from + 9; slot++) {
                if (slot == heldSlot) continue;
                ItemStack stack = player.getInventory().getItem(slot);
                BlockRef ref = refOf(stack);
                if (ref != null) amounts.merge(ref, stack.getAmount(), Integer::sum);
            }
            List<Candidate> result = new ArrayList<>();
            amounts.forEach((ref, amount) -> result.add(new Candidate(ref, palette.weightByAmount() ? amount : 1)));
            return result;
        }
    }

    /** Fixed weighted list; only entries the player actually carries take part in the roll. */
    private static final class Fixed implements PaletteSource {
        @Override public String id() { return "fixed"; }
        @Override public Set<String> keys() { return Set.of("entries"); }

        @Override public void validate(ConfigurationSection palette, Predicate<String> knownNexoBlock) {
            if (!palette.contains("entries")) throw new IllegalArgumentException("entries: required for source fixed");
        }

        @Override public List<Candidate> candidates(Player player, int heldSlot, Palette palette) {
            List<Candidate> result = new ArrayList<>();
            for (Candidate entry : palette.entries())
                if (PlacementService.count(player.getInventory(), entry.ref(), PlacementOptions.SlotScope.STORAGE) > 0) result.add(entry);
            return result;
        }
    }
}
