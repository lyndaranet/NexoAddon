package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;
import zone.vao.nexoAddon.utils.PlacementSupport;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bewegung -> {@link TemporaryBlocks#place}. Kein eigener Blockzugriff, kein eigener Zustand für die Wiederherstellung:
 * Persistenz, Schutz, Eigentum je Position und Ressourcensperre kommen vollständig aus {@code temporary_blocks}.
 * Gebündelt auf höchstens eine Plattform je {@value #INTERVAL_TICKS} Ticks und Spieler; harte Blockgrenze je Vorgang.
 */
public final class LavaWalkListener implements Listener {
    static final int INTERVAL_TICKS = 4;

    interface Access {
        String id(ItemStack item);
        LavaWalkMechanic mechanic(String id);
        Set<String> memberships(String id);
        int tick();
        long now();
        /** The block, or {@code null} when its chunk is not loaded, not owned by this region, or out of height. */
        Block block(World world, int x, int y, int z);
        boolean place(Player player, Block target, ItemStack item, TemporaryBlocksMechanic platform, UUID operation, long expiresAt);
    }

    private final Access access;
    private final Map<UUID, Integer> last = new ConcurrentHashMap<>();
    private final Map<LavaWalkMechanic, TemporaryBlocksMechanic> platforms = new ConcurrentHashMap<>();

    public LavaWalkListener(NexoAddon plugin, TemporaryBlocks blocks) {
        this(new Access() {
            public String id(ItemStack item) { return NexoItems.idFromItem(item); }
            public LavaWalkMechanic mechanic(String id) { var m = plugin.getMechanics().get(id); return m == null ? null : m.getLavaWalkMechanic(); }
            public Set<String> memberships(String id) { var m = plugin.getMechanics().get(id); return m == null ? Set.of() : m.getEquipmentSets(); }
            public int tick() { return Bukkit.getCurrentTick(); }
            public long now() { return System.currentTimeMillis(); }
            public Block block(World world, int x, int y, int z) {
                if (y < world.getMinHeight() || y >= world.getMaxHeight() || !world.isChunkLoaded(x >> 4, z >> 4)) return null;
                Block block = world.getBlockAt(x, y, z);
                return PlacementSupport.ownedAndLoaded(block) ? block : null;
            }
            public boolean place(Player player, Block target, ItemStack item, TemporaryBlocksMechanic platform, UUID operation, long expiresAt) {
                return blocks.place(player, target, target, item, platform, operation, expiresAt);
            }
        });
    }
    LavaWalkListener(Access access) { this.access = access; }

    /** A lava SOURCE with open air above: the "surface". Flowing lava and submerged lava never qualify. */
    private static boolean surface(Block block) {
        return block != null && block.getType() == Material.LAVA && InfiniteMechanic.isAir(block.getRelative(BlockFace.UP).getType())
            && block.getBlockData() instanceof org.bukkit.block.data.Levelled level && level.getLevel() == 0;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location from = event.getFrom(), to = event.getTo();
        if (to == null || !event.hasChangedPosition() || to.getWorld() == null) return;
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        int tick = access.tick();
        Integer previous = last.get(uuid);
        if (previous != null && tick - previous >= 0 && tick - previous < INTERVAL_TICKS) return; // bundle movement
        if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR) return;
        World world = to.getWorld();
        int y = to.getBlockY() - 1;
        double mx = to.getX() - from.getX(), mz = to.getZ() - from.getZ();
        // Cheap gate before any equipment lookup: the column below or immediately ahead must be lava surface.
        boolean near = false;
        for (int[] c : LavaWalkPlanner.columns(to.getX(), to.getZ(), mx, mz, 0)) near |= surface(access.block(world, c[0], y, c[1]));
        near |= surface(access.block(world, to.getBlockX(), y, to.getBlockZ()));
        if (!near) return;
        last.put(uuid, tick);
        var equipment = EquipmentSetEvaluator.snapshot(player, access::id);
        for (EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            String id = equipment.get(slot);
            LavaWalkMechanic m = id == null ? null : access.mechanic(id);
            if (m == null || !EquipmentConditions.matches(player, m.slot(), slot, m.limits(), m.sets(), equipment, access::memberships)) continue;
            build(player, world, y, to, mx, mz, m, player.getInventory().getItem(slot));
            return; // several matching pieces never build twice
        }
    }

    private void build(Player player, World world, int y, Location to, double mx, double mz, LavaWalkMechanic m, ItemStack item) {
        var platform = platforms.computeIfAbsent(m, LavaWalkMechanic::platform);
        UUID operation = UUID.randomUUID();
        long expires = access.now() + m.durationSeconds() * 1000L;
        int placed = 0;
        for (int[] c : LavaWalkPlanner.columns(to.getX(), to.getZ(), mx, mz, m.radius())) {
            if (placed >= m.blockLimit()) break;
            Block target = access.block(world, c[0], y, c[1]);
            if (surface(target) && access.place(player, target, item, platform, operation, expires)) placed++;
        }
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) { last.remove(event.getPlayer().getUniqueId()); }
    public void reload() { last.clear(); platforms.clear(); }
}
