package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;
import zone.vao.nexoAddon.items.mechanics.MeasureGeometry.Dimensions;
import zone.vao.nexoAddon.utils.Messages;
import zone.vao.nexoAddon.utils.PlacementSupport;

import java.util.*;

/**
 * Measuring wand. Points live in memory only (cleared on world change, quit, death, reload and shutdown). One shared
 * task serves all players: it shows the action bar and the particle frame while a wand is in the main hand, draws the
 * live measure towards the aimed block while only point 1 is set, and advances block counts with a fixed per-run budget.
 */
public final class MeasureListener implements Listener {
    static final int TASK_PERIOD = 5, COUNT_BUDGET_PER_RUN = 4096;

    /** Block count of a box, advanced in slices; only loaded chunks, unloaded ones mark the result as incomplete. */
    static final class Count {
        final World world; final int minX, minY, minZ, sx, sy, sz; final long total;
        long next; long counted; boolean incomplete, done;

        Count(World world, int[] a, int[] b) {
            this.world = world;
            minX = Math.min(a[0], b[0]); minY = Math.min(a[1], b[1]); minZ = Math.min(a[2], b[2]);
            sx = Math.abs(a[0] - b[0]) + 1; sy = Math.abs(a[1] - b[1]) + 1; sz = Math.abs(a[2] - b[2]) + 1;
            total = (long) sx * sy * sz;
        }

        void advance(int budget) {
            int lastCx = Integer.MIN_VALUE, lastCz = Integer.MIN_VALUE;
            boolean loaded = false;
            for (int i = 0; i < budget && next < total; i++, next++) {
                int x = minX + (int) (next % sx), z = minZ + (int) ((next / sx) % sz), y = minY + (int) (next / ((long) sx * sz));
                int cx = x >> 4, cz = z >> 4;
                if (cx != lastCx || cz != lastCz) {
                    lastCx = cx; lastCz = cz;
                    loaded = world.isChunkLoaded(cx, cz) && Bukkit.isOwnedByCurrentRegion(world, cx, cz);
                }
                if (!loaded) { incomplete = true; continue; }
                if (y < world.getMinHeight() || y >= world.getMaxHeight()) continue;
                if (!world.getBlockAt(x, y, z).getType().isAir()) counted++;
            }
            done = next >= total;
        }
    }

    static final class Selection {
        final UUID world; int[] pos1, pos2; Count count; boolean summarySent; int lastOutline = -1000;
        Selection(UUID world) { this.world = world; }
        boolean complete() { return pos1 != null && pos2 != null; }
    }

    private final Map<UUID, Selection> selections = new HashMap<>();
    private BukkitTask task;

    public void start(NexoAddon plugin) {
        stop();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, TASK_PERIOD, TASK_PERIOD);
    }

    /** Drops all selections (config reload). */
    public void clear() { selections.clear(); }

    public void stop() {
        if (task != null) task.cancel();
        task = null;
        selections.clear();
    }

    static MeasureMechanic mechanic(ItemStack item) {
        String id = item == null || item.getType().isAir() ? null : NexoItems.idFromItem(item);
        Mechanics m = id == null ? null : NexoAddon.getInstance().getMechanics().get(id);
        return m == null ? null : m.getMeasureMechanic();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent event) {
        if (mechanic(event.getItemInHand()) == null) return;
        event.setBuild(false);
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        MeasureMechanic cfg = mechanic(player.getInventory().getItemInMainHand());
        if (cfg == null || !allowed(player, cfg)) return;
        Action action = event.getAction();
        boolean sneaking = player.isSneaking();
        Block clicked = event.getClickedBlock();
        if (clicked != null && (cfg.pos1().matches(action, sneaking, true) || cfg.pos2().matches(action, sneaking, true))) {
            event.setCancelled(true); // no block is broken, no container opens
            event.setUseItemInHand(Event.Result.DENY);
            Block point = cfg.face() ? clicked.getRelative(event.getBlockFace()) : clicked;
            setPoint(player, cfg, point, cfg.pos1().matches(action, sneaking, true));
        } else if (clicked == null && cfg.reset().matches(action, sneaking, false)) {
            event.setCancelled(true);
            if (selections.remove(player.getUniqueId()) != null) cfg.messages().send(player, "reset", "measure.reset");
        }
    }

    private void setPoint(Player player, MeasureMechanic cfg, Block point, boolean first) {
        Selection selection = selections.computeIfAbsent(player.getUniqueId(), id -> new Selection(player.getWorld().getUID()));
        if (!selection.world.equals(player.getWorld().getUID())) {
            selections.put(player.getUniqueId(), selection = new Selection(player.getWorld().getUID()));
        }
        int[] position = {point.getX(), point.getY(), point.getZ()};
        if (first) selection.pos1 = position; else selection.pos2 = position;
        selection.count = null;
        selection.summarySent = false;
        selection.lastOutline = -1000;
        String text = position[0] + ", " + position[1] + ", " + position[2];
        cfg.messages().send(player, first ? "pos1_set" : "pos2_set", first ? "measure.pos1_set" : "measure.pos2_set", text);
        if (!selection.complete()) return;
        Dimensions d = MeasureGeometry.dimensions(selection.pos1, selection.pos2);
        if (d.longestEdge() > cfg.maxRange()) { cfg.messages().send(player, "too_large", "measure.too_large", cfg.maxRange()); return; }
        if (cfg.countBlocks() && d.volume() <= cfg.countMaxVolume()) selection.count = new Count(point.getWorld(), selection.pos1, selection.pos2);
        else sendSummary(player, cfg, selection, d, null);
    }

    // ------------------------------------------------------------------ task

    private void tick() {
        int now = Bukkit.getCurrentTick();
        for (Player player : Bukkit.getOnlinePlayers()) {
            Selection selection = selections.get(player.getUniqueId());
            ItemStack held = player.getInventory().getItemInMainHand();
            MeasureMechanic cfg = mechanic(held);
            if (selection != null && !selection.world.equals(player.getWorld().getUID())) { selections.remove(player.getUniqueId()); continue; }
            if (cfg == null || !allowed(player, cfg)) continue;
            if (selection != null && selection.count != null && !selection.count.done) selection.count.advance(COUNT_BUDGET_PER_RUN);
            int[] a = selection == null ? null : selection.pos1, b = selection == null ? null : selection.pos2;
            boolean live = false;
            if (a != null && b == null) { b = aimedPoint(player, cfg); live = b != null; }
            else if (a == null && b != null) { a = b; b = aimedPoint(player, cfg); live = b != null; }
            if (a == null || b == null) continue;
            Dimensions d = MeasureGeometry.dimensions(a, b);
            if (d.longestEdge() > cfg.maxRange()) continue;
            if (now - (selection == null ? -1000 : selection.lastOutline) < cfg.outlineInterval() && !live) continue;
            if (selection != null) selection.lastOutline = now;
            String blocks = blocksText(selection, live);
            if (selection != null && selection.count != null && selection.count.done && !selection.summarySent) sendSummary(player, cfg, selection, d, blocks);
            display(player, cfg, d, a, b, blocks);
            if (cfg.outline()) for (double[] point : MeasureGeometry.outline(a, b, cfg.outlineMaxPoints()))
                cfg.outlineParticle().spawn(player, new Location(player.getWorld(), point[0], point[1], point[2]), 1, 0);
        }
    }

    private static String blocksText(Selection selection, boolean live) {
        if (live || selection == null || selection.count == null) return "?";
        return selection.count.done ? selection.count.counted + (selection.count.incomplete ? "+" : "") : "…";
    }

    private void sendSummary(Player player, MeasureMechanic cfg, Selection selection, Dimensions d, String blocks) {
        if (selection.summarySent || !cfg.chatSummary()) { selection.summarySent = true; return; }
        selection.summarySent = true;
        if (blocks == null) cfg.messages().chat(player, "summary", "measure.summary", d.x(), d.y(), d.z(), d.volume(), d.area(), d.distanceText());
        else cfg.messages().chat(player, "summary_blocks", "measure.summary_blocks", d.x(), d.y(), d.z(), d.volume(), d.area(), d.distanceText(), blocks);
    }

    private void display(Player player, MeasureMechanic cfg, Dimensions d, int[] a, int[] b, String blocks) {
        String template = cfg.actionbar() != null ? cfg.actionbar() : Messages.text(player, "measure.display");
        if (template == null || template.isBlank()) return;
        TagResolver resolver = TagResolver.resolver(
            Placeholder.unparsed("x", String.valueOf(d.x())), Placeholder.unparsed("y", String.valueOf(d.y())),
            Placeholder.unparsed("z", String.valueOf(d.z())), Placeholder.unparsed("volume", String.valueOf(d.volume())),
            Placeholder.unparsed("area", String.valueOf(d.area())), Placeholder.unparsed("distance", d.distanceText()),
            Placeholder.unparsed("blocks", blocks), Placeholder.unparsed("pos1", a[0] + ", " + a[1] + ", " + a[2]),
            Placeholder.unparsed("pos2", b[0] + ", " + b[1] + ", " + b[2]));
        player.sendActionBar(MiniMessage.miniMessage().deserialize(template, resolver));
    }

    /** The block (or face cell) the player aims at, within interaction range; null if none or not loaded. */
    private static int[] aimedPoint(Player player, MeasureMechanic cfg) {
        var attribute = player.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
        double reach = PlacementSupport.loadedRayRange(player.getEyeLocation(), attribute == null ? 4.5 : attribute.getValue());
        if (reach <= 0) return null;
        var ray = player.getWorld().rayTraceBlocks(player.getEyeLocation(), player.getEyeLocation().getDirection(), reach, FluidCollisionMode.NEVER, true);
        if (ray == null || ray.getHitBlock() == null) return null;
        Block hit = cfg.face() && ray.getHitBlockFace() != null ? ray.getHitBlock().getRelative(ray.getHitBlockFace()) : ray.getHitBlock();
        return new int[]{hit.getX(), hit.getY(), hit.getZ()};
    }

    private boolean allowed(Player player, MeasureMechanic cfg) {
        return EquipmentConditions.matches(player, "mainhand", EquipmentSlot.HAND, cfg.limits(), cfg.sets(),
            EquipmentSetEvaluator.snapshot(player, NexoItems::idFromItem), id -> {
                Mechanics m = NexoAddon.getInstance().getMechanics().get(id);
                return m == null ? Set.of() : m.getEquipmentSets();
            });
    }

    @EventHandler public void onWorldChange(PlayerChangedWorldEvent event) { selections.remove(event.getPlayer().getUniqueId()); }
    @EventHandler public void onQuit(PlayerQuitEvent event) { selections.remove(event.getPlayer().getUniqueId()); }
    @EventHandler public void onDeath(PlayerDeathEvent event) { selections.remove(event.getEntity().getUniqueId()); }
}
