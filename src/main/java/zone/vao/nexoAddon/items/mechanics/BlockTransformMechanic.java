package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoItems;
import com.nexomc.nexo.mechanics.custom_block.CustomBlockMechanic;
import com.nexomc.nexo.utils.drops.Drop;
import com.nexomc.protectionlib.ProtectionLib;
import zone.vao.nexoAddon.utils.Messages;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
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
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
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
import org.bukkit.inventory.PlayerInventory;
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
            if (TemporaryBlocks.isTemporary(block)) return false;
            if (nexoId != null) {
                return isNexoBlock(block, nexoId);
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

    /** Weltzustand-Check: steht an dieser Position tatsächlich der Nexo-Block mit dieser ID? */
    static boolean isNexoBlock(Block block, String nexoId) {
        CustomBlockMechanic custom = NexoBlocks.customBlockMechanic(block.getLocation());
        return custom != null && nexoId.equalsIgnoreCase(custom.getItemID());
    }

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
        private static final Map<UUID, Integer> lastHandledTick = new ConcurrentHashMap<>();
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
            if (!mechanic.limits().isAllowed(player.getWorld())) return;

            // Ein Klick kann als RIGHT_CLICK_AIR und RIGHT_CLICK_BLOCK im selben Tick ankommen -> nur einmal auswerten
            UUID id = player.getUniqueId();
            int tick = Bukkit.getCurrentTick();
            Integer lastTick = lastHandledTick.get(id);
            if (lastTick != null && lastTick == tick) return;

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
            // requires erst bei passendem Ziel prüfen, sonst käme die Meldung bei jedem Rechtsklick
            if (!mechanic.limits().isAllowedFor(player)) return;

            long now = System.currentTimeMillis();
            long remaining = remainingCooldown(id, mechanic.cooldownSeconds(), now);
            if (remaining > 0) {
                event.setCancelled(true);
                event.setUseItemInHand(Event.Result.DENY);
                lastHandledTick.put(id, tick);
                player.sendActionBar(MiniMessage.miniMessage()
                    .deserialize("<red>Noch <bold>" + ((remaining + 999) / 1000) + "s</bold> Cooldown!"));
                return;
            }

            // Kein veränderbarer Block (z. B. alles geschützt): Klick unangetastet lassen, nichts verbrauchen
            List<Block> targets = collectTargets(player, mechanic, origin, face);
            if (targets.isEmpty()) {
                lastHandledTick.put(id, tick);
                Messages.send(player, "block_transform.denied");
                return;
            }

            // Ab hier ist der Klick unser: Vanilla-Verhalten (Block-Interaktion, Platzieren) unterdrücken
            event.setCancelled(true);
            event.setUseItemInHand(Event.Result.DENY);
            lastHandledTick.put(id, tick);

            // Aufgebrauchtes Item (on_empty: keep): nichts umwandeln
            if (mechanic.limits().hasUses() && mechanic.limits().getUses(item) <= 0) return;

            // Alles läuft synchron in diesem Handler (Nexo entfernt/platziert in 1.22.0-dev.7 ohne Tick-Abstand,
            // siehe Doku): zwischen Klick und Buchung können Slotwechsel, Drop oder Logout nicht dazwischenkommen.
            int slot = player.getInventory().getHeldItemSlot();
            String itemId = NexoItems.idFromItem(item);
            int changed = 0;
            for (Block block : targets) {
                Transform transform = mechanic.find(block);
                if (transform != null && change(block, transform.to())) {
                    changed++;
                    spawnParticle(block, mechanic.particle());
                }
            }
            if (changed == 0) return; // vollständiger Fehlschlag: Nutzung und Cooldown bleiben unberührt

            // Eine Aktivierung = eine Nutzung, ausschließlich am auslösenden Exemplar (kein Fallback auf andere Items)
            PlayerInventory inventory = player.getInventory();
            if (inventory.getHeldItemSlot() == slot && itemId.equals(NexoItems.idFromItem(inventory.getItem(slot)))) {
                ItemStack held = inventory.getItem(slot);
                mechanic.limits().tryUse(held);
                inventory.setItem(slot, held);
            } else {
                NexoAddon.getInstance().getLogger().warning("block_transform: item " + itemId + " of "
                    + player.getName() + " changed during the transform - no use deducted");
            }
            if (mechanic.cooldownSeconds() > 0) {
                cooldowns.put(id, now);
            }
            if (mechanic.sound() != null) {
                origin.getWorld().playSound(origin.getLocation().add(0.5, 0.5, 0.5), mechanic.sound(), 1.0f, 1.0f);
            }
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent event) {
            cooldowns.remove(event.getPlayer().getUniqueId());
            lastHandledTick.remove(event.getPlayer().getUniqueId());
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
                if (!ProtectionLib.canBreak(player, block.getLocation())
                    || !ProtectionLib.canBuild(player, block.getLocation())) continue;
                result.add(block);
            }
            return result;
        }

        /**
         * Wechselt einen Block vollständig synchron und meldet erst nach Bestätigung am Weltzustand {@code true}.
         * Vorher wird der Originalzustand gesichert; bei Fehlschlag wird er (wenn die Position noch "unsere" ist)
         * wiederhergestellt.
         */
        private static boolean change(Block block, Target to) {
            Location location = block.getLocation();
            BlockState original = block.getState();
            String originalNexoId = nexoIdAt(block);

            // Dropfrei: ein leerer overrideDrop verhindert den Fallback auf die Standard-Drops der Mechanic
            if (originalNexoId != null && !NexoBlocks.remove(location, null, Drop.emptyDrop())) {
                return false; // Nexo hat das Entfernen abgelehnt: nichts verändert
            }

            boolean ok;
            if (to.isNexo()) {
                try {
                    NexoBlocks.place(to.nexoId(), location);
                } catch (RuntimeException e) {
                    NexoAddon.getInstance().getLogger().warning("block_transform: placing " + to.nexoId() + " at "
                        + describe(block) + " failed: " + e);
                }
                ok = BlockTransformMechanic.isNexoBlock(block, to.nexoId());
            } else {
                block.setBlockData(carryOverState(original.getBlockData(), to.material()));
                ok = block.getType() == to.material();
            }
            if (!ok) {
                restore(block, original, originalNexoId);
            }
            return ok;
        }

        /**
         * Stellt den Originalblock wieder her, aber nur wenn die Position noch "unsere" ist (Luft oder
         * unverändert). Ein fremder oder halb platzierter Block wird nie überschrieben.
         */
        private static void restore(Block block, BlockState original, @Nullable String originalNexoId) {
            if (block.getBlockData().equals(original.getBlockData())
                && (originalNexoId == null || BlockTransformMechanic.isNexoBlock(block, originalNexoId))) {
                return; // nichts verändert
            }
            if (!block.getType().isAir()) {
                NexoAddon.getInstance().getLogger().warning("block_transform: cannot restore " + describe(block)
                    + " (original " + (originalNexoId != null ? "nexo:" + originalNexoId : original.getType())
                    + ") - position is no longer empty");
                return;
            }
            original.update(true, false);
            if (originalNexoId != null && !BlockTransformMechanic.isNexoBlock(block, originalNexoId)) {
                NexoBlocks.place(originalNexoId, block.getLocation());
                if (!BlockTransformMechanic.isNexoBlock(block, originalNexoId)) {
                    NexoAddon.getInstance().getLogger().severe("block_transform: FAILED to restore nexo:"
                        + originalNexoId + " at " + describe(block));
                }
            }
        }

        @Nullable
        private static String nexoIdAt(Block block) {
            CustomBlockMechanic custom = NexoBlocks.customBlockMechanic(block.getLocation());
            return custom != null ? custom.getItemID() : null;
        }

        private static String describe(Block block) {
            return block.getWorld().getName() + " " + block.getX() + "," + block.getY() + "," + block.getZ();
        }

        /**
         * Neue BlockData für {@code material}; Zustände des alten Blocks (Ausrichtung, Achse, Waterlogged ...)
         * werden übernommen, soweit das neue Material sie kennt. Alles andere bleibt Standard.
         */
        static BlockData carryOverState(BlockData old, Material material) {
            String full = old.getAsString();
            int open = full.indexOf('[');
            if (open < 0) return material.createBlockData();
            List<String> accepted = new ArrayList<>();
            for (String property : full.substring(open + 1, full.length() - 1).split(",")) {
                try {
                    material.createBlockData("[" + property + "]");
                    accepted.add(property);
                } catch (IllegalArgumentException ignored) {
                    // Eigenschaft existiert beim Zielmaterial nicht oder ist dort ungültig
                }
            }
            if (accepted.isEmpty()) return material.createBlockData();
            try {
                return material.createBlockData("[" + String.join(",", accepted) + "]");
            } catch (IllegalArgumentException e) {
                return material.createBlockData();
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
