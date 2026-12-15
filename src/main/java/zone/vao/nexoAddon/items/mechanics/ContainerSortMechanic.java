package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.ContainerAccess;
import zone.vao.nexoAddon.utils.Messages;

/**
 * Right-click a physical chest/barrel and/or sort the own inventory (slots 9-35 only: never hotbar, armor, offhand or
 * cursor). No item is ever recreated from Material or a Nexo builder.
 */
public record ContainerSortMechanic(ContainerSortPlanner.Mode mode, ContainerSortPlanner.Mode then, SortTarget target,
                                   InventoryTrigger inventoryTrigger, int cooldownSeconds, String permission,
                                   Sound sound, Map<String, String> messages, MechanicLimits limits) {
    /** What the item sorts. {@code CONTAINER} keeps the behavior of items that do not configure a target. */
    public enum SortTarget { CONTAINER, INVENTORY, BOTH }

    /** Click that sorts the own inventory. Right-click on a container is already taken by the container sort. */
    public enum InventoryTrigger {
        RIGHT_CLICK_AIR, SHIFT_RIGHT_CLICK_AIR, SHIFT_LEFT_CLICK_AIR;

        boolean matches(Action action, boolean sneaking) {
            return switch (this) {
                case RIGHT_CLICK_AIR -> action == Action.RIGHT_CLICK_AIR;
                case SHIFT_RIGHT_CLICK_AIR -> action == Action.RIGHT_CLICK_AIR && sneaking;
                case SHIFT_LEFT_CLICK_AIR -> action == Action.LEFT_CLICK_AIR && sneaking;
            };
        }
    }

    /** First storage slot of the main inventory; 0-8 is the hotbar. */
    static final int MAIN_FROM = 9;
    /** End (exclusive) of the main inventory; storage contents have 36 slots. */
    static final int MAIN_TO = 36;

    public static final ContainerSortPlanner.Stacks<ItemStack> STACKS = new ContainerSortPlanner.Stacks<>() {
        public boolean empty(ItemStack stack) {
            return stack == null || stack.getType().isAir() || stack.getAmount() <= 0;
        }
        public int amount(ItemStack stack) { return stack.getAmount(); }
        public int maxStack(ItemStack stack) { return stack.getMaxStackSize(); }
        public ContainerSortPlanner.TypeKey type(ItemStack stack) {
            return new ContainerSortPlanner.TypeKey(stack.getType().name(), NexoItems.idFromItem(stack));
        }
        public boolean similar(ItemStack a, ItemStack b) { return a.isSimilar(b); }
        public ItemStack copy(ItemStack stack, int amount) {
            ItemStack copy = stack.clone();
            copy.setAmount(amount);
            return copy;
        }
        public int category(ItemStack stack) {
            return NexoAddon.getInstance().getItemCategories().rank(stack.getType(), NexoItems.idFromItem(stack));
        }
    };

    /** A target includes both halves, in inventory order, and its original block topology. */
    private record Target(Inventory inventory, List<Block> blocks, List<String> topology) {
        static Target resolve(Block block) {
            if (block == null) return null;
            switch (block.getType()) {
                case CHEST, TRAPPED_CHEST, BARREL -> { }
                default -> { return null; }
            }
            if (!(block.getState() instanceof Container container)) return null;
            Inventory inventory = container.getInventory();
            List<Block> blocks;
            if (inventory instanceof DoubleChestInventory doubleInventory) {
                if (!(doubleInventory.getHolder() instanceof DoubleChest chest)
                    || !(chest.getLeftSide() instanceof Chest left)
                    || !(chest.getRightSide() instanceof Chest right)) return null;
                blocks = List.of(left.getBlock(), right.getBlock());
            } else {
                // Never sort only one half if Bukkit cannot resolve the complete double chest.
                if (block.getBlockData() instanceof org.bukkit.block.data.type.Chest data
                    && data.getType() != org.bukkit.block.data.type.Chest.Type.SINGLE) return null;
                blocks = List.of(block);
            }
            return new Target(inventory, blocks, blocks.stream().map(b -> b.getBlockData().getAsString()).toList());
        }

        boolean sameTarget(Target other) {
            return other != null && blocks.equals(other.blocks) && topology.equals(other.topology)
                && inventory.getSize() == other.inventory.getSize()
                && inventory.getMaxStackSize() == other.inventory.getMaxStackSize();
        }
    }

    /** Where a sort happens: the resolved container or the player's own inventory. */
    private interface Source {
        List<ItemStack> snapshot();
        Optional<List<ItemStack>> plan(List<ItemStack> before, ContainerSortMechanic mechanic);
        boolean authorized(Player player);
        /** Re-resolves and re-authorizes right before the commit; false aborts without any change. */
        boolean stillValid(Player player);
        boolean commit(List<ItemStack> before, List<ItemStack> after);
        String successKey();
        String unchangedKey();
    }

    private static final class ContainerSource implements Source {
        private final Block clicked;
        private final Target target;
        private Target current;

        ContainerSource(Block clicked, Target target) {
            this.clicked = clicked;
            this.target = target;
        }

        public List<ItemStack> snapshot() { return ContainerSortMechanicListener.snapshot(target.inventory()); }
        public Optional<List<ItemStack>> plan(List<ItemStack> before, ContainerSortMechanic mechanic) {
            return ContainerSortPlanner.plan(before, STACKS, mechanic.mode(), mechanic.then(),
                target.inventory().getMaxStackSize());
        }
        public boolean authorized(Player player) { return ContainerAccess.mayModify(player, target.blocks()); }
        public boolean stillValid(Player player) {
            current = Target.resolve(clicked);
            return target.sameTarget(current) && ContainerAccess.mayModify(player, current.blocks());
        }
        public boolean commit(List<ItemStack> before, List<ItemStack> after) {
            return ContainerSortPlanner.commitIfUnchanged(before, after, STACKS,
                () -> ContainerSortMechanicListener.snapshot(current.inventory()),
                contents -> current.inventory().setStorageContents(contents.toArray(ItemStack[]::new)));
        }
        public String successKey() { return "success"; }
        public String unchangedKey() { return "unchanged"; }
    }

    /** Own inventory: only slots 9-35 are planned and written; hotbar, armor, offhand and cursor are never read. */
    private static final class InventorySource implements Source {
        private final Player player;

        InventorySource(Player player) { this.player = player; }

        public List<ItemStack> snapshot() { return ContainerSortMechanicListener.snapshot(player.getInventory()); }
        public Optional<List<ItemStack>> plan(List<ItemStack> before, ContainerSortMechanic mechanic) {
            return ContainerSortPlanner.planRange(before, MAIN_FROM, MAIN_TO, STACKS, mechanic.mode(), mechanic.then(),
                player.getInventory().getMaxStackSize());
        }
        public boolean authorized(Player ignored) { return true; }
        public boolean stillValid(Player ignored) { return player.isOnline(); }
        public boolean commit(List<ItemStack> before, List<ItemStack> after) {
            return ContainerSortPlanner.commitIfUnchanged(before, after, STACKS,
                () -> ContainerSortMechanicListener.snapshot(player.getInventory()), contents -> {
                    for (int slot = MAIN_FROM; slot < MAIN_TO; slot++) player.getInventory().setItem(slot, contents.get(slot));
                });
        }
        public String successKey() { return "inventory_success"; }
        public String unchangedKey() { return "inventory_unchanged"; }
    }

    public static class ContainerSortMechanicListener implements Listener {
        private record CooldownKey(UUID player, String itemId) {}
        private final Map<CooldownKey, Long> cooldowns = new ConcurrentHashMap<>();
        private final Map<UUID, Integer> handledTick = new ConcurrentHashMap<>();

        @EventHandler(priority = EventPriority.HIGHEST)
        public void onInteract(PlayerInteractEvent event) {
            if (event.getHand() != EquipmentSlot.HAND) return;
            Action action = event.getAction();
            boolean block = action == Action.RIGHT_CLICK_BLOCK;
            if (!block && action != Action.RIGHT_CLICK_AIR && action != Action.LEFT_CLICK_AIR) return;
            // Air clicks are often pre-cancelled by Bukkit: only an explicit item-use denial counts.
            if (event.useItemInHand() == Event.Result.DENY
                || (block && event.useInteractedBlock() == Event.Result.DENY)) return;
            Player player = event.getPlayer();
            ItemStack held = player.getInventory().getItemInMainHand();
            String itemId = NexoItems.idFromItem(held);
            Mechanics mechanics = itemId == null ? null : NexoAddon.getInstance().getMechanics().get(itemId);
            ContainerSortMechanic mechanic = mechanics == null ? null : mechanics.getContainerSortMechanic();
            if (mechanic == null) return;

            Source source;
            if (block) {
                if (mechanic.target() == SortTarget.INVENTORY) return;
                Target target = Target.resolve(event.getClickedBlock());
                if (target == null) return;
                source = new ContainerSource(event.getClickedBlock(), target);
            } else {
                if (mechanic.target() == SortTarget.CONTAINER
                    || !mechanic.inventoryTrigger().matches(action, player.isSneaking())) return;
                source = new InventorySource(player);
            }
            event.setCancelled(true); // also suppress vanilla opening/placement/consumption on no-op or rejection
            run(player, held, itemId, mechanic, source);
        }

        private void run(Player player, ItemStack held, String itemId, ContainerSortMechanic mechanic, Source source) {
            UUID uuid = player.getUniqueId();
            int tick = Bukkit.getCurrentTick();
            Integer previous = handledTick.put(uuid, tick);
            if (previous != null && previous == tick) return;
            if (!mechanic.limits().isAllowedFor(player)) return;
            if (mechanic.permission() != null && !player.hasPermission(mechanic.permission())) {
                mechanic.message(player, "denied");
                return;
            }
            CooldownKey key = new CooldownKey(uuid, itemId);
            long remaining = cooldowns.getOrDefault(key, 0L) + mechanic.cooldownSeconds() * 1000L
                - System.currentTimeMillis();
            if (remaining > 0) {
                mechanic.message(player, "cooldown", (remaining + 999) / 1000);
                return;
            }
            if (mechanic.limits().hasUses() && mechanic.limits().getUses(held) <= 0) {
                mechanic.message(player, "empty");
                return;
            }
            if (!source.authorized(player)) {
                mechanic.message(player, "denied");
                return;
            }

            // Independent clones: getStorageContents() alone does not detach mutable ItemStacks.
            int heldSlot = player.getInventory().getHeldItemSlot();
            ItemStack originalHeld = held.clone();
            List<ItemStack> before = source.snapshot();
            var planned = source.plan(before, mechanic);
            if (planned.isEmpty()) {
                mechanic.message(player, "changed");
                return;
            }
            List<ItemStack> after = planned.get();
            if (ContainerSortPlanner.matches(before, after, STACKS)) {
                mechanic.message(player, source.unchangedKey());
                return;
            }
            ItemStack usedHeld = originalHeld.clone();
            if (mechanic.limits().tryUse(usedHeld) == MechanicLimits.UseResult.EMPTY) return;

            // Re-resolve physical blocks, then authorize again. No yielding/asynchronous work in this handler.
            if (!source.stillValid(player)) {
                mechanic.message(player, "denied");
                return;
            }
            // Last operations before the write are exact comparisons. On conflict, discard the entire plan/use.
            if (player.getInventory().getHeldItemSlot() != heldSlot
                || !originalHeld.equals(player.getInventory().getItemInMainHand())
                || !source.commit(before, after)) {
                mechanic.message(player, "changed");
                return;
            }
            if (mechanic.limits().hasUses()) player.getInventory().setItemInMainHand(usedHeld);
            if (mechanic.cooldownSeconds() > 0) cooldowns.put(key, System.currentTimeMillis());
            if (mechanic.sound() != null) player.playSound(player.getLocation(), mechanic.sound(), 1, 1);
            mechanic.message(player, source.successKey());
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent event) {
            UUID uuid = event.getPlayer().getUniqueId();
            handledTick.remove(uuid);
            cooldowns.keySet().removeIf(key -> key.player().equals(uuid));
        }

        private static List<ItemStack> snapshot(Inventory inventory) {
            return Arrays.stream(inventory.getStorageContents()).map(s -> STACKS.empty(s) ? null : s.clone()).toList();
        }
    }

    /** Item-Override aus der Config hat Vorrang vor dem Language-System. */
    private void message(Player player, String name, Object... args) {
        String override = messages.get(name);
        if (override != null) Messages.sendText(player, override, args);
        else Messages.send(player, "container_sort." + name, args);
    }
}
