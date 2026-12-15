package zone.vao.nexoAddon.items.storage;

import java.util.Locale;
import java.util.function.Function;
import org.bukkit.configuration.ConfigurationSection;
import org.jspecify.annotations.Nullable;
import zone.vao.nexoAddon.items.mechanics.DropFilter;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;

/**
 * Konfiguration von {@code Mechanics.item_storage}: ein nicht stapelbares Item mit eigenem Inventar.
 *
 * @param slots  Größe des Inventars, ein Vielfaches von 9 zwischen 9 und 54 (Chest-Inventare kennen nur ganze Zeilen)
 * @param title  MiniMessage-Titel der Ansicht
 * @param filter optionaler Filter wie {@code drop_filter}; {@code null} lässt alles zu (außer Speicher-Items)
 */
public record ItemStorageMechanic(int slots, String title, Trigger openTrigger, @Nullable DropFilter filter,
                                  @Nullable String permission, MechanicLimits limits) {

    public static final int DEFAULT_SLOTS = 27;
    public static final int MAX_SLOTS = 54;

    public enum Trigger { RIGHT_CLICK, SHIFT_RIGHT_CLICK }

    /**
     * Liest und prüft den Abschnitt.
     *
     * @param filterParser liest den Abschnitt {@code filter} (in Produktion {@code ConfigParsers.parseDropFilter})
     * @throws IllegalArgumentException mit Pfad-Hinweis und erwartetem Wert; die Mechanic lädt dann nicht
     */
    public static ItemStorageMechanic fromSection(final ConfigurationSection section,
                                                  final Function<ConfigurationSection, @Nullable DropFilter> filterParser) {
        final Object rawSlots = section.get("slots");
        int slots = DEFAULT_SLOTS;
        if (rawSlots != null) {
            if (!(rawSlots instanceof Integer value) || value < 9 || value > MAX_SLOTS || value % 9 != 0) {
                throw new IllegalArgumentException("slots: expected a multiple of 9 between 9 and " + MAX_SLOTS
                    + ", got '" + rawSlots + "'");
            }
            slots = value;
        }
        final Object rawTrigger = section.get("open_trigger");
        final Trigger trigger;
        try {
            trigger = rawTrigger == null ? Trigger.RIGHT_CLICK
                : Trigger.valueOf(rawTrigger.toString().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("open_trigger: invalid value '" + rawTrigger
                + "' (expected right_click or shift_right_click)");
        }
        final MechanicLimits limits = MechanicLimits.fromSection(section);
        // A used-up item that is destroyed or consumed would take the stored items with it.
        if (limits.hasUses() && limits.uses().onEmpty() != MechanicLimits.OnEmpty.KEEP) {
            throw new IllegalArgumentException("uses.on_empty: must be 'keep' (destroying the item would delete its contents)");
        }
        final String permission = section.getString("permission");
        return new ItemStorageMechanic(slots, section.getString("title", "<dark_gray>Speicher"), trigger,
            section.contains("filter") ? filterParser.apply(section) : null,
            permission == null || permission.isBlank() ? null : permission, limits);
    }
}
