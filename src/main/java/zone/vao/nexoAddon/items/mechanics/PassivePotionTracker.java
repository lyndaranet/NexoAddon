package zone.vao.nexoAddon.items.mechanics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Visible potion leases owned by passive_effect, independent of individual equipment sources. */
final class PassivePotionTracker {
    private record Timed(PotionEffect effect, int tick) {
        PotionEffect remaining(int now) {
            long duration = effect.getDuration() == -1 ? -1 : (long) effect.getDuration() - (now - tick);
            if (effect.getDuration() != -1 && duration <= 0) return null;
            return new PotionEffect(effect.getType(), (int) duration, effect.getAmplifier(), effect.isAmbient(),
                effect.hasParticles(), effect.hasIcon());
        }
    }

    private static final class Lease {
        PotionEffect applied;
        boolean mergedFlags;
        final Map<Integer, Timed> displaced = new HashMap<>();
        Lease(PotionEffect applied) { this.applied = applied; }
        void remember(PotionEffect effect, int tick) {
            Timed previous = displaced.get(effect.getAmplifier());
            PotionEffect remaining = previous == null ? null : previous.remaining(tick);
            if (remaining == null || lifetime(effect) >= lifetime(remaining)) {
                displaced.put(effect.getAmplifier(), new Timed(effect, tick));
            }
        }
    }

    private final Map<PotionEffectType, Lease> owned = new HashMap<>();
    private record Retired(Lease lease, PassivePotionAccess.Ownership ownership) {}
    private final List<Retired> retired = new ArrayList<>();
    private PotionEffectType changingType;
    private PotionEffect changingTo;
    private int now;

    void onChange(EntityPotionEffectEvent event, int tick) {
        now = tick;
        if (event.isCancelled()) return;
        PotionEffectType type = event.getModifiedType();
        if (type.equals(changingType) && event.getCause() == EntityPotionEffectEvent.Cause.PLUGIN
            && Objects.equals(event.getNewEffect(), changingTo)) return;
        if (event.getNewEffect() == null) {
            retired.removeIf(previous -> previous.lease().applied.getType().equals(type));
        }
        Lease lease = owned.get(type);
        if (lease == null) return;
        PotionEffect incoming = event.getNewEffect();
        PotionEffect old = event.getOldEffect();
        boolean stillOwnStrength = incoming != null && old != null
            && (incoming.getAmplifier() < old.getAmplifier()
                || (incoming.getAmplifier() == old.getAmplifier() && lifetime(incoming) < lifetime(old)));
        if (event.getAction() == EntityPotionEffectEvent.Action.CHANGED && (stillOwnStrength || !event.isOverride())) {
            // A weaker/shorter external effect may enter vanilla's hidden chain. Preserve its lifetime
            // when explicitly replacing our visible lease (vanilla removes the whole chain by type).
            if (event.getNewEffect() != null) lease.remember(event.getNewEffect(), now);
            lease.mergedFlags = true;
        } else {
            // Includes identical-looking external replacements, milk, commands and expiry.
            // From this point the visible effect is no longer ours to remove.
            if (event.getNewEffect() != null && event.getEntity() instanceof Player player) {
                retired.add(new Retired(lease, PassivePotionAccess.capture(player, event.getOldEffect(), tick)));
            }
            owned.remove(type);
        }
    }

    void reconcile(Player player, Map<PotionEffectType, PotionEffect> desired, int tick, boolean renew) {
        now = tick;
        // The external event fires before vanilla commits the replacement. Inspect its resulting
        // hidden chain on the next reconciliation, while leaving the foreign visible effect alone.
        for (Retired previous : new ArrayList<>(retired)) {
            PassivePotionAccess.removeHidden(player, previous.ownership(), tick);
            restore(player, previous.lease(), tick);
        }
        retired.clear();
        Set<PotionEffectType> types = new LinkedHashSet<>(owned.keySet());
        types.addAll(desired.keySet());
        for (PotionEffectType type : types) {
            PotionEffect wanted = desired.get(type);
            PotionEffect current = player.getPotionEffect(type);
            Lease lease = owned.get(type);
            if (lease != null && lease.mergedFlags && current != null
                && current.getAmplifier() == lease.applied.getAmplifier()
                && current.getDuration() <= lease.applied.getDuration()) {
                lease.applied = new PotionEffect(type, lease.applied.getDuration(), current.getAmplifier(),
                    current.isAmbient(), current.hasParticles(), current.hasIcon());
                lease.mergedFlags = false;
            }
            if (lease != null && !matches(current, lease.applied)) {
                owned.remove(type); // Defensive check if a foreign mutation bypassed the event listener.
                lease = null;
            }
            if (lease != null && (wanted == null || !sameProperties(wanted, lease.applied)
                || wanted.getDuration() != lease.applied.getDuration())) {
                change(player, type, null);
                if (player.getPotionEffect(type) != null) continue; // Removal was vetoed by another plugin.
                owned.remove(type);
                PotionEffect foreign = lease.displaced.values().stream().map(effect -> effect.remaining(tick))
                    .filter(Objects::nonNull).max(Comparator.comparingInt(PotionEffect::getAmplifier)).orElse(null);
                if (wanted != null && (foreign == null || wanted.getAmplifier() > foreign.getAmplifier())) {
                    Lease next = new Lease(wanted);
                    next.displaced.putAll(lease.displaced);
                    if (change(player, type, wanted) && matches(player.getPotionEffect(type), wanted)) {
                        owned.put(type, next);
                    } else {
                        restore(player, lease, tick);
                    }
                    continue;
                }
                restore(player, lease, tick);
                current = player.getPotionEffect(type);
                lease = null;
            }
            if (wanted == null) continue;
            if (lease == null) {
                // Equal-strength foreign effects retain their own flags and lifetime.
                if (current != null && current.getAmplifier() >= wanted.getAmplifier()) continue;
                Lease next = new Lease(wanted);
                if (current != null) {
                    for (PotionEffect foreign : PassivePotionAccess.snapshot(player, current)) next.remember(foreign, tick);
                }
                if (change(player, type, wanted) && matches(player.getPotionEffect(type), wanted)) {
                    owned.put(type, next);
                }
            } else if (renew && change(player, type, wanted)) {
                lease.applied = wanted;
            }
        }
    }

    private void restore(Player player, Lease lease, int tick) {
        // Weakest first builds vanilla's hidden chain for external effects observed while we owned
        // the visible effect. Durations elapse while hidden; nothing gets a fresh lifetime on restore.
        lease.displaced.values().stream().map(effect -> effect.remaining(tick)).filter(Objects::nonNull)
            .sorted(Comparator.comparingInt(PotionEffect::getAmplifier)
                .thenComparingLong(effect -> effect.getDuration() == -1 ? Long.MAX_VALUE : effect.getDuration()))
            .forEach(effect -> change(player, effect.getType(), effect));
    }

    private static long lifetime(PotionEffect effect) {
        return effect.getDuration() == -1 ? Long.MAX_VALUE : effect.getDuration();
    }

    private boolean change(Player player, PotionEffectType type, PotionEffect effect) {
        changingType = type;
        changingTo = effect;
        try {
            return PotionApplications.internal(player, effect, EntityPotionEffectEvent.Cause.PLUGIN, () -> {
                if (effect != null) return player.addPotionEffect(effect);
                player.removePotionEffect(type);
                return true;
            });
        } finally {
            changingType = null;
            changingTo = null;
        }
    }

    private static boolean matches(PotionEffect current, PotionEffect applied) {
        return current != null && sameProperties(current, applied)
            && current.getDuration() > 0 && current.getDuration() <= applied.getDuration();
    }

    private static boolean sameProperties(PotionEffect left, PotionEffect right) {
        return left.getType().equals(right.getType()) && left.getAmplifier() == right.getAmplifier()
            && left.isAmbient() == right.isAmbient() && left.hasParticles() == right.hasParticles()
            && left.hasIcon() == right.hasIcon();
    }
}
