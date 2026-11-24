package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.utils.config.ConfigParsers;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Die einzige Infinite-Mechanic ({@code Mechanics.infinite}): Ein unterstütztes Item führt seine normale Funktion
 * beliebig oft aus, ohne Menge oder Identität zu verlieren. Die Mechanic selbst ist reine Konfiguration; die
 * Verbrauchspfade (Adapter) sind {@link InfiniteUseListener}, {@link InfiniteBucketListener} und
 * {@link InfiniteDeferredListener}, die gemeinsame Basis (Gate, Abrechnung, Cooldown) ist {@link InfiniteSupport}.
 *
 * @param application     der Verbrauchspfad dieses Items
 * @param cooldownSeconds Cooldown pro Spieler und Nexo-ID (0 = keiner)
 * @param limits          {@code uses}, {@code worlds}, {@code requires}
 */
public record InfiniteMechanic(Application application, int cooldownSeconds, MechanicLimits limits) {

    public enum Application {
        /** Elytra-Boost und normales Starten (Rechtsklick auf Block); Armbrust wird ausdrücklich verhindert. */
        ROCKET,
        /** Wasser-, Lava- und Pulverschneeeimer (Platzieren und Kessel); keine Entity-Eimer. */
        BUCKET,
        /** Vanilla-Einzelanwendung auf einen Block. */
        BONE_MEAL,
        /** Nahrung, Getränke, Nexo-Consumables (alles, was {@code PlayerItemConsumeEvent} auslöst). */
        CONSUMABLE,
        /** Schneebälle, Eier, Enderperlen, Wurf-/Verweiltränke, auf Freigabe XP-Fläschchen. */
        THROWN,
        /** TNT-Block platzieren; Herkunft des Blocks wird über Chunk-Neustarts erhalten (kein Rückgewinn als Item). */
        PLACEABLE
    }

    public static final Set<Material> BUCKETS =
        EnumSet.of(Material.WATER_BUCKET, Material.LAVA_BUCKET, Material.POWDER_SNOW_BUCKET);
    public static final Set<Material> THROWABLES = EnumSet.of(Material.SNOWBALL, Material.EGG, Material.ENDER_PEARL,
        Material.SPLASH_POTION, Material.LINGERING_POTION, Material.EXPERIENCE_BOTTLE);

    /** Reiner Enum-Vergleich (Material#isAir braucht einen laufenden Server). */
    public static boolean isAir(@Nullable Material material) {
        return material == null || material == Material.AIR || material == Material.CAVE_AIR
            || material == Material.VOID_AIR;
    }

    /** Verbrauchspfad, den das Material von sich aus nahelegt; {@code null}, wenn keiner eindeutig ist. */
    @Nullable
    public static Application derive(@Nullable Material material) {
        if (material == null) return null;
        if (material == Material.FIREWORK_ROCKET) return Application.ROCKET;
        if (material == Material.TNT) return Application.PLACEABLE;
        if (BUCKETS.contains(material)) return Application.BUCKET;
        if (material == Material.BONE_MEAL) return Application.BONE_MEAL;
        if (THROWABLES.contains(material)) return Application.THROWN;
        if (material == Material.POTION || material == Material.MILK_BUCKET || material == Material.HONEY_BOTTLE
            || FOODS.contains(material)) return Application.CONSUMABLE;
        return null;
    }

    // Pinned Vanilla foods. Material#isEdible initializes Paper's registry even in config-only tests.
    private static final Set<Material> FOODS = EnumSet.of(Material.APPLE, Material.GOLDEN_APPLE,
        Material.ENCHANTED_GOLDEN_APPLE, Material.BREAD, Material.BEEF, Material.COOKED_BEEF,
        Material.PORKCHOP, Material.COOKED_PORKCHOP, Material.CHICKEN, Material.COOKED_CHICKEN,
        Material.MUTTON, Material.COOKED_MUTTON, Material.RABBIT, Material.COOKED_RABBIT,
        Material.COD, Material.COOKED_COD, Material.SALMON, Material.COOKED_SALMON, Material.TROPICAL_FISH,
        Material.PUFFERFISH, Material.CARROT, Material.GOLDEN_CARROT, Material.POTATO, Material.BAKED_POTATO,
        Material.POISONOUS_POTATO, Material.BEETROOT, Material.BEETROOT_SOUP, Material.MUSHROOM_STEW,
        Material.RABBIT_STEW, Material.SUSPICIOUS_STEW, Material.MELON_SLICE, Material.SWEET_BERRIES,
        Material.GLOW_BERRIES, Material.DRIED_KELP, Material.COOKIE, Material.PUMPKIN_PIE,
        Material.ROTTEN_FLESH, Material.SPIDER_EYE, Material.CHORUS_FRUIT);

    /** Ob das Material zu dem Verbrauchspfad passt. Eigene Consumables dürfen auf jedem Material liegen. */
    public static boolean accepts(Application application, @Nullable Material material) {
        return switch (application) {
            case CONSUMABLE -> true;
            case ROCKET -> material == Material.FIREWORK_ROCKET;
            case BUCKET -> material != null && BUCKETS.contains(material);
            case BONE_MEAL -> material == Material.BONE_MEAL;
            case THROWN -> material != null && THROWABLES.contains(material);
            case PLACEABLE -> material == Material.TNT;
        };
    }

    /**
     * Liest einen {@code infinite}-Abschnitt. Fail-closed: Jeder Fehler ergibt eine Warnung und {@code null}, damit
     * ein Tippfehler kein falsch verbrauchendes oder unbegrenzt nutzbares Item freischaltet.
     *
     * @param forced erzwungener Pfad der Legacy-Schlüssel ({@code infinite_food} ist immer CONSUMABLE)
     */
    @Nullable
    public static InfiniteMechanic parse(String itemId, ConfigurationSection section, @Nullable String materialName,
                                         @Nullable Application forced, Consumer<String> warn) {
        String prefix = "infinite for '" + itemId + "': ";
        String invalid = validationError(section);
        if (invalid != null) { warn.accept(prefix + invalid); return null; }
        if (!section.getBoolean("enabled", true)) return null;
        Material material = materialName == null ? null : Material.matchMaterial(materialName);

        Application application = forced;
        String explicit = section.getString("application");
        if (explicit != null && !explicit.isBlank()) {
            try {
                application = Application.valueOf(explicit.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException error) {
                warn.accept(prefix + "unknown application '" + explicit + "' (rocket|bucket|bone_meal|consumable|thrown|placeable)");
                return null;
            }
            if (forced != null && forced != application) {
                warn.accept(prefix + "application '" + explicit + "' contradicts the legacy key - not loaded");
                return null;
            }
        } else if (application == null) {
            application = derive(material);
            if (application == null) {
                warn.accept(prefix + "material '" + materialName + "' has no unambiguous application - "
                    + "set application: consumable for custom consumables");
                return null;
            }
        }
        if (!accepts(application, material)) {
            warn.accept(prefix + "material '" + materialName + "' does not fit application " + application);
            return null;
        }
        if (material == Material.EXPERIENCE_BOTTLE && !section.getBoolean("allow_xp_bottle", false)) {
            warn.accept(prefix + "EXPERIENCE_BOTTLE needs allow_xp_bottle: true");
            return null;
        }
        if (section.contains("cooldown") && !(section.get("cooldown") instanceof Number)
            && !(section.get("cooldown") instanceof String)) {
            warn.accept(prefix + "cooldown must be a number of seconds or a duration like 5s");
            return null;
        }
        return new InfiniteMechanic(application, ConfigParsers.parseCooldownSeconds(section, "cooldown", 0),
            MechanicLimits.fromSection(withLegacyUses(section)));
    }

    private static String validationError(ConfigurationSection s) {
        if (s.contains("enabled") && !(s.get("enabled") instanceof Boolean)) return "enabled must be boolean";
        Object uses = s.get("uses");
        if (uses instanceof Number n) {
            if (n.doubleValue() != n.intValue() || n.intValue() != -1 && n.intValue() <= 0)
                return "uses must be -1 or a positive integer";
        } else if (uses != null) {
            ConfigurationSection u = s.getConfigurationSection("uses");
            if (u == null || !(u.get("max") instanceof Number n) || n.doubleValue() != n.intValue() || n.intValue() <= 0)
                return "uses.max must be a positive integer";
            String empty = u.getString("on_empty", "destroy");
            if (!Set.of("destroy", "keep", "consume").contains(empty.toLowerCase(Locale.ROOT)))
                return "uses.on_empty must be destroy, keep or consume";
        }
        for (String path : new String[]{"worlds.allow", "worlds.deny"}) {
            Object value = s.get(path);
            if (value != null && (!(value instanceof java.util.List<?> list)
                || list.stream().anyMatch(v -> !(v instanceof String)))) return path + " must be a list of world names";
        }
        for (String path : new String[]{"worlds", "requires"}) {
            if (s.contains(path) && !s.isConfigurationSection(path)) return path + " must be a section";
        }
        Object cooldown = s.get("cooldown");
        if (cooldown instanceof Number n) {
            if (!Double.isFinite(n.doubleValue()) || n.doubleValue() < 0 || n.doubleValue() > Integer.MAX_VALUE)
                return "cooldown must be a finite nonnegative duration";
        } else if (cooldown != null && !cooldown.toString().trim().toLowerCase(Locale.ROOT).replace(" ", "")
            .matches("[0-9]+(?:\\.[0-9]+)?(?:ms|milli|millis|millisecond|milliseconds|s|sec|secs|second|seconds|m|min|mins|minute|minutes|h|hr|hrs|hour|hours|d|day|days)?"))
            return "invalid cooldown duration";
        return null;
    }

    /** Die alten Schlüssel kannten {@code uses: <Zahl>} (-1 = unbegrenzt); das bleibt als Kurzform gültig. */
    private static ConfigurationSection withLegacyUses(ConfigurationSection section) {
        if (!(section.get("uses") instanceof Number number)) return section;
        MemoryConfiguration copy = new MemoryConfiguration();
        for (String key : section.getKeys(false)) copy.set(key, section.get(key));
        copy.set("uses", null);
        if (number.intValue() > 0) {
            copy.set("uses.max", number.intValue());
            copy.set("uses.on_empty", "destroy");
            copy.set("uses.lore", "<gray>Verwendungen: <white>{uses}");
        }
        return copy;
    }
}
