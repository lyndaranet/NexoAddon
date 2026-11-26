package zone.vao.nexoAddon.items.mechanics;

import com.jeff_media.customblockdata.CustomBlockData;
import com.nexomc.nexo.api.NexoItems;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.SpongeAbsorbEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;
import zone.vao.nexoAddon.items.mechanics.SpongePlanner.Cell;
import zone.vao.nexoAddon.items.mechanics.SpongePlanner.Kind;
import zone.vao.nexoAddon.utils.BlockStateAccess;
import zone.vao.nexoAddon.utils.Messages;
import zone.vao.nexoAddon.utils.PlacementSupport;

/**
 * Eine synchrone Aktivierung nach der endgültigen Interaktionsentscheidung (MONITOR, Item-Nutzung nicht verweigert).
 * Plan (reine Suche) -> {@link SpongeAbsorbEvent} -> Änderung je Zelle -> Kosten nur bei tatsächlich entfernter
 * Flüssigkeit. Es entstehen weder Items noch Eimer; nachfließende Flüssigkeit wird durch Blockphysik nicht verhindert.
 */
public final class SpecialSpongeListener implements Listener {
    interface Access {
        String id(ItemStack item);
        SpecialSpongeMechanic mechanic(String id);
        Set<String> memberships(String id);
        default Object identity(ItemStack item) { return item; }
        int tick();
        long now();
        /** The block aimed at, fluids included, or null. */
        Block target(Player player);
        SpongePlanner.Grid grid(Player player, SpecialSpongeMechanic mechanic);
        /** Fires the cancellable absorb event; returns the cells that remain, none when cancelled. */
        List<Cell> absorbEvent(Block origin, List<Cell> cells);
        /** Removes the fluid of one cell without destroying a waterlogged block; true when it really changed. */
        boolean drain(World world, Cell cell);
        void effects(Player player, Block origin, SpecialSpongeMechanic mechanic);
        void message(Player player, String key, Object... args);
    }

    private final Access access;
    private final Map<UUID, Integer> ticks = new ConcurrentHashMap<>();
    private final Set<UUID> active = ConcurrentHashMap.newKeySet();

    public SpecialSpongeListener(NexoAddon plugin) {
        this(new Access() {
            public String id(ItemStack item) { return NexoItems.idFromItem(item); }
            public SpecialSpongeMechanic mechanic(String id) { var m = plugin.getMechanics().get(id); return m == null ? null : m.getSpecialSpongeMechanic(); }
            public Set<String> memberships(String id) { return ItemMechanics.memberships(id); }
            public Object identity(ItemStack item) { return org.bukkit.craftbukkit.inventory.CraftItemStack.unwrap(item); }
            public int tick() { return Bukkit.getCurrentTick(); }
            public long now() { return System.currentTimeMillis(); }
            public Block target(Player player) { return aimedFluid(player); }
            public SpongePlanner.Grid grid(Player player, SpecialSpongeMechanic mechanic) {
                World world = player.getWorld();
                return new SpongePlanner.Grid() {
                    private Block at(int x, int y, int z) {
                        if (y < world.getMinHeight() || y >= world.getMaxHeight() || !world.isChunkLoaded(x >> 4, z >> 4)) return null; // never load chunks
                        Block block = world.getBlockAt(x, y, z);
                        return PlacementSupport.ownedAndLoaded(block) ? block : null;
                    }
                    public Kind kind(int x, int y, int z) {
                        Block block = at(x, y, z);
                        if (block == null) return Kind.NONE;
                        return classify(block);
                    }
                    public boolean allowed(int x, int y, int z) {
                        Block block = at(x, y, z);
                        // Other mechanics' journals and any NexoAddon block data are authoritative; never compete with them.
                        return block != null && !TemporaryBlocks.isTemporary(block) && PlacementSupport.vanilla(block)
                            && !CustomBlockData.hasCustomBlockData(block, plugin) && BlockStateAccess.mayModify(player, List.of(block));
                    }
                };
            }
            public List<Cell> absorbEvent(Block origin, List<Cell> cells) {
                return absorption(origin, cells);
            }
            public boolean drain(World world, Cell cell) { return drainCell(world, cell); }

            public void effects(Player player, Block origin, SpecialSpongeMechanic m) {
                Location at = origin.getLocation().add(.5, .5, .5);
                if (m.particle() != null) origin.getWorld().spawnParticle(m.particle(), at, m.particleCount(), .5, .5, .5, 0);
                if (m.sound() != null) origin.getWorld().playSound(at, m.sound(), 1f, 1f);
            }
            public void message(Player player, String key, Object... args) { Messages.send(player, "special_sponge." + key, args); }
        });
    }
    static Block aimedFluid(Player player) {
        var attribute = player.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
        double reach = attribute == null ? 4.5 : attribute.getValue();
        var eye = player.getEyeLocation(); reach = PlacementSupport.loadedRayRange(eye, reach);
        if (reach <= 0) return null;
        var ray = player.getWorld().rayTraceBlocks(eye, eye.getDirection(), reach, FluidCollisionMode.ALWAYS, true);
        return ray == null ? null : ray.getHitBlock();
    }
    static Kind classify(Block block) {
        if (block == null) return Kind.NONE;
        var data = block.getBlockData();
        if (block.getType() == Material.WATER || block.getType() == Material.LAVA) {
            boolean source = data instanceof Levelled level && level.getLevel() == 0;
            return block.getType() == Material.WATER ? (source ? Kind.WATER_SOURCE : Kind.WATER_FLOW)
                : (source ? Kind.LAVA_SOURCE : Kind.LAVA_FLOW);
        }
        return data instanceof Waterlogged water && water.isWaterlogged() ? Kind.WATERLOGGED : Kind.NONE;
    }
    static List<Cell> absorption(Block origin, List<Cell> cells) {
        List<BlockState> states = new ArrayList<>(); Map<Block, Cell> byBlock = new HashMap<>();
        for (Cell cell : cells) {
            Block block = origin.getWorld().getBlockAt(cell.x(), cell.y(), cell.z());
            states.add(block.getState()); byBlock.put(block, cell);
        }
        var event = new SpongeAbsorbEvent(origin, states);
        if (!event.callEvent()) return List.of();
        List<Cell> remaining = new ArrayList<>();
        for (BlockState state : event.getBlocks()) { Cell cell = byBlock.get(state.getBlock()); if (cell != null) remaining.add(cell); }
        return remaining;
    }
    static boolean drainCell(World world, Cell cell) {
        Block block = world.getBlockAt(cell.x(), cell.y(), cell.z()); var data = block.getBlockData();
        if (cell.kind() == Kind.WATERLOGGED) {
            if (!(data instanceof Waterlogged water) || !water.isWaterlogged()) return false;
            water.setWaterlogged(false); block.setBlockData(water, true); return true;
        }
        if (block.getType() != Material.WATER && block.getType() != Material.LAVA) return false;
        block.setBlockData(Material.AIR.createBlockData(), true); return true;
    }
    SpecialSpongeListener(Access access) { this.access = access; }

    /**
     * A special sponge is a tool, never a block: with a placeable carrier such as SPONGE a click on solid ground would
     * otherwise place a vanilla sponge (losing the item and absorbing water). Cancelled at LOWEST so nothing else
     * (Nexo, logging, job tracking, protection plugins) ever sees a placement.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent event) {
        ItemStack placed = event.getItemInHand();
        String id = placed == null ? null : access.id(placed);
        if (id == null || access.mechanic(id) == null) return;
        event.setBuild(false);
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK && event.getAction() != Action.RIGHT_CLICK_AIR) return;
        EquipmentSlot hand = event.getHand();
        ItemStack held = event.getItem();
        if (hand == null || held == null || event.useItemInHand() == Event.Result.DENY) return;
        String id = access.id(held);
        SpecialSpongeMechanic m = id == null ? null : access.mechanic(id);
        if (m == null) return;
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        var equipment = EquipmentSetEvaluator.snapshot(player, access::id);
        if (m.limited() && held.getAmount() != 1) return; // uses belong to one exemplar, never a shared stack
        if (!EquipmentConditions.matches(player, m.slot(), hand, m.limits(), m.sets(), equipment, access::memberships)) return;
        Block origin = access.target(player);
        if (origin == null || kindOf(player, m, origin) == Kind.NONE) return; // not aimed at a fluid: normal item behaviour
        event.setCancelled(true);
        int tick = access.tick();
        Integer previous = ticks.put(uuid, tick);
        if (previous != null && previous == tick) return; // main- and off-hand events of one click: only the first works
        if (!active.add(uuid)) return; // re-entrant call from a callback
        try { run(player, hand, held, id, m, origin); }
        finally { active.remove(uuid); }
    }

    private Kind kindOf(Player player, SpecialSpongeMechanic m, Block origin) {
        return access.grid(player, m).kind(origin.getX(), origin.getY(), origin.getZ());
    }

    private void run(Player player, EquipmentSlot hand, ItemStack held, String id, SpecialSpongeMechanic m, Block origin) {
        var key = PersistentCooldowns.key("special_sponge", id);
        long now = access.now();
        if (!m.limited() && PersistentCooldowns.active(player, key, now)) { access.message(player, "cooldown"); return; }
        if (m.limited() && m.limits().getUses(held) <= 0) { access.message(player, "empty"); return; }
        ItemStack source = player.getInventory().getItem(hand);
        Object instance = access.identity(source);
        var bound = EquipmentBinding.capture(player, hand, id, m.slot(), m.limits(), m.sets(), access::id,
            access::identity, access::memberships, () -> access.mechanic(id) == m);
        ItemStack charged = null;
        ItemStack original = m.limited() ? source.clone() : null;
        if (m.limited()) {
            charged = original.clone();
            var debit = m.limits().tryUse(charged);
            if (!m.limits().isPreparedUse(source, charged, debit)) return;
        }
        var grid = access.grid(player, m);
        var plan = SpongePlanner.plan(grid, origin.getX(), origin.getY(), origin.getZ(), m.options());
        List<Cell> cells = plan.cells().isEmpty() ? List.of() : access.absorbEvent(origin, plan.cells());
        if (!bound.getAsBoolean() || access.identity(player.getInventory().getItem(hand)) != instance) return;
        if (original != null && (source.getAmount() != original.getAmount() || !source.isSimilar(original))) return;
        // Event removals become traversal barriers too; callbacks cannot add foreign cells or duplicates.
        Set<Cell> permitted = new HashSet<>(plan.cells()); permitted.retainAll(cells);
        Set<List<Integer>> veto = new HashSet<>();
        for (Cell cell : plan.cells()) if (!permitted.contains(cell)) veto.add(List.of(cell.x(), cell.y(), cell.z()));
        var filtered = new SpongePlanner.Grid() {
            public Kind kind(int x, int y, int z) { return grid.kind(x, y, z); }
            public boolean allowed(int x, int y, int z) { return !veto.contains(List.of(x, y, z)) && grid.allowed(x, y, z); }
        };
        cells = SpongePlanner.plan(filtered, origin.getX(), origin.getY(), origin.getZ(), m.options()).cells();
        int removed = 0;
        for (Cell cell : cells) {
            if (removed == 0 && !bound.getAsBoolean()) break;
            if (!permitted.contains(cell)) continue;
            if (grid.kind(cell.x(), cell.y(), cell.z()) != cell.kind() || !grid.allowed(cell.x(), cell.y(), cell.z())) continue; // changed meanwhile
            if (access.drain(origin.getWorld(), cell)) {
                removed++;
                if (removed == 1) {
                    // Mutate only the actual native source. Never put a snapshot over a callback's replacement item.
                    if (charged != null) {
                        if (charged.getAmount() > 0) source.setItemMeta(charged.getItemMeta());
                        source.setAmount(charged.getAmount());
                    } else if (m.cooldownSeconds() > 0) PersistentCooldowns.start(player, key, now + m.cooldownSeconds() * 1000L);
                }
            }
        }
        if (removed == 0) { access.message(player, "nothing"); return; }
        access.effects(player, origin, m);
        access.message(player, "success", removed);
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) { ticks.remove(event.getPlayer().getUniqueId()); active.remove(event.getPlayer().getUniqueId()); }
}
