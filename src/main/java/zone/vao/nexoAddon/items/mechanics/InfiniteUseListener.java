package zone.vao.nexoAddon.items.mechanics;

import com.destroystokyo.paper.event.player.PlayerElytraBoostEvent;
import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import com.destroystokyo.paper.event.player.PlayerReadyArrowEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import zone.vao.nexoAddon.items.mechanics.InfiniteMechanic.Application;
import zone.vao.nexoAddon.items.mechanics.InfiniteSupport.Charged;
import zone.vao.nexoAddon.items.mechanics.InfiniteSupport.Denial;
import zone.vao.nexoAddon.items.mechanics.InfiniteSupport.Resolved;

/**
 * Adapter für Pfade mit direktem Verbrauchsvertrag: Essen/Trinken ({@code setReplacement}), Elytra-Boost, Raketenstart
 * und Würfe ({@code shouldConsume}). LOWEST reserviert die Anwendung, MONITOR stellt das native Verbrauchsergebnis
 * bereit. Die Abrechnung liest danach die endgültigen Abbrüche einschließlich ProjectileLaunchEvent. Keine eigenen
 * Spawns, keine Raketen-/Wurf-Rückerstattung.
 */
public final class InfiniteUseListener implements Listener {

    private final InfiniteSupport support;
    private final Map<Event, Boolean> handled = Collections.synchronizedMap(new WeakHashMap<>());
    private static final class Spawn { ProjectileLaunchEvent event; }
    private final Map<Projectile, Spawn> spawning = Collections.synchronizedMap(new java.util.IdentityHashMap<>());
    private static final NamespacedKey TOKEN = new NamespacedKey("nexoaddon", "infinite_instance");
    private static final class Debit {
        ItemStack target;
        final String token;
        Consumer<ItemStack> write;
        PlayerDropItemEvent drop;
        java.util.function.Supplier<ItemStack> inSlot;
        Debit(ItemStack target, String token) { this.target = target; this.token = token; }
    }
    private final Map<UUID, List<Debit>> debits = new ConcurrentHashMap<>();

    public InfiniteUseListener() {
        this(InfiniteSupport.shared());
    }

    InfiniteUseListener(InfiniteSupport support) {
        this.support = support;
    }

    // ---------------------------------------------------- Nahrung und Getränke

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void gateConsume(PlayerItemConsumeEvent event) {
        Resolved resolved = support.resolve(event.getItem(), Application.CONSUMABLE);
        if (resolved != null && support.check(event.getPlayer(), event.getItem(), resolved) != Denial.NONE) {
            event.setCancelled(true);
        } else if (resolved != null && !InfiniteSupport.creative(event.getPlayer())) support.hold(event.getPlayer(), resolved, event);
    }

    /**
     * {@code setReplacement} ersetzt den gesamten Hand-Slot. Ersatz ist deshalb das unveränderte Exemplar samt Menge
     * (mit abgezogener Nutzung); der native {@code use_remainder} wird dadurch überschrieben und nicht zusätzlich
     * ausgegeben. Stacks mit Rest und Menge &gt; 1 wurden schon im Gate abgelehnt.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void commitConsume(PlayerItemConsumeEvent event) {
        Player player = event.getPlayer();
        Resolved resolved = support.resolve(event.getItem(), Application.CONSUMABLE);
        if (resolved == null || InfiniteSupport.creative(player) || event.isCancelled()
            || handled.putIfAbsent(event, true) != null) return;
        ItemStack live = event.getHand() == null ? null : player.getInventory().getItem(event.getHand());
        if (live == null || !live.isSimilar(event.getItem()) || live.getAmount() != event.getItem().getAmount()) {
            event.setCancelled(true); // never consume a stale event item or redirect to another exemplar
            return;
        }
        Charged charged = support.charge(resolved, live);
        support.transferHold(event);
        event.setReplacement(support.resultOrAir(charged));
        support.defer(player, resolved, () -> !event.isCancelled(), () -> {});
    }

    // ------------------------------------------------------------ Elytra-Boost

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void gateBoost(PlayerElytraBoostEvent event) {
        Resolved resolved = support.resolve(event.getItemStack(), Application.ROCKET);
        if (resolved != null && support.check(event.getPlayer(), event.getItemStack(), resolved) != Denial.NONE) {
            event.setCancelled(true);
        } else if (resolved != null && !InfiniteSupport.creative(event.getPlayer())) support.hold(event.getPlayer(), resolved, event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void commitBoost(PlayerElytraBoostEvent event) {
        Resolved resolved = support.resolve(event.getItemStack(), Application.ROCKET);
        if (resolved == null || InfiniteSupport.creative(event.getPlayer()) || event.isCancelled()
            || handled.putIfAbsent(event, true) != null) return;
        event.setShouldConsume(false);
        support.transferHold(event);
        deferProjectile(event.getPlayer(), resolved, event.getItemStack(), event.getFirework(), event);
    }

    // ----------------------------------------- Raketenstart auf Block und Würfe

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void gateLaunch(PlayerLaunchProjectileEvent event) {
        Resolved resolved = support.resolve(event.getItemStack(), Application.ROCKET, Application.THROWN);
        if (resolved != null && support.check(event.getPlayer(), event.getItemStack(), resolved) != Denial.NONE) {
            event.setCancelled(true);
        } else if (resolved != null && !InfiniteSupport.creative(event.getPlayer())) support.hold(event.getPlayer(), resolved, event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void commitLaunch(PlayerLaunchProjectileEvent event) {
        Resolved resolved = support.resolve(event.getItemStack(), Application.ROCKET, Application.THROWN);
        if (resolved == null || InfiniteSupport.creative(event.getPlayer()) || event.isCancelled()
            || handled.putIfAbsent(event, true) != null) return;
        event.setShouldConsume(false);
        support.transferHold(event);
        deferProjectile(event.getPlayer(), resolved, event.getItemStack(), event.getProjectile(), event);
    }

    /** Paper attempts the native spawn AFTER the player event. A cancelled spawn must not spend a use. */
    private void deferProjectile(Player player, Resolved resolved, ItemStack source, Projectile projectile,
                                 Cancellable launch) {
        Spawn spawn = new Spawn();
        Debit debit = new Debit(source, null);
        if (resolved.mechanic().limits().hasUses()) {
            var meta = source.getItemMeta();
            String token = UUID.randomUUID().toString();
            meta.getPersistentDataContainer().set(TOKEN, PersistentDataType.STRING, token);
            source.setItemMeta(meta);
            debit = new Debit(source, token);
            int slot = hasToken(player.getInventory().getItem(org.bukkit.inventory.EquipmentSlot.HAND), token)
                ? player.getInventory().getHeldItemSlot() : 40;
            debit.inSlot = () -> player.getInventory().getItem(slot);
            debits.computeIfAbsent(player.getUniqueId(), id -> new ArrayList<>()).add(debit);
        }
        Debit bound = debit;
        spawning.put(projectile, spawn);
        support.defer(player, resolved, () -> {
            spawning.remove(projectile);
            List<Debit> mine = debits.get(player.getUniqueId());
            if (mine != null) {
                mine.remove(bound);
                if (mine.isEmpty()) debits.remove(player.getUniqueId());
            }
            return !launch.isCancelled() && spawn.event != null && !spawn.event.isCancelled();
        }, () -> {
            if (bound.drop != null) {
                if (bound.drop.isCancelled()) {
                    ItemStack returned = bound.inSlot.get();
                    if (!hasToken(returned, bound.token)) return;
                    bound.target = returned;
                } else {
                    var entity = bound.drop.getItemDrop();
                    bound.target = entity.getItemStack();
                    bound.write = item -> {
                        if (InfiniteMechanic.isAir(item.getType()) || item.getAmount() == 0) entity.remove();
                        else entity.setItemStack(item);
                    };
                }
            }
            ItemStack target = bound.target;
            if (target.getAmount() <= 0) return; // another consumer already removed it; never resurrect it
            Charged charged = support.charge(resolved, target);
            if (resolved.mechanic().limits().hasUses()) {
                if (bound.write != null) bound.write.accept(support.resultOrAir(charged));
                else {
                    if (!charged.exhausted()) target.setItemMeta(charged.stack().getItemMeta());
                    target.setAmount(charged.stack().getAmount());
                }
            }
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void observeSpawn(ProjectileLaunchEvent event) {
        Spawn spawn = spawning.get(event.getEntity());
        if (spawn != null) spawn.event = event; // final cancellation is read only after dispatch
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent event) {
        List<Debit> mine = debits.get(event.getPlayer().getUniqueId());
        if (mine == null) return;
        ItemStack item = event.getItemDrop().getItemStack();
        for (Debit debit : mine) if (hasToken(item, debit.token)) debit.drop = event;
        // Native drop cancellation rolls the split back AFTER dispatch; settle only afterwards.
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent event) {
        for (int i = 0; i < event.getDrops().size(); i++) {
            int index = i;
            redirect(event.getEntity(), event.getDrops().get(i), item -> event.getDrops().set(index, item));
        }
        support.settle(event.getEntity());
        event.getDrops().removeIf(item -> InfiniteMechanic.isAir(item.getType()) || item.getAmount() == 0);
    }

    private void redirect(Player player, ItemStack item, Consumer<ItemStack> write) {
        List<Debit> mine = debits.get(player.getUniqueId());
        if (mine == null || item.getItemMeta() == null) return;
        String token = item.getItemMeta().getPersistentDataContainer().get(TOKEN, PersistentDataType.STRING);
        for (Debit debit : mine) if (debit.token.equals(token)) { debit.target = item; debit.write = write; }
    }

    private static boolean hasToken(ItemStack item, String token) {
        return item != null && item.getItemMeta() != null && token.equals(item.getItemMeta()
            .getPersistentDataContainer().get(TOKEN, PersistentDataType.STRING));
    }

    // ---------------------------------------------------------------- Armbrust

    /**
     * Armbrust ist ausdrücklich nicht unterstützt: {@code EntityLoadCrossbowEvent} nennt die Munition nicht, ein
     * Exemplar ließe sich nicht binden, und die geladene Kopie würde beim Schuss nicht mehr abgerechnet. Deshalb wird
     * das Item nicht als Munition angeboten und ein bereits geladener Schuss abgebrochen.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void rejectCrossbowAmmo(PlayerReadyArrowEvent event) {
        if (support.resolve(event.getArrow(), Application.ROCKET) == null) return;
        event.setCancelled(true);
        support.send(event.getPlayer(), "infinite.crossbow");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void rejectCrossbowShot(EntityShootBowEvent event) {
        if (support.resolve(event.getConsumable(), Application.ROCKET) == null) return;
        event.setCancelled(true);
        if (event.getEntity() instanceof Player player) support.send(player, "infinite.crossbow");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        support.forget(event.getPlayer());
    }
}
