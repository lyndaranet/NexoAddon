package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.bukkit.Material;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;

/** One successful crop, one loot roll, one delivery. Reservations happen before delivery. */
public final class HarvestContext {
    private final UUID id = UUID.randomUUID();
    private final Player player;
    private final BlockState original;
    private final ItemStack tool;
    private final List<ItemStack> drops;
    private final Map<ItemStack, ItemStack> reservations = new IdentityHashMap<>();
    private boolean sealed;
    private boolean replantClaimed;
    private static final ThreadLocal<Boolean> PROCESSING = new ThreadLocal<>();
    private static final Map<BlockBreakEvent, Boolean> CONFIRMED = Collections.synchronizedMap(new WeakHashMap<>());

    HarvestContext(Player player, BlockState original, ItemStack tool, Collection<ItemStack> drops) {
        this.player = player; this.original = original; this.tool = tool.clone();
        this.drops = new ArrayList<>(drops.stream().map(ItemStack::clone).toList());
    }

    public UUID id() { return id; }
    public Player player() { return player; }
    public BlockState original() { return original; }
    public ItemStack tool() { return tool.clone(); }
    public List<ItemStack> drops() { return drops.stream().map(ItemStack::clone).toList(); }

    public static boolean processing() { return Boolean.TRUE.equals(PROCESSING.get()); }
    static void confirm(BlockBreakEvent event) { CONFIRMED.put(event, true); }
    static boolean confirmed(BlockBreakEvent event) { return Boolean.TRUE.equals(CONFIRMED.get(event)); }
    boolean claimReplant() {
        if (sealed || replantClaimed) return false;
        replantClaimed = true;
        return true;
    }

    /** Shared confirmed completion for area and native single harvests. No second break or loot roll. */
    void finish(Consumer<AreaHarvestEvent> dispatch, Consumer<List<ItemStack>> deliver) {
        if (sealed) throw new IllegalStateException("harvest delivered twice");
        Boolean previous = PROCESSING.get();
        PROCESSING.set(true);
        try { dispatch.accept(new AreaHarvestEvent(this)); }
        finally {
            try { deliver.accept(seal()); }
            finally { if (previous == null) PROCESSING.remove(); else PROCESSING.set(previous); }
        }
    }

    /** Reserve exactly one original stack unit, preserving all metadata and exact Nexo identity. */
    Optional<ItemStack> reserveOne(Predicate<ItemStack> matches) {
        if (sealed) throw new IllegalStateException("harvest drops already delivered");
        for (Iterator<ItemStack> iterator = drops.iterator(); iterator.hasNext();) {
            ItemStack stack = iterator.next();
            if (!matches.test(stack)) continue;
            ItemStack reserved = stack.clone(); reserved.setAmount(1);
            stack.setAmount(stack.getAmount() - 1);
            if (stack.getAmount() == 0) iterator.remove();
            reservations.put(reserved, reserved.clone());
            return Optional.of(reserved);
        }
        return Optional.empty();
    }

    /** Reserve from this exact loot roll; caller must return the stack if planting fails. */
    public Optional<ItemStack> reserve(Material material, int amount) {
        if (sealed) throw new IllegalStateException("harvest drops already delivered");
        if (amount < 1) throw new IllegalArgumentException("positive amount required");
        // Only merge identical Vanilla seeds. Custom/meta-bearing items must not silently become Vanilla seeds.
        int available = drops.stream().filter(s -> s.getType() == material && !s.hasItemMeta()).mapToInt(ItemStack::getAmount).sum();
        if (available < amount) return Optional.empty();
        int remaining = amount;
        for (ItemStack stack : drops) {
            if (stack.getType() != material || stack.hasItemMeta()) continue;
            int take = Math.min(remaining, stack.getAmount());
            stack.setAmount(stack.getAmount() - take); remaining -= take;
            if (remaining == 0) break;
        }
        drops.removeIf(s -> s.getAmount() <= 0);
        ItemStack reserved = new ItemStack(material, amount);
        reservations.put(reserved, reserved.clone());
        return Optional.of(reserved);
    }

    public void release(ItemStack reserved) {
        if (sealed) throw new IllegalStateException("harvest drops already delivered");
        ItemStack original = reservations.get(reserved);
        if (original == null || original.getAmount() != reserved.getAmount() || !original.isSimilar(reserved))
            throw new IllegalArgumentException("unknown, changed or already released reservation");
        reservations.remove(reserved);
        drops.add(original);
    }

    List<ItemStack> seal() {
        if (sealed) throw new IllegalStateException("harvest delivered twice");
        sealed = true;
        reservations.clear();
        return drops();
    }

    /** Protection attempt, never a completion receipt. Uses Bukkit's normal BlockBreakEvent handler list. */
    public static final class BreakAttempt extends BlockBreakEvent {
        private boolean successful;
        public BreakAttempt(org.bukkit.block.Block block, Player player) { super(block, player); }
        void succeed() { successful = true; }
        public boolean successful() { return successful; }
    }
}
