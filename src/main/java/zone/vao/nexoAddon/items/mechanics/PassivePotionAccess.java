package zone.vao.nexoAddon.items.mechanics;

import net.minecraft.world.effect.MobEffectInstance;
import org.bukkit.craftbukkit.entity.CraftLivingEntity;
import org.bukkit.craftbukkit.potion.CraftPotionEffectType;
import org.bukkit.craftbukkit.potion.CraftPotionUtil;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;

import java.util.ArrayList;
import java.util.List;

/** Access to the hidden chain in the Paper build already pinned by this project. */
final class PassivePotionAccess {
    private PassivePotionAccess() {}

    record Ownership(MobEffectInstance root, MobEffectInstance previousHidden, PotionEffect effect, int tick) {}

    static Ownership capture(Player player, PotionEffect old, int tick) {
        if (!(player instanceof CraftLivingEntity craft) || old == null) return null;
        MobEffectInstance root = craft.getHandle().getEffect(CraftPotionEffectType.bukkitToMinecraftHolder(old.getType()));
        if (root == null || !CraftPotionUtil.toBukkit(root).equals(old)) return null;
        return new Ownership(root, root.hiddenEffect, old, tick);
    }

    static void removeHidden(Player player, Ownership ownership, int tick) {
        if (ownership == null || !(player instanceof CraftLivingEntity craft)) return;
        MobEffectInstance current = craft.getHandle().getEffect(
            CraftPotionEffectType.bukkitToMinecraftHolder(ownership.effect().getType()));
        // Vanilla mutates the visible instance and can copy our old effect into its hidden chain.
        // Anchor to that exact instance and its previous child, rather than guessing ownership by amplifier.
        while (current != null && current != ownership.root()) current = current.hiddenEffect;
        if (current == null) return;
        for (MobEffectInstance parent = current; parent.hiddenEffect != null; parent = parent.hiddenEffect) {
            MobEffectInstance candidate = parent.hiddenEffect;
            PotionEffect old = ownership.effect();
            int expected = old.getDuration() - (tick - ownership.tick());
            if (candidate.hiddenEffect == ownership.previousHidden() && candidate.getAmplifier() == old.getAmplifier()
                && candidate.isAmbient() == old.isAmbient() && candidate.isVisible() == old.hasParticles()
                && candidate.showIcon() == old.hasIcon() && Math.abs((long) candidate.getDuration() - expected) <= 1) {
                parent.hiddenEffect = candidate.hiddenEffect;
                return;
            }
        }
    }

    static List<PotionEffect> snapshot(Player player, PotionEffect visible) {
        if (!(player instanceof CraftLivingEntity craft)) return List.of(visible);
        List<PotionEffect> effects = new ArrayList<>();
        MobEffectInstance effect = craft.getHandle().getEffect(CraftPotionEffectType.bukkitToMinecraftHolder(visible.getType()));
        while (effect != null) {
            effects.add(CraftPotionUtil.toBukkit(effect));
            effect = effect.hiddenEffect;
        }
        return effects;
    }
}
