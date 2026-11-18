package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import net.kyori.adventure.text.minimessage.MiniMessage;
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
import org.bukkit.plugin.Plugin;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.ContainerAccess;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Right-click a physical chest/barrel. No item is ever recreated from Material or a Nexo builder. */
public record ContainerSortMechanic(ContainerSortPlanner.Mode mode, int cooldownSeconds, String permission,
                                   Sound sound, Map<String, String> messages, MechanicLimits limits) {
    public static final Map<String, String> DEFAULT_MESSAGES = Map.of(
        "success", "<green>Container sortiert.",
        "unchanged", "<gray>Der Container ist bereits sortiert.",
        "denied", "<red>Du darfst diesen Container nicht sortieren.",
        "changed", "<yellow>Der Container wurde verändert. Bitte erneut versuchen.",
        "empty", "<red>Keine Nutzungen mehr verfügbar.",
        "cooldown", "<red>Noch <bold>{0}s</bold> Cooldown!");

    static final ContainerSortPlanner.Stacks<ItemStack> STACKS = new ContainerSortPlanner.Stacks<>() {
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

    public static class ContainerSortMechanicListener implements Listener {
        private record CooldownKey(UUID player, String itemId) {}
        private final Map<CooldownKey, Long> cooldowns = new ConcurrentHashMap<>();
        private final Map<UUID, Integer> handledTick = new ConcurrentHashMap<>();

        @EventHandler(priority = EventPriority.HIGHEST)
        public void onInteract(PlayerInteractEvent event) {
            if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK
                || event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
            Player player = event.getPlayer();
            ItemStack held = player.getInventory().getItemInMainHand();
            String itemId = NexoItems.idFromItem(held);
            Mechanics mechanics = itemId == null ? null : NexoAddon.getInstance().getMechanics().get(itemId);
            ContainerSortMechanic mechanic = mechanics == null ? null : mechanics.getContainerSortMechanic();
            if (mechanic == null) return;
            Target target = Target.resolve(event.getClickedBlock());
            if (target == null) return;

            event.setCancelled(true); // also suppress vanilla opening/placement/consumption on no-op or rejection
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
            if (!ContainerAccess.mayModify(player, target.blocks())) {
                mechanic.message(player, "denied");
                return;
            }

            // Independent clones: getStorageContents() alone does not detach mutable ItemStacks.
            int heldSlot = player.getInventory().getHeldItemSlot();
            ItemStack originalHeld = held.clone();
            List<ItemStack> before = snapshot(target.inventory());
            var planned = ContainerSortPlanner.plan(before, STACKS, mechanic.mode(), target.inventory().getMaxStackSize());
            if (planned.isEmpty()) {
                mechanic.message(player, "changed");
                return;
            }
            List<ItemStack> after = planned.get();
            if (ContainerSortPlanner.matches(before, after, STACKS)) {
                mechanic.message(player, "unchanged");
                return;
            }
            ItemStack usedHeld = originalHeld.clone();
            if (mechanic.limits().tryUse(usedHeld) == MechanicLimits.UseResult.EMPTY) return;

            // Re-resolve physical blocks, then authorize again. No yielding/asynchronous work in this handler.
            Target current = Target.resolve(event.getClickedBlock());
            if (!target.sameTarget(current) || !ContainerAccess.mayModify(player, current.blocks())) {
                mechanic.message(player, "denied");
                return;
            }
            // Last operations before setContents are exact comparisons. On conflict, discard the entire plan/use.
            if (player.getInventory().getHeldItemSlot() != heldSlot
                || !originalHeld.equals(player.getInventory().getItemInMainHand())
                || !ContainerSortPlanner.commitIfUnchanged(before, after, STACKS,
                    () -> snapshot(current.inventory()),
                    contents -> current.inventory().setStorageContents(contents.toArray(ItemStack[]::new)))) {
                mechanic.message(player, "changed");
                return;
            }
            if (mechanic.limits().hasUses()) player.getInventory().setItemInMainHand(usedHeld);
            if (mechanic.cooldownSeconds() > 0) cooldowns.put(key, System.currentTimeMillis());
            if (mechanic.sound() != null) player.playSound(player.getLocation(), mechanic.sound(), 1, 1);
            mechanic.message(player, "success");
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

    /** Uses Lyndara's LanguagePlayer when available; per-item MiniMessage overrides follow inventory_transform. */
    private void message(Player player, String name, Object... args) {
        String text = messages.get(name);
        if (text == null) {
            String key = "nexoaddon.container_sort." + name;
            Plugin language = Bukkit.getPluginManager().getPlugin("language-spigot");
            if (language != null && language.isEnabled()) {
                try {
                    Class<?> type = Class.forName("fyi.tiko.language.player.LanguagePlayer", true,
                        language.getClass().getClassLoader());
                    Object translated = type.getMethod("getMessage", String.class, Object[].class)
                        .invoke(type.getMethod("of", Player.class).invoke(null, player), key, args);
                    if (translated instanceof String result && !result.contains(key)) text = result;
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                    // Localization failure cannot affect authorization or the completed transaction.
                }
            }
            if (text == null) text = DEFAULT_MESSAGES.get(name);
        }
        if (text == null || text.isBlank()) return;
        for (int i = 0; i < args.length; i++) text = text.replace("{" + i + "}", String.valueOf(args[i]));
        player.sendActionBar(MiniMessage.miniMessage().deserialize(text));
    }
}
