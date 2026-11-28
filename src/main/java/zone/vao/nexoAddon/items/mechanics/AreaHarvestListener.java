package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoItems;
import zone.vao.nexoAddon.utils.ItemProtection;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

public final class AreaHarvestListener implements Listener {
    interface Access {
        String itemId(ItemStack item);
        AreaHarvestMechanic mechanic(String id);
        Set<String> memberships(String id);
        Object identity(ItemStack item);
        boolean owns(World world, int x, int z);
        boolean vanilla(Block block);
        boolean mayBreak(Player player, Block block);
        Telekinesis telekinesis(ItemStack tool);
        void event(Event event);
        long now();
    }
    // Per-thread scope also covers callbacks harvesting for another player on this region.
    private static final ThreadLocal<Boolean> ACTIVE = new ThreadLocal<>();
    private final Access access;
    private final Set<Event> handled = Collections.newSetFromMap(Collections.synchronizedMap(new WeakHashMap<>()));

    public AreaHarvestListener() {
        this(new Access() {
            public String itemId(ItemStack item) { return NexoItems.idFromItem(item); }
            private Mechanics source(String id) { return NexoAddon.getInstance().getMechanics().get(id); }
            public AreaHarvestMechanic mechanic(String id) { var m = source(id); return m == null ? null : m.getAreaHarvestMechanic(); }
            public Set<String> memberships(String id) { return ItemMechanics.memberships(id); }
            public Object identity(ItemStack item) { return CraftItemStack.unwrap(item); }
            public boolean owns(World world, int x, int z) {
                return world.isChunkLoaded(x >> 4, z >> 4) && Bukkit.isOwnedByCurrentRegion(world, x >> 4, z >> 4);
            }
            public boolean vanilla(Block block) { return !TemporaryBlocks.isTemporary(block) && !NexoBlocks.isCustomBlock(block); }
            public boolean mayBreak(Player player, Block block) { return ItemProtection.canBreak(player, block.getLocation()); }
            public Telekinesis telekinesis(ItemStack tool) { String id = itemId(tool); var m = id == null ? null : source(id); return m == null ? null : m.getTelekinesis(); }
            public void event(Event event) { Bukkit.getPluginManager().callEvent(event); }
            public long now() { return System.currentTimeMillis(); }
        });
    }

    AreaHarvestListener(Access access) { this.access = access; }

    /** Final interaction boundary, as for block_state. Other MONITOR listeners must be read-only. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK
            || event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY
            || Boolean.TRUE.equals(ACTIVE.get()) || HarvestContext.processing() || !handled.add(event)) return;
        Player player = event.getPlayer();
        ItemStack tool = player.getInventory().getItemInMainHand();
        String id = access.itemId(tool);
        AreaHarvestMechanic mechanic = id == null ? null : access.mechanic(id);
        Block origin = event.getClickedBlock();
        if (mechanic == null || origin == null || !access.owns(origin.getWorld(), origin.getX(), origin.getZ())
            || !mechanic.crops().contains(origin.getType()) || !access.vanilla(origin)) return;
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
        if (!allowed(player, mechanic)) return;
        NamespacedKey cooldown = PersistentCooldowns.key("area_harvest", id);
        if (PersistentCooldowns.active(player, cooldown, access.now())) return;
        harvest(player, origin, id, mechanic, cooldown);
    }

    private boolean allowed(Player player, AreaHarvestMechanic mechanic) {
        return EquipmentConditions.matches(player, mechanic.slot(), EquipmentSlot.HAND, mechanic.limits(), mechanic.sets(),
            EquipmentSetEvaluator.snapshot(player, access::itemId), access::memberships);
    }

    private void harvest(Player player, Block origin, String id, AreaHarvestMechanic mechanic, NamespacedKey cooldown) {
        ACTIVE.set(true);
        int successes = 0;
        ItemStack tool = player.getInventory().getItemInMainHand();
        Object binding = access.identity(tool);
        int slot = player.getInventory().getHeldItemSlot();
        try {
            for (int[] offset : mechanic.offsets()) {
                if (successes >= mechanic.maxBlocks() || !bound(player, origin.getWorld(), slot, binding, id, mechanic)) break;
                int x = origin.getX() + offset[0], z = origin.getZ() + offset[1];
                // Test loaded/owned before getBlockAt or any block-state access: never load a foreign chunk.
                if (!access.owns(origin.getWorld(), x, z)) continue;
                Block block = origin.getWorld().getBlockAt(x, origin.getY(), z);
                if (!mature(block, mechanic) || !access.mayBreak(player, block)) continue;
                var before = block.getState();
                var attempt = new HarvestContext.BreakAttempt(block, player);
                access.event(attempt);
                // A listener can cancel, replace the tool, remove/replace the crop, revoke rights, or unload it.
                if (attempt.isCancelled() || !bound(player, origin.getWorld(), slot, binding, id, mechanic)
                    || !access.owns(block.getWorld(), x, z) || !mature(block, mechanic)
                    || !before.getBlockData().equals(block.getBlockData()) || !access.mayBreak(player, block)) continue;
                tool = player.getInventory().getItemInMainHand();
                ItemStack charged = tool.clone();
                var use = mechanic.limits().tryUse(charged);
                if (use == MechanicLimits.UseResult.EMPTY || !mechanic.limits().isPreparedUse(tool, charged, use)) break;
                // Roll once while the mature crop and original enchanted tool still exist.
                Collection<ItemStack> drops = attempt.isDropItems() ? block.getDrops(tool, player) : List.of();
                HarvestContext context = new HarvestContext(player, before, tool, drops);
                Telekinesis telekinesis = access.telekinesis(tool);
                boolean collect = telekinesis != null && telekinesis.enabled() && telekinesis.appliesTo(block);
                block.setType(Material.AIR, false);
                if (block.getType() != Material.AIR) continue;
                attempt.succeed();
                successes++;
                // Debit only the confirmed harvest; never resurrect a tool after native damage/break events.
                if (mechanic.limits().hasUses()) {
                    player.getInventory().setItemInMainHand(charged);
                    tool = player.getInventory().getItemInMainHand();
                }
                if (mechanic.consumeDurability() && tool.getAmount() > 0 && !tool.getType().isAir()) tool.damage(1, player);
                if (mechanic.cooldownSeconds() > 0) PersistentCooldowns.start(player, cooldown,
                    access.now() + mechanic.cooldownSeconds() * 1000L);
                // No second BlockBreakEvent. Integrators receive a single confirmed receipt and can reserve seeds.
                context.finish(access::event, finalDrops -> Telekinesis.deliverDrops(player, block, finalDrops, collect ? telekinesis : null));
                if (attempt.getExpToDrop() > 0) block.getWorld().spawn(block.getLocation().add(.5, .5, .5),
                    ExperienceOrb.class, orb -> orb.setExperience(attempt.getExpToDrop()));
                if (use == MechanicLimits.UseResult.LAST_USE) break;
                ItemStack current = player.getInventory().getItemInMainHand();
                // Uses legitimately installs a new stack. Callbacks must not substitute yet another tool.
                if (current.getAmount() <= 0 || current.getType().isAir() || access.identity(current) != access.identity(tool)) break;
                binding = access.identity(current);
            }
        } finally { ACTIVE.remove(); }
    }

    private boolean mature(Block block, AreaHarvestMechanic mechanic) {
        return mechanic.mature(block.getType(), block.getBlockData()) && access.vanilla(block);
    }

    private boolean bound(Player player, World world, int slot, Object identity, String id, AreaHarvestMechanic mechanic) {
        ItemStack held = player.getInventory().getItemInMainHand();
        return player.isOnline() && !player.isDead() && player.getWorld() == world
            && held.getAmount() == 1 && !held.getType().isAir() && player.getInventory().getHeldItemSlot() == slot
            && access.identity(held) == identity && id.equals(access.itemId(held)) && access.mechanic(id) == mechanic
            && (!mechanic.limits().hasUses() || mechanic.limits().getUses(held) > 0) && allowed(player, mechanic);
    }
}
