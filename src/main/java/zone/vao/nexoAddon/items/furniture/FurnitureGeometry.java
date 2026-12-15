package zone.vao.nexoAddon.items.furniture;

/** Reine Geometrie des Furniture-Triggers: Startpunkt mit gedrehtem Offset und die Blickrichtung des Furnitures. */
public final class FurnitureGeometry {

    private FurnitureGeometry() {}

    /** Ein Punkt oder eine Richtung im Raum. */
    public record Vec(double x, double y, double z) {}

    /** Die horizontale Vorderseite für einen Minecraft-Yaw (0° = Süden/+Z, 90° = Westen/-X). */
    public static Vec front(final double yawDegrees) {
        final double yaw = Math.toRadians(yawDegrees);
        return new Vec(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    /**
     * Startpunkt = Furniture-Position plus Offset, mitgedreht mit dem Yaw.
     *
     * @param right   Versatz nach rechts (aus Sicht eines Betrachters, der in Blickrichtung des Furnitures schaut)
     * @param up      Versatz nach oben
     * @param forward Versatz nach vorn (Blickrichtung des Furnitures)
     */
    public static Vec start(final double x, final double y, final double z, final double yawDegrees,
                            final double right, final double up, final double forward) {
        final double yaw = Math.toRadians(yawDegrees);
        final double sin = Math.sin(yaw);
        final double cos = Math.cos(yaw);
        return new Vec(x + right * -cos + forward * -sin, y + up, z + right * -sin + forward * cos);
    }
}
