package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Projectile;

/** Inspect after the entire handler list, as in event_trigger.on_damage. */
final class TriggerEvents {
    private TriggerEvents() {}
    private static final ThreadLocal<Boolean> REACTING = new ThreadLocal<>();

    static boolean reacting() { return Boolean.TRUE.equals(REACTING.get()); }

    static boolean secondary(EntityDamageEvent event) {
        return reacting() || ProjectileReflectListener.reflectedDamage(event);
    }

    /** Keep provenance across synchronous callbacks, including callbacks into other damage mechanics. */
    static boolean reaction(java.util.function.BooleanSupplier action) {
        Boolean previous = REACTING.get();
        REACTING.set(true);
        try { return action.getAsBoolean(); }
        finally { if (previous == null) REACTING.remove(); else REACTING.set(previous); }
    }

    static boolean confirmedHealthLoss(EntityDamageEvent event, double before, double after) {
        return effectiveDamage(event) && Double.isFinite(before) && Double.isFinite(after) && after < before;
    }

    static double confirmedLoss(EntityDamageEvent event, double observed) {
        return effectiveDamage(event) && Double.isFinite(observed) && observed > 0
            ? Math.min(observed, event.getFinalDamage()) : 0;
    }

    static LivingEntity responsibleAttacker(EntityDamageEvent event) {
        if (!(event instanceof EntityDamageByEntityEvent hit)) return null;
        if (hit.getDamager() instanceof LivingEntity living) return living;
        return hit.getDamager() instanceof Projectile projectile && projectile.getShooter() instanceof LivingEntity living ? living : null;
    }

    static LivingEntity attacker(EntityDamageEvent event) {
        if (!(event instanceof EntityDamageByEntityEvent hit)) return null;
        return switch (event.getCause()) {
            case ENTITY_ATTACK, ENTITY_SWEEP_ATTACK -> hit.getDamager() instanceof LivingEntity living ? living : null;
            case PROJECTILE -> hit.getDamager() instanceof Projectile projectile
                && projectile.getShooter() instanceof LivingEntity living ? living : null;
            default -> null;
        };
    }

    static boolean effectiveDamage(EntityDamageEvent event) {
        double damage = event.getFinalDamage();
        return !event.isCancelled() && Double.isFinite(damage) && damage > 0;
    }
}
