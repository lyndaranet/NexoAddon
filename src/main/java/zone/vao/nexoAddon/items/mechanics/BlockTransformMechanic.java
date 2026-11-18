package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoItems;
import com.nexomc.nexo.mechanics.custom_block.CustomBlockMechanic;
import com.nexomc.protectionlib.ProtectionLib;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.RayTraceResult;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Wandelt beim Rechtsklick den angeklickten Block (optional mehrere in der Klickebene) anhand einer
 * konfigurierbaren {@code from -> to}-Liste um. Pro Klick wird genau ein Schritt der Kette gemacht,
 * {@code uses} wird einmal pro Klick abgezogen. Cooldown und Nutzung werden erst verbraucht, wenn
 * mindestens ein Block tatsächlich umgewandelt wird.
 */
public record BlockTransformMechanic(int cooldownSeconds, int radius, int maxBlocks, List<Transform> transforms,
                                     @Nullable Sound sound, @Nullable Particle particle, MechanicLimits limits) {

    public static final int MAX_RADIUS = 10;

    /** Block-Beschreibung: entweder Vanilla-Material oder Nexo-Block-ID. */
    public record Target(@Nullable Material material, @Nullable String nexoId) {

        boolean isNexo() {
            return nexoId != null;
        }

        boolean matches(Block block) {
            if (nexoId != null) {
                CustomBlockMechanic custom = NexoBlocks.customBlockMechanic(block.getLocation());
                return custom != null && nexoId.equalsIgnoreCase(custom.getItemID());
            }
            if (block.getType() != material || NexoBlocks.isCustomBlock(block)) {
                return false;
            }
            // Flüssigkeiten: nur Quellblöcke, keine fließenden
            return !(block.getBlockData() instanceof Levelled levelled && block.isLiquid())
                   || levelled.getLevel() == 0;
        }

        boolean isLiquid() {
            return material != null && (material == Material.WATER || material == Material.LAVA);
        }
    }

    public record Transform(Target from, Target to) {}

    private boolean hasLiquidSource() {
        return transforms.stream().anyMatch(t -> t.from().isLiquid());
    }

    @Nullable
    private Transform find(Block block) {
        for (Transform transform : transforms) {
            if (transform.from().matches(block)) {
                return transform;
            }
        }
        return null;
    }

    public static class BlockTransformMechanicListener implements Listener {
        private static final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

        // HIGH wie WideHoe: Pre-Cancelled-Block-Interaktionen (z. B. durch WideHoe) werden übersprungen.
        @EventHandler(priority = EventPriority.HIGH)
        public void onInteract(PlayerInteractEvent event) {
            if (event.getHand() != EquipmentSlot.HAND) return;
            Action action = event.getAction();
            if (action != Action.RIGHT_CLICK_BLOCK && action != Action.RIGHT_CLICK_AIR) return;
            if (action == Action.RIGHT_CLICK_BLOCK && event.useInteractedBlock() == Event.Result.DENY) return;

            Player player = event.getPlayer();
            ItemStack item = player.getInventory().getItemInMainHand();
            BlockTransformMechanic mechanic = resolve(item);
            if (mechanic == null) return;
            if (!mechanic.limits().isAllowedFor(player)) return;

            // Origin bestimmen; Flüssigkeiten werden von Vanilla beim Klick durchgereicht -> eigener Raytrace
            Block origin = event.getClickedBlock();
            BlockFace face = event.getBlockFace();
            if (mechanic.hasLiquidSource()) {
                RayTraceResult ray = player.getWorld().rayTraceBlocks(player.getEyeLocation(),
                    player.getEyeLocation().getDirection(), reach(player), FluidCollisionMode.SOURCE_ONLY, true);
                if (ray != null && ray.getHitBlock() != null && ray.getHitBlock().isLiquid()) {
                    origin = ray.getHitBlock();
                    face = ray.getHitBlockFace() != null ? ray.getHitBlockFace() : BlockFace.UP;
                }
            }
            if (origin == null || mechanic.find(origin) == null) return;

            // Ab hier ist der Klick unser: Vanilla-Verhalten (Block-Interaktion, Platzieren) unterdrücken
            event.setCancelled(true);
            event.setUseItemInHand(Event.Result.DENY);

            UUID id = player.getUniqueId();
            long now = System.currentTimeMillis();
            long remaining = remainingCooldown(id, mechanic.cooldownSeconds(), now);
            if (remaining > 0) {
                player.sendActionBar(MiniMessage.miniMessage()
                    .deserialize("<red>Noch <bold>" + ((remaining + 999) / 1000) + "s</bold> Cooldown!"));
                return;
            }

            List<Block> targets = collectTargets(player, mechanic, origin, face);
            if (targets.isEmpty()) return;

            if (mechanic.limits().tryUse(item) == MechanicLimits.UseResult.EMPTY) return;
            player.getInventory().setItemInMainHand(item);
            if (mechanic.cooldownSeconds() > 0) {
                cooldowns.put(id, now);
            }

            for (Block block : targets) {
                Transform transform = mechanic.find(block);
                if (transform != null) {
                    apply(block, transform.to());
                    spawnParticle(block, mechanic.particle());
                }
            }
            if (mechanic.sound() != null) {
                origin.getWorld().playSound(origin.getLocation().add(0.5, 0.5, 0.5), mechanic.sound(), 1.0f, 1.0f);
            }
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent event) {
            cooldowns.remove(event.getPlayer().getUniqueId());
        }

        /** Blöcke der Klickebene um den Origin, nächste zuerst, begrenzt durch {@code max_blocks}; Schutz-Check inklusive. */
        private static List<Block> collectTargets(Player player, BlockTransformMechanic mechanic, Block origin,
            BlockFace face) {
            int radius = mechanic.radius();
            List<Block> candidates = new ArrayList<>();
            for (int a = -radius; a <= radius; a++) {
                for (int b = -radius; b <= radius; b++) {
                    candidates.add(switch (face) {
                        case UP, DOWN -> origin.getRelative(a, 0, b);
                        case NORTH, SOUTH -> origin.getRelative(a, b, 0);
                        default -> origin.getRelative(0, b, a);
                    });
                }
            }
            Location center = origin.getLocation();
            candidates.sort(Comparator.comparingDouble(block -> block.getLocation().distanceSquared(center)));

            List<Block> result = new ArrayList<>();
            for (Block block : candidates) {
                if (result.size() >= mechanic.maxBlocks()) break;
                if (mechanic.find(block) == null) continue;
                if (!ProtectionLib.canBuild(player, block.getLocation())) continue;
                result.add(block);
            }
            return result;
        }

        private static void apply(Block block, Target to) {
            boolean wasCustom = NexoBlocks.isCustomBlock(block);
            if (wasCustom) {
                NexoBlocks.remove(block.getLocation());
            }
            if (to.isNexo()) {
                Location location = block.getLocation();
                if (wasCustom) {
                    // wie ShiftBlock: nach dem Entfernen einen Tick warten, bevor der neue Nexo-Block gesetzt wird
                    NexoAddon.getInstance().getFoliaLib().getScheduler()
                        .runAtLocationLater(location, () -> NexoBlocks.place(to.nexoId(), location), 1L);
                } else {
                    NexoBlocks.place(to.nexoId(), location);
                }
            } else {
                block.setType(to.material());
            }
        }

        private static void spawnParticle(Block block, @Nullable Particle particle) {
            if (particle == null) return;
            World world = block.getWorld();
            world.spawnParticle(particle, block.getLocation().add(0.5, 0.5, 0.5), 8, 0.3, 0.3, 0.3, 0.0);
        }

        private static double reach(Player player) {
            AttributeInstance range = player.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
            return range != null ? range.getValue() : 4.5;
        }

        private static long remainingCooldown(UUID id, int cooldownSeconds, long now) {
            if (cooldownSeconds <= 0) return 0;
            Long last = cooldowns.get(id);
            if (last == null) return 0;
            long total = cooldownSeconds * 1000L;
            long elapsed = now - last;
            return elapsed >= total ? 0 : total - elapsed;
        }

        @Nullable
        private static BlockTransformMechanic resolve(@Nullable ItemStack item) {
            String id = NexoItems.idFromItem(item);
            if (id == null) return null;
            Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(id);
            if (mechanics == null) return null;
            return mechanics.getBlockTransformMechanic();
        }
    }
}
