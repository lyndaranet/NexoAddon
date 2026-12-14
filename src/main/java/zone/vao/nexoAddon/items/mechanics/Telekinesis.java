package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoItems;
import com.nexomc.nexo.mechanics.custom_block.CustomBlockMechanic;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;

/**
 * Gutschrift erst nach bestätigtem Abbau, je Pfad am vorhandenen Abschlusspunkt:
 * <ul>
 *   <li><b>Vanilla-Abbau</b>: {@link BlockDropItemEvent} - Paper löst ihn aus, nachdem der Block entfernt wurde und
 *       bevor die Drop-Entities gespawnt werden. Hier entfernt Telekinesis aufgenommene Items aus der Liste.</li>
 *   <li><b>Zusatzblöcke</b> (BigMining, VeinMiner, Timber, AreaMining): {@code breakNaturally} löst kein
 *       {@code BlockDropItemEvent} aus. Der Abschluss ist dort der Moment nach {@code EventUtil.callEvent == true};
 *       die Mechanics rufen {@link #completeExtraBreak} auf.</li>
 * </ul>
 * Im {@link BlockBreakEvent} selbst wird nichts gutgeschrieben (es kann danach noch abgebrochen werden).
 */
public record Telekinesis(boolean enabled, List<Material> materials, List<String> nexoIds,
                          @Nullable DropFilter dropFilter) {

    /** Beim BlockBreakEvent als berechtigt erkannte Abbauten, bis das zugehörige BlockDropItemEvent kommt. */
    private record BreakKey(UUID player, UUID world, int x, int y, int z) {
        static BreakKey of(Player player, Block block) {
            return new BreakKey(player.getUniqueId(), block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
        }
    }

    /** Pro Abbauversuch (Spieler + Position) genau eine Vormerkung; Aufräumen siehe {@link PendingBreaks}. */
    private static final PendingBreaks<BreakKey, Telekinesis> PENDING = new PendingBreaks<>(512);

    /**
     * Wird Telekinesis die Drops dieses Abbaus übernehmen? Für Listener, die vor Telekinesis laufen (BetterMine),
     * damit sie Drops nicht verdoppeln, die gleich aus der Welt verschwinden. Verbraucht nichts.
     */
    public static boolean claimsDrops(Player player, Block block, Collection<Item> items) {
        Telekinesis telekinesis = PENDING.peek(BreakKey.of(player, block));
        if (telekinesis == null) {
            return false;
        }
        DropFilter filter = telekinesis.dropFilter();
        return filter == null || items.stream().anyMatch(item -> filter.allows(item.getItemStack()));
    }

    /** Die für diesen Abbau vorgemerkte Telekinesis, ohne sie einzulösen; {@code null} = normale Drops. */
    static Telekinesis pending(Player player, Block block) {
        return PENDING.peek(BreakKey.of(player, block));
    }

    public static boolean hasTelekinesis(String toolId) {
        if (toolId == null) {
            return false;
        }
        Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(toolId);
        return mechanics != null && mechanics.getTelekinesis() != null && mechanics.getTelekinesis().enabled();
    }

    @Nullable
    private static Telekinesis resolve(ItemStack tool) {
        String toolId = NexoItems.idFromItem(tool);
        if (!hasTelekinesis(toolId)) {
            return null;
        }
        return NexoAddon.getInstance().getMechanics().get(toolId).getTelekinesis();
    }

    /** Block-Whitelist: leer = alle Blöcke; sonst nur gelistete Vanilla-Typen bzw. Nexo-Custom-Blöcke. */
    boolean appliesTo(Block block) {
        if (materials.isEmpty() && nexoIds.isEmpty()) {
            return true;
        }
        if (materials.contains(block.getType())) {
            return true;
        }
        if (!nexoIds.isEmpty()) {
            CustomBlockMechanic blockMechanic = NexoBlocks.customBlockMechanic(block);
            return blockMechanic != null && nexoIds.contains(blockMechanic.getItemID());
        }
        return false;
    }

    /**
     * Abschluss eines Zusatzblocks einer Mehrblock-Mechanic; nur nach {@code callEvent == true} aufrufen.
     * Legt die gefilterten Drops ins Inventar (Rest und Abgewiesenes fallen am Block) und entfernt den Block.
     *
     * @return {@code true}, wenn Telekinesis den Block abgeschlossen hat; sonst muss der Aufrufer normal abbauen
     */
    public static boolean completeExtraBreak(Player player, Block block, ItemStack tool, BlockBreakEvent event) {
        if (TemporaryBlocks.isTemporary(block)) {
            event.setCancelled(true);
            event.setDropItems(false);
            event.setExpToDrop(0);
            return true; // claim the path without removal/credit; never fall through to breakNaturally
        }
        PENDING.discard(BreakKey.of(player, block)); // der Zusatz-Event hat einen Eintrag hinterlassen, hier erledigt
        if (!event.isDropItems()) {
            return false;
        }
        Telekinesis telekinesis = resolve(tool);
        if (telekinesis == null || !telekinesis.appliesTo(block)) {
            return false;
        }
        Collection<ItemStack> drops = block.getDrops(tool, player);
        DropFilter filter = telekinesis.dropFilter();
        if (filter != null && drops.stream().noneMatch(filter::allows)) {
            return false; // nichts aufnehmbar: normaler Abbau inkl. Drops
        }
        // Drops stehen fest (Block war noch vorhanden); gutgeschrieben wird erst, wenn der Block wirklich weg ist.
        // Scheitert die Entfernung, bleiben Block und Inventar unverändert - ohne Rückfall auf normale Drops.
        BreakCompletion.removeThenCredit(
            () -> {
                block.setType(Material.AIR);
                return block.getType().isAir();
            },
            () -> deliverDrops(player, block, drops, telekinesis));
        return true;
    }

    /** Shared delivery for an already rolled loot collection; null means ordinary world drops. */
    public static void deliverDrops(Player player, Block block, Collection<ItemStack> drops, @Nullable Telekinesis telekinesis) {
        DropFilter filter = telekinesis == null ? null : telekinesis.dropFilter();
        DropFilter.Routed<ItemStack> routed = DropFilter.route(drops,
            stack -> telekinesis != null && (filter == null || filter.allows(stack)),
            take -> player.getInventory().addItem(take.toArray(new ItemStack[0])).values());
        for (ItemStack stack : routed.rejected()) block.getWorld().dropItemNaturally(block.getLocation(), stack);
        for (ItemStack stack : routed.overflow()) block.getWorld().dropItemNaturally(block.getLocation(), stack);
    }

    /** Native final-drop routing, callable after a shared harvest context reserved its seeds. */
    public static void completeNativeDrops(BlockDropItemEvent event) {
        Player player = event.getPlayer();
        Telekinesis telekinesis = PENDING.claim(BreakKey.of(player, event.getBlock()));
        if (telekinesis == null || event.isCancelled()) return;
        routeNativeDrops(event, telekinesis);
    }

    static void routeNativeDrops(BlockDropItemEvent event, Telekinesis telekinesis) {
        Player player = event.getPlayer();
        DropFilter filter = telekinesis.dropFilter();
        DropFilter.Routed<Item> routed = DropFilter.route(event.getItems(),
            filter == null ? null : item -> filter.allows(item.getItemStack()),
            take -> {
                List<Item> overflow = new ArrayList<>();
                for (Item item : take) {
                    Map<Integer, ItemStack> left = player.getInventory().addItem(item.getItemStack());
                    if (!left.isEmpty()) {
                        item.setItemStack(left.values().iterator().next());
                        overflow.add(item);
                    }
                }
                return overflow;
            });
        Set<Item> remaining = Collections.newSetFromMap(new IdentityHashMap<>());
        remaining.addAll(routed.rejected()); remaining.addAll(routed.overflow());
        event.getItems().removeIf(item -> !remaining.contains(item));
    }

    public static class TelekinesisListener implements Listener {

        /** Nur vormerken: Whitelist am noch vorhandenen Block prüfen. Gutschrift erst im BlockDropItemEvent. */
        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public static void onBlockBreak(BlockBreakEvent event) {
            if (event instanceof HarvestContext.BreakAttempt) return;
            Player player = event.getPlayer();
            Block block = event.getBlock();
            BreakKey key = BreakKey.of(player, block);

            Telekinesis telekinesis = resolve(player.getInventory().getItemInMainHand());
            boolean eligible = telekinesis != null && event.isDropItems() && telekinesis.appliesTo(block);
            // Jeder Versuch ersetzt die alte Vormerkung seiner Position; Zusatzblöcke haben andere Positionen
            Object ticket = PENDING.begin(key, eligible ? telekinesis : null);
            if (ticket != null) {
                // Der Versuch ist spätestens am Tickende vorbei (z. B. wenn die Blockentfernung scheitert)
                NexoAddon.getInstance().getFoliaLib().getScheduler().runNextTick(cleanup -> PENDING.release(key, ticket));
            }
        }

        /** Spät abgebrochener Abbau: Vormerkung dieses Versuchs sofort verwerfen. */
        @EventHandler(priority = EventPriority.MONITOR)
        public void onBlockBreakCancelled(BlockBreakEvent event) {
            if (event.isCancelled()) {
                PENDING.discard(BreakKey.of(event.getPlayer(), event.getBlock()));
            }
        }

        /**
         * Der Abbau ist abgeschlossen, die Drops sind noch nicht gespawnt: aufgenommene Items werden aus der Liste
         * entfernt (kein Entity, der Magnet sieht sie nie), abgewiesene und Restmengen bleiben als normale Drops.
         */
        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void onBlockDropItem(BlockDropItemEvent event) {
            if (SingleHarvestListener.defers(event)) return;
            completeNativeDrops(event);
        }
    }
}
