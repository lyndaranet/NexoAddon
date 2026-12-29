package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.nexomc.nexo.api.NexoBlocks;
import com.plotsquared.core.plot.Plot;
import com.plotsquared.core.plot.PlotArea;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.ItemConfigUtil;
import zone.vao.nexoAddon.utils.config.BlockLoaders;
import zone.vao.nexoAddon.utils.config.CombatLoaders;
import zone.vao.nexoAddon.utils.config.InfiniteLoaders;
import zone.vao.nexoAddon.utils.config.InventoryLoaders;
import zone.vao.nexoAddon.utils.config.ServerSettings;

/** Optionaler Integrationstest gegen die echten Itemdateien, ohne einen Minecraft-Server zu starten. */
class ItemWorldBindingsAuditTest {
    private static final Set<String> CITYBUILD = Set.of("citybuild", "citybuild-dev");
    private static final Set<String> FARMING = Set.of("farming", "farming-dev", "customfarmwelt-dev");
    private static final Set<String> BINDING_KEYS = Set.of("world", "worlds", "server", "servers",
        "allowed_worlds", "disabled_worlds", "plot_only", "wilderness_only");
    private static final Set<String> VANILLA_BLOCKS = Set.of("DIAMOND_ORE", "DEEPSLATE_DIAMOND_ORE", "EMERALD_ORE",
        "DEEPSLATE_EMERALD_ORE", "GOLD_ORE", "DEEPSLATE_GOLD_ORE", "ICE", "PACKED_ICE", "BLUE_ICE",
        "SNOW_BLOCK", "SNOW", "POWDER_SNOW", "WATER", "AIR");

    private YamlConfiguration resource(final String name) throws Exception {
        try (final var reader = new InputStreamReader(getClass().getResourceAsStream(name), StandardCharsets.UTF_8)) {
            final var config = new YamlConfiguration();
            config.load(reader);
            return config;
        }
    }

    private ConfigurationSection manifest() throws Exception {
        return resource("/item-world-bindings.yml").getConfigurationSection("items");
    }

    private Path itemsRoot() {
        final Path root = Path.of(System.getProperty("nexo.items.root", "../!nexo_files/items"));
        assumeTrue(Files.isDirectory(root), "Nexo-Checkout fehlt; mit -Dnexo.items.root=<items> aktivieren");
        return root;
    }

    @Test void everyConfiguredBindingHasAnExplicitlyReviewedPolicy() throws Exception {
        final Path root = itemsRoot();
        final ConfigurationSection manifest = manifest();
        final Set<String> actual = new HashSet<>();
        try (final var files = Files.walk(root)) {
            for (final Path file : files.filter(Files::isRegularFile)
                .filter(path -> path.toString().endsWith(".yml") || path.toString().endsWith(".yaml")).toList()) {
                final var yaml = new YamlConfiguration();
                yaml.load(file.toFile());
                for (final String id : yaml.getKeys(false)) {
                    final var mechanics = yaml.getConfigurationSection(id + ".Mechanics");
                    if (mechanics == null) continue;
                    for (final String name : mechanics.getKeys(false)) {
                        final var mechanic = mechanics.getConfigurationSection(name);
                        if (mechanic == null) continue;
                        if (mechanic.getKeys(true).stream().noneMatch(path ->
                            BINDING_KEYS.contains(path.substring(path.lastIndexOf('.') + 1)))
                            && !Set.of("spawnerbreak", "bedrockbreak").contains(name)) continue;
                        final String source = root.relativize(file).toString().replace('\\', '/') + ":" + id + ":" + name;
                        assertTrue(actual.add(source), "Doppelte Bindung: " + source);
                        assertNotNull(manifest.getConfigurationSection(id), "Ungeprüfte Bindung: " + source);
                        assertEquals(manifest.getString(id + ".file") + ":" + id + ":"
                            + manifest.getString(id + ".mechanic"), source);
                        WorldFilter.fromSection(mechanic); // Strikte Typ-/Schlüsselprüfung.
                    }
                }
            }
        }
        assertEquals(manifest.getKeys(false).size(), actual.size(), "Fehlende oder zusätzliche Bindungen");
    }

    @Test void actualLoadersMatchTheServerWorldAndPlotAccessMatrix() throws Exception {
        final Path root = itemsRoot();
        final var registry = IncomingDamageListenerTest.EFFECT;
        doAnswer(call -> mock(Sound.class)).when(Registry.SOUNDS).getOrThrow(any(net.kyori.adventure.key.Key.class));
        // InventoryType (portable_inventory) liest beim Laden die Menü-Registry.
        doAnswer(call -> mock(org.bukkit.inventory.MenuType.Typed.class))
            .when(Registry.MENU).getOrThrow(any(net.kyori.adventure.key.Key.class));
        doAnswer(call -> effect(call.<NamespacedKey>getArgument(0).getKey()))
            .when(Registry.EFFECT).get(any(NamespacedKey.class));
        final Sound sound = mock(Sound.class);
        when(Registry.SOUNDS.get(any(NamespacedKey.class))).thenReturn(sound);
        final org.bukkit.UnsafeValues unsafe = mock(org.bukkit.UnsafeValues.class);
        when(unsafe.get(eq(io.papermc.paper.registry.RegistryKey.SOUND_EVENT), any(NamespacedKey.class))).thenReturn(sound);
        final NexoAddon addon = mock(NexoAddon.class);
        when(addon.getName()).thenReturn("NexoAddon");
        when(addon.namespace()).thenReturn("nexoaddon");
        when(addon.getGlobalConfig()).thenReturn(resource("/config.yml"));
        when(addon.getLogger()).thenReturn(mock(java.util.logging.Logger.class));
        final Player player = mock(Player.class);
        final World world = mock(World.class);
        final UUID uuid = UUID.randomUUID();
        when(player.getWorld()).thenReturn(world);
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getLocation()).thenReturn(new Location(world, 4, 64, 0));
        final PluginManager plugins = mock(PluginManager.class);
        final Plugin plots = mock(Plugin.class);
        when(plots.isEnabled()).thenReturn(true);
        final PlotArea area = mock(PlotArea.class);
        final Plot plot = mock(Plot.class);
        final var location = mock(com.plotsquared.core.location.Location.class);
        final ConfigurationSection manifest = manifest();
        try (final var nexo = mockStatic(NexoAddon.class); final var bukkit = mockStatic(Bukkit.class);
             final var blocks = mockStatic(NexoBlocks.class);
             // Paper memoizes Material.isBlock() globally. Only its registry classification is supplied here;
             // the real loaders, records, limits parsing and world/plot decisions remain active.
             final var locator = mockStatic(BlockLocatorMechanic.class, call -> {
                 if (call.getMethod().getName().equals("fromSection") && call.getArguments().length == 2) {
                     return BlockLocatorMechanic.fromSection(call.getArgument(0), call.getArgument(1),
                         material -> VANILLA_BLOCKS.contains(material.name()));
                 }
                 return call.callRealMethod();
             });
             final var loaders = mockStatic(BlockLoaders.class, call -> {
                 if (call.getMethod().getName().equals("parseBlockTarget")) {
                     final Object raw = call.getArgument(0);
                     final Material material = raw == null ? null : Material.matchMaterial(raw.toString());
                     return material != null && VANILLA_BLOCKS.contains(material.name())
                         ? new BlockTransformMechanic.Target(material, null) : null;
                 }
                 return call.callRealMethod();
             });
             final var positions = mockStatic(com.plotsquared.core.location.Location.class)) {
            nexo.when(NexoAddon::getInstance).thenReturn(addon);
            bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
            bukkit.when(Bukkit::getUnsafe).thenReturn(unsafe);
            final Tag<Material> tag = new Tag<>() {
                @Override public boolean isTagged(final Material material) { return false; }
                @Override public Set<Material> getValues() { return Set.of(); }
                @Override public NamespacedKey getKey() { return NamespacedKey.minecraft("audit"); }
            };
            bukkit.when(() -> Bukkit.getTag(eq("blocks"), any(NamespacedKey.class), eq(Material.class))).thenReturn(tag);
            blocks.when(NexoBlocks::blockIDs).thenReturn(new String[0]);
            positions.when(() -> com.plotsquared.core.location.Location.at(anyString(), anyInt(), anyInt(), anyInt()))
                .thenReturn(location);
            for (final String id : manifest.getKeys(false)) {
                final var yaml = new YamlConfiguration();
                yaml.load(root.resolve(manifest.getString(id + ".file")).toFile());
                final Predicate<Player> allowed = load(yaml.getConfigurationSection(id), id,
                    manifest.getString(id + ".mechanic"));
                final String policy = manifest.getString(id + ".policy");
                // Mockito merkt sich jeden Aufruf; ohne Leeren wächst die Laufzeit quadratisch mit der Liste.
                clearInvocations(addon, player, world, plugins, plots, area, plot, location);
                nexo.clearInvocations();
                bukkit.clearInvocations();
                positions.clearInvocations();
                for (final String server : Set.of("citybuild", "citybuild-dev", "farming", "farming-dev",
                    "customfarmwelt-dev", "lobby", "rifts", "winter-quest")) {
                    when(addon.getServerSettings()).thenReturn(new ServerSettings(server));
                    when(plugins.getPlugin("PlotSquared")).thenReturn(CITYBUILD.contains(server) ? plots : null);
                    for (final String name : Set.of("world", "world_nether", "world_the_end", "customfarm", "hub", "plotworld", "Plots", "event")) {
                        when(world.getName()).thenReturn(name);
                        final boolean plotWorld = CITYBUILD.contains(server) && Set.of("plotworld", "Plots").contains(name);
                        when(location.getPlotArea()).thenReturn(plotWorld ? area : null);
                        for (final String access : Set.of("owner", "trusted", "visitor", "denied", "road", "unclaimed")) {
                            when(area.getPlot(location)).thenReturn(access.equals("road") ? null : plot);
                            when(plot.hasOwner()).thenReturn(!access.equals("unclaimed"));
                            when(plot.isOwner(uuid)).thenReturn(access.equals("owner"));
                            when(plot.isDenied(uuid)).thenReturn(access.equals("denied"));
                            when(plot.getTrusted()).thenReturn(new HashSet<>(access.equals("trusted") || access.equals("denied")
                                ? Set.of(uuid) : Set.of()));
                            final boolean expected = expected(policy, server, name, access, plotWorld);
                            assertEquals(expected, allowed.test(player), id + ":" + server + ":" + name + ":" + access);
                        }
                    }
                }
            }
        }
    }

    /** Die Loader prüfen die Effektkategorie; unbekannte Namen bleiben wie auf dem Server unauflösbar. */
    private static PotionEffectType effect(final String name) {
        final boolean harmful = Set.of("slowness", "weakness").contains(name);
        if (!harmful && !Set.of("regeneration", "absorption", "speed", "haste", "jump_boost").contains(name)) return null;
        final PotionEffectType type = mock(PotionEffectType.class);
        when(type.getEffectCategory()).thenReturn(
            harmful ? PotionEffectType.Category.HARMFUL : PotionEffectType.Category.BENEFICIAL);
        return type;
    }

    private boolean expected(final String policy, final String server, final String world,
                             final String access, final boolean plotWorld) {
        final boolean plotAllowed = plotWorld && (access.equals("owner") || access.equals("trusted"));
        final boolean farm = FARMING.contains(server) && Set.of("world", "world_nether", "world_the_end", "customfarm").contains(world);
        return switch (policy) {
            case "everywhere" -> true;
            case "farm_only" -> farm;
            case "outside_farm" -> !farm && (!CITYBUILD.contains(server) || plotAllowed);
            case "citybuild_plots" -> plotAllowed;
            case "citybuild_owner" -> plotWorld && access.equals("owner");
            case "deny_event_citybuild" -> !CITYBUILD.contains(server) && !world.equals("event");
            default -> throw new AssertionError("Unknown policy: " + policy);
        };
    }

    @Test void malformedPlotToolFiltersCannotBecomeUnrestrictedOrAbortOtherItems() throws Exception {
        final var registry = IncomingDamageListenerTest.EFFECT;
        doAnswer(call -> mock(Sound.class)).when(Registry.SOUNDS).getOrThrow(any(net.kyori.adventure.key.Key.class));
        final Sound sound = mock(Sound.class);
        when(Registry.SOUNDS.get(any(NamespacedKey.class))).thenReturn(sound);
        final NexoAddon addon = mock(NexoAddon.class);
        when(addon.getLogger()).thenReturn(mock(java.util.logging.Logger.class));
        final Player player = mock(Player.class);
        when(player.getWorld()).thenReturn(mock(World.class));
        try (final var nexo = mockStatic(NexoAddon.class)) {
            nexo.when(NexoAddon::getInstance).thenReturn(addon);
            for (final String key : Set.of("spawnerbreak", "bedrockbreak")) {
                for (final Object invalid : new Object[] {"citybuild", java.util.Map.of("allow", "citybuild"),
                    java.util.Map.of("allow_everywhere", "true"), java.util.Map.of("alow", java.util.List.of("citybuild"))}) {
                    final var yaml = new YamlConfiguration();
                    yaml.set("Mechanics." + key + ".hardness", 1);
                    yaml.set("Mechanics." + key + ".probability", 1);
                    yaml.set("Mechanics." + key + ".worlds", invalid);
                    assertEquals(false, load(yaml, "broken", key).test(player), key + ":" + invalid);
                }
            }
        }
    }

    private Predicate<Player> load(final ConfigurationSection item, final String id, final String key) throws Exception {
        final var mechanics = new Mechanics(id);
        switch (key) {
            case "magnet", "spawnerbreak", "bedrockbreak" -> {
                final String loader = switch (key) {
                    case "magnet" -> "loadMagnetMechanic";
                    case "spawnerbreak" -> "loadSpawnerBreak";
                    default -> "loadBedrockBreakMechanic";
                };
                final var method = ItemConfigUtil.class.getDeclaredMethod(loader, ConfigurationSection.class, Mechanics.class);
                method.setAccessible(true);
                method.invoke(null, item, mechanics);
                if (key.equals("magnet")) {
                    final var magnet = mechanics.getMagnet();
                    assertNotNull(magnet, id);
                    return player -> MagnetPlotAccess.mayUse(player, player.getLocation(), magnet.plotOnly(),
                        magnet.trustedPlots(), magnet.wildernessOnly(), magnet.worlds());
                }
                final WorldFilter worlds = key.equals("spawnerbreak")
                    ? mechanics.getSpawnerBreak().worlds() : mechanics.getBedrockBreak().worlds();
                return worlds::isAllowedFor;
            }
            case "block_transform" -> {
                BlockLoaders.loadBlockTransformMechanic(item, mechanics);
                assertNotNull(mechanics.getBlockTransformMechanic(), id);
                return mechanics.getBlockTransformMechanic().limits()::isAllowedFor;
            }
            case "growth" -> {
                BlockLoaders.loadGrowthMechanic(item, mechanics);
                assertNotNull(mechanics.getGrowthMechanic(), id);
                return mechanics.getGrowthMechanic().limits()::isAllowedFor;
            }
            case "biome_locator" -> {
                BlockLoaders.loadBiomeLocatorMechanic(item, mechanics);
                assertNotNull(mechanics.getBiomeLocatorMechanic(), id);
                return mechanics.getBiomeLocatorMechanic().limits()::isAllowedFor;
            }
            case "block_locator" -> {
                BlockLoaders.loadBlockLocatorMechanic(item, mechanics);
                assertNotNull(mechanics.getBlockLocatorMechanic(), id);
                return mechanics.getBlockLocatorMechanic().limits()::isAllowedFor;
            }
            case "infinite", "infinite_food" -> {
                InfiniteLoaders.loadInfiniteMechanic(item, mechanics);
                assertNotNull(mechanics.getInfiniteMechanic(), id);
                return mechanics.getInfiniteMechanic().limits()::isAllowedFor;
            }
            case "damage_guard" -> {
                CombatLoaders.loadDamageGuardMechanic(item, mechanics);
                assertNotNull(mechanics.getDamageGuardMechanic(), id);
                return mechanics.getDamageGuardMechanic().limits()::isAllowedFor;
            }
            case "mob_ward" -> {
                CombatLoaders.loadMobWardMechanic(item, mechanics);
                assertNotNull(mechanics.getMobWardMechanic(), id);
                return mechanics.getMobWardMechanic().limits()::isAllowedFor;
            }
            case "low_health_trigger" -> {
                CombatLoaders.loadLowHealthTriggerMechanic(item, mechanics);
                assertNotNull(mechanics.getLowHealthTriggerMechanic(), id);
                return mechanics.getLowHealthTriggerMechanic().limits()::isAllowedFor;
            }
            case "periodic_boon" -> {
                CombatLoaders.loadPeriodicBoonMechanic(item, mechanics);
                assertNotNull(mechanics.getPeriodicBoonMechanic(), id);
                return mechanics.getPeriodicBoonMechanic().limits()::isAllowedFor;
            }
            case "retaliation_pulse" -> {
                CombatLoaders.loadRetaliationPulseMechanic(item, mechanics);
                assertNotNull(mechanics.getRetaliationPulseMechanic(), id);
                return mechanics.getRetaliationPulseMechanic().limits()::isAllowedFor;
            }
            case "totem" -> {
                CombatLoaders.loadTotemMechanic(item, mechanics);
                assertNotNull(mechanics.getTotemMechanic(), id);
                return mechanics.getTotemMechanic().limits()::isAllowedFor;
            }
            case "material_counter" -> {
                InventoryLoaders.loadMaterialCounterMechanic(item, mechanics);
                assertNotNull(mechanics.getMaterialCounterMechanic(), id);
                return mechanics.getMaterialCounterMechanic().limits()::isAllowedFor;
            }
            case "portable_inventory" -> {
                InventoryLoaders.loadPortableInventoryMechanic(item, mechanics);
                assertNotNull(mechanics.getPortableInventoryMechanic(), id);
                return mechanics.getPortableInventoryMechanic().limits()::isAllowedFor;
            }
            case "durability_regen" -> {
                // Item-Filter fragen Nexo zur Laufzeit ab und ändern nichts an den Welt-/Plotregeln.
                item.set("Mechanics.durability_regen.whitelist", null);
                item.set("Mechanics.durability_regen.blacklist", null);
                InventoryLoaders.loadDurabilityRegenMechanic(item, mechanics);
                assertNotNull(mechanics.getDurabilityRegenMechanic(), id);
                return mechanics.getDurabilityRegenMechanic().limits()::isAllowedFor;
            }
            case "repair" -> {
                final var method = ItemConfigUtil.class.getDeclaredMethod("loadRepairMechanic",
                    ConfigurationSection.class, Mechanics.class);
                method.setAccessible(true);
                method.invoke(null, item, mechanics);
                assertNotNull(mechanics.getRepair(), id);
                return mechanics.getRepair().limits()::isAllowedFor;
            }
            default -> throw new AssertionError("Ungeprüfter Loader: " + key);
        }
    }
}
