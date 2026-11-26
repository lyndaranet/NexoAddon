package zone.vao.nexoAddon.items.mechanics;

import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Shared finite, beneficial actions; use the existing truthful potion and shield managers. */
final class EquippedActions {
    record Action(List<OnHitMechanic.OnHitEffect> effects, AbsorptionShieldMechanic.Shield shield) {}

    static Action parse(ConfigurationSection action, Function<String, PotionEffectType> types) {
        if (action == null) throw new IllegalArgumentException("action: expected section");
        Object type = action.get("type", "effects");
        Set<String> keys = "absorption_shield".equals(type) ? Set.of("type", "points", "duration") : Set.of("type", "effects");
        for (String key : action.getKeys(false)) if (!keys.contains(key)) throw new IllegalArgumentException("action." + key + ": unknown field");
        if ("absorption_shield".equals(type)) return new Action(List.of(), AbsorptionShieldMechanic.Shield.parse(action));
        if (!"effects".equals(type)) throw new IllegalArgumentException("action.type: expected effects|absorption_shield");
        var effects = IncomingDamageConfig.effects(action, types);
        for (var effect : effects) if (effect.type().getEffectCategory() != PotionEffectType.Category.BENEFICIAL) {
            throw new IllegalArgumentException("action.effects: only beneficial effects are supported");
        }
        return new Action(effects, null);
    }

    static boolean execute(Player player, List<OnHitMechanic.OnHitEffect> effects, AbsorptionShieldMechanic.Shield shield,
                           AbsorptionShieldManager shields, String source, BooleanSupplier allowed,
                           BiPredicate<Player, PotionEffect> apply, Consumer<Throwable> failure) {
        return TriggerEvents.reaction(() -> executeDirect(player, effects, shield, shields, source, allowed, apply, failure));
    }

    private static boolean executeDirect(Player player, List<OnHitMechanic.OnHitEffect> effects, AbsorptionShieldMechanic.Shield shield,
                                         AbsorptionShieldManager shields, String source, BooleanSupplier allowed,
                                         BiPredicate<Player, PotionEffect> apply, Consumer<Throwable> failure) {
        boolean success = false;
        if (shield != null) {
            try { return allowed.getAsBoolean() && shields != null && shields.activate(player, source, shield, allowed); }
            catch (RuntimeException | LinkageError error) { failure.accept(error); return false; }
        }
        for (var effect : effects) {
            if (!allowed.getAsBoolean()) break;
            try { success |= apply.test(player, new PotionEffect(effect.type(), effect.durationSeconds() * 20, effect.amplifier())); }
            catch (RuntimeException | LinkageError error) { failure.accept(error); }
        }
        return success;
    }
}
