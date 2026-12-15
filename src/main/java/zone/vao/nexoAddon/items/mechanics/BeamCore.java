package zone.vao.nexoAddon.items.mechanics;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.items.mechanics.BeamMechanic.BeamSegment;
import zone.vao.nexoAddon.utils.ItemProtection;

/**
 * Gemeinsamer Kern des Beams: Sound, Selbst-Effekte, Partikellinie und Trefferbox. Beam-Items und Furniture-Trigger
 * rufen ihn mit eigenem Startpunkt und eigener Richtung auf. Bedingungen und Cooldown prüft der Aufrufer, weil sie
 * je nach Auslöser (Item oder Furniture-Instanz) an unterschiedlichen Schlüsseln hängen.
 */
public final class BeamCore {

    private static final double STEP_SIZE = 0.25;

    private BeamCore() {}

    /**
     * Obergrenzen eines einzelnen Aufrufs. {@link #UNLIMITED} lässt das Verhalten der Beam-Items unverändert;
     * der Furniture-Trigger setzt echte Grenzen und lädt außerdem keine Chunks.
     *
     * @param maxRange          Obergrenze der Reichweite in Blöcken
     * @param maxParticles      höchstens so viele Partikel pro Aufruf (Treffer-Partikel zählen nicht)
     * @param loadedChunksOnly  bricht den Strahl am Rand geladener Chunks ab, statt Chunks zu laden
     */
    public record Limits(double maxRange, int maxParticles, boolean loadedChunksOnly) {
        public static final Limits UNLIMITED = new Limits(Double.MAX_VALUE, Integer.MAX_VALUE, false);
    }

    /** Die Bedingungen des Beams (Sneaken, Leben, Permission) für den Spieler. */
    public static boolean conditionsMet(final Player player, final BeamMechanic mechanic) {
        return AbilityActions.conditionsMet(player, mechanic.conditions());
    }

    /** Spielt Sound und Selbst-Aktionen ab und schießt den Strahl vom {@code start} in {@code direction}. */
    public static void execute(final Player player, final BeamMechanic mechanic, final Location start,
                               final Vector direction, final Limits limits) {
        if (mechanic.sound() != null) {
            player.playSound(player.getLocation(), mechanic.sound(), 1.0f, 1.0f);
        }

        // Self actions, once per use.
        AbilityActions.applyEffects(player, mechanic.selfEffects());
        if (mechanic.selfDamage() > 0) {
            player.damage(mechanic.selfDamage());
        }

        fire(player, mechanic, start, direction, limits);
    }

    private static void fire(final Player player, final BeamMechanic mechanic, final Location start,
                             final Vector direction, final Limits limits) {
        if (direction.lengthSquared() == 0) {
            return;
        }
        final Vector dir = direction.clone().normalize();
        final double range = Math.min(mechanic.range(), limits.maxRange());
        final double halfWidth = mechanic.width() / 2;
        final double halfHeight = mechanic.height() / 2;
        final Set<UUID> hitEntities = new HashSet<>();
        final int steps = (int) (range / STEP_SIZE);
        int particlesLeft = limits.maxParticles();

        outer:
        for (int i = 0; i <= steps; i++) {
            final double traveled = i * STEP_SIZE;
            final Location pos = start.clone().add(dir.clone().multiply(traveled));

            // Getting a block of an unloaded chunk would load it: stop at the edge of the loaded world instead.
            if (limits.loadedChunksOnly()
                && !pos.getWorld().isChunkLoaded(pos.getBlockX() >> 4, pos.getBlockZ() >> 4)) {
                break;
            }
            if (!mechanic.pierceBlocks() && pos.getBlock().getType().isSolid()) {
                break;
            }

            final double progress = range <= 0 ? 0 : traveled / range;
            final BeamSegment segment = segmentForProgress(mechanic.beamSegments(), progress);
            if (segment != null && particlesLeft > 0) {
                pos.getWorld().spawnParticle(segment.particle(), pos, segment.count(), 0.0, 0.0, 0.0, 0.0);
                particlesLeft -= Math.max(1, segment.count());
            }

            for (final LivingEntity entity : pos.getWorld()
                .getNearbyLivingEntities(pos, halfWidth, halfHeight, halfWidth)) {
                if (entity.getUniqueId().equals(player.getUniqueId())) {
                    continue;
                }
                if (!hitEntities.add(entity.getUniqueId())) {
                    continue;
                }
                applyHit(player, entity, mechanic, dir);
                if (!mechanic.pierce()) {
                    break outer;
                }
            }
        }
    }

    private static void applyHit(final Player player, final LivingEntity entity, final BeamMechanic mechanic,
                                 final Vector dir) {
        if (mechanic.damage() > 0) {
            if (!ItemProtection.canInteract(player, entity.getLocation())) {
                return;
            }
            entity.damage(mechanic.damage(), player);
        }
        if (mechanic.knockback() > 0) {
            entity.setVelocity(entity.getVelocity().add(dir.clone().multiply(mechanic.knockback())));
        }
        AbilityActions.applyEffects(entity, mechanic.effects());
        AbilityActions.runCommands(player, entity, mechanic.commands());
        if (mechanic.hitParticle() != null) {
            entity.getWorld().spawnParticle(mechanic.hitParticle(),
                entity.getLocation().add(0, entity.getHeight() / 2, 0), 10, 0.3, 0.3, 0.3, 0.0);
        }
        if (mechanic.soundHit() != null) {
            entity.getWorld().playSound(entity.getLocation(), mechanic.soundHit(), 1.0f, 1.0f);
        }
    }

    @Nullable
    private static BeamSegment segmentForProgress(final List<BeamSegment> segments, final double progress) {
        if (segments.isEmpty()) {
            return null;
        }
        for (final BeamSegment segment : segments) {
            if (progress >= segment.fromPct() / 100.0 && progress <= segment.toPct() / 100.0) {
                return segment;
            }
        }
        return segments.get(0);
    }
}
