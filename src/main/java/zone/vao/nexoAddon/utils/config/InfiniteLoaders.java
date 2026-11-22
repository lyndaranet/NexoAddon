package zone.vao.nexoAddon.utils.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.ConsumableMechanic;
import zone.vao.nexoAddon.items.mechanics.InfiniteMechanic;
import zone.vao.nexoAddon.items.mechanics.InfiniteMechanic.Application;

import java.util.function.Consumer;

/** Config-Loader der Infinite-Mechanic: {@code infinite} plus die kompatiblen Alt-Schlüssel. */
public final class InfiniteLoaders {
    private InfiniteLoaders() {}

    /** Nach {@code consumable} aufrufen, damit der Konflikt mit dessen {@code consume_item} erkannt wird. */
    public static void loadInfiniteMechanic(ConfigurationSection item, Mechanics mechanic) {
        load(item, mechanic, message -> NexoAddon.getInstance().getLogger().warning(message));
    }

    static void load(ConfigurationSection item, Mechanics mechanic, Consumer<String> warn) {
        String id = mechanic.getId();
        String material = item.getString("material");
        InfiniteMechanic loaded = null;
        String source = null;
        for (String[] key : new String[][]{{"infinite", ""}, {"infinite_bucket", "BUCKET"}, {"infinite_food", "CONSUMABLE"}}) {
            ConfigurationSection section = item.getConfigurationSection("Mechanics." + key[0]);
            boolean present = section != null || item.contains("Mechanics." + key[0]);
            if (!present) continue;
            if (source != null) {
                warn.accept("Item '" + id + "' has both '" + source + "' and '" + key[0]
                    + "' - only '" + source + "' is used (one Infinite mechanic per item)");
                continue;
            }
            source = key[0];
            Application forced = key[1].isEmpty() ? null : Application.valueOf(key[1]);
            if (section == null && item.get("Mechanics." + key[0]) != null) {
                warn.accept("Item '" + id + "': Mechanics." + key[0] + " must be a section");
                continue;
            }
            if (section == null) section = new MemoryConfiguration(); // leerer Abschnitt = alle Defaults
            if (forced != null) {
                warn.accept("Item '" + id + "': Mechanics." + key[0] + " is a legacy key - use Mechanics.infinite "
                    + "(see docs/mechanics/infinite.md)");
            }
            loaded = InfiniteMechanic.parse(id, section, material, forced, warn);
        }
        if (loaded == null) return;
        Object duration = item.get("Components.consumable.consume_duration", item.get("Components.consumable.consume_seconds"));
        if (loaded.application() == Application.CONSUMABLE && duration != null
            && duration.toString().trim().matches("0+(?:\\.0+)?(?:ms|s|sec|seconds)?")) {
            warn.accept("Item '" + id + "': instant Components.consumable skips PlayerItemConsumeEvent; infinite not loaded");
            return;
        }
        ConsumableMechanic consumable = mechanic.getConsumableMechanic();
        if (consumable != null && !ConsumableMechanic.TRIGGER_EAT.equals(consumable.trigger())) {
            warn.accept("Item '" + id + "': instant right-click consumable has no native consumption contract; "
                + "infinite not loaded (use Components.consumable and trigger: eat)");
            return;
        }
        if (loaded.application() == Application.BONE_MEAL
            && (item.contains("Components.fertilizer") || item.contains("Mechanics.growth"))) {
            warn.accept("Item '" + id + "': custom fertilizer/growth conflicts with vanilla infinite bone meal; not loaded");
            return;
        }
        if (mechanic.getInfiniteFluidBucket() != null) warn.accept("Item '" + id
            + "': infinite_fluid_bucket is bypassed; only Mechanics.infinite handles this item");
        mechanic.setInfiniteMechanic(loaded);
    }
}
