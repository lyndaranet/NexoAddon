package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.type.Sapling;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;
import zone.vao.nexoAddon.items.mechanics.AreaPlantMechanic.PlantEntry;
import zone.vao.nexoAddon.utils.BlockStateAccess;
import zone.vao.nexoAddon.utils.PlacementSupport;
import zone.vao.nexoAddon.utils.placement.*;

import java.util.*;

/**
 * Sowing glove / sapling bag. Right click on soil (or on a young plant, which stands for its soil) plants seeds in a
 * square around the click, centre first. Planting is done by the {@link PlacementService}. Together with
 * {@code area_harvest} on one item the click is split without overlap: a click on a crop block of that harvest belongs
 * to the harvest, a click on anything else belongs here.
 */
public final class AreaPlantListener implements Listener {
    /** One kind of seed available for this click and how many of it the player can still pay with. */
    private static final class Kind {
        final PlantEntry entry; int supply;
        Kind(PlantEntry entry, int supply) { this.entry = entry; this.supply = supply; }
    }
    private record Cell(Block soil, Block above, Kind kind, boolean till) {}

    static AreaPlantMechanic mechanic(ItemStack item) {
        String id = item == null || item.getType().isAir() ? null : NexoItems.idFromItem(item);
        Mechanics m = id == null ? null : NexoAddon.getInstance().getMechanics().get(id);
        return m == null ? null : m.getAreaPlantMechanic();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent event) {
        if (mechanic(event.getItemInHand()) == null) return;
        event.setBuild(false);
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK
            || event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
        Player player = event.getPlayer();
        ItemStack tool = player.getInventory().getItemInMainHand();
        AreaPlantMechanic cfg = mechanic(tool);
        Block clicked = event.getClickedBlock();
        if (cfg == null || clicked == null || !allowed(player, cfg)) return;
        String id = NexoItems.idFromItem(tool);
        Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(id);
        AreaHarvestMechanic harvest = mechanics == null ? null : mechanics.getAreaHarvestMechanic();
        if (harvest != null && harvest.crops().contains(clicked.getType())) return; // priority: crops belong to the harvest
        Block origin = origin(clicked, cfg);
        if (origin == null) return;
        event.setUseItemInHand(Event.Result.DENY);

        NamespacedKey cooldown = PersistentCooldowns.key("area_plant", id);
        if (PersistentCooldowns.active(player, cooldown, System.currentTimeMillis())) { cfg.messages().send(player, "cooldown", "area_plant.cooldown"); return; }
        int uses = cfg.limits().hasUses() ? cfg.limits().getUses(tool) : Integer.MAX_VALUE;
        if (uses <= 0) { cfg.messages().send(player, "empty", "area_plant.empty"); return; }
        List<Kind> kinds = kinds(player, cfg);
        if (kinds.isEmpty()) { cfg.messages().send(player, "no_seed", "area_plant.no_seed"); return; }

        int limit = Math.min(cfg.maxBlocks(), "plant".equals(cfg.usesPer()) ? uses : Integer.MAX_VALUE);
        int[] shortage = {0};
        List<Cell> cells = plan(player, origin, cfg, kinds, limit, shortage);
        if (cells.isEmpty()) { cfg.messages().send(player, shortage[0] > 0 ? "no_seed" : "no_soil", shortage[0] > 0 ? "area_plant.no_seed" : "area_plant.no_soil"); return; }

        Map<Block, BlockState> tilled = new LinkedHashMap<>();
        List<Placement> placements = new ArrayList<>();
        for (Cell cell : cells) {
            if (cell.till()) {
                tilled.put(cell.above(), cell.soil().getState());
                cell.soil().setBlockData(Material.FARMLAND.createBlockData(), false);
            }
            placements.add(Placement.of(cell.above(), cell.kind().entry.seed(), cell.kind().entry.plant().createBlockData()));
        }
        ItemStack before = tool.clone();
        PlacementOptions options = new PlacementOptions(PlacementOptions.Replace.AIR, false, cfg.scope(), false, BlockFilter.PERMISSIVE);
        PlacementResult result = PlacementService.place(player, "area_plant", placements, options);
        Set<Block> planted = new HashSet<>();
        result.placed().forEach(p -> planted.add(p.placement().block()));
        int tillKept = 0;
        for (var entry : tilled.entrySet()) {
            if (planted.contains(entry.getKey())) tillKept++;
            else entry.getValue().update(true, false); // never leave tilled soil without its plant
        }
        if (result.isEmpty()) { cfg.messages().send(player, "no_soil", "area_plant.no_soil"); return; }

        event.setUseInteractedBlock(Event.Result.DENY);
        charge(player, before, cfg, result.placedCount());
        wear(player, cfg, tillKept);
        if (cfg.cooldownSeconds() > 0) PersistentCooldowns.start(player, cooldown, System.currentTimeMillis() + cfg.cooldownSeconds() * 1000L);
        effects(player, cfg, result);
        int wanted = result.placedCount() + shortage[0];
        if (shortage[0] > 0) cfg.messages().send(player, "partial", "area_plant.partial", result.placedCount(), wanted);
        else cfg.messages().send(player, "planted", "area_plant.planted", result.placedCount());
    }

    // ------------------------------------------------------------------ planning

    /** The soil of the click: the clicked block itself if it is (or can become) soil, or the soil below a young plant. */
    private static Block origin(Block clicked, AreaPlantMechanic cfg) {
        if (soilLike(clicked, cfg)) return clicked;
        var data = clicked.getBlockData();
        if (data instanceof Ageable || data instanceof Sapling) {
            Block below = clicked.getRelative(BlockFace.DOWN);
            if (soilLike(below, cfg)) return below;
        }
        return null;
    }

    private static boolean soilLike(Block block, AreaPlantMechanic cfg) {
        Material type = block.getType();
        if (cfg.till() && AreaPlantMechanic.TILLABLE.contains(type)) return true;
        return cfg.plants().values().stream().anyMatch(entry -> entry.soils().contains(type));
    }

    private List<Kind> kinds(Player player, AreaPlantMechanic cfg) {
        PlayerInventory inventory = player.getInventory();
        List<Kind> result = new ArrayList<>();
        int[] slots = switch (cfg.seedSource()) {
            case "offhand" -> new int[]{40};
            case "first_hotbar" -> java.util.stream.IntStream.rangeClosed(0, 8).toArray();
            default -> java.util.stream.IntStream.concat(java.util.stream.IntStream.rangeClosed(0, 35), java.util.stream.IntStream.of(40)).toArray();
        };
        for (int slot : slots) {
            ItemStack stack = inventory.getItem(slot);
            if (stack == null || stack.getType().isAir()) continue;
            for (PlantEntry entry : cfg.plants().values()) {
                if (!entry.seed().matches(stack) || result.stream().anyMatch(kind -> kind.entry == entry)) continue;
                result.add(new Kind(entry, PlacementService.count(inventory, entry.seed(), cfg.scope())));
                break;
            }
            if (!"mixed".equals(cfg.seedSource()) && !result.isEmpty()) break; // first matching seed only
        }
        return result;
    }

    private List<Cell> plan(Player player, Block origin, AreaPlantMechanic cfg, List<Kind> kinds, int limit, int[] shortage) {
        List<Cell> cells = new ArrayList<>();
        PlacementOptions free = PlacementOptions.defaults();
        int next = 0;
        for (int[] offset : AreaPlantPlanner.offsets(cfg.radius(), cfg.spacing())) {
            if (cells.size() >= limit) break;
            for (int dy : AreaPlantPlanner.levels(cfg.heightTolerance())) {
                int x = origin.getX() + offset[0], y = origin.getY() + dy, z = origin.getZ() + offset[1];
                var world = origin.getWorld();
                if (y < world.getMinHeight() || y + 1 >= world.getMaxHeight() || !world.isChunkLoaded(x >> 4, z >> 4)) continue;
                Block soil = world.getBlockAt(x, y, z);
                if (!PlacementSupport.ownedAndLoaded(soil) || !PlacementSupport.vanilla(soil) || TemporaryBlocks.isTemporary(soil)) continue;
                Block above = soil.getRelative(BlockFace.UP);
                if (!PlacementService.isFree(above, free)) continue;
                boolean fits = false, assigned = false;
                for (int i = 0; i < kinds.size(); i++) {
                    Kind kind = kinds.get((next + i) % kinds.size());
                    boolean direct = kind.entry.soils().contains(soil.getType());
                    boolean tillable = cfg.till() && !direct && kind.entry.soils().contains(Material.FARMLAND) && AreaPlantMechanic.TILLABLE.contains(soil.getType())
                        && BlockStateAccess.mayModify(player, List.of(soil));
                    if (!direct && !tillable) continue;
                    fits = true;
                    if (kind.supply <= 0) continue;
                    kind.supply--;
                    next = (next + i + 1) % kinds.size();
                    cells.add(new Cell(soil, above, kind, tillable));
                    assigned = true;
                    break;
                }
                if (fits && !assigned) shortage[0]++; // soil would do, the seed ran out
                if (fits) break;
            }
        }
        return cells;
    }

    // ------------------------------------------------------------------ costs and effects

    private static void charge(Player player, ItemStack before, AreaPlantMechanic cfg, int planted) {
        if (!cfg.limits().hasUses()) return;
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!hand.isSimilar(before)) return; // never write over a tool replaced by a callback
        ItemStack charged = hand.clone();
        int times = "plant".equals(cfg.usesPer()) ? planted : 1;
        for (int i = 0; i < times; i++) {
            var result = cfg.limits().tryUse(charged);
            if (result == MechanicLimits.UseResult.EMPTY || result == MechanicLimits.UseResult.LAST_USE) break;
        }
        player.getInventory().setItemInMainHand(charged.getAmount() <= 0 ? null : charged);
    }

    /** Hoe wear for tilled soil, only if the tool has durability. */
    private static void wear(Player player, AreaPlantMechanic cfg, int tilled) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (tilled <= 0 || cfg.tillDurability() <= 0 || hand.getType().isAir() || TargetFilter.maxDurability(hand) <= 0) return;
        hand.damage(tilled * cfg.tillDurability(), player);
    }

    private static void effects(Player player, AreaPlantMechanic cfg, PlacementResult result) {
        var first = result.placed().get(0).placement().block();
        if (cfg.sound() != null) player.getWorld().playSound(first.getLocation().add(.5, .5, .5), cfg.sound(), 1f, 1f);
        if (cfg.particle() != null) {
            int step = Math.max(1, result.placedCount() / 16);
            for (int i = 0; i < result.placedCount(); i += step)
                cfg.particle().spawn(player.getWorld(), result.placed().get(i).placement().block().getLocation().add(.5, .3, .5), 3, .25);
        }
    }

    private boolean allowed(Player player, AreaPlantMechanic cfg) {
        return EquipmentConditions.matches(player, "mainhand", EquipmentSlot.HAND, cfg.limits(), cfg.sets(),
            EquipmentSetEvaluator.snapshot(player, NexoItems::idFromItem), id -> {
                Mechanics m = NexoAddon.getInstance().getMechanics().get(id);
                return m == null ? Set.of() : m.getEquipmentSets();
            });
    }
}
