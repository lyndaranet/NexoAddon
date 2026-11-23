package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityRegainHealthEvent;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** One ordinary, cancellable heal event followed by a bounded commit; never debit listeners' own heals. */
final class RecoveryHealing {
    private RecoveryHealing() {}

    static double maximum(Player player) {
        var attribute = player.getAttribute(Attribute.MAX_HEALTH);
        return attribute == null ? 0 : attribute.getValue();
    }

    static double apply(Player player, double requested, double budget, BooleanSupplier allowed) {
        return apply(player, requested, budget, allowed, event -> Bukkit.getPluginManager().callEvent(event));
    }

    static double apply(Player player, double requested, double budget, BooleanSupplier allowed, Consumer<EntityRegainHealthEvent> dispatch) {
        double maximum = maximum(player);
        double amount = Math.min(Math.min(requested, budget), maximum - player.getHealth());
        if (!allowed.getAsBoolean() || !Double.isFinite(amount) || amount <= 0) return 0;
        var event = new EntityRegainHealthEvent(player, amount, EntityRegainHealthEvent.RegainReason.CUSTOM);
        dispatch.accept(event);
        if (event.isCancelled() || !Double.isFinite(event.getAmount()) || event.getAmount() <= 0 || !allowed.getAsBoolean()) return 0;
        // Sample AFTER callbacks: their direct/nested healing belongs to them, never to this budget.
        double before = player.getHealth(); maximum = maximum(player);
        if (!Double.isFinite(maximum) || before <= 0) return 0;
        double target = Math.min(maximum, before + Math.min(budget, event.getAmount()));
        // Paper stores health as float. Round down so a fractional remainder cannot overspend the budget.
        float representable = (float) target;
        if (representable > target) representable = Math.nextDown(representable);
        if (representable <= before) return 0;
        player.setHealth(representable);
        return Math.max(0, player.getHealth() - before);
    }
}
