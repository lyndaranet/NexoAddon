package zone.vao.nexoAddon.utils.config;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.AreaPlantMechanic;
import zone.vao.nexoAddon.items.mechanics.BuilderWandMechanic;
import zone.vao.nexoAddon.items.mechanics.ItemSealMechanic;
import zone.vao.nexoAddon.items.mechanics.MeasureMechanic;
import zone.vao.nexoAddon.items.mechanics.RandomPlaceMechanic;

/**
 * Config-Loader der Welle-2-Werkzeuge (item_seal, builder_wand, random_place, area_plant, measure). Ungültige Werte
 * deaktivieren nur diese Mechanic an diesem Item; die Warnung nennt Item-ID und genauen Pfad.
 */
public final class ToolLoaders {
    private ToolLoaders() {}

    /** Rechtsklick-Mechanics, die sich keinen Klick teilen dürfen (Basis der Konfliktlisten der Welle-2-Werkzeuge). */
    static final List<String> RIGHT_CLICK_OWNERS = List.of("harvesting", "growth", "block_transform", "block_state",
        "temporary_blocks", "special_sponge", "infinite", "infinite_bucket", "infinite_fluid_bucket", "consumable",
        "inventory_transform", "container_sort", "mob_capture", "area_harvest");

    /** Lädt eine Mechanic fail-closed: Fehler der Prüfung oder des Parsers werden zur Warnung, nichts wird gesetzt. */
    static <T> void load(ConfigurationSection item, String key, Runnable ownership, Supplier<T> parse, Consumer<T> set) {
        if (!item.contains("Mechanics." + key)) return;
        try {
            ownership.run();
            set.accept(parse.get());
        } catch (RuntimeException error) {
            NexoAddon.getInstance().getLogger().warning("Invalid " + key + " for item '" + item.getName() + "' at Mechanics." + key
                + (String.valueOf(error.getMessage()).startsWith(":") ? "" : ".") + error.getMessage() + " - " + key + " not loaded");
        }
    }

    /** Wirft, wenn eine der {@code others} am Item steht. */
    static void rejectWith(ConfigurationSection item, String key, List<String> others) {
        for (String other : others) {
            if (item.contains("Mechanics." + other)) throw new IllegalArgumentException(
                ": cannot be combined with Mechanics." + other + " on the same item; remove one of them");
        }
    }

    public static void loadBonusLootMechanic(final ConfigurationSection item, final Mechanics mechanic) {
        if (!item.contains("Mechanics.bonus_loot")) return;
        try {
            mechanic.setBonusLootMechanic(zone.vao.nexoAddon.items.mechanics.BonusLootMechanic.fromSection(
                item.getConfigurationSection("Mechanics.bonus_loot"),
                key -> {
                    final var tag = org.bukkit.Bukkit.getTag(org.bukkit.Tag.REGISTRY_BLOCKS, key, org.bukkit.Material.class);
                    return tag == null ? null : tag.getValues();
                },
                org.bukkit.Material::isBlock,
                zone.vao.nexoAddon.items.mechanics.InventoryTransformMechanic.ItemRef::parse));
        } catch (final IllegalArgumentException error) {
            final String reason = String.valueOf(error.getMessage());
            NexoAddon.getInstance().getLogger().warning("Invalid bonus_loot for item '" + mechanic.getId()
                + "' at Mechanics.bonus_loot" + (reason.startsWith(".") ? reason : ": " + reason)
                + " - mechanic not loaded");
        }
    }

    public static void loadItemSealMechanic(ConfigurationSection item, Mechanics mechanic) {
        load(item, "item_seal", () -> {
            rejectWith(item, "item_seal", List.of("repair"));
        }, () -> ItemSealMechanic.fromSection(item.getConfigurationSection("Mechanics.item_seal")), mechanic::setItemSealMechanic);
    }

    /** Gemeinsame Rechtsklick-Konflikte der Block-Werkzeuge (builder_wand, random_place; area_plant hat eine Ausnahme). */
    static final List<String> PLACER_TOOLS = List.of("builder_wand", "random_place", "area_plant", "measure");

    private static void rejectRightClickOwners(ConfigurationSection item, String self) {
        List<String> others = new java.util.ArrayList<>(RIGHT_CLICK_OWNERS);
        others.addAll(PLACER_TOOLS.stream().filter(tool -> !tool.equals(self)).toList());
        rejectWith(item, self, others);
    }

    public static void loadBuilderWandMechanic(ConfigurationSection item, Mechanics mechanic) {
        load(item, "builder_wand", () -> rejectRightClickOwners(item, "builder_wand"),
            () -> BuilderWandMechanic.fromSection(item.getConfigurationSection("Mechanics.builder_wand")), mechanic::setBuilderWandMechanic);
    }

    public static void loadRandomPlaceMechanic(ConfigurationSection item, Mechanics mechanic) {
        load(item, "random_place", () -> rejectRightClickOwners(item, "random_place"),
            () -> RandomPlaceMechanic.fromSection(item.getConfigurationSection("Mechanics.random_place")), mechanic::setRandomPlaceMechanic);
    }

    /** area_plant darf als einziges Werkzeug mit area_harvest (und auto_replant) am selben Item stehen. */
    public static void loadAreaPlantMechanic(ConfigurationSection item, Mechanics mechanic) {
        load(item, "area_plant", () -> {
            List<String> others = new java.util.ArrayList<>(RIGHT_CLICK_OWNERS);
            others.remove("area_harvest");
            others.addAll(List.of("builder_wand", "random_place", "measure"));
            rejectWith(item, "area_plant", others);
        }, () -> AreaPlantMechanic.fromSection(item.getConfigurationSection("Mechanics.area_plant")), mechanic::setAreaPlantMechanic);
    }

    /** measure ist ein reines Anzeige-Werkzeug; Klick-Konflikte entstehen mit allen Rechtsklick-/Linksklick-Mechanics. */
    public static void loadMeasureMechanic(ConfigurationSection item, Mechanics mechanic) {
        load(item, "measure", () -> {
            List<String> others = new java.util.ArrayList<>(RIGHT_CLICK_OWNERS);
            others.addAll(List.of("builder_wand", "random_place", "area_plant"));
            rejectWith(item, "measure", others);
        }, () -> MeasureMechanic.fromSection(item.getConfigurationSection("Mechanics.measure")), mechanic::setMeasureMechanic);
    }
}
