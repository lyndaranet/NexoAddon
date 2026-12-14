package zone.vao.nexoAddon.items.mechanics;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;

/**
 * Einstellungen von {@code Mechanics.mob_ward}: schützt den Träger vor den aufgeführten Mobarten.
 *
 * @param slot   Slot, in dem das Item liegen muss
 * @param mobs   Mobarten, vor denen geschützt wird
 * @param limits Welt- und Job-Bedingungen
 */
public record MobWardMechanic(String slot, Set<EntityType> mobs, MechanicLimits limits) {

    private static final Set<String> KEYS = Set.of("slot", "mobs", "worlds", "requires");

    public MobWardMechanic {
        mobs = Set.copyOf(mobs);
    }

    /** Liest die Sektion; jeder Fehler wirft, damit ein Tippfehler die Mechanic nicht still verändert. */
    public static MobWardMechanic fromSection(final ConfigurationSection section) {
        for (final String key : section.getKeys(false)) {
            if (!KEYS.contains(key)) {
                throw new IllegalArgumentException(key + ": unknown field");
            }
        }
        final Object rawSlot = section.get("slot", "offhand");
        if (!(rawSlot instanceof String slot) || !JobBoostMechanic.SLOTS.contains(slot.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("slot: expected " + JobBoostMechanic.SLOTS);
        }
        if (!(section.get("mobs") instanceof List<?> list) || list.isEmpty()) {
            throw new IllegalArgumentException("mobs: expected non-empty list");
        }
        final Set<EntityType> mobs = EnumSet.noneOf(EntityType.class);
        for (final Object entry : list) {
            mobs.add(mob(String.valueOf(entry)));
        }
        IncomingDamageConfig.validateLimits(section);
        return new MobWardMechanic(slot.toLowerCase(Locale.ROOT), mobs, MechanicLimits.fromSection(section));
    }

    private static EntityType mob(final String name) {
        final String key = name.toUpperCase(Locale.ROOT).replaceFirst("^MINECRAFT:", "");
        for (final EntityType type : EntityType.values()) {
            final Class<?> entity = type.getEntityClass();
            if (type.name().equals(key) && entity != null && Mob.class.isAssignableFrom(entity)) {
                return type;
            }
        }
        throw new IllegalArgumentException("mobs: not a mob type: " + name);
    }
}
