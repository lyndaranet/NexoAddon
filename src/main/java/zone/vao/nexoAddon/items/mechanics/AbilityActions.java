package zone.vao.nexoAddon.items.mechanics;

import zone.vao.nexoAddon.utils.ItemProtection;
import java.util.List;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;

/**
 * Gemeinsame Aktionen der Fähigkeits-Mechanics (area_ability, beam, bow, dash, projectile, shape_wave, teleport):
 * Bedingungen prüfen, Effekte und Konsolenbefehle ausführen, heilen, Schaden mit Schutzprüfung, Actionbar.
 */
final class AbilityActions {
    /** Die Bedingungen, die jede Fähigkeit vor dem Auslösen prüft. */
    interface Requirements {
        boolean requireSneaking();

        int requireHealthBelowPercent();

        @Nullable
        String requirePermission();
    }

    private AbilityActions() {
    }

    static boolean conditionsMet(final Player player, final Requirements requirements) {
        if (requirements.requireSneaking() && !player.isSneaking()) {
            return false;
        }
        final String permission = requirements.requirePermission();
        if (permission != null && !permission.isEmpty() && !player.hasPermission(permission)) {
            return false;
        }
        if (requirements.requireHealthBelowPercent() >= 100) {
            return true;
        }
        final double percent = player.getHealth() / maxHealth(player) * 100.0;
        return percent <= requirements.requireHealthBelowPercent();
    }

    static void applyEffects(final LivingEntity entity, final List<AreaAbilityMechanic.AbilityEffect> effects) {
        for (final AreaAbilityMechanic.AbilityEffect effect : effects) {
            if (effect.chance() < 1.0 && Math.random() >= effect.chance()) {
                continue;
            }
            entity.addPotionEffect(new PotionEffect(effect.type(), effect.durationSeconds() * 20, effect.amplifier()));
        }
    }

    /** Konsolenbefehle mit {@code {player}} und {@code {target}}, im nächsten Tick ausgeführt. */
    static void runCommands(final Player player, final LivingEntity target, final List<String> commands) {
        if (commands.isEmpty()) {
            return;
        }
        final String name = player.getName();
        final String targetName = target.getName();
        for (final String raw : commands) {
            final String command = raw.replace("{player}", name).replace("{target}", targetName);
            NexoAddon.getInstance().getFoliaLib().getScheduler()
                .runNextTick(task -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command));
        }
    }

    static void heal(final LivingEntity entity, final double amount) {
        entity.setHealth(Math.min(entity.getHealth() + amount, maxHealth(entity)));
    }

    /** Schaden durch eine Fähigkeit; mit Schützen nur, wenn dieser dort interagieren darf. */
    static void damageEntity(@Nullable final Player shooter, final LivingEntity entity, final double amount) {
        if (amount <= 0) {
            return;
        }
        if (shooter == null) {
            entity.damage(amount);
        } else if (ItemProtection.canInteract(shooter, entity.getLocation())) {
            entity.damage(amount, shooter);
        }
    }

    static void actionBar(final Player player, final String miniMessage) {
        player.sendActionBar(MiniMessage.miniMessage().deserialize(miniMessage));
    }

    private static double maxHealth(final LivingEntity entity) {
        final AttributeInstance attribute = entity.getAttribute(Attribute.MAX_HEALTH);
        return attribute != null && attribute.getValue() > 0 ? attribute.getValue() : 20.0;
    }
}
