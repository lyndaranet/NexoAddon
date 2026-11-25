package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.Color;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.block.Action;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;

import java.util.List;
import java.util.Set;

/**
 * {@code Mechanics.measure}: a display-only measuring wand. Two clicks set two points, the action bar shows the
 * measures, a particle frame is visible to the holder only. Changes nothing in the world and loads no chunks.
 */
public record MeasureMechanic(Trigger pos1, Trigger pos2, Trigger reset, boolean face, int maxRange, boolean outline,
                              ParticleSpec outlineParticle, int outlineInterval, int outlineMaxPoints, boolean countBlocks,
                              int countMaxVolume, boolean chatSummary, String actionbar, MechanicLimits limits,
                              List<EquipmentSetCondition> sets, MessageOverrides messages) {
    /** A click: button and whether the player sneaks. */
    public record Trigger(boolean right, boolean sneak, String name) {
        static Trigger parse(String name) {
            return switch (name) {
                case "left_click" -> new Trigger(false, false, name);
                case "right_click" -> new Trigger(true, false, name);
                case "shift_left_click" -> new Trigger(false, true, name);
                case "shift_right_click" -> new Trigger(true, true, name);
                default -> null;
            };
        }

        boolean matches(Action action, boolean sneaking, boolean onBlock) {
            boolean button = right ? action == (onBlock ? Action.RIGHT_CLICK_BLOCK : Action.RIGHT_CLICK_AIR)
                : action == (onBlock ? Action.LEFT_CLICK_BLOCK : Action.LEFT_CLICK_AIR);
            return button && sneaking == sneak;
        }
    }

    static final Set<String> TRIGGERS = Set.of("left_click", "right_click", "shift_left_click", "shift_right_click");
    static final Set<String> KEYS = Set.of("pos1_trigger", "pos2_trigger", "reset_trigger", "target", "max_range", "outline",
        "outline_particle", "outline_particle_color", "outline_interval", "outline_max_points", "count_blocks", "count_max_volume",
        "chat_summary", "actionbar", "messages", "worlds", "requires", "conditions");
    static final Set<String> MESSAGES = Set.of("pos1_set", "pos2_set", "reset", "too_large", "summary", "summary_blocks");

    public MeasureMechanic { sets = List.copyOf(sets); }

    public static MeasureMechanic fromSection(ConfigurationSection section) {
        if (section == null) throw new IllegalArgumentException("expected a section");
        if (section.contains("uses")) throw new IllegalArgumentException("uses: not supported, the measuring wand is a display tool");
        StrictConfig.keys(section, KEYS);
        Trigger pos1 = Trigger.parse(StrictConfig.lower(section, "pos1_trigger", "left_click", TRIGGERS));
        Trigger pos2 = Trigger.parse(StrictConfig.lower(section, "pos2_trigger", "right_click", TRIGGERS));
        Trigger reset = Trigger.parse(StrictConfig.lower(section, "reset_trigger", "shift_right_click", TRIGGERS));
        if (pos1.name().equals(pos2.name()) || pos1.name().equals(reset.name()) || pos2.name().equals(reset.name()))
            throw new IllegalArgumentException("pos1_trigger / pos2_trigger / reset_trigger: must be three different clicks");
        String target = StrictConfig.lower(section, "target", "block", Set.of("block", "face"));
        ParticleSpec particle = StrictConfig.particle(section, "outline_particle", new ParticleSpec(Particle.DUST, Color.fromRGB(0x40CEFC)));
        return new MeasureMechanic(pos1, pos2, reset, "face".equals(target), StrictConfig.integer(section, "max_range", 128, 1, 1024),
            StrictConfig.bool(section, "outline", true), particle, StrictConfig.integer(section, "outline_interval", 10, 2, 100),
            StrictConfig.integer(section, "outline_max_points", 400, 24, 2000), StrictConfig.bool(section, "count_blocks", false),
            StrictConfig.integer(section, "count_max_volume", 32768, 1, 1_000_000), StrictConfig.bool(section, "chat_summary", true),
            StrictConfig.string(section, "actionbar", null), StrictConfig.limits(section), StrictConfig.sets(section),
            MessageOverrides.parse(section, MESSAGES));
    }
}
