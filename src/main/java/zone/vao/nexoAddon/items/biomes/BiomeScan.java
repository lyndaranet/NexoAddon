package zone.vao.nexoAddon.items.biomes;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * Tastet ein Raster um einen Ursprung in Ringen von innen nach außen ab und merkt sich pro Biom den nächsten
 * Treffer. Rein rechnerisch, ohne Bukkit: Das Biom pro Punkt liefert der {@link Sampler}, die Zeitbasis eine Uhr.
 *
 * <p>Die Ringe machen die Suche früh fertig: Jeder Punkt im Ring {@code k} ist mindestens {@code k * step} Blöcke
 * entfernt, sobald der beste Treffer näher liegt als der nächste Ring, kann nichts Besseres mehr kommen.
 */
public final class BiomeScan {

    /** Das Biom (Registry-Key) an einer Stelle, oder {@code null} wenn unbekannt. */
    @FunctionalInterface
    public interface Sampler {
        @Nullable String biomeAt(int x, int z);
    }

    /** Nächster Treffer eines Bioms; {@code x}/{@code z} ist der Rasterpunkt, {@code distance} horizontal in Blöcken. */
    public record Hit(String biome, int x, int z, double distance) {}

    private final int originX;
    private final int originZ;
    private final int radius;
    private final int step;
    private final int rings;
    private final Map<String, Hit> nearest = new LinkedHashMap<>();
    private int ring;
    private int index;
    private int processed;
    private boolean exhausted;

    public BiomeScan(final int originX, final int originZ, final int radius, final int step) {
        if (radius < 1 || step < 1) {
            throw new IllegalArgumentException("radius and step must be positive");
        }
        this.originX = originX;
        this.originZ = originZ;
        this.radius = radius;
        this.step = step;
        this.rings = radius / step;
    }

    /** Obere Grenze der Rasterpunkte (Quadrat um den Ursprung); der Kreis nimmt davon etwa 79 % ein. */
    public static long maxCells(final int radius, final int step) {
        final long side = 2L * (radius / step) + 1;
        return side * side;
    }

    public int processed() {
        return processed;
    }

    public Map<String, Hit> nearest() {
        return nearest;
    }

    /** Alles abgetastet. */
    public boolean exhausted() {
        return exhausted;
    }

    /**
     * Fertig für eine Suche nach {@code targets}: alles abgetastet, oder jedes Ziel ist gefunden und näher als alles,
     * was die noch offenen Ringe enthalten können.
     */
    public boolean finished(final Set<String> targets) {
        if (exhausted) {
            return true;
        }
        if (targets.isEmpty()) {
            return false;
        }
        final double reach = (double) ring * step;
        for (final String target : targets) {
            final Hit hit = nearest.get(target);
            if (hit == null || hit.distance() > reach) {
                return false;
            }
        }
        return true;
    }

    /**
     * Tastet weiter ab, bis das Zellenlimit, die Frist ({@code deadlineNanos} auf der Uhr {@code clock}) oder das Ende
     * erreicht ist; mindestens eine Zelle pro Aufruf, damit es immer vorangeht.
     *
     * @param accepted welche Biome überhaupt gemerkt werden (erlaubt/gesucht); andere zählen nur als abgetastet
     * @return die Zahl der abgetasteten Zellen dieses Aufrufs
     */
    public int advance(final Sampler sampler, final Predicate<String> accepted, final int maxCells,
                       final long deadlineNanos, final LongSupplier clock) {
        int done = 0;
        while (!exhausted && (done == 0 || (done < maxCells && clock.getAsLong() < deadlineNanos))) {
            final long cell = cell(ring, index);
            advanceCursor();
            final int cellX = (int) (cell >> 32);
            final int cellZ = (int) cell;
            final int x = originX + cellX * step;
            final int z = originZ + cellZ * step;
            final double distance = Math.hypot((double) cellX * step, (double) cellZ * step);
            if (distance > radius) {
                continue; // outside the circle: not sampled, not counted
            }
            done++;
            processed++;
            final String biome = sampler.biomeAt(x, z);
            if (biome != null && accepted.test(biome)) {
                final Hit known = nearest.get(biome);
                if (known == null || distance < known.distance()) {
                    nearest.put(biome, new Hit(biome, x, z, distance));
                }
            }
        }
        return done;
    }

    private void advanceCursor() {
        index++;
        if (index >= (ring == 0 ? 1 : 8 * ring)) {
            ring++;
            index = 0;
            if (ring > rings) {
                exhausted = true;
            }
        }
    }

    /** Position {@code p} auf dem Ring {@code k} (Umlauf im Uhrzeigersinn ab der oberen linken Ecke), als (i, j). */
    static long cell(final int k, final int p) {
        if (k == 0) {
            return pack(0, 0);
        }
        final int side = p / (2 * k);
        final int offset = p % (2 * k);
        return switch (side) {
            case 0 -> pack(-k + offset, -k);
            case 1 -> pack(k, -k + offset);
            case 2 -> pack(k - offset, k);
            default -> pack(-k, k - offset);
        };
    }

    private static long pack(final int i, final int j) {
        return ((long) i << 32) | (j & 0xFFFFFFFFL);
    }
}
