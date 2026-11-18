package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoItems;
import com.nexomc.protectionlib.ProtectionLib;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Beschleunigt beim Rechtsklick auf einen Block Pflanzen im Quadrat um den Klickpunkt (Gießkanne, Setzling-Axt).
 * {@link Ageable}-Pflanzen wachsen um {@code stages} Stufen, alle anderen Ziele (z. B. Setzlinge) bekommen den
 * Knochenmehl-Effekt ohne verbrauchtes Knochenmehl. Cooldown und {@code uses} werden einmal pro Klick abgezogen,
 * und zwar nur, wenn mindestens eine wachsbare Pflanze im Bereich lag.
 */
public record GrowthMechanic(int cooldownSeconds, int radius, int maxBlocks, double chance, int stages,
                             Set<Material> targets, @Nullable Sound sound, @Nullable Particle particle,
                             MechanicLimits limits) {

    public static final int MAX_RADIUS = 10;
    public static final int MAX_BLOCKS = 200;
    public static final int MAX_STAGES = 7;

    /** Standardziele bei leerer {@code targets}-Liste: alle klassischen wachsbaren Pflanzen. */
    private static final Set<Material> DEFAULT_TARGETS = EnumSet.of(Material.NETHER_WART, Material.COCOA,
        Material.SWEET_BERRY_BUSH);

    static {
        DEFAULT_TARGETS.addAll(Tag.CROPS.getValues());
        DEFAULT_TARGETS.addAll(Tag.SAPLINGS.getValues());
    }

    boolean isTarget(Material type) {
        return targets.isEmpty() ? DEFAULT_TARGETS.contains(type) : targets.contains(type);
    }

    /** Pflanze passt zu {@code targets}, ist kein Nexo-Block und kann noch wachsen. */
    boolean canGrow(Block block) {
        if (!isTarget(block.getType()) || NexoBlocks.isCustomBlock(block)) {
            return false;
        }
        return !(block.getBlockData() instanceof Ageable ageable) || ageable.getAge() < ageable.getMaximumAge();
    }

    public static class GrowthMechanicListener implements Listener {
        private static final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

        // Nur RIGHT_CLICK_BLOCK: Luft-Klicks bleiben für Toggles frei. LOW (vor den NORMAL-Toggles von Timber, VeinMiner,
        // BigMining), damit deren Block-Klick-Toggle den Abbruch sieht und nicht zusätzlich umschaltet.
        @EventHandler(priority = EventPriority.LOW)
        public void onInteract(PlayerInteractEvent event) {
            if (event.getHand() != EquipmentSlot.HAND) return;
            if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
            if (event.useInteractedBlock() == Event.Result.DENY) return;

            Player player = event.getPlayer();
            ItemStack item = player.getInventory().getItemInMainHand();
            GrowthMechanic mechanic = resolve(item);
            if (mechanic == null) return;
            if (!mechanic.limits().isAllowedFor(player)) return;

            Block origin = event.getClickedBlock();
            if (origin == null) return;
            // Interaktive Blöcke (Truhe, Tür, ...) behalten ihre Funktion, außer sie sind selbst ein Ziel
            if (origin.getType().isInteractable() && !mechanic.isTarget(origin.getType())) return;

            List<Block> targets = collectTargets(player, mechanic, origin);
            if (targets.isEmpty()) return;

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

            if (mechanic.limits().tryUse(item) == MechanicLimits.UseResult.EMPTY) return;
            player.getInventory().setItemInMainHand(item);
            if (mechanic.cooldownSeconds() > 0) {
                cooldowns.put(id, now);
            }

            ThreadLocalRandom random = ThreadLocalRandom.current();
            for (Block block : targets) {
                if (mechanic.chance() < 1.0 && random.nextDouble() >= mechanic.chance()) continue;
                if (grow(block, mechanic.stages()) && mechanic.particle() != null) {
                    block.getWorld().spawnParticle(mechanic.particle(), block.getLocation().add(0.5, 0.5, 0.5),
                        6, 0.3, 0.3, 0.3, 0.0);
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

        /**
         * Wachsbare Pflanzen im Quadrat um den Origin, nächste zuerst, begrenzt durch {@code max_blocks}.
         * Berücksichtigt die Klickebene und die Ebene darüber, damit sowohl der Klick auf das Ackerland
         * als auch der Klick auf die Pflanze selbst funktioniert.
         */
        private static List<Block> collectTargets(Player player, GrowthMechanic mechanic, Block origin) {
            int radius = mechanic.radius();
            List<Block> candidates = new ArrayList<>();
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    for (int dy = 0; dy <= 1; dy++) {
                        candidates.add(origin.getRelative(dx, dy, dz));
                    }
                }
            }
            candidates.sort(Comparator.comparingDouble(block -> block.getLocation().distanceSquared(origin.getLocation())));

            List<Block> result = new ArrayList<>();
            for (Block block : candidates) {
                if (result.size() >= mechanic.maxBlocks()) break;
                if (!mechanic.canGrow(block)) continue;
                if (!ProtectionLib.canBuild(player, block.getLocation())) continue;
                result.add(block);
            }
            return result;
        }

        /** {@code true}, wenn der Block sich verändert hat bzw. der Knochenmehl-Effekt ausgelöst wurde. */
        private static boolean grow(Block block, int stages) {
            if (block.getBlockData() instanceof Ageable ageable) {
                int newAge = Math.min(ageable.getMaximumAge(), ageable.getAge() + stages);
                if (newAge == ageable.getAge()) return false;
                ageable.setAge(newAge);
                BlockState state = block.getState();
                state.setBlockData(ageable);
                BlockGrowEvent growEvent = new BlockGrowEvent(block, state);
                if (!growEvent.callEvent()) return false;
                state.update(true);
                return true;
            }

            // Setzlinge u. a.: Knochenmehl-Effekt ohne Item-Verbrauch; je Stufe ein Versuch
            Material type = block.getType();
            boolean applied = false;
            for (int i = 0; i < stages && block.getType() == type; i++) {
                if (!block.applyBoneMeal(BlockFace.UP)) break;
                applied = true;
            }
            return applied;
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
        private static GrowthMechanic resolve(@Nullable ItemStack item) {
            String id = NexoItems.idFromItem(item);
            if (id == null) return null;
            Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(id);
            if (mechanics == null) return null;
            return mechanics.getGrowthMechanic();
        }
    }
}
