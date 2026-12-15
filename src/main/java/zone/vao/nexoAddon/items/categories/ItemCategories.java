package zone.vao.nexoAddon.items.categories;

import com.nexomc.nexo.api.NexoItems;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jspecify.annotations.Nullable;

/**
 * Kategorie-Register: ordnet Vanilla-Materialien und Nexo-Items frei konfigurierbaren Kategorien zu.
 *
 * <p>Alle Einträge werden beim Laden einmalig in zwei Nachschlage-Maps aufgelöst, damit {@link #rank} zur Laufzeit
 * ein O(1)-Lookup ohne Streams und ohne Regex ist. Ein Nexo-Item wird ausschließlich über seine ID eingeordnet,
 * nie über sein Trägermaterial. Alles ohne Kategorie landet in {@value #OTHER} (Standard: ganz hinten).
 *
 * <p>Überschneidungen werden deterministisch aufgelöst: genaue Einträge schlagen Muster, Muster schlagen Tags; bei
 * gleicher Genauigkeit gewinnt die Kategorie mit der kleineren {@code order} (danach die weiter oben stehende).
 * Eine Kategorie mit ungültigem Eintrag lädt nicht (fail-closed), die übrigen laden weiter.
 */
public final class ItemCategories {

    /** Fallback-Kategorie für Items ohne Zuordnung. */
    public static final String OTHER = "other";

    /** Ein leeres Register ordnet alles {@value #OTHER} zu. */
    public static final ItemCategories EMPTY = new ItemCategories(
        List.of(new Category(OTHER, OTHER, Integer.MAX_VALUE)), Map.of(), Map.of());

    /** Eine geordnete Kategorie. {@code name} ist der Anzeigename, {@code order} die Sortierposition. */
    public record Category(String id, String name, int order) {}

    /** Server-abhängige Auflösung der Einträge; in Tests ersetzbar. */
    public interface Resolver {
        /** Das Material mit diesem Namen oder {@code null}, wenn es kein Item-Material ist. */
        @Nullable Material material(String name);

        /** Alle Item-Materialien, gegen die Muster wie {@code *_LOG} geprüft werden. */
        Collection<Material> materials();

        /** Die Materialien eines Tags oder {@code null}, wenn das Tag unbekannt ist. */
        @Nullable Set<Material> tag(String name);

        /** Alle bekannten Nexo-Item-IDs, gegen die Muster wie {@code nexo:ruby_*} geprüft werden. */
        Collection<String> nexoIds();
    }

    private final List<Category> ordered;
    private final Map<Material, Integer> byMaterial;
    private final Map<String, Integer> byNexoId;
    private final int otherRank;

    private ItemCategories(final List<Category> ordered, final Map<Material, Integer> byMaterial,
                           final Map<String, Integer> byNexoId) {
        this.ordered = List.copyOf(ordered);
        this.byMaterial = byMaterial;
        this.byNexoId = Map.copyOf(byNexoId);
        int other = this.ordered.size() - 1;
        for (int i = 0; i < this.ordered.size(); i++) {
            if (this.ordered.get(i).id().equals(OTHER)) other = i;
        }
        this.otherRank = other;
    }

    /** Position der Kategorie in der Sortierreihenfolge (0 = ganz vorne). O(1). */
    public int rank(final Material material, final @Nullable String nexoId) {
        final Integer rank = nexoId != null ? byNexoId.get(nexoId) : byMaterial.get(material);
        return rank != null ? rank : otherRank;
    }

    public Category category(final Material material, final @Nullable String nexoId) {
        return ordered.get(rank(material, nexoId));
    }

    /** Alle Kategorien in Sortierreihenfolge, {@value #OTHER} eingeschlossen. */
    public List<Category> all() {
        return ordered;
    }

    // ------------------------------------------------------------------ Laden

    /** Liest {@code categories.yml} aus dem Plugin-Ordner; fehlt die Datei oder ist sie leer, gilt {@link #EMPTY}. */
    public static ItemCategories load(final File file, final Consumer<String> warn) {
        if (!file.isFile()) return EMPTY;
        return fromSection(YamlConfiguration.loadConfiguration(file).getConfigurationSection("categories"),
            serverResolver(), warn);
    }

    /** Baut das Register aus dem Abschnitt {@code categories}. Ungültige Kategorien werden mit Pfad gemeldet. */
    public static ItemCategories fromSection(final @Nullable ConfigurationSection section, final Resolver resolver,
                                             final Consumer<String> warn) {
        if (section == null) return EMPTY;
        final List<Parsed> parsed = new ArrayList<>();
        int position = 0;
        for (final String id : section.getKeys(false)) {
            position++;
            final ConfigurationSection category = section.getConfigurationSection(id);
            final String path = section.getCurrentPath() + "." + id;
            try {
                if (category == null) throw new IllegalArgumentException("must be a section");
                parsed.add(parse(id, category, position, resolver));
            } catch (IllegalArgumentException e) {
                warn.accept("categories: " + path + ": " + e.getMessage() + " - category not loaded");
            }
        }
        if (parsed.stream().noneMatch(p -> p.id().equals(OTHER))) {
            parsed.add(new Parsed(OTHER, OTHER, Integer.MAX_VALUE, Integer.MAX_VALUE, Entries.NONE));
        }
        parsed.sort(Comparator.comparingInt(Parsed::order).thenComparingInt(Parsed::position));

        final List<Category> ordered = new ArrayList<>();
        final Map<Material, Integer> byMaterial = new EnumMap<>(Material.class);
        final Map<String, Integer> byNexoId = new HashMap<>();
        for (int rank = 0; rank < parsed.size(); rank++) {
            final Parsed p = parsed.get(rank);
            ordered.add(new Category(p.id(), p.name(), p.order()));
        }
        // Drei Durchläufe in Kategorie-Reihenfolge: genau, dann Muster, dann Tags (putIfAbsent = erster gewinnt).
        for (final Specificity level : Specificity.values()) {
            for (int rank = 0; rank < parsed.size(); rank++) {
                final Entries entries = parsed.get(rank).entries();
                for (final Material material : entries.materials(level)) byMaterial.putIfAbsent(material, rank);
                for (final String id : entries.nexoIds(level)) byNexoId.putIfAbsent(id, rank);
            }
        }
        return new ItemCategories(ordered, byMaterial, byNexoId);
    }

    private enum Specificity { EXACT, PATTERN, TAG }

    private record Entries(Set<Material> exact, Set<Material> pattern, Set<Material> tag,
                           Set<String> nexoExact, Set<String> nexoPattern) {
        static final Entries NONE = new Entries(Set.of(), Set.of(), Set.of(), Set.of(), Set.of());

        Set<Material> materials(final Specificity level) {
            return switch (level) {
                case EXACT -> exact;
                case PATTERN -> pattern;
                case TAG -> tag;
            };
        }

        Set<String> nexoIds(final Specificity level) {
            return switch (level) {
                case EXACT -> nexoExact;
                case PATTERN -> nexoPattern;
                case TAG -> Set.of();
            };
        }
    }

    private record Parsed(String id, String name, int order, int position, Entries entries) {}

    private static Parsed parse(final String id, final ConfigurationSection section, final int position,
                                final Resolver resolver) {
        final Object rawOrder = section.get("order");
        int order = position * 10;
        if (rawOrder != null) {
            if (!(rawOrder instanceof Integer value)) throw new IllegalArgumentException("order: expected an integer");
            order = value;
        }
        final String name = section.getString("name", id);
        final Object raw = section.get("entries");
        if (id.equals(OTHER)) {
            if (raw != null) throw new IllegalArgumentException("'other' collects the rest and takes no entries");
            return new Parsed(id, name, rawOrder == null ? Integer.MAX_VALUE : order, position, Entries.NONE);
        }
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            throw new IllegalArgumentException("entries: expected a non-empty list");
        }
        final Set<Material> exact = new LinkedHashSet<>();
        final Set<Material> pattern = new LinkedHashSet<>();
        final Set<Material> tag = new LinkedHashSet<>();
        final Set<String> nexoExact = new LinkedHashSet<>();
        final Set<String> nexoPattern = new LinkedHashSet<>();
        for (int i = 0; i < list.size(); i++) {
            final String field = "entries[" + i + "]";
            if (!(list.get(i) instanceof String text) || text.isBlank() || !text.equals(text.trim())) {
                throw new IllegalArgumentException(field + ": expected a material, 'tag:<name>', 'nexo:<id>' or pattern");
            }
            if (text.startsWith("nexo:")) {
                final String ref = text.substring(5);
                if (ref.isBlank()) throw new IllegalArgumentException(field + ": '" + text + "' has no Nexo id");
                if (ref.contains("*")) {
                    final Pattern regex = glob(ref, false);
                    final List<String> hits = resolver.nexoIds().stream().filter(n -> regex.matcher(n).matches()).toList();
                    if (hits.isEmpty()) throw new IllegalArgumentException(field + ": '" + text + "' matches no Nexo item");
                    nexoPattern.addAll(hits);
                } else {
                    if (!resolver.nexoIds().contains(ref)) {
                        throw new IllegalArgumentException(field + ": unknown Nexo item '" + text + "'");
                    }
                    nexoExact.add(ref);
                }
            } else if (text.startsWith("tag:")) {
                final Set<Material> members = resolver.tag(text.substring(4));
                if (members == null) throw new IllegalArgumentException(field + ": unknown tag '" + text + "'");
                tag.addAll(members);
            } else if (text.contains("*")) {
                final Pattern regex = glob(text, true);
                final List<Material> hits = resolver.materials().stream()
                    .filter(m -> regex.matcher(m.name()).matches()).toList();
                if (hits.isEmpty()) throw new IllegalArgumentException(field + ": pattern '" + text + "' matches no item");
                pattern.addAll(hits);
            } else {
                final String bare = text.startsWith("minecraft:") ? text.substring(10) : text;
                final Material material = resolver.material(bare);
                if (material == null) throw new IllegalArgumentException(field + ": unknown item material '" + text + "'");
                exact.add(material);
            }
        }
        return new Parsed(id, name, order, position, new Entries(exact, pattern, tag, nexoExact, nexoPattern));
    }

    /** Wandelt ein Muster mit {@code *} in einen Regex um; läuft nur beim Laden. */
    private static Pattern glob(final String glob, final boolean ignoreCase) {
        final StringBuilder regex = new StringBuilder();
        final String[] parts = glob.split("\\*", -1);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) regex.append(".*");
            regex.append(Pattern.quote(ignoreCase ? parts[i].toUpperCase(Locale.ROOT) : parts[i]));
        }
        return Pattern.compile(regex.toString());
    }

    /** Produktions-Resolver: Bukkit-Registry für Materialien und Tags, Nexo für Item-IDs. */
    static Resolver serverResolver() {
        return new Resolver() {
            public @Nullable Material material(final String name) {
                final Material material = Material.matchMaterial(name);
                return material != null && !material.isLegacy() && material.isItem() ? material : null;
            }

            public Collection<Material> materials() {
                return Arrays.stream(Material.values()).filter(m -> !m.isLegacy() && m.isItem()).toList();
            }

            public @Nullable Set<Material> tag(final String name) {
                final NamespacedKey key = NamespacedKey.fromString(name);
                if (key == null) return null;
                Tag<Material> tag = Bukkit.getTag(Tag.REGISTRY_ITEMS, key, Material.class);
                if (tag == null) tag = Bukkit.getTag(Tag.REGISTRY_BLOCKS, key, Material.class);
                return tag == null ? null : tag.getValues();
            }

            public Collection<String> nexoIds() {
                return NexoItems.itemNames();
            }
        };
    }
}
