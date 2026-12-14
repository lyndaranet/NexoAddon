package zone.vao.nexoAddon.items.mechanics;

import com.destroystokyo.paper.event.entity.PhantomPreSpawnEvent;
import com.nexomc.nexo.api.NexoItems;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

/**
 * Wirkung von {@code Mechanics.mob_ward}. Ausrüstung wird je Event gelesen, es gibt keinen Zustand:
 * <ul>
 *     <li>Phantome spawnen für den Träger nicht (andere Mobs spawnen nicht pro Spieler).</li>
 *     <li>Die aufgeführten Mobs visieren den Träger nicht an.</li>
 *     <li>Ihr Nahkampf, ihre Geschosse und Explosionen schaden ihm nicht.</li>
 * </ul>
 */
public final class MobWardListener implements Listener {

    private final Function<ItemStack, String> ids;
    private final Function<String, MobWardMechanic> mechanics;

    public MobWardListener() {
        this(NexoItems::idFromItem, id -> {
            final var item = NexoAddon.getInstance().getMechanics().get(id);
            return item == null ? null : item.getMobWardMechanic();
        });
    }

    MobWardListener(final Function<ItemStack, String> ids, final Function<String, MobWardMechanic> mechanics) {
        this.ids = ids;
        this.mechanics = mechanics;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPhantomSpawn(final PhantomPreSpawnEvent event) {
        if (event.getSpawningEntity() instanceof Player player && wards(player, EntityType.PHANTOM)) {
            event.setCancelled(true);
            event.setShouldAbortSpawn(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onTarget(final EntityTargetEvent event) {
        if (event.getTarget() instanceof Player player && wards(player, event.getEntity().getType())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(final EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        final Entity source = event.getDamager() instanceof Projectile projectile
            && projectile.getShooter() instanceof Entity shooter ? shooter : event.getDamager();
        if (!wards(player, source.getType())) {
            return;
        }
        event.setCancelled(true);
        // Ein vor dem Anlegen erfasstes Ziel löst kein neues Target-Event aus.
        if (source instanceof Mob mob && player.equals(mob.getTarget())) {
            mob.setTarget(null);
        }
    }

    private boolean wards(final Player player, final EntityType type) {
        final Map<EquipmentSlot, String> equipment = EquipmentSetEvaluator.snapshot(player, ids);
        for (final var entry : equipment.entrySet()) {
            final MobWardMechanic ward = mechanics.apply(entry.getValue());
            if (ward != null && ward.mobs().contains(type) && EquipmentConditions.matches(player, ward.slot(),
                entry.getKey(), ward.limits(), List.of(), equipment, id -> Set.of())) {
                return true;
            }
        }
        return false;
    }
}
