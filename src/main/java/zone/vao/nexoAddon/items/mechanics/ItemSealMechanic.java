package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * {@code Mechanics.item_seal}: a seal item that is dragged onto a target item in an inventory (cursor click like
 * {@code repair}) and writes charges of one {@link SealType} into it.
 */
public record ItemSealMechanic(String type, int charges, int maxCharges, TargetFilter targets, int leaveDurability,
                               int xpCost, String targetLore, Sound applySound, Sound triggerSound,
                               MessageOverrides messages, MechanicLimits limits) {
    static final Set<String> SHARED_KEYS = Set.of("type", "charges", "max_charges", "targets", "xp_cost", "target_lore",
        "apply_sound", "trigger_sound", "messages", "uses", "worlds", "requires");
    static final Set<String> MESSAGES = Set.of("applied", "full", "denied", "not_enough_xp", "empty", "single_item_only", "triggered");
    public static final int DEFAULT_LEAVE_DURABILITY = 1;

    public static ItemSealMechanic fromSection(ConfigurationSection section) {
        return fromSection(section, NexoItems::exists);
    }

    static ItemSealMechanic fromSection(ConfigurationSection section, Predicate<String> knownNexoItem) {
        if (section == null) throw new IllegalArgumentException("expected a section");
        String typeId = StrictConfig.string(section, "type", null);
        if (typeId == null || typeId.isBlank()) throw new IllegalArgumentException("type: required, one of " + SealTypes.all().stream().map(SealType::id).toList());
        SealType type = SealTypes.get(typeId.trim());
        if (type == null) throw new IllegalArgumentException("type: unknown seal type " + typeId + ", expected one of " + SealTypes.all().stream().map(SealType::id).toList());
        Set<String> allowed = new HashSet<>(SHARED_KEYS);
        allowed.addAll(type.ownKeys());
        StrictConfig.keys(section, allowed);
        int charges = StrictConfig.integer(section, "charges", 1, 1, 1000);
        int max = StrictConfig.integer(section, "max_charges", Math.max(1, charges), 1, 1000);
        if (charges > max) throw new IllegalArgumentException("charges: " + charges + " exceeds max_charges " + max);
        int leave = StrictConfig.integer(section, "leave_durability", DEFAULT_LEAVE_DURABILITY, 1, 100000);
        int xp = StrictConfig.integer(section, "xp_cost", 0, 0, 1_000_000);
        String lore = StrictConfig.string(section, "target_lore", null);
        return new ItemSealMechanic(type.id(), charges, max, TargetFilter.parse(StrictConfig.section(section, "targets"), knownNexoItem),
            leave, xp, lore, StrictConfig.sound(section, "apply_sound"), StrictConfig.sound(section, "trigger_sound"),
            MessageOverrides.parse(section, MESSAGES), StrictConfig.limits(section));
    }
}
