package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.craftbukkit.entity.CraftLivingEntity;
import org.bukkit.craftbukkit.potion.CraftPotionUtil;
import org.bukkit.entity.Player;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.potion.PotionEffect;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/** Synchronous provenance for our own mutations; PLUGIN alone never identifies a source. */
final class PotionApplications {
    private PotionApplications() {}

    private static final class Frame {
        final UUID player;
        final PotionEffect effect;
        final EntityPotionEffectEvent.Cause cause;
        final boolean internal;
        EntityPotionEffectEvent event;
        Boolean replacementResult;
        Frame(LivingEntity player, PotionEffect effect, EntityPotionEffectEvent.Cause cause, boolean internal) {
            this.player = player.getUniqueId(); this.effect = effect; this.cause = cause; this.internal = internal;
        }
        boolean matches(EntityPotionEffectEvent event) {
            return player.equals(event.getEntity().getUniqueId()) && cause == event.getCause()
                && Objects.equals(effect, event.getNewEffect());
        }
    }

    private static final ThreadLocal<Deque<Frame>> FRAMES = ThreadLocal.withInitial(ArrayDeque::new);

    static boolean isInternal(EntityPotionEffectEvent event) {
        bind(event);
        Frame frame = FRAMES.get().peek();
        return frame != null && frame.internal && frame.event == event;
    }

    /** Bind early so a separate reentrant application with identical values cannot inherit our origin. */
    static void bind(EntityPotionEffectEvent event) {
        Frame frame = FRAMES.get().peek();
        if (frame != null && frame.event == null && frame.matches(event)) frame.event = event;
    }

    static <T> T internal(Player player, PotionEffect effect, EntityPotionEffectEvent.Cause cause, Supplier<T> action) {
        return scoped(new Frame(player, effect, cause, true), action);
    }

    /** Preserve the result for callers that debit resources only after an accepted effect application. */
    static boolean apply(LivingEntity player, PotionEffect effect, EntityPotionEffectEvent.Cause cause) {
        Frame frame = new Frame(player, effect, cause, false);
        return scoped(frame, () -> {
            boolean result = nativeApply(player, effect, cause);
            return frame.replacementResult == null ? result : frame.replacementResult;
        });
    }

    static void replaced(EntityPotionEffectEvent event, boolean result) {
        for (Frame frame : FRAMES.get()) {
            if (!frame.internal && frame.event == event) { frame.replacementResult = result; return; }
        }
    }

    static boolean nativeApply(LivingEntity player, PotionEffect effect, EntityPotionEffectEvent.Cause cause) {
        return ((CraftLivingEntity) player).getHandle().addEffect(CraftPotionUtil.fromBukkit(effect), cause);
    }

    private static <T> T scoped(Frame frame, Supplier<T> action) {
        Deque<Frame> frames = FRAMES.get(); frames.push(frame);
        try { return action.get(); }
        finally {
            frames.pop();
            if (frames.isEmpty()) FRAMES.remove();
        }
    }
}
