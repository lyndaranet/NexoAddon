package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;
import zone.vao.nexoAddon.utils.Messages;
import zone.vao.nexoAddon.utils.PlacementSupport;
import zone.vao.nexoAddon.utils.StatusLore;
import zone.vao.nexoAddon.utils.placement.*;
import zone.vao.nexoAddon.utils.placement.PlacementResult.PlacedBlock;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Builder wand: right click on a face places blocks, the switch trigger changes the mode, shift + right click in the
 * air undoes the last activation. One shared preview task (every {@value #PREVIEW_INTERVAL} ticks) draws the planned
 * cells for the holding player only. The wand item itself is never placed as a block.
 */
public final class BuilderWandListener implements Listener {
    static final NamespacedKey MODE_KEY = new NamespacedKey("nexoaddon", "builder_wand_mode");
    static final NamespacedKey MODE_LORE_KEY = new NamespacedKey("nexoaddon", "builder_wand_mode_lore");
    static final int PREVIEW_INTERVAL = 4, PREVIEW_POINT_BUDGET = 96, PREVIEW_REPLAN_TICKS = 20;

    private record Undo(long expires, List<PlacedBlock> blocks) {}
    private record Preview(String key, List<Block> cells, int plannedAt) {}

    private final Map<UUID, Undo> undo = new ConcurrentHashMap<>();
    private final Map<UUID, Preview> previews = new HashMap<>();
    private BukkitTask previewTask;

    public void start(NexoAddon plugin) {
        stop();
        previewTask = Bukkit.getScheduler().runTaskTimer(plugin, this::previewTick, PREVIEW_INTERVAL, PREVIEW_INTERVAL);
    }

    public void stop() {
        if (previewTask != null) previewTask.cancel();
        previewTask = null;
        previews.clear();
        undo.clear();
    }

    static BuilderWandMechanic mechanic(ItemStack item) {
        String id = item == null || item.getType().isAir() ? null : NexoItems.idFromItem(item);
        Mechanics m = id == null ? null : NexoAddon.getInstance().getMechanics().get(id);
        return m == null ? null : m.getBuilderWandMechanic();
    }

    /** The wand is a tool, never a block. Cancelled first so no other plugin ever sees a placement. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent event) {
        if (mechanic(event.getItemInHand()) == null) return;
        event.setBuild(false);
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        ItemStack wand = player.getInventory().getItemInMainHand();
        BuilderWandMechanic cfg = mechanic(wand);
        if (cfg == null || !allowed(player, cfg)) return;
        String id = NexoItems.idFromItem(wand);
        Action action = event.getAction();
        boolean sneaking = player.isSneaking();
        if ((action == Action.LEFT_CLICK_BLOCK || action == Action.LEFT_CLICK_AIR) && switchesMode(cfg, sneaking)) {
            event.setCancelled(true);
            switchMode(player, wand, cfg);
        } else if (action == Action.RIGHT_CLICK_AIR && sneaking && cfg.undoSeconds() > 0) {
            undo(player, cfg);
        } else if (action == Action.RIGHT_CLICK_BLOCK && event.useInteractedBlock() != Event.Result.DENY
            && event.useItemInHand() != Event.Result.DENY) {
            build(event, player, wand, id, cfg);
        }
    }

    private static boolean switchesMode(BuilderWandMechanic cfg, boolean sneaking) {
        return switch (cfg.switchTrigger()) {
            case "left_click" -> !sneaking;
            case "shift_left_click" -> sneaking;
            default -> false;
        };
    }

    private boolean allowed(Player player, BuilderWandMechanic cfg) {
        return EquipmentConditions.matches(player, "mainhand", EquipmentSlot.HAND, cfg.limits(), cfg.sets(),
            EquipmentSetEvaluator.snapshot(player, NexoItems::idFromItem), id -> {
                Mechanics m = NexoAddon.getInstance().getMechanics().get(id);
                return m == null ? Set.of() : m.getEquipmentSets();
            });
    }

    // ------------------------------------------------------------------ modes

    static String currentMode(ItemStack wand, BuilderWandMechanic cfg) {
        String stored = wand.hasItemMeta() ? wand.getItemMeta().getPersistentDataContainer().get(MODE_KEY, PersistentDataType.STRING) : null;
        return stored != null && cfg.modes().contains(stored) ? stored : cfg.modes().get(0);
    }

    private void switchMode(Player player, ItemStack wand, BuilderWandMechanic cfg) {
        if (cfg.modes().size() < 2) return;
        String next = cfg.modes().get((cfg.modes().indexOf(currentMode(wand, cfg)) + 1) % cfg.modes().size());
        writeMode(player, wand, cfg, next);
        player.getInventory().setItemInMainHand(wand);
        cfg.messages().send(player, "mode_changed", "builder_wand.mode_changed", modeName(player, next));
    }

    private static void writeMode(Player player, ItemStack wand, BuilderWandMechanic cfg, String mode) {
        ItemMeta meta = wand.getItemMeta();
        meta.getPersistentDataContainer().set(MODE_KEY, PersistentDataType.STRING, mode);
        if (cfg.modeLore() != null && !cfg.modeLore().isBlank())
            StatusLore.set(meta, MODE_LORE_KEY, StatusLore.parse(cfg.modeLore().replace("{mode}", modeName(player, mode))));
        wand.setItemMeta(meta);
    }

    private static String modeName(Player player, String mode) {
        String text = Messages.text(player, "builder_wand.mode_" + mode);
        return text == null ? mode : text;
    }

    // ------------------------------------------------------------------ build

    private void build(PlayerInteractEvent event, Player player, ItemStack wand, String id, BuilderWandMechanic cfg) {
        Block clicked = event.getClickedBlock();
        BlockFace face = event.getBlockFace();
        if (clicked == null) return;
        event.setUseItemInHand(Event.Result.DENY);
        NamespacedKey cooldown = PersistentCooldowns.key("builder_wand", id);
        if (PersistentCooldowns.active(player, cooldown, System.currentTimeMillis())) { cfg.messages().send(player, "cooldown", "builder_wand.cooldown"); return; }
        BlockRef ref = BlockRef.of(clicked);
        if (ref == null || !cfg.blocks().accepts(ref)) {
            if (!clicked.getType().isInteractable()) cfg.messages().send(player, "block_not_allowed", "builder_wand.block_not_allowed");
            return;
        }
        int budget = Integer.MAX_VALUE;
        if (cfg.limits().hasUses()) {
            budget = "block".equals(cfg.usesPer()) ? cfg.limits().getUses(wand) : Integer.MAX_VALUE;
            if (cfg.limits().getUses(wand) <= 0) { cfg.messages().send(player, "empty", "builder_wand.empty"); return; }
        }
        String mode = currentMode(wand, cfg);
        PlacementOptions options = cfg.options();
        List<Block> cells = WandModes.get(mode).plan(new WandMode.Context(player, clicked, face, cfg, block -> PlacementService.isFree(block, options)));
        if (cells.size() > budget) cells = cells.subList(0, budget);
        var data = cfg.copyState() ? clicked.getBlockData() : (ref.isNexo() ? null : ref.material().createBlockData());
        List<Placement> planned = new ArrayList<>();
        for (Block cell : cells) planned.add(ref.isNexo() ? Placement.nexo(cell, ref.nexoId()) : Placement.of(cell, ref, data.clone()));
        if (planned.isEmpty()) { cfg.messages().send(player, "nothing_placed", "builder_wand.nothing_placed"); return; }

        ItemStack before = wand.clone();
        PlacementResult result = PlacementService.place(player, "builder_wand", planned, options);
        if (result.isEmpty()) {
            cfg.messages().send(player, result.skipped(PlacementResult.Reason.NO_MATERIAL) > 0 ? "no_material" : "nothing_placed",
                result.skipped(PlacementResult.Reason.NO_MATERIAL) > 0 ? "builder_wand.no_material" : "builder_wand.nothing_placed", ref);
            return;
        }
        event.setUseInteractedBlock(Event.Result.DENY);
        charge(player, before, cfg, result.placedCount());
        if (cfg.cooldownSeconds() > 0) PersistentCooldowns.start(player, cooldown, System.currentTimeMillis() + cfg.cooldownSeconds() * 1000L);
        if (cfg.undoSeconds() > 0) undo.put(player.getUniqueId(), new Undo(System.currentTimeMillis() + cfg.undoSeconds() * 1000L, result.placed()));
        effects(player, cfg, result);
        long missing = result.skipped(PlacementResult.Reason.NO_MATERIAL);
        if (missing > 0) cfg.messages().send(player, "partial", "builder_wand.partial", result.placedCount(), result.placedCount() + missing);
        else cfg.messages().send(player, "placed", "builder_wand.placed", result.placedCount());
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (cfg.modeLore() != null && !hand.getType().isAir() && mechanic(hand) == cfg) { writeMode(player, hand, cfg, currentMode(hand, cfg)); player.getInventory().setItemInMainHand(hand); }
    }

    private void charge(Player player, ItemStack before, BuilderWandMechanic cfg, int placed) {
        if (!cfg.limits().hasUses()) return;
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!hand.isSimilar(before)) return; // a callback replaced the tool: never write over it
        ItemStack charged = hand.clone();
        int times = "block".equals(cfg.usesPer()) ? placed : 1;
        for (int i = 0; i < times; i++) {
            var result = cfg.limits().tryUse(charged);
            if (result == MechanicLimits.UseResult.EMPTY || result == MechanicLimits.UseResult.LAST_USE) break;
        }
        player.getInventory().setItemInMainHand(charged.getAmount() <= 0 ? null : charged);
    }

    private static void effects(Player player, BuilderWandMechanic cfg, PlacementResult result) {
        Block first = result.placed().get(0).placement().block();
        Location at = first.getLocation().add(.5, .5, .5);
        if (cfg.sound() != null) player.getWorld().playSound(at, cfg.sound(), 1f, 1f);
        if (cfg.particle() != null) {
            int step = Math.max(1, result.placedCount() / 16);
            for (int i = 0; i < result.placedCount(); i += step)
                cfg.particle().spawn(player.getWorld(), result.placed().get(i).placement().block().getLocation().add(.5, .5, .5), 4, .3);
        }
    }

    // ------------------------------------------------------------------ undo

    private void undo(Player player, BuilderWandMechanic cfg) {
        Undo entry = undo.remove(player.getUniqueId());
        if (entry == null || System.currentTimeMillis() > entry.expires()) { cfg.messages().send(player, "undo_nothing", "builder_wand.undo_nothing"); return; }
        List<ItemStack> refund = PlacementService.undo(player, entry.blocks());
        for (ItemStack item : refund)
            for (ItemStack rest : player.getInventory().addItem(item).values()) player.getWorld().dropItem(player.getLocation(), rest);
        if (refund.isEmpty() && player.getGameMode() != GameMode.CREATIVE) cfg.messages().send(player, "undo_nothing", "builder_wand.undo_nothing");
        else cfg.messages().send(player, "undone", "builder_wand.undone", refund.size());
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) { undo.remove(event.getPlayer().getUniqueId()); previews.remove(event.getPlayer().getUniqueId()); }

    // ------------------------------------------------------------------ preview

    private void previewTick() {
        int now = Bukkit.getCurrentTick();
        Set<UUID> active = new HashSet<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            ItemStack wand = player.getInventory().getItemInMainHand();
            BuilderWandMechanic cfg = mechanic(wand);
            if (cfg == null || !cfg.preview() || !cfg.limits().isAllowed(player.getWorld())) continue;
            var hit = aimed(player);
            if (hit == null) continue;
            Block clicked = hit.getHitBlock();
            BlockRef ref = BlockRef.of(clicked);
            if (ref == null || !cfg.blocks().accepts(ref)) continue;
            active.add(player.getUniqueId());
            String mode = currentMode(wand, cfg);
            String key = clicked.getWorld().getUID() + ":" + clicked.getX() + "," + clicked.getY() + "," + clicked.getZ() + ":"
                + hit.getHitBlockFace() + ":" + mode + ":" + player.getFacing() + ":" + NexoItems.idFromItem(wand);
            Preview cached = previews.get(player.getUniqueId());
            if (cached == null || !cached.key().equals(key) || now - cached.plannedAt() >= PREVIEW_REPLAN_TICKS) {
                var options = cfg.options();
                cached = new Preview(key, WandModes.get(mode).plan(new WandMode.Context(player, clicked, hit.getHitBlockFace(), cfg,
                    block -> PlacementService.isFree(block, options))), now);
                previews.put(player.getUniqueId(), cached);
            }
            int step = Math.max(1, (int) Math.ceil(cached.cells().size() / (double) PREVIEW_POINT_BUDGET));
            for (int i = 0; i < cached.cells().size(); i += step)
                cfg.previewParticle().spawn(player, cached.cells().get(i).getLocation().add(.5, .5, .5), 1, 0);
        }
        previews.keySet().retainAll(active);
    }

    private static org.bukkit.util.RayTraceResult aimed(Player player) {
        var attribute = player.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
        double reach = attribute == null ? 4.5 : attribute.getValue();
        var eye = player.getEyeLocation();
        reach = PlacementSupport.loadedRayRange(eye, reach);
        if (reach <= 0) return null;
        var ray = player.getWorld().rayTraceBlocks(eye, eye.getDirection(), reach, FluidCollisionMode.NEVER, true);
        return ray == null || ray.getHitBlock() == null || ray.getHitBlockFace() == null ? null : ray;
    }
}
