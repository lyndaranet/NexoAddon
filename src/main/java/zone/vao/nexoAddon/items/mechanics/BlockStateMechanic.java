package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Chest;
import org.bukkit.configuration.ConfigurationSection;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

/** A single property operation over an explicit, validated Vanilla material allowlist. */
public record BlockStateMechanic(Operation operation, Set<Material> materials, int cooldownSeconds,
                                 MechanicLimits limits) {
    public BlockStateMechanic {
        materials = Set.copyOf(materials);
        if (operation == null || materials.isEmpty()) throw new IllegalArgumentException("operation and materials are required");
        if (cooldownSeconds < 0 || cooldownSeconds > 86400) {
            throw new IllegalArgumentException("cooldown must be an integer in [0,86400]");
        }
    }

    public enum Operation {
        ROTATE_FACING, CYCLE_AXIS, TOGGLE_OPEN;

        private static final List<BlockFace> HORIZONTAL = List.of(BlockFace.NORTH, BlockFace.EAST,
            BlockFace.SOUTH, BlockFace.WEST);
        private static final List<Axis> AXES = List.of(Axis.X, Axis.Y, Axis.Z);

        boolean supports(BlockData data) {
            // Changing these facings alone would break their horizontal multi-block topology.
            if (data instanceof Bed || data instanceof Chest) return false;
            return switch (this) {
                case ROTATE_FACING -> data instanceof Directional directional
                    && HORIZONTAL.stream().filter(directional.getFaces()::contains).count() >= 2;
                case CYCLE_AXIS -> data instanceof Orientable orientable && orientable.getAxes().size() >= 2;
                case TOGGLE_OPEN -> data instanceof Openable;
            };
        }

        /** Detached copy; never replace data with material defaults or touch another property. */
        BlockData next(BlockData original) {
            if (!supports(original)) return null;
            BlockData copy = original.clone();
            switch (this) {
                case ROTATE_FACING -> {
                    Directional data = (Directional) copy;
                    data.setFacing(nextAllowed(HORIZONTAL, data.getFacing(), data.getFaces()));
                }
                case CYCLE_AXIS -> {
                    Orientable data = (Orientable) copy;
                    data.setAxis(nextAllowed(AXES, data.getAxis(), data.getAxes()));
                }
                case TOGGLE_OPEN -> ((Openable) copy).setOpen(!((Openable) copy).isOpen());
            }
            return same(original, copy) ? null : copy;
        }

        private static <T> T nextAllowed(List<T> order, T current, Set<T> allowed) {
            int start = order.indexOf(current);
            for (int step = 1; step <= order.size(); step++) {
                T value = order.get(Math.floorMod(start + step, order.size()));
                if (allowed.contains(value)) return value;
            }
            return current;
        }
    }

    static boolean same(BlockData first, BlockData second) {
        return first.getAsString().equals(second.getAsString());
    }

    public static BlockStateMechanic fromSection(ConfigurationSection section) {
        return fromSection(section, material -> {
            if (!material.isBlock() || material.isAir() || material.isLegacy()) {
                throw new IllegalArgumentException("not a Vanilla block");
            }
            return material.createBlockData();
        });
    }

    // Block registry access is supplied by the server; tests supply actual property contract doubles.
    static BlockStateMechanic fromSection(ConfigurationSection section, Function<Material, BlockData> data) {
        if (section == null) throw new IllegalArgumentException("block_state must be a section");
        Object rawOperation = section.get("operation");
        Operation operation;
        try {
            operation = Operation.valueOf(((String) rawOperation).trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | ClassCastException | NullPointerException error) {
            throw new IllegalArgumentException("operation must be rotate_facing, cycle_axis or toggle_open (got "
                + rawOperation + ")");
        }
        if (!(section.get("materials") instanceof List<?> entries) || entries.isEmpty()) {
            throw new IllegalArgumentException("materials must be a non-empty list of Vanilla block materials");
        }
        Set<Material> materials = new HashSet<>();
        for (Object entry : entries) {
            try {
                if (!(entry instanceof String name) || name.isBlank()) throw new IllegalArgumentException("expected material name");
                String normalized = name.trim().toUpperCase(Locale.ROOT);
                if (normalized.startsWith("MINECRAFT:")) normalized = normalized.substring(10);
                Material material = Material.valueOf(normalized);
                if (!operation.supports(data.apply(material))) {
                    throw new IllegalArgumentException("does not support " + operation.name().toLowerCase(Locale.ROOT)
                        + " (beds and chests are unsupported multi-part targets)");
                }
                materials.add(material);
            } catch (IllegalArgumentException error) {
                throw new IllegalArgumentException("materials entry '" + entry + "': " + error.getMessage());
            }
        }
        Object rawCooldown = section.get("cooldown", 0);
        if (!(rawCooldown instanceof Number number) || !Double.isFinite(number.doubleValue())
            || number.doubleValue() != Math.rint(number.doubleValue())
            || number.doubleValue() < 0 || number.doubleValue() > 86400) {
            throw new IllegalArgumentException("cooldown must be an integer in [0,86400] seconds");
        }
        return new BlockStateMechanic(operation, materials, number.intValue(), MechanicLimits.fromSection(section));
    }
}
