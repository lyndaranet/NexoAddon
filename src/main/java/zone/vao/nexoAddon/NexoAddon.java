package zone.vao.nexoAddon;

import co.aikar.commands.PaperCommandManager;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.jeff_media.customblockdata.CustomBlockData;
import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoItems;
import com.nexomc.protectionlib.ProtectionLib;
import com.tcoded.folialib.FoliaLib;
import com.tcoded.folialib.wrapper.task.WrappedTask;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.event.Listener;
import org.bukkit.generator.BlockPopulator;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import zone.vao.nexoAddon.commands.NexoAddonCommand;
import zone.vao.nexoAddon.events.CraftingProtectionListener;
import zone.vao.nexoAddon.events.PlayerCommandPreprocessListener;
import zone.vao.nexoAddon.events.PrepareRecipesListener;
import zone.vao.nexoAddon.events.WorldLoadListener;
import zone.vao.nexoAddon.events.blocks.BlockBreakListener;
import zone.vao.nexoAddon.events.chunk.ChunkLoadListener;
import zone.vao.nexoAddon.events.nexo.NexoItemsLoadedListener;
import zone.vao.nexoAddon.events.nexo.NexoPackUploadListener;
import zone.vao.nexoAddon.events.nexo.furnitures.NexoFurnitureBreakListener;
import zone.vao.nexoAddon.events.nexo.furnitures.NexoFurnitureInteractListener;
import zone.vao.nexoAddon.events.player.PlayerMovementListener;
import zone.vao.nexoAddon.items.Components;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.Dash;
import zone.vao.nexoAddon.items.mechanics.TemporaryBlocks;
import zone.vao.nexoAddon.items.mechanics.TemporaryBlocksGuard;
import zone.vao.nexoAddon.populators.CustomChunkGenerator;
import zone.vao.nexoAddon.populators.orePopulator.CustomOrePopulator;
import zone.vao.nexoAddon.populators.orePopulator.Ore;
import zone.vao.nexoAddon.populators.orePopulator.OrePopulator;
import zone.vao.nexoAddon.utils.BlockUtil;
import zone.vao.nexoAddon.utils.BossBarUtil;
import zone.vao.nexoAddon.utils.ItemConfigUtil;
import zone.vao.nexoAddon.utils.PopulatorsConfigUtil;
import zone.vao.nexoAddon.utils.RecipesUtil;
import zone.vao.nexoAddon.utils.SkullUtil;
import zone.vao.nexoAddon.utils.config.ServerSettings;
import zone.vao.nexoAddon.utils.handlers.BlockHardnessHandler;
import zone.vao.nexoAddon.utils.handlers.ParticleEffectManager;
import zone.vao.nexoAddon.utils.handlers.RecipeManager;
import zone.vao.nexoAddon.utils.hooks.PacketEventsHook;
import zone.vao.nexoAddon.utils.metrics.Metrics;
import zone.vao.thirdparties.updatechecker.UpdateCheckSource;
import zone.vao.thirdparties.updatechecker.UpdateChecker;

@Getter
public final class NexoAddon extends JavaPlugin {

    @Getter
    public static NexoAddon instance;
    public static boolean isDebug = false;
    public Set<File> nexoFiles = new HashSet<>();
    public Map<String, Components> components = new HashMap<>();
    public Map<String, Mechanics> mechanics = new HashMap<>();
    private Map<String, ItemStack> skulls = new HashMap<>();
    public Map<UUID, BossBarUtil> bossBars = new HashMap<>();
    public FileConfiguration globalConfig;
    private volatile ServerSettings serverSettings = ServerSettings.UNCONFIGURED;
    public PopulatorsConfigUtil populatorsConfig;
    public List<Ore> ores = new ArrayList<>();
    public final OrePopulator orePopulator = new OrePopulator();
    public Map<String, List<CustomOrePopulator>> worldPopulators = new HashMap<>();
    public Map<String, String> jukeboxLocations = new HashMap<>();
    public Map<String, Integer> customBlockLights = new HashMap<>();
    public BlockHardnessHandler blockHardnessHandler;
    public PacketListenerCommon packetListenerCommon;
    public FoliaLib foliaLib;
    private boolean packeteventsLoaded = false;
    private boolean mythicMobsLoaded = false;
    private TemporaryBlocks temporaryBlocks;
    private final zone.vao.nexoAddon.items.storage.ItemStorage itemStorage =
        new zone.vao.nexoAddon.items.storage.ItemStorage((player, task) ->
            getFoliaLib().getScheduler().runAtEntityLater(player, task, () -> { }, 1L));
    @Setter
    private zone.vao.nexoAddon.items.categories.ItemCategories itemCategories =
        zone.vao.nexoAddon.items.categories.ItemCategories.EMPTY;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.PassiveEffectMechanic.PassiveEffectMechanicListener passiveEffects;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.MaterialCounterListener materialCounter;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.BuilderWandListener builderWand;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.MeasureListener measure;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.ChargedAbilityListener chargedAbilities;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.LowHealthTriggerListener lowHealthTriggers;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.ReactiveEffectListener reactiveEffects;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.RetaliationPulseListener retaliationPulses;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.ProjectileReflectListener projectileReflect;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.LifeStealListener lifeSteals;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.CombatRecoveryListener combatRecovery;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.HungerEfficiencyListener hungerEfficiency;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.FoodRegenListener foodRegen;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.BonusLootListener bonusLoot;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.PeriodicBoonListener periodicBoon;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.PiercingStrikeListener piercingStrike;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.AirSupplyListener airSupply;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.HitComboListener hitCombos;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.ConfirmedMeleeHits meleeHits;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.LavaWalkListener lavaWalk;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.BleedingListener bleeding;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.DoubleStrikeListener doubleStrike;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.ExtraJumpListener extraJumps;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.AbsorptionShieldManager absorptionShields;
    @Setter
    private zone.vao.nexoAddon.items.mechanics.DamageGuardListener damageGuard;
    @Setter
    private zone.vao.nexoAddon.capture.MobCaptureListener mobCapture;
    private ParticleEffectManager particleEffectManager;
    private final Map<Location, WrappedTask> particleTasks = new HashMap<>();
    @Setter
    private Boolean isDecay = false;


    @Override
    public void onLoad() {
        instance = this;
        if (isPacketEventsPresent()) {
            packeteventsLoaded = true;
            PacketEventsHook.registerListener();
        } else {
            getLogger().warning("");
            getLogger().warning("PacketEvents not found. Some features remain disabled!");
            getLogger().warning("");
        }
    }

    @Override
    public void onEnable() {
        foliaLib = new FoliaLib(this);
        ProtectionLib.init(this);
        saveDefaultConfig();
        globalConfig = getConfig();
        isDebug = globalConfig.getBoolean("debug", false);
        loadServerSettings();
        foliaLib = new FoliaLib(this);
        initializeCommandManager();
        if (Bukkit.getPluginManager().getPlugin("MythicMobs") != null &&
            Bukkit.getPluginManager().getPlugin("MythicMobs").isEnabled()) {
            mythicMobsLoaded = true;
        }

        temporaryBlocks = new TemporaryBlocks(this);
        registerEvents();
        Bukkit.getWorlds().forEach(temporaryBlocks::loadedWorld);
        particleEffectManager = new ParticleEffectManager();
        particleEffectManager.startAuraEffectTask();
        Dash.DashListener.startCooldownCleanup();
        initializeMetrics();
        getLogger().info("NexoAddon enabled!");
    }

    @Override
    public void onDisable() {
        itemStorage.close();
        if (extraJumps != null) extraJumps.close();
        if (damageGuard != null) damageGuard.close();
        if (passiveEffects != null) passiveEffects.close();
        if (materialCounter != null) materialCounter.close();
        if (foodRegen != null) foodRegen.close();
        if (periodicBoon != null) periodicBoon.close();
        if (piercingStrike != null) piercingStrike.close();
        if (lowHealthTriggers != null) lowHealthTriggers.close();
        if (reactiveEffects != null) reactiveEffects.close();
        if (retaliationPulses != null) retaliationPulses.close();
        if (projectileReflect != null) projectileReflect.close();
        if (lifeSteals != null) lifeSteals.close();
        if (combatRecovery != null) combatRecovery.close();
        if (hitCombos != null) hitCombos.close();
        if (bleeding != null) bleeding.close();
        if (doubleStrike != null) doubleStrike.close();
        if (meleeHits != null) meleeHits.close();
        if (chargedAbilities != null) chargedAbilities.close();
        if (absorptionShields != null) absorptionShields.close();
        if (airSupply != null) airSupply.close();
        if (mobCapture != null) mobCapture.close();
        if (temporaryBlocks != null) temporaryBlocks.close(); // chunk PDC remains authoritative across restart
        bossBars.values().forEach(BossBarUtil::removeBar);
        clearPopulators();
      if (packeteventsLoaded) {
        PacketEvents.getAPI().getEventManager().unregisterListener(packetListenerCommon);
      }
        RecipeManager.clearRegisteredRecipes();
        for (Location shiftblock : BlockUtil.processedShiftblocks) {
            PersistentDataContainer pdc = new CustomBlockData(shiftblock.getBlock(), this);
            String targetBlock = pdc.get(new NamespacedKey(NexoAddon.getInstance(), "shiftblock_target"),
                PersistentDataType.STRING);
          if (targetBlock == null || NexoBlocks.blockData(targetBlock) == null) {
            continue;
          }

            shiftblock.getBlock().setBlockData(NexoBlocks.blockData(targetBlock));

            pdc.remove(new NamespacedKey(NexoAddon.getInstance(), "shiftblock_target"));
        }
        particleTasks.values().forEach(WrappedTask::cancel);
        particleTasks.clear();
    }

    @Override
    public ChunkGenerator getDefaultWorldGenerator(@NotNull String worldName, String id) {
        return new CustomChunkGenerator(orePopulator);
    }

    public void reload() {
        reloadConfig();
        globalConfig = getConfig();
        isDebug = globalConfig.getBoolean("debug", false);
        loadServerSettings();
        foliaLib.getScheduler().runNextTick(init -> {
            clearPopulators();
            initializePopulators();
        });
        reloadNexoFiles();
        loadComponentsIfSupported();
        bossBars.values().forEach(BossBarUtil::removeBar);
        RecipeManager.clearRegisteredRecipes();
        RecipesUtil.loadRecipes();
        SkullUtil.applyTextures();
        particleEffectManager.stopAuraEffectTask();
        foliaLib.getScheduler().runLater(() -> {
            particleEffectManager.startAuraEffectTask();
        }, 2L);

        foliaLib.getScheduler().runLater(() -> {
            for (World world : Bukkit.getWorlds()) {
                for (Chunk chunk : world.getLoadedChunks()) {
                    BlockUtil.restartBlockAura(chunk);
                }
            }
        }, 10L);
    }

    private void loadServerSettings() {
        serverSettings = ServerSettings.UNCONFIGURED;
        try {
            final File file = new File(getDataFolder(), "server.yml");
            if (!file.exists()) saveResource("server.yml", false);
            serverSettings = ServerSettings.load(file, getLogger());
        } catch (RuntimeException failure) {
            getLogger().warning("Cannot initialize NexoAddon/server.yml: " + failure.getMessage()
                + " - server-bound world groups remain blocked.");
        }
    }

    private void initializeCommandManager() {
        PaperCommandManager manager = new PaperCommandManager(this);
        manager.registerCommand(new NexoAddonCommand());

        manager.getCommandCompletions().registerCompletion("nexoItems", c -> {
            Set<String> itemNames = NexoItems.itemNames();
            return new ArrayList<>(itemNames);
        });

        manager.getCommandCompletions().registerCompletion("sounds", c -> {

            return Registry.SOUNDS.keyStream()
                .map(NamespacedKey::toString)
                .toList();
        });
    }

    public void initializePopulators() {
        populatorsConfig = new PopulatorsConfigUtil(getDataFolder(), getClassLoader());
        initializeOres();
    }

    private void initializeOres() {
        foliaLib.getScheduler().runNextTick(initOres -> {
            ores = populatorsConfig.loadOresFromConfig();
            orePopulator.clearOres();
            ores.forEach(orePopulator::addOre);
            Set<World> worldsToAddPopulator = new HashSet<>();
            orePopulator.getOres().forEach(ore -> {
              if (ore.getNexoFurniture() != null) {
                return;
              }
                worldsToAddPopulator.addAll(ore.getWorlds());
            });

            worldsToAddPopulator.forEach(world -> {
                CustomOrePopulator customOrePopulator = new CustomOrePopulator(orePopulator);
                addPopulatorToWorld(world, customOrePopulator);
                worldPopulators.computeIfAbsent(world.getName(), k -> new ArrayList<>()).add(customOrePopulator);
                logPopulatorAdded("BlockPopulator", "all_ores", world);
            });
        });
    }

    private void registerEvents() {
        registerEvent(new TemporaryBlocksGuard(temporaryBlocks));
        registerEvent(new NexoItemsLoadedListener());
        registerEvent(new PlayerMovementListener());
        registerEvent(new NexoFurnitureBreakListener());
        registerEvent(new BlockBreakListener());
        registerEvent(new NexoFurnitureInteractListener());
        registerEvent(new ChunkLoadListener());
        registerEvent(new PrepareRecipesListener());
        registerEvent(new CraftingProtectionListener(this));
        registerEvent(new PlayerCommandPreprocessListener());
        registerEvent(new WorldLoadListener());
        registerEvent(new NexoPackUploadListener());

        Mechanics.registerListeners(this);
        Components.registerListeners(this);
    }

    private void initializeMetrics() {

        Metrics metrics = new Metrics(this, 24168);
        metrics.addCustomChart(
            new Metrics.SimplePie("marketplace", () -> "%%__POLYMART__%%".equals("1") ? "polymart" : "spigot"));

      if (getGlobalConfig().getBoolean("update_checker", true)) {
        new UpdateChecker(this, UpdateCheckSource.POLYMART, "6950")
            .setDownloadLink(6950)
            .checkEveryXHours(24)
            .setNotifyOpsOnJoin(true)
            .setDonationLink("https://buymeacoffee.com/naimad")
            .checkNow();
      }
    }

    private void reloadNexoFiles() {
        nexoFiles.clear();
        nexoFiles.addAll(ItemConfigUtil.getItemFiles());
    }

    private void loadComponentsIfSupported() {
        ItemConfigUtil.loadComponents();
        ItemConfigUtil.loadMechanics();
    }

    private void clearPopulators() {
        worldPopulators.forEach((worldName, populators) -> {
            World world = Bukkit.getWorld(worldName);
            if (world == null) {
                getLogger().warning("World '" + worldName + "' not found. Skipping populator removal.");
                return;
            }
            populators.forEach(populator -> {
                if (world.getPopulators().remove(populator)) {
                    getLogger().info("Populator removed from world: " + worldName);
                }
            });
        });
        worldPopulators.clear();
    }

    public void removePopulators(World world) {
        worldPopulators.forEach((worldName, populators) -> {
          if (!world.getName().equals(worldName)) {
            return;
          }
            populators.forEach(populator -> {
                if (world.getPopulators().remove(populator)) {
                    getLogger().info("Populator removed from world: " + worldName);
                }
            });
        });
        worldPopulators.remove(world.getName());
    }

    public boolean isPacketEventsPresent() {
        try {
            Class.forName("com.github.retrooper.packetevents.event.PacketListener");
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public void addPopulatorToWorld(World world, BlockPopulator populator) {
        if (world == null) {
            getLogger().severe("World is null. Cannot add Populator.");
            return;
        }
        if (!world.getPopulators().contains(populator)) {
            world.getPopulators().add(populator);
        }
    }

    public void logPopulatorAdded(String type, String name, World world) {
        getLogger().info(type + " of " + name + " added to world: " + world.getName());
    }

    private void registerEvent(Listener listener) {
        getServer().getPluginManager().registerEvents(listener, this);
    }
}
