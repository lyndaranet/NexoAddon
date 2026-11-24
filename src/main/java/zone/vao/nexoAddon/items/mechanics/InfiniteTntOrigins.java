package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;

/**
 * Herkunft unendlich platzierter TNT-Blöcke: sortiertes {@code long[]} lokaler Positionen im Chunk-PDC.
 * Der Chunk-PDC wird mit dem Chunk gespeichert und überlebt Entladen und Neustart ohne eigenen Zustand im Speicher.
 */
final class InfiniteTntOrigins {
    static final NamespacedKey KEY = new NamespacedKey("nexoaddon", "infinite_tnt");
    /** Hard cap per chunk; bounds PDC size against placement spam. */
    static final int MAX_PER_CHUNK = 4096;

    private InfiniteTntOrigins() {}

    static long local(Block block) { return ((long) (block.getY() + 4096) << 8) | ((block.getX() & 15) << 4) | (block.getZ() & 15); }
    private static PersistentDataContainer pdc(Block block) { return block.getChunk().getPersistentDataContainer(); }
    private static long[] read(PersistentDataContainer pdc) {
        long[] value = pdc.get(KEY, PersistentDataType.LONG_ARRAY);
        return value == null ? new long[0] : value;
    }

    static boolean marked(Block block) { return Arrays.binarySearch(read(pdc(block)), local(block)) >= 0; }
    static int count(Block block) { return read(pdc(block)).length; }

    static boolean hasCapacity(Block block) {
        if (marked(block) || count(block) < MAX_PER_CHUNK) return true;
        // Only the already loaded, owning chunk. Stale tombstones are safe and need no scheduled tasks.
        var pdc = pdc(block);
        long[] live = Arrays.stream(read(pdc)).filter(at -> block.getChunk()
            .getBlock((int) (at >> 4) & 15, (int) (at >> 8) - 4096, (int) at & 15).getType() == org.bukkit.Material.TNT).toArray();
        if (live.length == 0) pdc.remove(KEY); else pdc.set(KEY, PersistentDataType.LONG_ARRAY, live);
        return live.length < MAX_PER_CHUNK;
    }

    /** @return false when the chunk is full */
    static boolean mark(Block block) {
        var pdc = pdc(block); long[] all = read(pdc); long at = local(block);
        if (Arrays.binarySearch(all, at) >= 0) return true;
        if (all.length >= MAX_PER_CHUNK) {
            if (!hasCapacity(block)) return false;
            all = read(pdc);
        }
        long[] next = Arrays.copyOf(all, all.length + 1); next[all.length] = at; Arrays.sort(next);
        pdc.set(KEY, PersistentDataType.LONG_ARRAY, next);
        return true;
    }

    static void unmark(Block block) {
        var pdc = pdc(block); long[] all = read(pdc); int index = Arrays.binarySearch(all, local(block));
        if (index < 0) return;
        if (all.length == 1) { pdc.remove(KEY); return; }
        long[] next = new long[all.length - 1];
        System.arraycopy(all, 0, next, 0, index); System.arraycopy(all, index + 1, next, index, all.length - index - 1);
        pdc.set(KEY, PersistentDataType.LONG_ARRAY, next);
    }
}
