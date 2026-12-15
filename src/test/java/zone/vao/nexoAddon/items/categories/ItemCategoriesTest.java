package zone.vao.nexoAddon.items.categories;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** Serverless: tags, Material registry and Nexo ids come from a fake resolver. */
class ItemCategoriesTest {
    private static final Set<Material> ALL = Set.of(Material.OAK_LOG, Material.BIRCH_LOG, Material.OAK_PLANKS,
        Material.STONE, Material.DIAMOND_PICKAXE, Material.IRON_PICKAXE, Material.DIAMOND, Material.PAPER,
        Material.DIRT);

    private static final ItemCategories.Resolver RESOLVER = new ItemCategories.Resolver() {
        public @Nullable Material material(final String name) {
            for (final Material material : ALL) if (material.name().equalsIgnoreCase(name)) return material;
            return null;
        }
        public Collection<Material> materials() { return ALL; }
        public @Nullable Set<Material> tag(final String name) {
            return switch (name) {
                case "logs" -> Set.of(Material.OAK_LOG, Material.BIRCH_LOG);
                case "wood_things" -> Set.of(Material.OAK_LOG, Material.OAK_PLANKS, Material.DIAMOND_PICKAXE);
                default -> null;
            };
        }
        public Collection<String> nexoIds() { return List.of("ruby_sword", "ruby_pickaxe", "ruby", "Ruby_Case"); }
    };

    private final List<String> warnings = new ArrayList<>();

    private ItemCategories load(final String yaml) throws Exception {
        final YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(yaml);
        return ItemCategories.fromSection(config.getConfigurationSection("categories"), RESOLVER, warnings::add);
    }

    private static String id(final ItemCategories categories, final Material material, final String nexoId) {
        return categories.category(material, nexoId).id();
    }

    @Test
    void resolvesExactPatternAndTagEntriesAndFallsBackToOther() throws Exception {
        final var categories = load("""
            categories:
              wood:
                entries: ["tag:logs", OAK_PLANKS]
              tools:
                entries: ["*_PICKAXE", "minecraft:diamond"]
            """);
        assertEquals("wood", id(categories, Material.BIRCH_LOG, null));
        assertEquals("wood", id(categories, Material.OAK_PLANKS, null));
        assertEquals("tools", id(categories, Material.IRON_PICKAXE, null));
        assertEquals("tools", id(categories, Material.DIAMOND, null));
        assertEquals("other", id(categories, Material.DIRT, null));
        assertTrue(warnings.isEmpty(), warnings::toString);
    }

    @Test
    void categoriesAreOrderedByOrderThenFilePositionAndOtherIsLast() throws Exception {
        final var categories = load("""
            categories:
              late:
                order: 50
                entries: [STONE]
              early:
                order: 5
                entries: [DIRT]
              middle:
                entries: [PAPER]
            """);
        assertEquals(List.of("early", "middle", "late", "other"), categories.all().stream().map(c -> c.id()).toList());
        assertTrue(categories.rank(Material.DIRT, null) < categories.rank(Material.PAPER, null));
        assertEquals(categories.all().size() - 1, categories.rank(Material.OAK_LOG, null));
    }

    @Test
    void exactBeatsPatternBeatsTagRegardlessOfCategoryOrder() throws Exception {
        final var categories = load("""
            categories:
              by_tag:
                order: 1
                entries: ["tag:wood_things"]
              by_pattern:
                order: 2
                entries: ["*_PICKAXE"]
              by_exact:
                order: 3
                entries: [DIAMOND_PICKAXE]
            """);
        assertEquals("by_exact", id(categories, Material.DIAMOND_PICKAXE, null));
        assertEquals("by_pattern", id(categories, Material.IRON_PICKAXE, null));
        assertEquals("by_tag", id(categories, Material.OAK_LOG, null));
    }

    @Test
    void nexoItemsMapOnlyByIdNeverByCarrierMaterial() throws Exception {
        final var categories = load("""
            categories:
              gems:
                entries: [PAPER, "nexo:ruby", "nexo:ruby_*"]
            """);
        assertEquals("gems", id(categories, Material.PAPER, null));
        assertEquals("gems", id(categories, Material.PAPER, "ruby"));
        assertEquals("gems", id(categories, Material.PAPER, "ruby_sword"));
        assertEquals("other", id(categories, Material.PAPER, "other_paper_item"));
        assertEquals("other", id(categories, Material.PAPER, "ruby_case"), "Nexo ids are case-sensitive");
    }

    @Test
    void invalidEntryDropsOnlyThatCategoryAndNamesThePath() throws Exception {
        final var categories = load("""
            categories:
              broken:
                entries: [STONE, NOT_A_MATERIAL]
              fine:
                entries: [DIRT]
              unknown_tag:
                entries: ["tag:nope"]
              unknown_nexo:
                entries: ["nexo:missing"]
              empty_pattern:
                entries: ["*_NOTHING"]
              no_entries: {}
            """);
        assertEquals("other", id(categories, Material.STONE, null), "fail-closed: broken category not loaded");
        assertEquals("fine", id(categories, Material.DIRT, null));
        assertEquals(5, warnings.size(), warnings::toString);
        assertTrue(warnings.get(0).contains("categories.broken") && warnings.get(0).contains("entries[1]"),
            warnings.get(0));
    }

    @Test
    void otherMayBeMovedButNotFilled() throws Exception {
        final var categories = load("""
            categories:
              first:
                entries: [STONE]
              other:
                name: Rest
                order: 15
              last:
                order: 99
                entries: [DIRT]
            """);
        assertEquals(List.of("first", "other", "last"), categories.all().stream().map(c -> c.id()).toList());
        assertEquals("Rest", categories.category(Material.PAPER, null).name());
        load("categories:\n  other:\n    entries: [STONE]\n");
        assertEquals(1, warnings.size());
    }

    @Test
    void missingSectionYieldsAnAllOtherRegister() {
        assertEquals("other", ItemCategories.fromSection(null, RESOLVER, warnings::add).category(Material.STONE, null).id());
        assertEquals("other", ItemCategories.EMPTY.category(Material.STONE, "x").id());
    }
}
