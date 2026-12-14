package zone.vao.nexoAddon.items.mechanics;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;

/**
 * Einstellungen von {@code Mechanics.bonus_loot}: Zusatz-Items aus einem Loot-Pool beim Abbau gelisteter Blöcke.
 *
 * @param slot                Slot, in dem das Item liegen muss
 * @param chance              Wahrscheinlichkeit je Abbau, 0 bis 1
 * @param blocks              Blöcke, die einen Bonus geben können (Tags sind beim Laden aufgelöst)
 * @param rolls               Ziehungen aus dem Pool je Bonus
 * @param pool                gewichteter Loot-Pool
 * @param ignorePlacedBlocks  von Spielern platzierte Blöcke geben keinen Bonus
 * @param maxPerMinute        höchstens so viele Boni je Spieler in 60 Sekunden
 * @param dropMode            Ziel des Bonus
 * @param toolTypes           Teile von Materialnamen erlaubter Werkzeuge, leer = jedes
 * @param limits              Welt- und Job-Bedingungen
 * @param sets                Set-Bedingungen
 */
public record BonusLootMechanic(String slot, double chance, Set<Material> blocks, int rolls, Pool pool,
    boolean ignorePlacedBlocks, int maxPerMinute, DropMode dropMode, List<String> toolTypes, MechanicLimits limits,
    List<EquipmentSetCondition> sets) {

    public enum DropMode { DROP, INVENTORY }

    /**
     * Ein Pool-Eintrag.
     *
     * @param item Vanilla-Material oder Nexo-ID
     * @param min  kleinste Menge
     * @param max  größte Menge
     */
    public record Loot(InventoryTransformMechanic.ItemRef item, int min, int max) {}

    /** Einmal beim Laden gebaute Gewichtstabelle; das Ziehen erzeugt keine Objekte. */
    public static final class Pool {
        private final Loot[] entries;
        private final int[] cumulative;

        private Pool(final Loot[] entries, final int[] cumulative) {
            this.entries = entries;
            this.cumulative = cumulative;
        }

        int totalWeight() {
            return cumulative[cumulative.length - 1];
        }

        /** Eintrag zu einem Wert aus {@code [0, totalWeight)}. */
        Loot pick(final int value) {
            final int found = Arrays.binarySearch(cumulative, value);
            return entries[found >= 0 ? found + 1 : -found - 1];
        }
    }

    private static final Set<String> KEYS = Set.of("slot", "chance", "blocks", "rolls", "pool", "ignore_placed_blocks",
        "max_per_minute", "drop_mode", "tool_types", "worlds", "requires", "conditions");
    private static final Set<String> ENTRY_KEYS = Set.of("item", "amount", "weight");
    private static final Pattern AMOUNT = Pattern.compile("\\s*(\\d{1,3})\\s*(?:-\\s*(\\d{1,3})\\s*)?");
    private static final int MAX_AMOUNT = 64;

    public BonusLootMechanic {
        blocks = Set.copyOf(blocks);
        toolTypes = List.copyOf(toolTypes);
        sets = List.copyOf(sets);
    }

    /**
     * Liest die Sektion; jeder Fehler wirft, damit ein Tippfehler die Mechanic nicht still verändert.
     * Tags, Block-Prüfung und Items kommen von außen, weil sie einen laufenden Server brauchen.
     */
    public static BonusLootMechanic fromSection(final ConfigurationSection section,
        final Function<NamespacedKey, Set<Material>> tags, final Predicate<Material> isBlock,
        final Function<Object, InventoryTransformMechanic.ItemRef> items) {
        StrictConfig.keys(section, KEYS);
        final String dropMode = StrictConfig.lower(section, "drop_mode", "drop", Set.of("drop", "inventory"));
        return new BonusLootMechanic(
            StrictConfig.lower(section, "slot", "mainhand", JobBoostMechanic.SLOTS),
            IncomingDamageConfig.number(section.get("chance", 0.05), "chance", 0.0, 1.0),
            blocks(section.get("blocks"), tags, isBlock),
            StrictConfig.integer(section, "rolls", 1, 1, 3),
            pool(section.get("pool"), items),
            StrictConfig.bool(section, "ignore_placed_blocks", true),
            StrictConfig.integer(section, "max_per_minute", 6, 1, Integer.MAX_VALUE),
            DropMode.valueOf(dropMode.toUpperCase(Locale.ROOT)),
            toolTypes(section),
            StrictConfig.limits(section),
            StrictConfig.sets(section));
    }

    private static Set<Material> blocks(final Object raw, final Function<NamespacedKey, Set<Material>> tags,
        final Predicate<Material> isBlock) {
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            throw new IllegalArgumentException("blocks: expected non-empty list");
        }
        final Set<Material> result = EnumSet.noneOf(Material.class);
        for (final Object entry : list) {
            final String text = String.valueOf(entry).trim().toLowerCase(Locale.ROOT);
            if (text.startsWith("#")) {
                final NamespacedKey key = NamespacedKey.fromString(text.substring(1));
                final Set<Material> values = key == null ? null : tags.apply(key);
                if (values == null || values.isEmpty()) {
                    throw new IllegalArgumentException("blocks: unknown block tag " + entry);
                }
                result.addAll(values);
                continue;
            }
            final Material material = Material.matchMaterial(text);
            if (material == null || InfiniteMechanic.isAir(material) || !isBlock.test(material)) {
                throw new IllegalArgumentException("blocks: unknown block " + entry);
            }
            result.add(material);
        }
        return result;
    }

    private static Pool pool(final Object raw, final Function<Object, InventoryTransformMechanic.ItemRef> items) {
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            throw new IllegalArgumentException("pool: expected non-empty list");
        }
        final Loot[] entries = new Loot[list.size()];
        final int[] cumulative = new int[list.size()];
        long total = 0;
        for (int i = 0; i < entries.length; i++) {
            final String path = "pool[" + i + "]";
            if (!(list.get(i) instanceof Map<?, ?> map) || !ENTRY_KEYS.containsAll(map.keySet())) {
                throw new IllegalArgumentException(path + ": expected item, amount, weight");
            }
            final InventoryTransformMechanic.ItemRef item;
            try {
                item = items.apply(map.get("item"));
            } catch (final IllegalArgumentException error) {
                throw new IllegalArgumentException(path + ": " + error.getMessage());
            }
            final Matcher amount = AMOUNT.matcher(String.valueOf(map.containsKey("amount") ? map.get("amount") : 1));
            if (!amount.matches()) {
                throw new IllegalArgumentException(path + ".amount: expected a number or min-max");
            }
            final int min = Integer.parseInt(amount.group(1));
            final int max = amount.group(2) == null ? min : Integer.parseInt(amount.group(2));
            if (min < 1 || max < min || max > MAX_AMOUNT) {
                throw new IllegalArgumentException(path + ".amount: expected 1-" + MAX_AMOUNT + " with min <= max");
            }
            final Object weight = map.containsKey("weight") ? map.get("weight") : 1;
            if (!(weight instanceof Integer value) || value < 1) {
                throw new IllegalArgumentException(path + ".weight: expected a whole number >= 1");
            }
            total += value;
            if (total > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("pool: total weight too large");
            }
            entries[i] = new Loot(item, min, max);
            cumulative[i] = (int) total;
        }
        return new Pool(entries, cumulative);
    }

    /** Wie bei {@code area_mining}: Teil des Materialnamens; hier einmal beim Laden normalisiert. */
    private static List<String> toolTypes(final ConfigurationSection section) {
        if (!section.contains("tool_types")) {
            return List.of();
        }
        if (!(section.get("tool_types") instanceof List<?> list)
            || list.stream().anyMatch(entry -> !(entry instanceof String text) || text.isBlank())) {
            throw new IllegalArgumentException("tool_types: expected a list of names");
        }
        return list.stream().map(entry -> ((String) entry).trim().toUpperCase(Locale.ROOT)).toList();
    }
}
