package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoItems;
import com.nexomc.nexo.mechanics.custom_block.CustomBlockMechanic;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.hooks.JobSystemHook;

import java.util.HashSet;
import java.util.Set;
import java.util.function.BiPredicate;

/**
 * Job-Boost: erhöht XP, Job-Geld und/oder die Chance des Start-Perks im Lyndara-JobSystem, solange das Item im
 * konfigurierten Slot liegt. Hängt am {@code JobRewardEvent} und {@code JobPerkRollEvent} des JobSystems
 * (Soft-Dependency, siehe {@link JobSystemHook}).
 *
 * @param slot                 mainhand | offhand | armor_head | armor_chest | armor_legs | armor_feet | any
 * @param jobs                 normalisierte Job-Namen; leer = jeder Job
 * @param xpMultiplier         Faktor auf Aktions-XP (1.5 = +50 %)
 * @param moneyMultiplier      Faktor auf Aktions-Coins (1.5 = +50 %)
 * @param perkChanceMultiplier Faktor auf die Chance des Start-Perks des Jobs
 * @param minLevel             Mindestlevel im geboosteten Job (bei genau {@code minPrestige})
 * @param minPrestige          Mindest-Prestige im geboosteten Job
 * @param blockFilter          nur für diese Blöcke; leer = keine Einschränkung (Perk-Würfe haben keinen Block)
 * @param actionFilter         nur für diese Aktions-Keys des JobSystems (z. B. BREAK_DIRT); leer = alle
 * @param stackMode            {@code highest}: bester Boost zählt; {@code sum}: Boni addieren sich bis {@code cap}
 * @param cap                  Obergrenze des Gesamtfaktors im Modus {@code sum}
 */
public record JobBoostMechanic(String slot, Set<String> jobs, double xpMultiplier, double moneyMultiplier,
                               double perkChanceMultiplier, int minLevel, int minPrestige, BlockFilter blockFilter,
                               Set<String> actionFilter, StackMode stackMode, double cap, MechanicLimits limits) {

    public static final Set<String> SLOTS =
        Set.of("mainhand", "offhand", "armor_head", "armor_chest", "armor_legs", "armor_feet", "any");
    public static final double DEFAULT_CAP = 2.0;

    public enum StackMode {
        HIGHEST, SUM;

        public static StackMode parse(String raw) {
            return "sum".equalsIgnoreCase(raw) ? SUM : "highest".equalsIgnoreCase(raw) ? HIGHEST : null;
        }
    }

    /** Vanilla-Materialien und Nexo-Block-IDs, auf die ein Boost beschränkt werden kann. */
    public record BlockFilter(Set<Material> materials, Set<String> nexoIds) {
        public static final BlockFilter EMPTY = new BlockFilter(Set.of(), Set.of());

        public boolean isEmpty() {
            return materials.isEmpty() && nexoIds.isEmpty();
        }

        public boolean matches(Material material, String nexoId) {
            return nexoId == null ? materials.contains(material) : nexoIds.contains(nexoId);
        }

        /** Nexo-Custom-Blöcke zählen nur über ihre Nexo-ID (nicht über ihr Trägermaterial, z. B. NOTE_BLOCK). */
        public boolean matches(Block block) {
            if (NexoBlocks.isCustomBlock(block)) {
                CustomBlockMechanic custom = NexoBlocks.customBlockMechanic(block.getLocation());
                return custom != null && nexoIds.contains(custom.getItemID());
            }
            return materials.contains(block.getType());
        }
    }

    private static final String[] PHYSICAL_SLOTS =
        {"mainhand", "offhand", "armor_head", "armor_chest", "armor_legs", "armor_feet"};

    /** Hängt die Hooks ans JobSystem, falls vorhanden. Ohne JobSystem passiert nichts. */
    public static void registerHook(NexoAddon plugin) {
        JobSystemHook.onReward(plugin, Handler::onReward);
        JobSystemHook.onPerkRoll(plugin, Handler::onPerkRoll);
    }

    /**
     * Sammelt je Faktor die Boosts: {@code highest}-Items konkurrieren untereinander, {@code sum}-Items addieren
     * ihre Boni bis zum niedrigsten Cap. Am Ende zählt der höhere der beiden Werte, nie beides zusammen.
     */
    private static final class Stack {
        private double best = 1.0;
        private double sum = 0.0;
        private double cap = Double.MAX_VALUE;
        private boolean anySum;

        void add(StackMode mode, double factor, double itemCap) {
            if (factor <= 1.0) {
                return;
            }
            if (mode == StackMode.SUM) {
                anySum = true;
                sum += factor - 1.0;
                cap = Math.min(cap, itemCap);
            } else {
                best = Math.max(best, factor);
            }
        }

        double result() {
            return anySum ? Math.max(best, Math.min(1.0 + sum, cap)) : best;
        }
    }

    /** Rechnet die Boosts aus den getragenen Items zusammen (kein Bukkit-Listener, die Events kommen per Hook). */
    private static final class Handler {

        static void onReward(JobSystemHook.Reward reward) {
            Stack xp = new Stack();
            Stack money = new Stack();
            scan(reward.player(), reward.jobKeys(), reward.actionKey(), reward.block(), reward::meets, false,
                (boost) -> {
                    xp.add(boost.stackMode(), boost.xpMultiplier(), boost.cap());
                    money.add(boost.stackMode(), boost.moneyMultiplier(), boost.cap());
                });
            reward.boost(xp.result(), money.result());
        }

        static void onPerkRoll(JobSystemHook.PerkRoll roll) {
            Stack perk = new Stack();
            scan(roll.player(), roll.jobKeys(), roll.actionKey(), null, roll::meets, true,
                (boost) -> perk.add(boost.stackMode(), boost.perkChanceMultiplier(), boost.cap()));
            roll.boost(perk.result());
        }

        private static void scan(Player player, Set<String> jobKeys, String actionKey, @Nullable Block block,
                                 BiPredicate<Integer, Integer> meets, boolean perkRoll,
                                 java.util.function.Consumer<JobBoostMechanic> collect) {
            PlayerInventory inv = player.getInventory();
            Set<String> seen = new HashSet<>(4);

            for (String physical : PHYSICAL_SLOTS) {
                ItemStack item = switch (physical) {
                    case "mainhand" -> inv.getItemInMainHand();
                    case "offhand" -> inv.getItemInOffHand();
                    case "armor_head" -> inv.getHelmet();
                    case "armor_chest" -> inv.getChestplate();
                    case "armor_legs" -> inv.getLeggings();
                    default -> inv.getBoots();
                };
                if (item == null || item.getType().isAir()) {
                    continue;
                }
                String id = NexoItems.idFromItem(item);
                if (id == null || !seen.add(id)) { // gleiches Item in zwei Slots zählt nur einmal
                    continue;
                }
                Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(id);
                JobBoostMechanic boost = mechanics == null ? null : mechanics.getJobBoostMechanic();
                if (boost != null && boost.appliesTo(physical, player, jobKeys, actionKey, block, meets, perkRoll)) {
                    collect.accept(boost);
                }
            }
        }
    }

    private boolean appliesTo(String physicalSlot, Player player, Set<String> jobKeys, String actionKey,
                              @Nullable Block block, BiPredicate<Integer, Integer> meets, boolean perkRoll) {
        if (!slot.equals("any") && !slot.equals(physicalSlot)) {
            return false;
        }
        if (!jobs.isEmpty() && jobs.stream().noneMatch(jobKeys::contains)) {
            return false;
        }
        if (!actionFilter.isEmpty() && !actionFilter.contains(actionKey)) {
            return false;
        }
        if (!blockFilter.isEmpty() && (perkRoll || block == null || !blockFilter.matches(block))) {
            return false;
        }
        if (!limits.isAllowedFor(player)) {
            return false;
        }
        return (minLevel <= 1 && minPrestige <= 0) || meets.test(minPrestige, minLevel);
    }
}
