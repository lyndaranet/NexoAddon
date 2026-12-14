package zone.vao.nexoAddon.items.mechanics;

import java.util.function.Function;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Führt {@code fishing_boost} beim Auswerfen aus; die Werte gelten für jeden weiteren Wurf-Zyklus des Hakens. */
public final class FishingBoostListener implements Listener {

    /** Vanilla zieht je Lure-Stufe 5 Sekunden ab. */
    private static final int LURE_TICKS = 100;

    private final Function<Player, FishingBoostMechanic> source;

    public FishingBoostListener() {
        this(FishingBoostMechanic::strongestFor);
    }

    FishingBoostListener(final Function<Player, FishingBoostMechanic> source) {
        this.source = source;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFish(final PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.FISHING) {
            return;
        }
        final Player player = event.getPlayer();
        final FishingBoostMechanic mechanic = source.apply(player);
        if (mechanic == null) {
            return;
        }
        final FishHook hook = event.getHook();
        final var rod = player.getInventory().getItem(
            event.getHand() == null ? EquipmentSlot.HAND : event.getHand());
        final int lure = hook.getApplyLure() ? LURE_TICKS * rod.getEnchantmentLevel(Enchantment.LURE) : 0;
        final int[] wait = mechanic.scaled(hook.getMinWaitTime(), hook.getMaxWaitTime(), lure);
        hook.setWaitTime(wait[0], wait[1]);
    }
}
