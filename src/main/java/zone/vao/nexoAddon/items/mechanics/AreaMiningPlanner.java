package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Reine Entscheidungslogik von {@code area_mining} (kein Server nötig, daher unit-testbar): Startbedingung,
 * Materialfilter, Flächen-Orientierung, Abbaulimit und Parser der Material-Allowlist.
 */
public final class AreaMiningPlanner {

    private AreaMiningPlanner() {
    }

    /**
     * Die Flächenaktion startet nur nach einem endgültig erfolgreichen Hauptabbau (nicht abgebrochen) und nie
     * innerhalb des eigenen Zusatzabbaus. Ob der Hauptabbau Drops hat, spielt bewusst keine Rolle.
     */
    public static boolean shouldStart(boolean mainBreakCancelled, boolean insideAreaBreak) {
        return !mainBreakCancelled && !insideAreaBreak;
    }

    /**
     * Verzögerter Start nach dem Event: Hauptblock bestätigt entfernt, Spieler online und das Werkzeug im Main-Hand-Slot
     * dasselbe Nexo-Item wie beim Auslösen. Ein zerbrochenes oder getauschtes Werkzeug ({@code currentToolId == null}
     * bzw. andere ID) startet nichts. Ob der Hauptabbau Drops hatte, spielt keine Rolle.
     */
    public static boolean shouldRunDelayed(boolean mainBlockRemoved, boolean playerOnline,
                                           @Nullable String triggerToolId, @Nullable String currentToolId) {
        return mainBlockRemoved && playerOnline && triggerToolId != null && triggerToolId.equals(currentToolId);
    }

    /** Allowlist ({@code null} = alles) und Denylist ({@code null} = nichts); die Denylist hat Vorrang. */
    public static boolean acceptsMaterial(Material material, @Nullable Set<Material> allowed,
                                          @Nullable Set<Material> denied) {
        if (allowed != null && !allowed.contains(material)) {
            return false;
        }
        return denied == null || !denied.contains(material);
    }

    /**
     * Offsets {@code {dx, dy, dz}} relativ zum abgebauten Block (ohne den Block selbst), nächste zuerst.
     * <ul>
     *   <li>Tiefe: entgegen der getroffenen Seite (in den Block hinein).</li>
     *   <li>Höhe: bei seitlichem Treffer die Welt-Y-Achse; bei Treffer von oben/unten die Blickachse des Spielers.</li>
     *   <li>Breite: die verbleibende waagerechte Achse senkrecht dazu.</li>
     * </ul>
     * Die Fläche ist {@code 2*radiusWidth+1} breit und {@code 2*radiusHeight+1} hoch. Bei gleichen Radien entsteht
     * dieselbe Blockmenge wie beim bisherigen quadratischen {@code radius}.
     *
     * @param nearestFirst {@code true} (nur mit {@code max_extra_blocks}): nächste zuerst; {@code false}: exakt die
     *                     bisherige Reihenfolge, damit bestehende Configs bei zerbrechendem Werkzeug dieselben
     *                     Blöcke übrig lassen
     */
    public static List<int[]> areaOffsets(BlockFace hitFace, BlockFace playerFacing, int radiusWidth,
                                          int radiusHeight, int depth, boolean nearestFirst) {
        BlockFace inward = hitFace.getOppositeFace();
        int[] depthAxis = {inward.getModX(), inward.getModY(), inward.getModZ()};
        int[] heightAxis;
        int[] widthAxis;
        if (hitFace == BlockFace.UP || hitFace == BlockFace.DOWN) {
            boolean facingX = playerFacing == BlockFace.EAST || playerFacing == BlockFace.WEST;
            heightAxis = facingX ? new int[]{1, 0, 0} : new int[]{0, 0, 1};
            widthAxis = facingX ? new int[]{0, 0, 1} : new int[]{1, 0, 0};
        } else {
            heightAxis = new int[]{0, 1, 0};
            widthAxis = hitFace == BlockFace.EAST || hitFace == BlockFace.WEST
                ? new int[]{0, 0, 1} : new int[]{1, 0, 0};
        }

        List<int[]> offsets = new ArrayList<>();
        for (int w = -radiusWidth; w <= radiusWidth; w++) {
            for (int h = -radiusHeight; h <= radiusHeight; h++) {
                for (int d = 0; d < depth; d++) {
                    if (w == 0 && h == 0 && d == 0) {
                        continue;
                    }
                    offsets.add(new int[]{
                        w * widthAxis[0] + h * heightAxis[0] + d * depthAxis[0],
                        w * widthAxis[1] + h * heightAxis[1] + d * depthAxis[1],
                        w * widthAxis[2] + h * heightAxis[2] + d * depthAxis[2],
                        w * w + h * h + d * d});
                }
            }
        }
        if (nearestFirst) {
            // Stabil nach Abstand: bei einem Abbaulimit bleibt die Fläche zusammenhängend um den Hauptblock
            offsets.sort(Comparator.comparingInt(o -> o[3]));
        } else {
            // Bisherige Reihenfolge: u außen, v, Tiefe innen; u/v je nach getroffener Achse (Y: X/Z, X: Y/Z, Z: X/Y)
            boolean yFace = hitFace == BlockFace.UP || hitFace == BlockFace.DOWN;
            boolean xFace = hitFace == BlockFace.EAST || hitFace == BlockFace.WEST;
            offsets.sort(Comparator
                .comparingInt((int[] o) -> yFace ? o[0] : xFace ? o[1] : o[0])
                .thenComparingInt(o -> yFace ? o[2] : xFace ? o[2] : o[1])
                .thenComparingInt(o -> o[0] * depthAxis[0] + o[1] * depthAxis[1] + o[2] * depthAxis[2]));
        }
        List<int[]> result = new ArrayList<>(offsets.size());
        for (int[] o : offsets) {
            result.add(new int[]{o[0], o[1], o[2]});
        }
        return result;
    }

    /**
     * Versucht Kandidaten der Reihe nach abzubauen und zählt nur erfolgreiche. Stoppt, sobald {@code maxExtra}
     * erreicht ist ({@code <= 0} = unbegrenzt) oder {@code canContinue} {@code false} liefert (z. B. Werkzeug kaputt).
     *
     * @param tryBreak liefert {@code true}, wenn der Block tatsächlich abgebaut wurde
     * @return Anzahl erfolgreich abgebauter Kandidaten
     */
    public static <T> int breakUpTo(Iterable<T> candidates, int maxExtra, BooleanSupplier canContinue,
                                    Predicate<T> tryBreak) {
        int broken = 0;
        for (T candidate : candidates) {
            if (maxExtra > 0 && broken >= maxExtra) {
                break;
            }
            if (!canContinue.getAsBoolean()) {
                break;
            }
            if (tryBreak.test(candidate)) {
                broken++;
            }
        }
        return broken;
    }

    /**
     * Liest die Material-Allowlist. Jeder unbekannte Eintrag oder eine leere Liste ist ein Fehler: ein Tippfehler
     * darf die Allowlist nie stillschweigend aufweiten oder leeren (die Mechanic wird dann nicht geladen).
     *
     * @throws IllegalArgumentException mit dem Grund
     */
    public static Set<Material> parseMaterials(@Nullable Object raw, Function<String, Material> resolver) {
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            throw new IllegalArgumentException("'materials' must be a non-empty list");
        }
        Set<Material> result = EnumSet.noneOf(Material.class);
        for (Object entry : list) {
            String text = entry == null ? "" : entry.toString().trim();
            Material material = text.isEmpty() ? null : resolver.apply(text);
            if (material == null) {
                throw new IllegalArgumentException("unknown material '" + text + "'");
            }
            result.add(material);
        }
        return result;
    }
}
