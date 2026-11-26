package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.InventoryTransformMechanic.ItemRef;

class DropFilterTest {

    /** Ersetzt {@link ItemRef#parse} ohne Nexo-Server: bekannt sind {@code STONE}, {@code PAPER}, Nexo-ID {@code ruby}. */
    private static final Function<Object, ItemRef> RESOLVER = raw -> {
        String text = raw == null ? "" : raw.toString().trim();
        if (text.isEmpty()) throw new IllegalArgumentException("'item' is missing");
        if (text.startsWith("nexo:")) {
            if (!text.equals("nexo:ruby")) throw new IllegalArgumentException("unknown Nexo item '" + text.substring(5) + "'");
            return new ItemRef(null, "ruby");
        }
        if (text.equals("ruby")) return new ItemRef(null, "ruby"); // bare Nexo-ID wie beim echten Parser-Fallback
        return switch (text.toLowerCase().replace("minecraft:", "").replace("mc:", "")) {
            case "stone" -> new ItemRef(Material.STONE, null);
            case "paper" -> new ItemRef(Material.PAPER, null);
            default -> throw new IllegalArgumentException("unknown item '" + text + "'");
        };
    };

    private static DropFilter parse(String mode, Object items) {
        return DropFilter.parse(mode, items, RESOLVER);
    }

    @Test
    void allowlistLetsOnlyListedItemsThrough() {
        DropFilter filter = parse("allowlist", List.of("STONE", "nexo:ruby"));
        assertTrue(filter.allows(null, Material.STONE));
        assertTrue(filter.allows("ruby", Material.PAPER));
        assertFalse(filter.allows(null, Material.PAPER));
        assertFalse(filter.allows("sapphire", Material.PAPER));
    }

    @Test
    void denylistBlocksOnlyListedItems() {
        DropFilter filter = parse("denylist", List.of("STONE", "nexo:ruby"));
        assertFalse(filter.allows(null, Material.STONE));
        assertFalse(filter.allows("ruby", Material.PAPER));
        assertTrue(filter.allows(null, Material.PAPER));
        assertTrue(filter.allows("sapphire", Material.PAPER));
    }

    @Test
    void emptyAllowlistAllowsNothingEmptyDenylistAllowsEverything() {
        DropFilter allow = parse("allowlist", List.of());
        DropFilter deny = parse("denylist", List.of());
        assertFalse(allow.allows(null, Material.STONE));
        assertFalse(allow.allows("ruby", Material.PAPER));
        assertTrue(deny.allows(null, Material.STONE));
        assertTrue(deny.allows("ruby", Material.PAPER));
    }

    @Test
    void nullFilterKeepsOldBehaviour() {
        // Magnet/Telekinesis ohne drop_filter: der Filter-Pfad wird nicht betreten
        assertTrue(DropFilter.allows((DropFilter) null, null));
        List<String> inserted = new ArrayList<>();
        DropFilter.Routed<String> routed = DropFilter.route(List.of("a", "b"), null, take -> {
            inserted.addAll(take);
            return List.of();
        });
        assertEquals(List.of("a", "b"), inserted);
        assertTrue(routed.rejected().isEmpty());
        assertTrue(routed.overflow().isEmpty());
    }

    @Test
    void vanillaAndNexoItemsWithSameCarrierMaterialAreDistinguished() {
        // Nexo "ruby" und Vanilla PAPER haben dasselbe Trägermaterial
        DropFilter vanillaOnly = parse("allowlist", List.of("PAPER"));
        assertTrue(vanillaOnly.allows(null, Material.PAPER));
        assertFalse(vanillaOnly.allows("ruby", Material.PAPER));

        DropFilter nexoOnly = parse("allowlist", List.of("nexo:ruby"));
        assertTrue(nexoOnly.allows("ruby", Material.PAPER));
        assertFalse(nexoOnly.allows(null, Material.PAPER));

        DropFilter denyVanilla = parse("denylist", List.of("PAPER"));
        assertFalse(denyVanilla.allows(null, Material.PAPER));
        assertTrue(denyVanilla.allows("ruby", Material.PAPER));
    }

    @Test
    void vanillaPrefixesAreAccepted() {
        DropFilter filter = parse("allowlist", List.of("mc:stone", "minecraft:paper"));
        assertEquals(Set.of(Material.STONE, Material.PAPER), filter.materials());
    }

    @Test
    void invalidFiltersAreRejectedWithReason() {
        assertReason("'mode' is missing", () -> parse(null, List.of()));
        assertReason("invalid mode 'whitelist'", () -> parse("whitelist", List.of()));
        assertReason("'items' must be a list", () -> parse("allowlist", null));
        assertReason("'items' must be a list", () -> parse("allowlist", "STONE"));
        assertReason("items entry #2: unknown item 'dirtyy'", () -> parse("allowlist", List.of("STONE", "dirtyy")));
        assertReason("items entry #1: unknown Nexo item 'nope'", () -> parse("denylist", List.of("nexo:nope")));
        // bare Nexo-ID ist nicht erlaubt, nur exakte nexo:<id>
        assertReason("reference Nexo items as 'nexo:<id>'", () -> parse("allowlist", List.of("ruby")));
    }

    private static void assertReason(String expected, org.junit.jupiter.api.function.Executable action) {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, action);
        assertTrue(e.getMessage().contains(expected), e.getMessage());
    }

    // --- Verteilung: gemischte Drops und begrenzter Inventarplatz -----------------------------------------------

    private record Stack(String kind, int amount) {}

    /** Inventar mit begrenzter Gesamtkapazität; liefert, was nicht mehr passt (auch teilweise Stacks). */
    private static Function<List<Stack>, List<Stack>> inventoryWithRoom(int room, List<Stack> stored) {
        int[] left = {room};
        return take -> {
            List<Stack> overflow = new ArrayList<>();
            for (Stack stack : take) {
                int fits = Math.min(left[0], stack.amount());
                left[0] -= fits;
                if (fits > 0) stored.add(new Stack(stack.kind(), fits));
                if (fits < stack.amount()) overflow.add(new Stack(stack.kind(), stack.amount() - fits));
            }
            return overflow;
        };
    }

    private static int total(List<Stack> stacks, String kind) {
        return stacks.stream().filter(s -> s.kind().equals(kind)).mapToInt(Stack::amount).sum();
    }

    @Test
    void mixedDropsAreSplitPerStack() {
        List<Stack> drops = List.of(new Stack("stone", 3), new Stack("paper", 2), new Stack("ruby", 1));
        List<Stack> stored = new ArrayList<>();
        DropFilter.Routed<Stack> routed = DropFilter.route(drops, s -> !s.kind().equals("paper"),
            inventoryWithRoom(64, stored));

        assertEquals(List.of(new Stack("stone", 3), new Stack("ruby", 1)), stored);
        assertEquals(List.of(new Stack("paper", 2)), routed.rejected());
        assertTrue(routed.overflow().isEmpty());
    }

    @Test
    void remainderIsPreservedWhenInventoryIsFull() {
        List<Stack> drops = List.of(new Stack("stone", 5), new Stack("paper", 4), new Stack("ruby", 3));
        List<Stack> stored = new ArrayList<>();
        // nur 6 Plätze: stone(5) passt, ruby(3) passt nur zu 1
        DropFilter.Routed<Stack> routed = DropFilter.route(drops, s -> !s.kind().equals("paper"),
            inventoryWithRoom(6, stored));

        assertEquals(List.of(new Stack("paper", 4)), routed.rejected());
        assertEquals(List.of(new Stack("ruby", 2)), routed.overflow());
        // nichts doppelt, nichts verloren
        for (String kind : List.of("stone", "paper", "ruby")) {
            int in = drops.stream().filter(s -> s.kind().equals(kind)).mapToInt(Stack::amount).sum();
            int out = total(stored, kind) + total(routed.rejected(), kind) + total(routed.overflow(), kind);
            assertEquals(in, out, kind);
        }
    }

    @Test
    void completelyFullInventoryOverflowsEverythingAccepted() {
        List<Stack> stored = new ArrayList<>();
        DropFilter.Routed<Stack> routed = DropFilter.route(
            List.of(new Stack("stone", 5), new Stack("paper", 1)), s -> s.kind().equals("stone"),
            inventoryWithRoom(0, stored));
        assertTrue(stored.isEmpty());
        assertEquals(List.of(new Stack("stone", 5)), routed.overflow());
        assertEquals(List.of(new Stack("paper", 1)), routed.rejected());
    }

    @Test
    void allRejectedNeverTouchesInventory() {
        boolean[] called = {false};
        DropFilter.Routed<Stack> routed = DropFilter.route(List.of(new Stack("paper", 2)), s -> false, take -> {
            called[0] = true;
            return take;
        });
        assertFalse(called[0]);
        assertEquals(List.of(new Stack("paper", 2)), routed.rejected());
        assertTrue(routed.overflow().isEmpty());
    }

    // --- BlockDropItemEvent-Ablauf: nur Reste/Abgewiesenes bleiben in der Liste (= werden zu Entities) ----------

    private static final class Drop {
        final String kind;
        int amount;
        Drop(String kind, int amount) { this.kind = kind; this.amount = amount; }
    }

    @Test
    void dropEventLeavesOnlyRejectedAndRemaindersForTheGround() {
        List<Drop> eventItems = new ArrayList<>(List.of(new Drop("stone", 5), new Drop("paper", 4), new Drop("ruby", 3)));
        int total = eventItems.stream().mapToInt(d -> d.amount).sum();
        int[] room = {6}; // stone(5) passt, ruby(3) nur zu 1

        DropFilter.Routed<Drop> routed = DropFilter.route(eventItems, d -> !d.kind.equals("paper"), take -> {
            List<Drop> overflow = new ArrayList<>();
            int[] inserted = {0};
            for (Drop d : take) {
                int fits = Math.min(room[0], d.amount);
                room[0] -= fits;
                inserted[0] += fits;
                if (fits < d.amount) {
                    d.amount -= fits; // wie item.setItemStack(rest)
                    overflow.add(d);
                }
            }
            return overflow;
        });
        List<Drop> remaining = new ArrayList<>(routed.rejected());
        remaining.addAll(routed.overflow());
        eventItems.removeIf(d -> !remaining.contains(d));

        // Was in der Liste bleibt, wird gespawnt (Magnet sieht nur das): paper(4) und ruby-Rest(2)
        assertEquals(2, eventItems.size());
        assertEquals(4, eventItems.stream().filter(d -> d.kind.equals("paper")).mapToInt(d -> d.amount).sum());
        assertEquals(2, eventItems.stream().filter(d -> d.kind.equals("ruby")).mapToInt(d -> d.amount).sum());
        assertEquals(0, eventItems.stream().filter(d -> d.kind.equals("stone")).count());
        // Gesamtmenge: eingelagert (6) + am Boden (6) = 12
        assertEquals(total, 6 + eventItems.stream().mapToInt(d -> d.amount).sum());
    }
}
