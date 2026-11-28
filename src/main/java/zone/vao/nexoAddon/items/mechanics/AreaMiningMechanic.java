package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import zone.vao.nexoAddon.utils.ItemProtection;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.RayTraceResult;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.BlockUtil;
import zone.vao.nexoAddon.utils.EventUtil;

/**
 * @param allowedBlocks  Material-Allowlist für Zusatzblöcke ({@code null} = alle); {@code deniedBlocks} hat Vorrang
 * @param radiusWidth    nur CUBE: Radius der Breite (Standard = {@code radius})
 * @param radiusHeight   nur CUBE: Radius der Höhe (Standard = {@code radius})
 * @param maxExtraBlocks Limit erfolgreich abgebauter Zusatzblöcke je Abbau ({@code 0} = unbegrenzt)
 */
public record AreaMiningMechanic(Shape shape, boolean consumeDurability, int length, int maxBlocks, int radius,
                                 int depth, @Nullable List<String> toolTypes, @Nullable Set<Material> deniedBlocks,
                                 @Nullable Set<Material> allowedBlocks, int radiusWidth, int radiusHeight,
                                 int maxExtraBlocks) {

    public enum Shape {
        LINE, VEIN, CUBE
    }

    private static final BlockFace[] CARDINAL_FACES = {
        BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    public static class AreaMiningMechanicListener implements Listener {
        /** Spieler, deren Zusatzabbau gerade läuft: ihre eigenen BlockBreakEvents lösen nichts Neues aus. */
        private static final Set<UUID> ACTIVE = ConcurrentHashMap.newKeySet();

        /**
         * MONITOR erfasst nur den Hauptabbau (Event bleibt unverändert, späte Abbrüche auf HIGH/HIGHEST sind
         * entschieden). Die Zusatzblöcke starten erst im nächsten Tick, wenn der Hauptblock wirklich entfernt ist
         * (auch bei {@code setDropItems(false)}) und das auslösende Werkzeug noch gültig ist.
         */
        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onBreak(BlockBreakEvent event) {
            if (event instanceof HarvestContext.BreakAttempt) return;
            if (TemporaryBlocks.isTemporary(event.getBlock())) return;
            Player player = event.getPlayer();
            ItemStack tool = player.getInventory().getItemInMainHand();

            String nexoItemId = NexoItems.idFromItem(tool);
            if (nexoItemId == null) {
                return;
            }

            Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(nexoItemId);
            if (mechanics == null || mechanics.getAreaMiningMechanic() == null) {
                return;
            }

            if (!AreaMiningPlanner.shouldStart(event.isCancelled(), ACTIVE.contains(player.getUniqueId()))) {
                return;
            }

            AreaMiningMechanic mechanic = mechanics.getAreaMiningMechanic();

            // Optional tool-type filter — only activate for matching material keywords
            if (mechanic.toolTypes() != null && !mechanic.toolTypes().isEmpty()) {
                String toolName = tool.getType().name().toLowerCase();
                boolean matches = mechanic.toolTypes().stream().anyMatch(t -> toolName.contains(t.toLowerCase()));
                if (!matches) {
                    return;
                }
            }

            // Nur erfassen: Der Hauptblock ist erst nach Abschluss des Events entfernt. Alles, was vom Spielerzustand
            // zum Abbauzeitpunkt abhängt (Blickseite, Blickrichtung, Blocktyp), wird jetzt festgehalten.
            Block origin = event.getBlock();
            Material originType = origin.getType();
            BlockFace face = resolveFace(player);
            BlockFace facing = player.getFacing();
            NexoAddon.getInstance().getFoliaLib().getScheduler().runNextTick(
                task -> runArea(player, origin, originType, face, facing, nexoItemId, mechanic));
        }

        /** Verzögerter Start (nach dem Event): Hauptblock entfernt, Spieler da, auslösendes Werkzeug noch gültig. */
        private static void runArea(Player player, Block origin, Material originType, BlockFace face,
                                    BlockFace facing, String triggerToolId, AreaMiningMechanic mechanic) {
            ItemStack tool = player.getInventory().getItemInMainHand();
            String currentToolId = tool.getType().isAir() ? null : NexoItems.idFromItem(tool);
            // Entfernung bestätigt, egal ob mit oder ohne Drops (setDropItems(false) entfernt den Block ebenfalls)
            boolean mainRemoved = origin.getType() != originType;
            if (!AreaMiningPlanner.shouldRunDelayed(mainRemoved, player.isOnline(), triggerToolId, currentToolId)) {
                return;
            }

            List<Block> extraBlocks = switch (mechanic.shape()) {
                case LINE -> getLineBlocks(origin, face, mechanic.length());
                case VEIN -> getVeinBlocks(origin, originType, mechanic.maxBlocks());
                case CUBE -> getCubeBlocks(origin, face, facing, mechanic);
            };

            ACTIVE.add(player.getUniqueId());
            try {
                AreaMiningPlanner.breakUpTo(extraBlocks, mechanic.maxExtraBlocks(),
                    () -> !tool.getType().isAir(), // Werkzeug zerbrochen -> keine weiteren Blöcke
                    block -> tryBreakExtra(player, block, origin, tool, mechanic));
            } finally {
                ACTIVE.remove(player.getUniqueId());
            }
        }

        /**
         * Ein Zusatzblock über den vorhandenen Abbaupfad: Filter, Schutz-Recht, BlockBreakEvent, dann genau ein
         * Abschluss (Telekinese ODER normale Drops ODER drop-loser Abbau). Haltbarkeit nur, wenn der Block
         * tatsächlich entfernt wurde.
         *
         * @return ob der Block abgebaut wurde (zählt für {@code max_extra_blocks})
         */
        private static boolean tryBreakExtra(Player player, Block block, Block origin, ItemStack tool,
                                             AreaMiningMechanic mechanic) {
            if (TemporaryBlocks.isTemporary(block)) return false;
            if (block.equals(origin)) {
                return false;
            }
            Material before = block.getType();
            if (before.isAir() || before.getHardness() < 0) {
                return false;
            }
            if (!AreaMiningPlanner.acceptsMaterial(before, mechanic.allowedBlocks(), mechanic.deniedBlocks())) {
                return false;
            }
            if (isUnbreakableBlock(player, block)) {
                return false;
            }

            BlockBreakEvent blockBreakEvent = new BlockBreakEvent(block, player);
            if (!EventUtil.callEvent(blockBreakEvent)) {
                return false;
            }

            if (Telekinesis.completeExtraBreak(player, block, tool, blockBreakEvent)) {
                // Telekinesis hat Drops gutgeschrieben und den Block entfernt (Entfernung unten geprüft)
                if (block.getType() != before) {
                    dropExperience(block, blockBreakEvent.getExpToDrop());
                }
            } else if (blockBreakEvent.isDropItems()) {
                // Vanilla-Erfahrung kommt hier von breakNaturally selbst (einmal)
                block.breakNaturally(tool, true, true);
            } else {
                block.setType(Material.AIR);
                dropExperience(block, blockBreakEvent.getExpToDrop());
            }

            if (block.getType() == before) {
                return false; // nicht entfernt: kein Verschleiß, zählt nicht
            }
            if (mechanic.consumeDurability()) {
                tool.damage(1, player);
            }
            return true;
        }

        /** Von Plugins im Event gesetzte Erfahrung (Standard 0); Vanilla-Erfahrung übernimmt breakNaturally. */
        private static void dropExperience(Block block, int amount) {
            if (amount > 0) {
                block.getWorld().spawn(block.getLocation().add(0.5, 0.5, 0.5), ExperienceOrb.class,
                    orb -> orb.setExperience(amount));
            }
        }

        private static boolean isUnbreakableBlock(Player player, Block block) {
            return TemporaryBlocks.isTemporary(block) || block.isLiquid()
                   || BlockUtil.UNBREAKABLE_BLOCKS.contains(block.getType())
                   || !ItemProtection.canBreak(player, block.getLocation());
        }

        private static BlockFace resolveFace(Player player) {
            RayTraceResult ray = player.rayTraceBlocks(6);
            if (ray != null && ray.getHitBlockFace() != null) {
                return ray.getHitBlockFace();
            }
            return BlockFace.UP;
        }

        private static List<Block> getLineBlocks(Block origin, BlockFace face, int length) {
            // Extend into the material, opposite the hit face (the direction the player is looking)
            BlockFace direction = face.getOppositeFace();
            List<Block> blocks = new ArrayList<>();
            for (int i = 1; i <= length; i++) {
                blocks.add(origin.getRelative(direction, i));
            }
            return blocks;
        }

        private static List<Block> getVeinBlocks(Block origin, Material targetType, int maxBlocks) {
            List<Block> result = new ArrayList<>();
            Set<Block> visited = new HashSet<>();
            Queue<Block> queue = new ArrayDeque<>();

            visited.add(origin);
            queue.add(origin);

            // visited includes the origin, so the cap counts the original block toward max_blocks
            while (!queue.isEmpty() && visited.size() < maxBlocks) {
                Block current = queue.poll();
                for (BlockFace face : CARDINAL_FACES) {
                    Block neighbor = current.getRelative(face);
                    if (visited.contains(neighbor) || neighbor.getType() != targetType) {
                        continue;
                    }
                    visited.add(neighbor);
                    result.add(neighbor);
                    queue.add(neighbor);
                    if (visited.size() >= maxBlocks) {
                        break;
                    }
                }
            }
            return result;
        }

        private static List<Block> getCubeBlocks(Block origin, BlockFace face, BlockFace playerFacing,
                                                  AreaMiningMechanic mechanic) {
            List<Block> blocks = new ArrayList<>();
            for (int[] o : AreaMiningPlanner.areaOffsets(face, playerFacing, mechanic.radiusWidth(),
                mechanic.radiusHeight(), mechanic.depth(), mechanic.maxExtraBlocks() > 0)) {
                blocks.add(origin.getRelative(o[0], o[1], o[2]));
            }
            return blocks;
        }
    }
}
