package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import com.nexomc.nexo.mechanics.MechanicsManager;
import com.nexomc.nexo.mechanics.farming.harvesting.HarvestingMechanic;
import com.nexomc.nexo.mechanics.farming.harvesting.HarvestingMechanicFactory;
import zone.vao.nexoAddon.utils.ItemProtection;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Meldet die Ernten der Nexo-Mechanic {@code harvesting} an andere Plugins (Jobs, Quests). Nexo setzt reife Pflanzen
 * ohne {@code BlockBreakEvent} zurück, deshalb feuert dieser Listener vorher je reifer Pflanze ein
 * {@link HarvestContext.BreakAttempt}. Ernte, Drops, Haltbarkeit und Cooldown bleiben vollständig bei Nexo.
 * <ul>
 *   <li>Läuft vor Nexo ({@code NORMAL}), solange die Pflanze noch reif ist.</li>
 *   <li>Die Mechanics des Addons ignorieren {@code BreakAttempt} und reagieren deshalb nicht.</li>
 *   <li>Ein abgebrochenes Event verhindert nur die Belohnung, nicht Nexos Ernte.</li>
 * </ul>
 */
public final class NexoHarvestingBreakListener implements Listener {
    private static final Set<Material> CROPS = Set.of(Material.WHEAT, Material.CARROTS, Material.POTATOES,
        Material.BEETROOTS, Material.NETHER_WART, Material.COCOA);

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onInteract(final PlayerInteractEvent event) {
        final Block origin = event.getClickedBlock();
        if (origin == null || event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        final Player player = event.getPlayer();
        final HarvestingMechanic mechanic = mechanic(NexoItems.idFromItem(player.getInventory().getItemInMainHand()));
        // Während Nexos Cooldown wird nicht geerntet, also darf auch nichts gemeldet werden
        if (mechanic == null || !ready(mechanic, player)) {
            return;
        }
        // Gleiche Fläche wie Nexos nearbyBlocks
        final int side = Math.floorDiv(mechanic.getRadius(), 2);
        final int vertical = Math.floorDiv(mechanic.getHeight(), 2);
        for (int x = -side; x <= side; x++) {
            for (int y = -vertical; y <= vertical; y++) {
                for (int z = -side; z <= side; z++) {
                    report(player, origin.getRelative(x, y, z));
                }
            }
        }
    }

    /**
     * Ob Nexos Cooldown abgelaufen ist. Nexo hat {@code getTimer} in {@code clock} umbenannt; per Reflection laufen
     * beide Versionen. Im Zweifel wird nichts gemeldet, damit keine Belohnung ohne Ernte entsteht.
     */
    private static boolean ready(final HarvestingMechanic mechanic, final Player player) {
        for (final String accessor : new String[]{"clock", "getTimer"}) {
            try {
                final Object cooldown = HarvestingMechanic.class.getMethod(accessor, Player.class).invoke(mechanic, player);
                return (boolean) cooldown.getClass().getMethod("isFinished").invoke(cooldown);
            } catch (final NoSuchMethodException ignored) {
                // andere Nexo-Version: nächsten Namen versuchen
            } catch (final ReflectiveOperationException | RuntimeException error) {
                return false;
            }
        }
        return false;
    }

    private static void report(final Player player, final Block block) {
        if (!CROPS.contains(block.getType()) || !(block.getBlockData() instanceof Ageable crop)
            || crop.getAge() != crop.getMaximumAge()
            || !ItemProtection.canBreak(player, block.getLocation())
            || !ItemProtection.canBuild(player, block.getLocation())) {
            return;
        }
        Bukkit.getPluginManager().callEvent(new HarvestContext.BreakAttempt(block, player));
    }

    private static HarvestingMechanic mechanic(final String itemId) {
        if (itemId == null
            || !(MechanicsManager.INSTANCE.getMechanicFactory("harvesting") instanceof HarvestingMechanicFactory factory)) {
            return null;
        }
        return factory.getMechanic(itemId);
    }
}
