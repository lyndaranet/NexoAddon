package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.Sound;

public record BedrockBreak(int hardness, double probability, int durabilityCost, boolean disableOnFirstLayer,
                           Sound sound, WorldFilter worlds) {
    public BedrockBreak(final int hardness, final double probability, final int durabilityCost,
                        final boolean disableOnFirstLayer, final Sound sound) {
        this(hardness, probability, durabilityCost, disableOnFirstLayer, sound, WorldFilter.NONE);
    }
}
