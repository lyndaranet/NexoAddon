package zone.vao.nexoAddon.items.mechanics;

import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import com.nexomc.nexo.api.NexoItems;
import io.papermc.paper.event.entity.EntityMoveEvent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.MobPullAccess;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** One aimed mob, one bounded impulse; later movement is guarded until the impulse is stopped. */
public record MobPullMechanic(double range, double strength, double minDistance, double maxVelocity,
                              Set<EntityType> entities, int cooldownSeconds, MechanicLimits limits) {
    public MobPullMechanic {
        if (!MobPullPlanner.validSettings(range, strength, minDistance, maxVelocity)) {
            throw new IllegalArgumentException("range: (0,64], strength: >0, min_distance: [0,range), max_velocity: (0,3]; all finite");
        }
        entities = Set.copyOf(entities);
        if (cooldownSeconds < 0) throw new IllegalArgumentException("Negative cooldown");
    }

    boolean accepts(Mob mob) { return entities.isEmpty() || entities.contains(mob.getType()); }

    /** Mirrors Lyndara minions' AnimalRules, also excluding NPCs, bosses and externally controlled mobs. */
    static boolean eligible(Mob mob) {
        return mob != null && mob.isValid() && !mob.isDead() && mob.getHealth() > 0 && mob.hasAI() && !mob.isInvulnerable()
            && mob.customName() == null && !mob.hasMetadata("NPC") && !mob.hasMetadata("protected")
            && !mob.getScoreboardTags().contains("stacked") && !mob.getScoreboardTags().contains("protected")
            && !(mob instanceof Tameable tameable && tameable.isTamed())
            && !(mob instanceof Animals animal && !animal.isAdult())
            && !mob.isLeashed() && !mob.isInsideVehicle() && mob.getPassengers().isEmpty()
            && mob.getType() != EntityType.WITHER && mob.getType() != EntityType.ENDER_DRAGON
            && mob.getType() != EntityType.WARDEN;
    }

    @FunctionalInterface
    interface Access { boolean allowed(Player player, Mob mob, Location from, Location destination); }

    public static class MobPullListener implements Listener {
        enum Result { SUCCESS, NO_TARGET, DENIED, EMPTY, COOLDOWN, DUPLICATE, FAILED }
        private record Key(UUID player, String item) {}
        private record Guard(Player player, Location anchor, double minimum, double maxSpeed, int expires) {}
        private final Map<Key, Long> cooldowns = new ConcurrentHashMap<>();
        private final Map<UUID, Integer> handledTick = new ConcurrentHashMap<>();
        private final Map<UUID, Guard> guards = new ConcurrentHashMap<>();
        private final Access access;

        public MobPullListener() { this(MobPullAccess::mayPull); }
        MobPullListener(Access access) { this.access = access; }

        @EventHandler(priority = EventPriority.HIGHEST)
        public void onInteract(PlayerInteractEvent event) {
            if (event.getHand() != EquipmentSlot.HAND
                || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)
                || event.useItemInHand() == Event.Result.DENY
                || (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.useInteractedBlock() == Event.Result.DENY)) return;
            handle(event.getPlayer(), () -> event.setCancelled(true));
        }

        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void onEntityInteract(PlayerInteractEntityEvent event) {
            if (event.getHand() != EquipmentSlot.HAND) return;
            // Always resolve the eye ray, even for an entity interaction packet.
            handle(event.getPlayer(), () -> event.setCancelled(true));
        }

        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void onEntityInteractAt(PlayerInteractAtEntityEvent event) { onEntityInteract(event); }

        private void handle(Player player, Runnable cancel) {
            ItemStack held = player.getInventory().getItemInMainHand();
            String id = NexoItems.idFromItem(held);
            Mechanics mechanics = id == null ? null : NexoAddon.getInstance().getMechanics().get(id);
            MobPullMechanic mechanic = mechanics == null ? null : mechanics.getMobPullMechanic();
            if (mechanic == null) return;
            cancel.run();
            Mob target;
            try {
                target = selectTarget(player, mechanic.range());
                // Folia: never manipulate a mob owned by another region thread.
                if (target != null && !Bukkit.isOwnedByCurrentRegion(target)) return;
            } catch (RuntimeException | LinkageError failure) {
                message(player, "denied", "<red>Dieses Wesen darfst du nicht heranziehen.");
                return;
            }
            Result result = activate(player, id, held, mechanic, target, Bukkit.getCurrentTick(), System.currentTimeMillis());
            switch (result) {
                case SUCCESS -> {
                    Guard guard = guards.get(target.getUniqueId());
                    if (guard == null) return;
                    // Stop residual momentum too, even if the mob was stationary and emitted no move event.
                    NexoAddon.getInstance().getFoliaLib().getScheduler().runAtEntityLater(target, task -> {
                        if (guards.get(target.getUniqueId()) == guard) stop(target, guard);
                    }, 60L);
                }
                case DENIED, FAILED -> message(player, "denied", "<red>Dieses Wesen darfst du nicht heranziehen.");
                case EMPTY -> message(player, "empty", "<red>Keine Nutzungen mehr verfügbar.");
                case COOLDOWN -> {
                    long remaining = cooldowns.get(new Key(player.getUniqueId(), id)) + mechanic.cooldownSeconds() * 1000L
                        - System.currentTimeMillis();
                    message(player, "cooldown", "<red>Noch <bold>{0}s</bold> Cooldown!", Math.max(1, (remaining + 999) / 1000));
                }
                default -> { }
            }
        }

        static Mob selectTarget(Player player, double range) {
            Location eye = player.getEyeLocation();
            Vector direction = eye.getDirection();
            if (!MobPullPlanner.finite(direction) || direction.lengthSquared() < 1e-12) return null;
            var hit = player.getWorld().rayTrace(eye, direction, range, FluidCollisionMode.NEVER, true, 0,
                entity -> entity instanceof LivingEntity && !entity.getUniqueId().equals(player.getUniqueId()));
            // The first living entity occludes everything behind it, even if it is disallowed or a player.
            return hit != null && hit.getHitBlock() == null && hit.getHitEntity() instanceof Mob mob ? mob : null;
        }

        Result activate(Player player, String id, ItemStack held, MobPullMechanic mechanic, Mob target, int tick, long now) {
            Integer previous = handledTick.put(player.getUniqueId(), tick);
            if (previous != null && previous == tick) return Result.DUPLICATE;
            if (!mechanic.limits().isAllowedFor(player)) return Result.DENIED;
            Key key = new Key(player.getUniqueId(), id);
            Long last = cooldowns.get(key);
            if (last != null && now - last < mechanic.cooldownSeconds() * 1000L) return Result.COOLDOWN;
            if (mechanic.limits().hasUses() && mechanic.limits().getUses(held) <= 0) return Result.EMPTY;
            try {
                if (!eligible(target) || !mechanic.accepts(target)) return Result.NO_TARGET;
                Location anchor = player.getLocation().clone();
                Location from = target.getLocation().clone();
                if (!anchor.getWorld().equals(from.getWorld())) return Result.NO_TARGET;
                var plan = MobPullPlanner.plan(anchor.toVector(), from.toVector(), mechanic.range(), mechanic.strength(),
                    mechanic.minDistance(), mechanic.maxVelocity());
                if (plan.isEmpty()) return Result.NO_TARGET;
                Location destination = from.clone().set(plan.get().destination().getX(), plan.get().destination().getY(), plan.get().destination().getZ());
                ItemStack used = held.clone();
                if (mechanic.limits().tryUse(used) == MechanicLimits.UseResult.EMPTY) return Result.EMPTY;
                int slot = player.getInventory().getHeldItemSlot();
                if (!access.allowed(player, target, from, destination)) return Result.DENIED;
                if (!eligible(target) || !from.equals(target.getLocation())
                    || player.getInventory().getHeldItemSlot() != slot || !held.equals(player.getInventory().getItemInMainHand())) return Result.FAILED;
                Vector before = target.getVelocity().clone();
                if (!MobPullPlanner.finite(before)) return Result.FAILED;
                Guard guard = new Guard(player, anchor, mechanic.minDistance(), mechanic.maxVelocity(), tick + 60);
                if (guards.putIfAbsent(target.getUniqueId(), guard) != null) return Result.DENIED;
                try {
                    target.setVelocity(plan.get().velocity());
                    Vector actual = target.getVelocity();
                    if (!MobPullPlanner.finite(actual) || actual.lengthSquared() > mechanic.maxVelocity() * mechanic.maxVelocity() + 1e-6
                        || actual.dot(plan.get().velocity()) <= 0
                        || actual.distanceSquared(plan.get().velocity()) > 1e-8) {
                        target.setVelocity(before);
                        guards.remove(target.getUniqueId(), guard);
                        return Result.FAILED;
                    }
                    if (mechanic.limits().hasUses()) player.getInventory().setItemInMainHand(used);
                    if (mechanic.cooldownSeconds() > 0) cooldowns.put(key, now);
                    return Result.SUCCESS;
                } catch (RuntimeException | LinkageError failure) {
                    guards.remove(target.getUniqueId(), guard);
                    try { target.setVelocity(before); } catch (RuntimeException | LinkageError ignored) { }
                    return Result.FAILED;
                }
            } catch (RuntimeException | LinkageError failure) {
                return Result.DENIED;
            }
        }

        @EventHandler(priority = EventPriority.HIGHEST)
        public void onMove(EntityMoveEvent event) {
            Guard guard = guards.get(event.getEntity().getUniqueId());
            if (guard == null || !event.hasChangedPosition()) return;
            boolean stop;
            try {
                stop = event.isCancelled() || Bukkit.getCurrentTick() >= guard.expires() || !guard.player().isOnline()
                    || !Bukkit.isOwnedByCurrentRegion(guard.player())
                    || !(event.getEntity() instanceof Mob mob) || !eligible(mob)
                    || !guard.anchor().getWorld().equals(event.getTo().getWorld())
                    || MobPullPlanner.reachesMinimum(event.getFrom().toVector(), event.getTo().toVector(), guard.anchor().toVector(), guard.minimum())
                    || !access.allowed(guard.player(), mob, event.getFrom(), event.getTo());
                Vector velocity = event.getEntity().getVelocity();
                stop |= !MobPullPlanner.finite(velocity) || velocity.lengthSquared() > guard.maxSpeed() * guard.maxSpeed() + 1e-6;
            } catch (RuntimeException | LinkageError failure) {
                stop = true;
            }
            if (stop) {
                event.setCancelled(true);
                stop(event.getEntity(), guard);
            }
        }

        private void stop(Entity entity, Guard guard) {
            if (!entity.isValid()) { guards.remove(entity.getUniqueId(), guard); return; }
            try {
                entity.setVelocity(new Vector());
                Vector actual = entity.getVelocity();
                if (MobPullPlanner.finite(actual) && actual.lengthSquared() <= 1e-12) guards.remove(entity.getUniqueId(), guard);
            } catch (RuntimeException | LinkageError ignored) {
                // Keep guarding/cancelling movement if stopping was rejected or the provider is unavailable.
            }
        }

        @EventHandler
        public void onRemoved(EntityRemoveFromWorldEvent event) { guards.remove(event.getEntity().getUniqueId()); }

        @EventHandler
        public void onQuit(PlayerQuitEvent event) {
            UUID id = event.getPlayer().getUniqueId();
            handledTick.remove(id);
            cooldowns.keySet().removeIf(key -> key.player().equals(id));
            // Active guards remain until the entity thread stops them (move event or scheduled timeout).
        }
    }

    private static void message(Player player, String name, String fallback, Object... args) {
        String text = fallback;
        String key = "nexoaddon.mob_pull." + name;
        Plugin language = Bukkit.getPluginManager().getPlugin("language-spigot");
        if (language != null && language.isEnabled()) {
            try {
                Class<?> type = Class.forName("fyi.tiko.language.player.LanguagePlayer", true, language.getClass().getClassLoader());
                Object result = type.getMethod("getMessage", String.class, Object[].class)
                    .invoke(type.getMethod("of", Player.class).invoke(null, player), key, args);
                if (result instanceof String translated && !translated.contains(key)) text = translated;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { }
        }
        for (int i = 0; i < args.length; i++) text = text.replace("{" + i + "}", String.valueOf(args[i]));
        if (!text.isBlank()) player.sendActionBar(MiniMessage.miniMessage().deserialize(text));
    }
}
