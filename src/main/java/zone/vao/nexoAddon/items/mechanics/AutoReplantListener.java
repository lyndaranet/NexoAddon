package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import zone.vao.nexoAddon.utils.ItemProtection;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockCanBuildEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;
import zone.vao.nexoAddon.utils.PlacementSupport;

/** A seed transaction on a confirmed harvest. It never emits another break/harvest event. */
public final class AutoReplantListener implements Listener {
    interface Access {
        String itemId(ItemStack stack);
        AutoReplantMechanic mechanic(String id);
        Set<String> memberships(String id);
        boolean owns(Block block);
        boolean vanilla(Block block);
        boolean mayPlant(Player player, Block block);
        void event(Event event);
    }
    private final Access access;

    public AutoReplantListener() {
        this(new Access() {
            public String itemId(ItemStack stack) { return NexoItems.idFromItem(stack); }
            public AutoReplantMechanic mechanic(String id) {
                var m = NexoAddon.getInstance().getMechanics().get(id); return m == null ? null : m.getAutoReplantMechanic();
            }
            public Set<String> memberships(String id) { return ItemMechanics.memberships(id); }
            public boolean owns(Block block) { return PlacementSupport.ownedAndLoaded(block); }
            public boolean vanilla(Block block) { return !TemporaryBlocks.isTemporary(block) && PlacementSupport.vanilla(block); }
            public boolean mayPlant(Player player, Block block) { return ItemProtection.canBuild(player, block.getLocation()); }
            public void event(Event event) { org.bukkit.Bukkit.getPluginManager().callEvent(event); }
        });
    }

    AutoReplantListener(Access access) { this.access = access; }

    /** Last modifying boundary: loot modifiers use ordinary priorities; MONITOR remains read-only. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onHarvest(AreaHarvestEvent event) {
        HarvestContext context = event.context();
        if (!context.claimReplant()) return;
        Player player = context.player();
        String id = access.itemId(context.tool());
        AutoReplantMechanic mechanic = id == null ? null : access.mechanic(id);
        BlockState original = context.original();
        if (mechanic == null || !mechanic.mature(original.getType(), original.getBlockData()) || !allowed(player, id, mechanic)) return;
        Block target = original.getBlock();
        if (!free(player, target, original.getType())) return;
        BlockData planted = original.getBlockData().clone();
        ((Ageable) planted).setAge(0);
        var canBuild = new BlockCanBuildEvent(target, player, planted.clone(), true, EquipmentSlot.HAND);
        access.event(canBuild);
        if (!canBuild.isBuildable() || !free(player, target, original.getType()) || !allowed(player, id, mechanic)) return;

        var seed = mechanic.seeds().get(original.getType());
        Optional<ItemStack> fromDrops = context.reserveOne(stack -> AutoReplantMechanic.matches(seed, stack, access::itemId));
        ItemStack unit;
        int inventorySlot = -1;
        ItemStack inventoryBefore = null;
        if (fromDrops.isPresent()) unit = fromDrops.get();
        else {
            if (!mechanic.inventoryFallback()) return;
            // Storage only: slots 0..35, including hotbar; armor/offhand/cursor are excluded.
            for (int slot = 0; slot < 36; slot++) {
                ItemStack stack = player.getInventory().getItem(slot);
                if (!AutoReplantMechanic.matches(seed, stack, access::itemId)) continue;
                inventorySlot = slot; inventoryBefore = stack.clone(); break;
            }
            if (inventorySlot < 0) return;
            unit = inventoryBefore.clone(); unit.setAmount(1);
        }

        boolean success = false;
        BlockState empty = target.getState();
        try {
            if (!free(player, target, original.getType()) || !allowed(player, id, mechanic)) return;
            target.setBlockData(planted.clone(), false);
            if (!planted.equals(target.getBlockData())) return;
            var place = new ReplantPlaceEvent(target, empty, target.getRelative(BlockFace.DOWN), unit.clone(), player);
            access.event(place);
            if (place.isCancelled() || !place.canBuild() || !access.owns(target) || !access.vanilla(target)
                || !planted.equals(target.getBlockData()) || !soil(target, original.getType())
                || !access.mayPlant(player, target) || !allowed(player, id, mechanic) || access.mechanic(id) != mechanic) return;
            if (!planted.equals(target.getBlockData()) || !soil(target, original.getType()) || target.getWorld() != player.getWorld()) return;
            if (inventorySlot >= 0) {
                // Inventory is only staged during plugin callbacks. A changed source aborts without touching it.
                ItemStack current = player.getInventory().getItem(inventorySlot);
                if (current == null || inventoryBefore.getAmount() != current.getAmount() || !inventoryBefore.isSimilar(current)) return;
                ItemStack remaining = current.clone(); remaining.setAmount(remaining.getAmount() - 1);
                player.getInventory().setItem(inventorySlot, remaining.getAmount() == 0 ? null : remaining);
            }
            success = true;
        } finally {
            if (!success) {
                // Never replace a foreign block installed by a callback. Only undo our unchanged young crop.
                try {
                    if (access.owns(target) && access.vanilla(target) && planted.equals(target.getBlockData()))
                        target.setBlockData(empty.getBlockData(), false);
                } finally { if (fromDrops.isPresent()) context.release(fromDrops.get()); }
            }
        }
    }

    private boolean allowed(Player player, String id, AutoReplantMechanic mechanic) {
        if (!player.isOnline() || player.isDead()) return false;
        Map<EquipmentSlot, String> equipment = new EnumMap<>(EquipmentSlot.class);
        equipment.putAll(EquipmentSetEvaluator.snapshot(player, access::itemId));
        // Harvest authorization belongs to the original tool, also when its final harvest broke it.
        String current = equipment.get(EquipmentSlot.HAND);
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held != null && held.getAmount() > 0 && !held.getType().isAir() && !id.equals(current)) return false;
        equipment.put(EquipmentSlot.HAND, id);
        return EquipmentConditions.matches(player, mechanic.slot(), EquipmentSlot.HAND, mechanic.limits(), mechanic.sets(), equipment, access::memberships);
    }

    private boolean free(Player player, Block target, Material crop) {
        return target.getWorld() == player.getWorld() && access.owns(target) && target.getType() == Material.AIR
            && access.vanilla(target) && soil(target, crop) && access.mayPlant(player, target);
    }

    private boolean soil(Block target, Material crop) {
        if (target.getY() <= target.getWorld().getMinHeight()) return false;
        Block soil = target.getRelative(BlockFace.DOWN);
        return access.owns(soil) && access.vanilla(soil)
            && soil.getType() == (crop == Material.NETHER_WART ? Material.SOUL_SAND : Material.FARMLAND);
    }

    /** Normal place-handler list; adapters may recognize automatic planting by this subtype. */
    public static final class ReplantPlaceEvent extends BlockPlaceEvent {
        ReplantPlaceEvent(Block target, BlockState empty, Block soil, ItemStack seed, Player player) {
            super(target, empty, soil, seed, player, true, EquipmentSlot.HAND);
        }
    }
}
