package zone.vao.nexoAddon.items.biomes;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jspecify.annotations.Nullable;
import zone.vao.nexoAddon.utils.LocatorMessages;
import zone.vao.nexoAddon.utils.Messages;

/**
 * Das Biom-Menü: {@code PICKER} zur Auswahl des gesuchten Bioms, {@code RESULTS} als schreibgeschützte Liste des Scans.
 * Der Holder ist die einzige Erkennung, nie der Titel. Jeder Klick in einem solchen Menü wird vom Listener gesperrt.
 */
final class BiomeGui implements InventoryHolder {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    enum Kind { PICKER, RESULTS }

    /** Ein Eintrag; {@code hit} gibt es nur in der Ergebnisliste. */
    record Entry(String biome, BiomeScan.@Nullable Hit hit) {}

    private final Kind kind;
    private final List<Entry> entries;
    private final Inventory inventory;
    private int page;

    BiomeGui(final Player player, final Kind kind, final List<Entry> entries) {
        this.kind = kind;
        this.entries = List.copyOf(entries);
        this.inventory = Bukkit.createInventory(this, 54, title(player, kind));
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    Kind kind() {
        return kind;
    }

    List<Entry> entries() {
        return entries;
    }

    /** @return der angeklickte Eintrag, oder {@code null} bei Blättern und leeren Slots */
    @Nullable Entry click(final Player player, final int slot) {
        if (slot == BiomePaging.PREVIOUS_SLOT || slot == BiomePaging.NEXT_SLOT) {
            final int target = BiomePaging.clamp(page + (slot == BiomePaging.NEXT_SLOT ? 1 : -1), entries.size());
            if (target != page) {
                page = target;
                render(player);
            }
            return null;
        }
        final int index = BiomePaging.entryAt(slot, page, entries.size());
        return index < 0 ? null : entries.get(index);
    }

    void render(final Player player) {
        inventory.clear();
        for (int slot = 0; slot < BiomePaging.PAGE_SIZE; slot++) {
            final int index = BiomePaging.entryAt(slot, page, entries.size());
            if (index >= 0) inventory.setItem(slot, icon(player, entries.get(index)));
        }
        final int pages = BiomePaging.pages(entries.size());
        if (page > 0) inventory.setItem(BiomePaging.PREVIOUS_SLOT, plain(player, Material.ARROW, "biome_locator.gui_previous"));
        if (page < pages - 1) inventory.setItem(BiomePaging.NEXT_SLOT, plain(player, Material.ARROW, "biome_locator.gui_next"));
        inventory.setItem(BiomePaging.INFO_SLOT, plain(player, Material.PAPER, "biome_locator.gui_page", page + 1, pages));
    }

    private ItemStack icon(final Player player, final Entry entry) {
        final ItemStack stack = new ItemStack(BiomeIcons.of(entry.biome()));
        final ItemMeta meta = stack.getItemMeta();
        meta.displayName(component("<white>" + name(player, entry.biome())));
        final List<Component> lore = new ArrayList<>();
        final BiomeScan.Hit hit = entry.hit();
        if (hit != null) {
            final Object[] args = {Math.round(hit.distance()), Messages.text(player, "block_locator.direction."
                + LocatorMessages.directionKey(hit.x() - player.getLocation().getX(), hit.z() - player.getLocation().getZ())),
                hit.x() + " " + hit.z()};
            lore.add(component(text(player, "biome_locator.gui_distance", args)));
            lore.add(component(text(player, "biome_locator.gui_direction", args)));
            lore.add(component(text(player, "biome_locator.gui_coordinates", args)));
        }
        lore.add(component(text(player, kind == Kind.PICKER ? "biome_locator.gui_hint_search"
            : "biome_locator.gui_hint_result")));
        meta.lore(lore);
        stack.setItemMeta(meta);
        return stack;
    }

    private static ItemStack plain(final Player player, final Material material, final String key, final Object... args) {
        final ItemStack stack = new ItemStack(material);
        final ItemMeta meta = stack.getItemMeta();
        meta.displayName(component(text(player, key, args)));
        stack.setItemMeta(meta);
        return stack;
    }

    private static Component title(final Player player, final Kind kind) {
        return MINI.deserialize(text(player, kind == Kind.PICKER ? "biome_locator.gui_picker_title"
            : "biome_locator.gui_results_title"));
    }

    private static Component component(final String mini) {
        return MINI.deserialize(mini).decoration(TextDecoration.ITALIC, false);
    }

    private static String text(final Player player, final String key, final Object... args) {
        String text = Messages.text(player, key, args);
        if (text == null) text = key;
        for (int i = 0; i < args.length; i++) text = text.replace("{" + i + "}", String.valueOf(args[i]));
        return text;
    }

    /** Anzeigename aus der Language-DB ({@code biome.<pfad>}); Datapack-Biome ohne Eintrag zeigen den Registry-Key. */
    static String name(final Player player, final String biomeKey) {
        if (biomeKey.startsWith("minecraft:")) {
            final String translated = Messages.text(player, "biome." + biomeKey.substring(10).toLowerCase(Locale.ROOT));
            if (translated != null) return translated;
        }
        return biomeKey;
    }
}
