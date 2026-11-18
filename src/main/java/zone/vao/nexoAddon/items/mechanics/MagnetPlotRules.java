package zone.vao.nexoAddon.items.mechanics;

/**
 * Reine Entscheidungsregel, ob ein Magnet ein Item an einer bestimmten Position anziehen darf (ohne PlotSquared-
 * Abhängigkeit, deshalb ohne Server testbar). Maßgeblich ist immer die Position der Item-Entity, nie die des Spielers.
 *
 * <ul>
 *   <li>{@link Where#NOT_PLOT_WORLD}, {@link Where#ROAD} und {@link Where#UNCLAIMED}: niemandes Plot, also erlaubt
 *       (wie bisher außerhalb von Plots).</li>
 *   <li>{@link Where#CLAIMED}: nur Owner (auch bei zusammengeführten Plots); Trusted nur mit {@code trusted_plots}
 *       (dieselbe Regel wie {@code plot_only}).</li>
 * </ul>
 */
public final class MagnetPlotRules {

    private MagnetPlotRules() {
    }

    public enum Where { NOT_PLOT_WORLD, ROAD, UNCLAIMED, CLAIMED }

    public static boolean mayPull(Where where, boolean isOwner, boolean isTrusted, boolean allowTrusted) {
        return switch (where) {
            case NOT_PLOT_WORLD, ROAD, UNCLAIMED -> true;
            case CLAIMED -> isOwner || (allowTrusted && isTrusted);
        };
    }
}
