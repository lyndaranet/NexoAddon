package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.items.mechanics.InfiniteMechanic.Application;
import zone.vao.nexoAddon.items.mechanics.InfiniteSupport.Charged;
import zone.vao.nexoAddon.items.mechanics.InfiniteSupport.Denial;
import zone.vao.nexoAddon.items.mechanics.InfiniteSupport.Resolved;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Wasser-, Lava- und Pulverschneeeimer über den nativen Eimerpfad, auch in Kesseln (Paper löst dort ebenfalls
 * {@link PlayerBucketEmptyEvent} aus). Die Flüssigkeit setzt allein Vanilla (Wasserlogging, Nether-Verdunsten,
 * Schutzplugins); die Mechanic liefert nur das Ergebnisitem: {@link PlayerBucketEmptyEvent#setItemStack} ersetzt den
 * leeren Standardeimer durch das unveränderte, abgerechnete Exemplar. Pulverschnee auf Blöcken nutzt kein Eimer-Event
 * und läuft über {@link InfiniteDeferredListener}. Entity-Eimer sind über {@link InfiniteMechanic#BUCKETS} ausgenommen.
 * <p>
 * Der Client sagt das Leeren des Eimers voraus. Ist der Slot serverseitig danach unverändert, sendet Vanilla keine
 * Korrektur, und der Spieler sähe einen leeren/Standardeimer ohne Namen und Lore, obwohl das Exemplar heil ist.
 * Deshalb wird das Inventar nach jeder angenommenen Anwendung neu gesendet.
 */
public final class InfiniteBucketListener implements Listener {

    private final InfiniteSupport support;
    private final Map<PlayerBucketEmptyEvent, Boolean> handled = Collections.synchronizedMap(new WeakHashMap<>());

    public InfiniteBucketListener() {
        this(InfiniteSupport.shared());
    }

    InfiniteBucketListener(InfiniteSupport support) {
        this.support = support;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void gate(PlayerBucketEmptyEvent event) {
        Player player = event.getPlayer();
        ItemStack live = used(event);
        Resolved resolved = resolve(event, live);
        if (resolved == null) return;
        if (!support.mayModify(player, event.getBlock())) { // ProtectionLib allein reicht für PlotSquared nicht
            support.send(player, "infinite.denied");
            event.setCancelled(true);
        } else if (support.check(player, live, resolved) != Denial.NONE) {
            event.setCancelled(true);
        } else if (!InfiniteSupport.creative(player)) {
            support.hold(player, resolved, event);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void commit(PlayerBucketEmptyEvent event) {
        Player player = event.getPlayer();
        ItemStack live = used(event);
        Resolved resolved = resolve(event, live);
        if (resolved == null || InfiniteSupport.creative(player) || event.isCancelled()
            || handled.putIfAbsent(event, true) != null) return;
        Charged charged = support.charge(resolved, live);
        support.transferHold(event);
        event.setItemStack(support.resultOrAir(charged));
        support.defer(player, resolved, () -> !event.isCancelled(), () -> {});
        support.resync(player); // der Client hat den leeren Eimer vorhergesagt
    }

    private Resolved resolve(PlayerBucketEmptyEvent event, ItemStack live) {
        return InfiniteMechanic.BUCKETS.contains(event.getBucket()) ? support.resolve(live, Application.BUCKET) : null;
    }

    /** Das Exemplar im Slot, aus dem der Eimer tatsächlich verwendet wird (Haupt- oder Nebenhand). */
    private static ItemStack used(PlayerBucketEmptyEvent event) {
        EquipmentSlot hand = event.getHand() == null ? EquipmentSlot.HAND : event.getHand();
        return event.getPlayer().getInventory().getItem(hand);
    }
}
