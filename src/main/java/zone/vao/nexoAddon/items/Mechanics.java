package zone.vao.nexoAddon.items;

import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Getter;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.event.Listener;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.mechanics.AbsorptionShieldListener;
import zone.vao.nexoAddon.items.mechanics.AbsorptionShieldManager;
import zone.vao.nexoAddon.items.mechanics.AbsorptionShieldMechanic;
import zone.vao.nexoAddon.items.mechanics.AirSupplyListener;
import zone.vao.nexoAddon.items.mechanics.AirSupplyMechanic;
import zone.vao.nexoAddon.items.mechanics.AreaAbilityMechanic;
import zone.vao.nexoAddon.items.mechanics.AreaHarvestListener;
import zone.vao.nexoAddon.items.mechanics.AreaHarvestMechanic;
import zone.vao.nexoAddon.items.mechanics.AreaMiningMechanic;
import zone.vao.nexoAddon.items.mechanics.AreaPlantListener;
import zone.vao.nexoAddon.items.mechanics.AreaPlantMechanic;
import zone.vao.nexoAddon.items.mechanics.Aura;
import zone.vao.nexoAddon.items.mechanics.AutoCatch;
import zone.vao.nexoAddon.items.mechanics.AutoReplantListener;
import zone.vao.nexoAddon.items.mechanics.AutoReplantMechanic;
import zone.vao.nexoAddon.items.mechanics.BeamMechanic;
import zone.vao.nexoAddon.items.mechanics.BedrockBreak;
import zone.vao.nexoAddon.items.mechanics.BetterMineMechanic;
import zone.vao.nexoAddon.items.mechanics.BigMining;
import zone.vao.nexoAddon.items.mechanics.BleedingListener;
import zone.vao.nexoAddon.items.mechanics.BleedingMechanic;
import zone.vao.nexoAddon.items.mechanics.BlockAura;
import zone.vao.nexoAddon.items.mechanics.BlockLocatorListener;
import zone.vao.nexoAddon.items.mechanics.BlockLocatorMechanic;
import zone.vao.nexoAddon.items.mechanics.BlockStateListener;
import zone.vao.nexoAddon.items.mechanics.BlockStateMechanic;
import zone.vao.nexoAddon.items.mechanics.BlockTransformMechanic;
import zone.vao.nexoAddon.items.mechanics.BlockTriggerLaunchMechanic;
import zone.vao.nexoAddon.items.mechanics.BottledExp;
import zone.vao.nexoAddon.items.mechanics.BowMechanic;
import zone.vao.nexoAddon.items.mechanics.BuilderWandListener;
import zone.vao.nexoAddon.items.mechanics.BuilderWandMechanic;
import zone.vao.nexoAddon.items.mechanics.ChargedAbilityListener;
import zone.vao.nexoAddon.items.mechanics.ChargedAbilityMechanic;
import zone.vao.nexoAddon.items.mechanics.CombatRecoveryListener;
import zone.vao.nexoAddon.items.mechanics.CombatRecoveryMechanic;
import zone.vao.nexoAddon.items.mechanics.ConfirmedMeleeHits;
import zone.vao.nexoAddon.items.mechanics.ConsumableMechanic;
import zone.vao.nexoAddon.items.mechanics.ContainerSortMechanic;
import zone.vao.nexoAddon.items.mechanics.CraftingProtectionMechanic;
import zone.vao.nexoAddon.items.mechanics.DamageGuardListener;
import zone.vao.nexoAddon.items.mechanics.DamageGuardMechanic;
import zone.vao.nexoAddon.items.mechanics.Dash;
import zone.vao.nexoAddon.items.mechanics.DashMechanic;
import zone.vao.nexoAddon.items.mechanics.Decay;
import zone.vao.nexoAddon.items.mechanics.DoubleStrikeListener;
import zone.vao.nexoAddon.items.mechanics.DoubleStrikeMechanic;
import zone.vao.nexoAddon.items.mechanics.DropExperience;
import zone.vao.nexoAddon.items.mechanics.DropFilter;
import zone.vao.nexoAddon.items.mechanics.DurabilityRegenMechanic;
import zone.vao.nexoAddon.items.mechanics.EffectResistanceListener;
import zone.vao.nexoAddon.items.mechanics.EffectResistanceMechanic;
import zone.vao.nexoAddon.items.mechanics.Enchantify;
import zone.vao.nexoAddon.items.mechanics.EventTriggerMechanic;
import zone.vao.nexoAddon.items.mechanics.ExtraJumpListener;
import zone.vao.nexoAddon.items.mechanics.ExtraJumpMechanic;
import zone.vao.nexoAddon.items.mechanics.GlassBreaker;
import zone.vao.nexoAddon.items.mechanics.GrapplingHook;
import zone.vao.nexoAddon.items.mechanics.GrowthMechanic;
import zone.vao.nexoAddon.items.mechanics.HitComboListener;
import zone.vao.nexoAddon.items.mechanics.HitComboMechanic;
import zone.vao.nexoAddon.items.mechanics.HungerEfficiencyListener;
import zone.vao.nexoAddon.items.mechanics.HungerEfficiencyMechanic;
import zone.vao.nexoAddon.items.mechanics.BonusLootListener;
import zone.vao.nexoAddon.items.mechanics.BonusLootMechanic;
import zone.vao.nexoAddon.items.mechanics.PlacedBlockTracker;
import zone.vao.nexoAddon.items.mechanics.FoodRegenListener;
import zone.vao.nexoAddon.items.mechanics.FoodRegenMechanic;
import zone.vao.nexoAddon.items.mechanics.FishingBoostListener;
import zone.vao.nexoAddon.items.mechanics.FishingBoostMechanic;
import zone.vao.nexoAddon.items.mechanics.MobWardListener;
import zone.vao.nexoAddon.items.mechanics.MobWardMechanic;
import zone.vao.nexoAddon.items.mechanics.PeriodicBoonListener;
import zone.vao.nexoAddon.items.mechanics.PeriodicBoonMechanic;
import zone.vao.nexoAddon.items.mechanics.PiercingStrikeListener;
import zone.vao.nexoAddon.items.mechanics.PiercingStrikeMechanic;
import zone.vao.nexoAddon.items.mechanics.IncomingDamageListener;
import zone.vao.nexoAddon.items.mechanics.Infested;
import zone.vao.nexoAddon.items.mechanics.InfiniteBucketListener;
import zone.vao.nexoAddon.items.mechanics.InfiniteCompatibility;
import zone.vao.nexoAddon.items.mechanics.InfiniteDeferredListener;
import zone.vao.nexoAddon.items.mechanics.InfiniteFluidBucket;
import zone.vao.nexoAddon.items.mechanics.InfiniteMechanic;
import zone.vao.nexoAddon.items.mechanics.InfiniteShears;
import zone.vao.nexoAddon.items.mechanics.InfiniteTntListener;
import zone.vao.nexoAddon.items.mechanics.InfiniteUseListener;
import zone.vao.nexoAddon.items.mechanics.InventoryTransformMechanic;
import zone.vao.nexoAddon.items.mechanics.InventoryType;
import zone.vao.nexoAddon.items.mechanics.ItemSealListener;
import zone.vao.nexoAddon.items.mechanics.ItemSealMechanic;
import zone.vao.nexoAddon.items.mechanics.JobBoostMechanic;
import zone.vao.nexoAddon.items.mechanics.JobTriggerMechanic;
import zone.vao.nexoAddon.items.mechanics.KillMessage;
import zone.vao.nexoAddon.items.mechanics.LavaWalkListener;
import zone.vao.nexoAddon.items.mechanics.LavaWalkMechanic;
import zone.vao.nexoAddon.items.mechanics.LifeSteal;
import zone.vao.nexoAddon.items.mechanics.LowHealthTriggerListener;
import zone.vao.nexoAddon.items.mechanics.LowHealthTriggerMechanic;
import zone.vao.nexoAddon.items.mechanics.Magnet;
import zone.vao.nexoAddon.items.mechanics.MaterialCounterListener;
import zone.vao.nexoAddon.items.mechanics.MaterialCounterMechanic;
import zone.vao.nexoAddon.items.mechanics.MeasureListener;
import zone.vao.nexoAddon.items.mechanics.MeasureMechanic;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;
import zone.vao.nexoAddon.items.mechanics.MiningTools;
import zone.vao.nexoAddon.items.mechanics.MobCaptureMechanic;
import zone.vao.nexoAddon.items.mechanics.MobPullMechanic;
import zone.vao.nexoAddon.items.mechanics.ModeSwitchMechanic;
import zone.vao.nexoAddon.items.mechanics.NexoHarvestingBreakListener;
import zone.vao.nexoAddon.items.mechanics.OnHitMechanic;
import zone.vao.nexoAddon.items.mechanics.ParticleAuraMechanic;
import zone.vao.nexoAddon.items.mechanics.PassiveEffectMechanic;
import zone.vao.nexoAddon.items.mechanics.PortableInventoryMechanic;
import zone.vao.nexoAddon.items.mechanics.ProjectileMechanic;
import zone.vao.nexoAddon.items.mechanics.ProjectileReflectListener;
import zone.vao.nexoAddon.items.mechanics.ProjectileReflectMechanic;
import zone.vao.nexoAddon.items.mechanics.RandomPlaceListener;
import zone.vao.nexoAddon.items.mechanics.RandomPlaceMechanic;
import zone.vao.nexoAddon.items.mechanics.ReactiveEffectListener;
import zone.vao.nexoAddon.items.mechanics.ReactiveEffectMechanic;
import zone.vao.nexoAddon.items.mechanics.Remember;
import zone.vao.nexoAddon.items.mechanics.Repair;
import zone.vao.nexoAddon.items.mechanics.RetaliationPulseListener;
import zone.vao.nexoAddon.items.mechanics.RetaliationPulseMechanic;
import zone.vao.nexoAddon.items.mechanics.SandSmelt;
import zone.vao.nexoAddon.items.mechanics.SealType;
import zone.vao.nexoAddon.items.mechanics.SealTypes;
import zone.vao.nexoAddon.items.mechanics.ShapeWaveMechanic;
import zone.vao.nexoAddon.items.mechanics.ShiftBlock;
import zone.vao.nexoAddon.items.mechanics.Signal;
import zone.vao.nexoAddon.items.mechanics.SingleHarvestListener;
import zone.vao.nexoAddon.items.mechanics.SpawnerBreak;
import zone.vao.nexoAddon.items.mechanics.SpecialSpongeListener;
import zone.vao.nexoAddon.items.mechanics.SpecialSpongeMechanic;
import zone.vao.nexoAddon.items.mechanics.SpiderMan;
import zone.vao.nexoAddon.items.mechanics.Stackable;
import zone.vao.nexoAddon.items.mechanics.Telekinesis;
import zone.vao.nexoAddon.items.mechanics.TeleportMechanic;
import zone.vao.nexoAddon.items.mechanics.TemporaryBlocksListener;
import zone.vao.nexoAddon.items.mechanics.TemporaryBlocksMechanic;
import zone.vao.nexoAddon.items.mechanics.ThorMechanic;
import zone.vao.nexoAddon.items.mechanics.Timber;
import zone.vao.nexoAddon.items.mechanics.ToolPlaceGuard;
import zone.vao.nexoAddon.items.mechanics.TotemMechanic;
import zone.vao.nexoAddon.items.mechanics.UniqueId;
import zone.vao.nexoAddon.items.mechanics.Unstackable;
import zone.vao.nexoAddon.items.mechanics.VeinMiner;
import zone.vao.nexoAddon.items.mechanics.WideHoe;
import zone.vao.nexoAddon.items.mechanics.WitherSkullMechanic;
import zone.vao.nexoAddon.items.mechanics.WorldFilter;

@Getter
public class Mechanics {

    private final String id;
    private CraftingProtectionMechanic craftingProtectionMechanic;
    private Set<String> equipmentSets = Set.of();
    private Repair repair;
    private BigMining bigMining;
    private VeinMiner veinMiner;
    private Timber timber;
    private BedrockBreak bedrockBreak;
    private Aura aura;
    private SpawnerBreak spawnerBreak;
    private MiningTools miningTools;
    private DropExperience dropExperience;
    private Infested infested;
    private KillMessage killMessage;
    private Stackable stackable;
    private Decay decay;
    private ShiftBlock shiftBlock;
    private BottledExp bottledExp;
    private Unstackable unstackable;
    private BlockAura blockAura;
    private Signal signal;
    private zone.vao.nexoAddon.items.furniture.FurnitureAbilityTrigger furnitureAbilityTrigger;
    private Remember remember;
    private Enchantify enchantify;
    private AutoCatch autoCatch;
    private UniqueId uniqueId;
    private InventoryType inventoryType;
    private Telekinesis telekinesis;
    private LifeSteal lifeSteal;
    private Dash dash;
    private GlassBreaker glassBreaker;
    private SandSmelt sandSmelt;
    private InfiniteMechanic infiniteMechanic;
    private InfiniteShears infiniteShears;
    private InfiniteFluidBucket infiniteFluidBucket;
    private WideHoe wideHoe;
    private Magnet magnet;
    private GrapplingHook grapplingHook;
    private MobPullMechanic mobPullMechanic;
    private MobCaptureMechanic mobCaptureMechanic;
    private BlockLocatorMechanic blockLocatorMechanic;
    private SpiderMan spiderMan;
    private OnHitMechanic onHitMechanic;
    private AreaMiningMechanic areaMiningMechanic;
    private AreaHarvestMechanic areaHarvestMechanic;
    private AutoReplantMechanic autoReplantMechanic;
    private PassiveEffectMechanic passiveEffectMechanic;
    private ConsumableMechanic consumableMechanic;
    private AreaAbilityMechanic areaAbilityMechanic;
    private TeleportMechanic teleportMechanic;
    private BeamMechanic beamMechanic;
    private ParticleAuraMechanic particleAuraMechanic;
    private ProjectileMechanic projectileMechanic;
    private ShapeWaveMechanic shapeWaveMechanic;
    private BowMechanic bowMechanic;
    private DashMechanic dashMechanic;
    private ExtraJumpMechanic extraJumpMechanic;
    private BlockTriggerLaunchMechanic blockTriggerLaunchMechanic;
    private WitherSkullMechanic witherSkullMechanic;
    private ThorMechanic thorMechanic;
    private BetterMineMechanic betterMineMechanic;
    private BlockTransformMechanic blockTransformMechanic;
    private BlockStateMechanic blockStateMechanic;
    private TemporaryBlocksMechanic temporaryBlocksMechanic;
    private InventoryTransformMechanic inventoryTransformMechanic;
    private ContainerSortMechanic containerSortMechanic;
    private zone.vao.nexoAddon.items.storage.ItemStorageMechanic itemStorageMechanic;
    private zone.vao.nexoAddon.items.biomes.BiomeLocatorMechanic biomeLocatorMechanic;
    private MaterialCounterMechanic materialCounterMechanic;
    private ChargedAbilityMechanic chargedAbilityMechanic;
    private LowHealthTriggerMechanic lowHealthTriggerMechanic;
    private ReactiveEffectMechanic reactiveEffectMechanic;
    private RetaliationPulseMechanic retaliationPulseMechanic;
    private ProjectileReflectMechanic projectileReflectMechanic;
    private CombatRecoveryMechanic combatRecoveryMechanic;
    private HungerEfficiencyMechanic hungerEfficiencyMechanic;
    private MobWardMechanic mobWardMechanic;
    private FoodRegenMechanic foodRegenMechanic;
    private BonusLootMechanic bonusLootMechanic;
    private PeriodicBoonMechanic periodicBoonMechanic;
    private PiercingStrikeMechanic piercingStrikeMechanic;
    private FishingBoostMechanic fishingBoostMechanic;
    private AirSupplyMechanic airSupplyMechanic;
    private HitComboMechanic hitComboMechanic;
    private BleedingMechanic bleedingMechanic;
    private LavaWalkMechanic lavaWalkMechanic;
    private SpecialSpongeMechanic specialSpongeMechanic;
    private ItemSealMechanic itemSealMechanic;
    private BuilderWandMechanic builderWandMechanic;
    private RandomPlaceMechanic randomPlaceMechanic;
    private AreaPlantMechanic areaPlantMechanic;
    private MeasureMechanic measureMechanic;
    private DoubleStrikeMechanic doubleStrikeMechanic;
    private AbsorptionShieldMechanic absorptionShieldMechanic;
    private DurabilityRegenMechanic durabilityRegenMechanic;
    private EventTriggerMechanic eventTriggerMechanic;
    private TotemMechanic totemMechanic;
    private DamageGuardMechanic damageGuardMechanic;
    private EffectResistanceMechanic effectResistanceMechanic;

    private GrowthMechanic growthMechanic;
    private ModeSwitchMechanic modeSwitchMechanic;
    private PortableInventoryMechanic portableInventoryMechanic;
    private JobBoostMechanic jobBoostMechanic;
    private JobTriggerMechanic jobTriggerMechanic;

    public Mechanics(String id) {
        this.id = id;
    }

    public void setExtraJumpMechanic(ExtraJumpMechanic mechanic) { this.extraJumpMechanic = mechanic; }

    public void setAreaHarvestMechanic(AreaHarvestMechanic mechanic) { this.areaHarvestMechanic = mechanic; }
    public void setAutoReplantMechanic(AutoReplantMechanic mechanic) { this.autoReplantMechanic = mechanic; }

    public void setMaterialCounterMechanic(MaterialCounterMechanic mechanic) {
        this.materialCounterMechanic = mechanic;
    }

    public void setLowHealthTriggerMechanic(LowHealthTriggerMechanic mechanic) {
        this.lowHealthTriggerMechanic = mechanic;
    }

    public void setCraftingProtectionMechanic(CraftingProtectionMechanic mechanic) {
        this.craftingProtectionMechanic = mechanic;
    }

    public void setReactiveEffectMechanic(ReactiveEffectMechanic mechanic) {
        this.reactiveEffectMechanic = mechanic;
    }

    public void setRetaliationPulseMechanic(RetaliationPulseMechanic mechanic) {
        this.retaliationPulseMechanic = mechanic;
    }

    public void setProjectileReflectMechanic(ProjectileReflectMechanic mechanic) { this.projectileReflectMechanic = mechanic; }

    public void setHitComboMechanic(HitComboMechanic mechanic) { this.hitComboMechanic = mechanic; }
    public void setSpecialSpongeMechanic(SpecialSpongeMechanic mechanic) { this.specialSpongeMechanic = mechanic; }
    public void setItemSealMechanic(ItemSealMechanic mechanic) { this.itemSealMechanic = mechanic; }
    public void setBuilderWandMechanic(BuilderWandMechanic mechanic) { this.builderWandMechanic = mechanic; }
    public void setRandomPlaceMechanic(RandomPlaceMechanic mechanic) { this.randomPlaceMechanic = mechanic; }
    public void setAreaPlantMechanic(AreaPlantMechanic mechanic) { this.areaPlantMechanic = mechanic; }
    public void setMeasureMechanic(MeasureMechanic mechanic) { this.measureMechanic = mechanic; }
    public void setLavaWalkMechanic(LavaWalkMechanic mechanic) { this.lavaWalkMechanic = mechanic; }
    public void setBleedingMechanic(BleedingMechanic mechanic) { this.bleedingMechanic = mechanic; }
    public void setDoubleStrikeMechanic(DoubleStrikeMechanic mechanic) { this.doubleStrikeMechanic = mechanic; }

    public void setHungerEfficiencyMechanic(HungerEfficiencyMechanic mechanic) { this.hungerEfficiencyMechanic = mechanic; }

    public void setMobWardMechanic(final MobWardMechanic mechanic) { this.mobWardMechanic = mechanic; }

    public void setFoodRegenMechanic(final FoodRegenMechanic mechanic) { this.foodRegenMechanic = mechanic; }

    public void setBonusLootMechanic(final BonusLootMechanic mechanic) { this.bonusLootMechanic = mechanic; }

    public void setPeriodicBoonMechanic(final PeriodicBoonMechanic mechanic) { this.periodicBoonMechanic = mechanic; }
    public void setPiercingStrikeMechanic(final PiercingStrikeMechanic mechanic) { this.piercingStrikeMechanic = mechanic; }
    public void setFishingBoostMechanic(final FishingBoostMechanic mechanic) { this.fishingBoostMechanic = mechanic; }

    public void setAirSupplyMechanic(AirSupplyMechanic mechanic) { this.airSupplyMechanic = mechanic; }

    public void setCombatRecoveryMechanic(CombatRecoveryMechanic mechanic) {
        this.combatRecoveryMechanic = mechanic;
    }

    public void setChargedAbilityMechanic(ChargedAbilityMechanic mechanic) {
        this.chargedAbilityMechanic = mechanic;
    }

    public void setAbsorptionShieldMechanic(AbsorptionShieldMechanic mechanic) {
        this.absorptionShieldMechanic = mechanic;
    }

    public void setEquipmentSets(Set<String> equipmentSets) {
        this.equipmentSets = Set.copyOf(equipmentSets);
    }

    public void setRepair(double ration, int fixedAmount, List<Material> materials, List<String> nexoIds,
        List<Material> materialsBlacklist, List<String> nexoIdsBlacklist) {
        this.repair = new Repair(ration, fixedAmount, materials, nexoIds, materialsBlacklist, nexoIdsBlacklist);
    }

    public void setRepair(double ratio, int fixedAmount, List<Material> materials, List<String> nexoIds,
        List<Material> materialsBlacklist, List<String> nexoIdsBlacklist, int xpCost, int cooldownSeconds,
        MechanicLimits limits) {
        this.repair = new Repair(ratio, fixedAmount, materials, nexoIds, materialsBlacklist, nexoIdsBlacklist,
            xpCost, cooldownSeconds, limits);
    }

    public void setBigMining(int radius, int depth, boolean switchable, List<Material> materials, Sound sound) {
        this.bigMining = new BigMining(radius, depth, switchable, materials, sound);
    }

    public void setVeinMiner(int distance, boolean toggleable, boolean sameMaterial, int limit,
        List<Material> materials, List<String> nexoIds) {
        this.veinMiner = new VeinMiner(distance, toggleable, sameMaterial, limit, materials, nexoIds);
    }

    public void setTimber(int limit, int maxHeight, boolean toggleable, boolean breakLeaves, List<Material> logs,
        List<String> nexoLogs) {
        this.timber = new Timber(limit, maxHeight, toggleable, breakLeaves, logs, nexoLogs);
    }

    public void setBedrockBreak(int hardness, double probability, int durabilityCost, boolean disableOnFirstLayer, Sound sound) {
        this.bedrockBreak = new BedrockBreak(hardness, probability, durabilityCost, disableOnFirstLayer, sound);
    }

    public void setBedrockBreak(int hardness, double probability, int durabilityCost, boolean disableOnFirstLayer,
                                Sound sound, WorldFilter worlds) {
        this.bedrockBreak = new BedrockBreak(hardness, probability, durabilityCost, disableOnFirstLayer, sound, worlds);
    }

    public void setAura(Particle particle, String type, String formula) {
        this.aura = new Aura(particle, type, formula);
    }

    public void setMiningTools(final List<Material> materials, final List<String> nexoIds, final String type) {
        this.miningTools = new MiningTools(materials, nexoIds, type);
    }

    public void setSpawnerBreak(double probability, boolean dropExperience) {
        this.spawnerBreak = new SpawnerBreak(probability, dropExperience);
    }

    public void setSpawnerBreak(double probability, boolean dropExperience, WorldFilter worlds) {
        this.spawnerBreak = new SpawnerBreak(probability, dropExperience, worlds);
    }

    public void setDropExperience(double experience) {
        this.dropExperience = new DropExperience(experience);
    }

    public void setInfested(List<EntityType> entities, List<String> mythicMobs, double probability, String selector,
        boolean particles, boolean drop, boolean safeSpawn) {
        this.infested = new Infested(entities, mythicMobs, probability, selector, particles, drop, safeSpawn);
    }

    public void setKillMessage(String deathMessage) {
        this.killMessage = new KillMessage(deathMessage);
    }

    public void setStackable(String next, String group) {
        this.stackable = new Stackable(next, group);
    }

    public void setDecay(int time, double chance, List<Material> base, List<String> nexoBase, int radius) {
        this.decay = new Decay(time, chance, base, nexoBase, radius);
    }

    public void setShiftBlock(String replaceTo, int time, List<Material> materials, List<String> nexoIds,
        boolean onInteract, boolean onDestroy, boolean onPlace) {
        this.shiftBlock = new ShiftBlock(replaceTo, time, materials, nexoIds, onInteract, onDestroy, onPlace);
    }

    public void setBottledExp(Double ration, int cost) {
        this.bottledExp = new BottledExp(ration, cost);
    }

    public void setUnstackable(String next, String give, List<Material> materials, List<String> nexoIds) {
        this.unstackable = new Unstackable(next, give, materials, nexoIds);
    }

    public void setBlockAura(Particle particle, String xOffset, String yOffset, String zOffset, int amount,
        double deltaX, double deltaY, double deltaZ, double speed, boolean force) {
        this.blockAura = new BlockAura(particle, xOffset, yOffset, zOffset, amount, deltaX, deltaY, deltaZ, speed,
            force);
    }

    public void setFurnitureAbilityTrigger(zone.vao.nexoAddon.items.furniture.FurnitureAbilityTrigger trigger) {
        this.furnitureAbilityTrigger = trigger;
    }

    public void setSignal(int radius, double channel, String role) {
        this.signal = new Signal(radius, channel, role);
    }

    public void setRemember(boolean isForRemember) {
        this.remember = new Remember(isForRemember);
    }

    public void setEnchantify(Map<Enchantment, Integer> enchants, Map<Enchantment, Integer> limits,
        List<Material> materials, List<String> nexoIds, List<Material> materialsBlacklist,
        List<String> nexoIdsBlacklist) {
        this.enchantify = new Enchantify(enchants, limits, materials, nexoIds, materialsBlacklist, nexoIdsBlacklist);
    }

    public void setAutoCatch(boolean toggable, boolean recast) {
        this.autoCatch = new AutoCatch(toggable, recast);
    }

    public void setUniqueId(boolean enabled) {
        this.uniqueId = new UniqueId(enabled);
    }

    public void setInventoryType(org.bukkit.event.inventory.InventoryType inventoryType, Component title) {
        this.inventoryType = new InventoryType(inventoryType, title);
    }

    public void setTelekinesis(boolean enabled, List<Material> materials, List<String> nexoIds,
        DropFilter dropFilter) {
        this.telekinesis = new Telekinesis(enabled, materials, nexoIds, dropFilter);
    }

    public void setLifeSteal(double percentage, double minHeal, double maxHeal, boolean affectUndead) {
        this.lifeSteal = new LifeSteal(percentage, minHeal, maxHeal, affectUndead);
    }

    public void setLifeSteal(LifeSteal mechanic) { this.lifeSteal = mechanic; }

    public void setDash(double power, double verticalBoost, int cooldown, boolean requireSneaking,
        String particleType, int particleAmount, String soundType, float soundVolume,
        float soundPitch, String cooldownMessage, int durabilityCost) {
        this.dash = new Dash(power, verticalBoost, cooldown, requireSneaking, particleType, particleAmount,
            soundType, soundVolume, soundPitch, cooldownMessage, durabilityCost);
    }

    public void setGlassBreaker(List<Material> glassTypes, List<String> nexoGlassTypes, boolean enabled,
        int durabilityCost) {
        this.glassBreaker = new GlassBreaker(glassTypes, nexoGlassTypes, enabled, durabilityCost);
    }

    public void setSandSmelt(List<Material> sandTypes, boolean enabled, double probability) {
        this.sandSmelt = new SandSmelt(sandTypes, enabled, probability);
    }

    public void setInfiniteMechanic(InfiniteMechanic mechanic) {
        this.infiniteMechanic = mechanic;
    }

    public void setInfiniteShears(boolean enabled, int uses) {
        this.infiniteShears = new InfiniteShears(enabled, uses);
    }

    public void setInfiniteFluidBucket(boolean enabled, int uses, String waterLore, String lavaLore) {
        this.infiniteFluidBucket = new InfiniteFluidBucket(enabled, uses, waterLore, lavaLore);
    }

    public void setWideHoe(int radius, boolean switchable, boolean tillGrass, int durabilityCost) {
        this.wideHoe = new WideHoe(radius, switchable, tillGrass, durabilityCost);
    }

    public void setMagnet(boolean enabled, int radius, double pullSpeed,
        String particleType, int particleAmount, String soundType, float soundVolume, float soundPitch,
        String activeLore, String inactiveLore, boolean plotOnly, boolean trustedPlots, boolean wildernessOnly,
        DropFilter dropFilter) {
        setMagnet(enabled, radius, pullSpeed, particleType, particleAmount, soundType, soundVolume, soundPitch,
            activeLore, inactiveLore, plotOnly, trustedPlots, wildernessOnly, dropFilter, true, false);
    }

    public void setMagnet(boolean enabled, int radius, double pullSpeed,
        String particleType, int particleAmount, String soundType, float soundVolume, float soundPitch,
        String activeLore, String inactiveLore, boolean plotOnly, boolean trustedPlots, boolean wildernessOnly,
        DropFilter dropFilter, boolean items, boolean experience) {
        setMagnet(enabled, radius, pullSpeed, particleType, particleAmount, soundType, soundVolume, soundPitch,
            activeLore, inactiveLore, plotOnly, trustedPlots, wildernessOnly, dropFilter, items, experience,
            WorldFilter.NONE);
    }

    public void setMagnet(boolean enabled, int radius, double pullSpeed,
        String particleType, int particleAmount, String soundType, float soundVolume, float soundPitch,
        String activeLore, String inactiveLore, boolean plotOnly, boolean trustedPlots, boolean wildernessOnly,
        DropFilter dropFilter, boolean items, boolean experience, WorldFilter worlds) {
        setMagnet(enabled, radius, pullSpeed, particleType, particleAmount, soundType, soundVolume, soundPitch,
            activeLore, inactiveLore, plotOnly, trustedPlots, wildernessOnly, dropFilter, items, experience, worlds,
            Magnet.Collect.PULL);
    }

    public void setMagnet(boolean enabled, int radius, double pullSpeed,
        String particleType, int particleAmount, String soundType, float soundVolume, float soundPitch,
        String activeLore, String inactiveLore, boolean plotOnly, boolean trustedPlots, boolean wildernessOnly,
        DropFilter dropFilter, boolean items, boolean experience, WorldFilter worlds, Magnet.Collect collect) {
        this.magnet = new Magnet(enabled, radius, pullSpeed, particleType, particleAmount,
            soundType, soundVolume, soundPitch, activeLore, inactiveLore, plotOnly, trustedPlots, wildernessOnly,
            dropFilter, items, experience, worlds, collect);
    }

    public void setGrapplingHook(boolean enabled, int maxDistance, double pullSpeed, int cooldown,
        String particleType, int particleAmount, String soundType, float soundVolume, float soundPitch,
        String cooldownMessage, int durabilityCost,
        String ropeColor, float ropeSize, double ropeSpacing) {
        this.grapplingHook = new GrapplingHook(enabled, maxDistance, pullSpeed, cooldown,
            particleType, particleAmount, soundType, soundVolume, soundPitch, cooldownMessage, durabilityCost,
            ropeColor, ropeSize, ropeSpacing);
    }

    public void setSpiderMan(boolean enabled,
        boolean wallClimbEnabled, double climbSpeed, String checkSlot,
        boolean webShotEnabled, int webMaxDistance, double webPullSpeed,
        double arcBoost, int webCooldown,
        String particleType, int particleAmount,
        String soundType, float soundVolume, float soundPitch,
        String cooldownMessage, int durabilityCost) {
        this.spiderMan = new SpiderMan(enabled, wallClimbEnabled, climbSpeed, checkSlot,
            webShotEnabled, webMaxDistance, webPullSpeed, arcBoost, webCooldown,
            particleType, particleAmount, soundType, soundVolume, soundPitch, cooldownMessage, durabilityCost);
    }

    public void setOnHitMechanic(List<OnHitMechanic.OnHitEffect> effects, int cooldownSeconds,
        org.bukkit.Particle particles) {
        this.onHitMechanic = new OnHitMechanic(effects, cooldownSeconds, particles);
    }

    public void setAreaMiningMechanic(AreaMiningMechanic.Shape shape, boolean consumeDurability, int length,
        int maxBlocks, int radius, int depth, List<String> toolTypes, java.util.Set<Material> deniedBlocks,
        java.util.Set<Material> allowedBlocks, int radiusWidth, int radiusHeight, int maxExtraBlocks) {
        this.areaMiningMechanic = new AreaMiningMechanic(shape, consumeDurability, length, maxBlocks, radius, depth,
            toolTypes, deniedBlocks, allowedBlocks, radiusWidth, radiusHeight, maxExtraBlocks);
    }

    public void setPassiveEffectMechanic(String slot, int reapplyTicks,
        List<PassiveEffectMechanic.PassivePotionEffect> potionEffects,
        List<PassiveEffectMechanic.PassiveAttributeModifier> attributeModifiers,
        PassiveEffectMechanic.PassiveConditions conditions, org.bukkit.Particle ambientParticle,
        org.bukkit.Sound activateSound, org.bukkit.Sound deactivateSound) {
        this.passiveEffectMechanic = new PassiveEffectMechanic(slot, reapplyTicks, potionEffects, attributeModifiers,
            conditions, ambientParticle, activateSound, deactivateSound);
    }

    public void setConsumableMechanic(String trigger, int cooldownSeconds, boolean consumeItem, double instantHeal,
        double instantDamage, List<ConsumableMechanic.ConsumableEffect> effects, List<String> commands,
        ConsumableMechanic.ConsumableConditions conditions, org.bukkit.Sound sound, org.bukkit.Particle particle,
        String messageSelf, String messageBroadcast) {
        this.consumableMechanic = new ConsumableMechanic(trigger, cooldownSeconds, consumeItem, instantHeal,
            instantDamage, effects, commands, conditions, sound, particle, messageSelf, messageBroadcast);
    }

    public void setAreaAbilityMechanic(String trigger, int cooldownSeconds, double radius, String targets,
        boolean includeSelf, int maxTargets, double healAmount, double damageAmount, double launchVelocity,
        List<AreaAbilityMechanic.AbilityEffect> effects, List<String> commands, double selfHeal, double selfDamage,
        List<AreaAbilityMechanic.AbilityEffect> selfEffects, AreaAbilityMechanic.AbilityConditions conditions,
        org.bukkit.Particle particle, org.bukkit.Particle waveParticle, org.bukkit.Sound sound,
        org.bukkit.Sound soundTarget) {
        this.areaAbilityMechanic = new AreaAbilityMechanic(trigger, cooldownSeconds, radius, targets, includeSelf,
            maxTargets, healAmount, damageAmount, launchVelocity, effects, commands, selfHeal, selfDamage, selfEffects,
            conditions, particle, waveParticle, sound, soundTarget);
    }

    public void setTeleportMechanic(String trigger, String mode, int cooldownSeconds, double distance,
        boolean behindTarget, double arriveDamageRadius, double arriveDamage, double launchVelocity,
        List<AreaAbilityMechanic.AbilityEffect> effects, List<String> commands,
        TeleportMechanic.TeleportConditions conditions, List<TeleportMechanic.ParticleEntry> originParticles,
        List<TeleportMechanic.ParticleEntry> destinationParticles, org.bukkit.Particle trailParticle,
        org.bukkit.Sound soundOrigin, org.bukkit.Sound soundDestination) {
        this.teleportMechanic = new TeleportMechanic(trigger, mode, cooldownSeconds, distance, behindTarget,
            arriveDamageRadius, arriveDamage, launchVelocity, effects, commands, conditions, originParticles,
            destinationParticles, trailParticle, soundOrigin, soundDestination);
    }

    public void setBeamMechanic(BeamMechanic beamMechanic) {
        this.beamMechanic = beamMechanic;
    }

    public void setBeamMechanic(String trigger, int cooldownSeconds, double range, double width, double height,
        boolean pierce, boolean pierceBlocks, double damage, double knockback,
        List<AreaAbilityMechanic.AbilityEffect> effects, List<String> commands,
        List<AreaAbilityMechanic.AbilityEffect> selfEffects, double selfDamage,
        BeamMechanic.BeamConditions conditions, List<BeamMechanic.BeamSegment> beamSegments,
        org.bukkit.Particle hitParticle, org.bukkit.Sound sound, org.bukkit.Sound soundHit) {
        this.beamMechanic = new BeamMechanic(trigger, cooldownSeconds, range, width, height, pierce, pierceBlocks,
            damage, knockback, effects, commands, selfEffects, selfDamage, conditions, beamSegments, hitParticle,
            sound, soundHit);
    }

    public void setParticleAuraMechanic(String slot, int intervalTicks,
        ParticleAuraMechanic.AuraConditions conditions, List<ParticleAuraMechanic.AuraLayer> layers) {
        this.particleAuraMechanic = new ParticleAuraMechanic(slot, intervalTicks, conditions, layers);
    }

    public void setProjectileMechanic(String trigger, int cooldownSeconds, double range, double speed,
        double hitRadius, int maxActive, double gravity, int bounces, int pierce, boolean homing,
        double homingRadius, double homingStrength, double damage, double knockback,
        List<AreaAbilityMechanic.AbilityEffect> effects, List<String> commands, List<String> blockCommands,
        double explosionRadius, double explosionDamage, List<AreaAbilityMechanic.AbilityEffect> explosionEffects,
        org.bukkit.Particle explosionParticle, ProjectileMechanic.ProjectileConditions conditions,
        List<ProjectileMechanic.TrailEntry> trail, List<TeleportMechanic.ParticleEntry> impactParticles,
        org.bukkit.Sound soundLaunch, org.bukkit.Sound soundImpact) {
        this.projectileMechanic = new ProjectileMechanic(trigger, cooldownSeconds, range, speed, hitRadius,
            maxActive, gravity, bounces, pierce, homing, homingRadius, homingStrength, damage, knockback, effects,
            commands, blockCommands, explosionRadius, explosionDamage, explosionEffects, explosionParticle,
            conditions, trail, impactParticles, soundLaunch, soundImpact);
    }

    public void setProjectileMechanic(ProjectileMechanic projectileMechanic) {
        this.projectileMechanic = projectileMechanic;
    }

    public void setBowMechanic(BowMechanic bowMechanic) {
        this.bowMechanic = bowMechanic;
    }

    public void setDashMechanic(DashMechanic dashMechanic) {
        this.dashMechanic = dashMechanic;
    }

    public void setShapeWaveMechanic(String trigger, int cooldownSeconds, String shape, int maxTargets,
        double range, double angle, double radius, double height, double minRadius, int rays, double arcDegrees,
        double damage, int fireDurationSeconds, double knockback, List<AreaAbilityMechanic.AbilityEffect> effects,
        List<String> commands, List<AreaAbilityMechanic.AbilityEffect> selfEffects, double selfDamage,
        double selfHeal, ShapeWaveMechanic.ShapeConditions conditions, double particleDensity, boolean animate,
        int animateTicks, List<ProjectileMechanic.TrailEntry> fillParticles, org.bukkit.Sound sound,
        org.bukkit.Sound soundHit) {
        this.shapeWaveMechanic = new ShapeWaveMechanic(trigger, cooldownSeconds, shape, maxTargets, range, angle,
            radius, height, minRadius, rays, arcDegrees, damage, fireDurationSeconds, knockback, effects, commands,
            selfEffects, selfDamage, selfHeal, conditions, particleDensity, animate, animateTicks, fillParticles,
            sound, soundHit);
    }

    public void setBlockTriggerLaunchMechanic(int activationCooldownSeconds, int durationSeconds,
        double perLaunchCooldownSeconds, java.util.Set<Material> triggerBlocks, int checkBlockOffset,
        double launchPower, double horizontalPower, String horizontalSource,
        List<AreaAbilityMechanic.AbilityEffect> activeEffects, List<AreaAbilityMechanic.AbilityEffect> launchEffects,
        int noFallDamageTicks, List<ParticleAuraMechanic.AuraLayer> auraLayers,
        List<BlockTriggerLaunchMechanic.LaunchParticle> launchParticles, org.bukkit.Sound launchSound,
        List<BlockTriggerLaunchMechanic.LaunchParticle> activateParticles, org.bukkit.Sound activateSound,
        boolean showActionBar) {
        this.blockTriggerLaunchMechanic = new BlockTriggerLaunchMechanic(activationCooldownSeconds, durationSeconds,
            perLaunchCooldownSeconds, triggerBlocks, checkBlockOffset, launchPower, horizontalPower, horizontalSource,
            activeEffects, launchEffects, noFallDamageTicks, auraLayers, launchParticles, launchSound,
            activateParticles, activateSound, showActionBar);
    }

    public void setWitherSkullMechanic(String trigger, boolean charged, int cooldownSeconds, double velocity,
        Sound sound) {
        this.witherSkullMechanic = new WitherSkullMechanic(trigger, charged, cooldownSeconds, velocity, sound);
    }

    public void setThorMechanic(String trigger, int lightningBoltsAmount, double randomLocationVariation,
        double range, int cooldownSeconds, boolean visualOnly, Sound sound) {
        this.thorMechanic = new ThorMechanic(trigger, lightningBoltsAmount, randomLocationVariation, range,
            cooldownSeconds, visualOnly, sound);
    }

    public void setBetterMineMechanic(boolean enabled, BetterMineMechanic.FasterMining fasterMining,
        BetterMineMechanic.BonusDrops bonusDrops) {
        this.betterMineMechanic = new BetterMineMechanic(enabled, fasterMining, bonusDrops);
    }

    public void setBlockTransformMechanic(int cooldownSeconds, int radius, int maxBlocks,
        List<BlockTransformMechanic.Transform> transforms, Sound sound, Particle particle, MechanicLimits limits) {
        this.blockTransformMechanic = new BlockTransformMechanic(cooldownSeconds, radius, maxBlocks, transforms,
            sound, particle, limits);
    }

    public void setInventoryTransformMechanic(int cooldownSeconds, List<InventoryTransformMechanic.Recipe> recipes,
        Sound sound, String successMessage, String missingMessage, String noSpaceMessage, MechanicLimits limits) {
        this.inventoryTransformMechanic = new InventoryTransformMechanic(cooldownSeconds, recipes, sound,
            successMessage, missingMessage, noSpaceMessage, limits);
    }

    public void setBlockStateMechanic(BlockStateMechanic mechanic) {
        this.blockStateMechanic = mechanic;
    }

    public void setTemporaryBlocksMechanic(TemporaryBlocksMechanic mechanic) {
        this.temporaryBlocksMechanic = mechanic;
    }

    public void setContainerSortMechanic(ContainerSortMechanic mechanic) {
        this.containerSortMechanic = mechanic;
    }

    public void setBiomeLocatorMechanic(zone.vao.nexoAddon.items.biomes.BiomeLocatorMechanic mechanic) {
        this.biomeLocatorMechanic = mechanic;
    }

    public void setItemStorageMechanic(zone.vao.nexoAddon.items.storage.ItemStorageMechanic mechanic) {
        this.itemStorageMechanic = mechanic;
    }

    public void setMobPullMechanic(MobPullMechanic mechanic) {
        this.mobPullMechanic = mechanic;
    }

    public void setMobCaptureMechanic(MobCaptureMechanic mechanic) { this.mobCaptureMechanic = mechanic; }

    public void setBlockLocatorMechanic(BlockLocatorMechanic mechanic) {
        this.blockLocatorMechanic = mechanic;
    }

    public void setDurabilityRegenMechanic(String slot, String target, int intervalSeconds, int amount,
        boolean excludeSelf, DurabilityRegenMechanic.ItemFilter whitelist, DurabilityRegenMechanic.ItemFilter blacklist,
        MechanicLimits limits) {
        this.durabilityRegenMechanic = new DurabilityRegenMechanic(slot, target, intervalSeconds, amount,
            excludeSelf, whitelist, blacklist, limits);
    }

    public void setEventTriggerMechanic(EventTriggerMechanic.OnKill onKill,
        EventTriggerMechanic.DamageModifier damageModifier) {
        this.eventTriggerMechanic = new EventTriggerMechanic(onKill, damageModifier);
    }

    public void setEventTriggerMechanic(EventTriggerMechanic.OnKill onKill,
        EventTriggerMechanic.DamageModifier damageModifier, EventTriggerMechanic.OnDamage onDamage) {
        this.eventTriggerMechanic = new EventTriggerMechanic(onKill, damageModifier, onDamage);
    }

    public void setDamageGuardMechanic(DamageGuardMechanic damageGuardMechanic) {
        this.damageGuardMechanic = damageGuardMechanic;
    }

    public void setEffectResistanceMechanic(EffectResistanceMechanic effectResistanceMechanic) {
        this.effectResistanceMechanic = effectResistanceMechanic;
    }

    public void setTotemMechanic(String slot, double healTo, int invulnerableTicks, int cooldownSeconds,
        boolean preferOverVanilla, List<TotemMechanic.TotemEffect> effects, Sound sound, Particle particle,
        MechanicLimits limits) {
        this.totemMechanic = new TotemMechanic(slot, healTo, invulnerableTicks, cooldownSeconds, preferOverVanilla,
            effects, sound, particle, limits);
    }

    public void setGrowthMechanic(int cooldownSeconds, int radius, int maxBlocks, double chance, int stages,
        Set<Material> targets, Sound sound, Particle particle, MechanicLimits limits) {
        this.growthMechanic = new GrowthMechanic(cooldownSeconds, radius, maxBlocks, chance, stages, targets,
            sound, particle, limits);
    }

    public void setModeSwitchMechanic(String trigger, int cooldownSeconds, List<ModeSwitchMechanic.Mode> modes) {
        this.modeSwitchMechanic = new ModeSwitchMechanic(trigger, cooldownSeconds, modes);
    }

    public void setPortableInventoryMechanic(InventoryType inventory, int cooldownSeconds,
        boolean cancelBlockInteraction, String permission, MechanicLimits limits) {
        this.portableInventoryMechanic = new PortableInventoryMechanic(inventory, cooldownSeconds,
            cancelBlockInteraction, permission, limits);
    }

    public void setJobBoostMechanic(String slot, Set<String> jobs, double xpMultiplier, double moneyMultiplier,
        double perkChanceMultiplier, int minLevel, int minPrestige, JobBoostMechanic.BlockFilter blockFilter,
        Set<String> actionFilter, JobBoostMechanic.StackMode stackMode, double cap, MechanicLimits limits) {
        this.jobBoostMechanic = new JobBoostMechanic(slot, jobs, xpMultiplier, moneyMultiplier, perkChanceMultiplier,
            minLevel, minPrestige, blockFilter, actionFilter, stackMode, cap, limits);
    }

    public void setJobTriggerMechanic(String slot, List<JobTriggerMechanic.Trigger> triggers, MechanicLimits limits) {
        this.jobTriggerMechanic = new JobTriggerMechanic(slot, triggers, limits);
    }

    public static void registerListeners(NexoAddon plugin) {

        registerListener(new AutoCatch.AutoCatchListener(), plugin);

        registerListener(new BigMining.BigMiningListener(), plugin);
        registerListener(new BlockAura.BlockAuraListener(), plugin);
        registerListener(new BottledExp.BottledExpListener(), plugin);

        registerListener(new Dash.DashListener(), plugin);
        registerListener(new Decay.DecayListener(), plugin);
        registerListener(new DropExperience.DropExperienceListener(), plugin);

        registerListener(new Enchantify.EnchantifyListener(), plugin);

        registerListener(new GlassBreaker.GlassBreakerListener(), plugin);

        registerListener(new Infested.InfestedListener(), plugin);
        registerListener(new InventoryType.InventoryTypeListener(), plugin);

        registerListener(new KillMessage.KillMessageListener(), plugin);


        registerListener(new MiningTools.MiningToolsListener(), plugin);

        registerListener(new UniqueId.UniqueIdListener(), plugin);

        registerListener(new Remember.RememberListener(), plugin);
        registerListener(new Repair.RepairListener(), plugin);

        registerListener(new ShiftBlock.ShiftBlockListener(), plugin);
        registerListener(new SpawnerBreak.SpawnerBreakListener(), plugin);
        registerListener(new Stackable.StackableListener(), plugin);

        registerListener(new Telekinesis.TelekinesisListener(), plugin);
        registerListener(new Timber.TimberListener(), plugin);

        registerListener(new Unstackable.UnstackableListener(), plugin);

        registerListener(new Signal.SignalListener(), plugin);
        registerListener(new zone.vao.nexoAddon.items.furniture.FurnitureAbilityListener(), plugin);
        registerListener(new VeinMiner.VeinMinerListener(), plugin);
        registerListener(new SandSmelt.SandSmeltListener(), plugin);
        registerListener(new InfiniteUseListener(), plugin);
        registerListener(new InfiniteCompatibility(plugin), plugin);
        registerListener(new InfiniteBucketListener(), plugin);
        registerListener(new InfiniteDeferredListener(), plugin);
        registerListener(new InfiniteTntListener(), plugin);
        registerListener(new InfiniteShears.InfiniteShearsListener(), plugin);
        registerListener(new InfiniteFluidBucket.InfiniteFluidBucketListener(), plugin);
        registerListener(new WideHoe.WideHoeListener(), plugin);

        Magnet.MagnetListener magnetListener = new Magnet.MagnetListener();
        registerListener(magnetListener, plugin);
        Magnet.MagnetListener.startMagnetTask();

        registerListener(new GrapplingHook.GrapplingHookListener(), plugin);
        registerListener(new MobPullMechanic.MobPullListener(), plugin);
        registerListener(new zone.vao.nexoAddon.capture.MobCaptureListener((NexoAddon) plugin), plugin);
        registerListener(new BlockLocatorListener(), plugin);

        SpiderMan.SpiderManListener spiderManListener = new SpiderMan.SpiderManListener();
        registerListener(spiderManListener, plugin);
        SpiderMan.SpiderManListener.startClimbTask();

        registerListener(new OnHitMechanic.OnHitMechanicListener(), plugin);
        registerListener(new AreaMiningMechanic.AreaMiningMechanicListener(), plugin);
        registerListener(new AreaHarvestListener(), plugin);
        registerListener(new NexoHarvestingBreakListener(), plugin);
        registerListener(new SingleHarvestListener(), plugin);
        registerListener(new AutoReplantListener(), plugin);
        var passiveEffects = new PassiveEffectMechanic.PassiveEffectMechanicListener();
        plugin.setPassiveEffects(passiveEffects);
        registerListener(passiveEffects, plugin);
        passiveEffects.reload();
        var materialCounter = new MaterialCounterListener();
        plugin.setMaterialCounter(materialCounter);
        registerListener(materialCounter, plugin);
        materialCounter.reload();
        registerListener(new ConsumableMechanic.ConsumableMechanicListener(), plugin);
        registerListener(new AreaAbilityMechanic.AreaAbilityMechanicListener(), plugin);
        registerListener(new TeleportMechanic.TeleportMechanicListener(), plugin);
        registerListener(new BeamMechanic.BeamMechanicListener(), plugin);
        registerListener(new ParticleAuraMechanic.ParticleAuraMechanicListener(), plugin);
        registerListener(new ProjectileMechanic.ProjectileMechanicListener(), plugin);
        ProjectileMechanic.ProjectileMechanicListener.startProjectileTask();
        registerListener(new ShapeWaveMechanic.ShapeWaveMechanicListener(), plugin);
        registerListener(new BowMechanic.BowMechanicListener(), plugin);
        registerListener(new DashMechanic.DashMechanicListener(), plugin);
        var extraJumps = new ExtraJumpListener();
        plugin.setExtraJumps(extraJumps);
        registerListener(extraJumps, plugin);
        extraJumps.start(plugin);
        DashMechanic.DashMechanicListener.startRechargeTask();
        registerListener(new BlockTriggerLaunchMechanic.BlockTriggerLaunchMechanicListener(), plugin);
        registerListener(new WitherSkullMechanic.WitherSkullMechanicListener(), plugin);
        registerListener(new ThorMechanic.ThorMechanicListener(), plugin);
        registerListener(new BetterMineMechanic.BetterMineMechanicListener(), plugin);
        registerListener(new BlockTransformMechanic.BlockTransformMechanicListener(), plugin);
        registerListener(new BlockStateListener(), plugin);
        registerListener(new TemporaryBlocksListener(plugin, plugin.getTemporaryBlocks()), plugin);
        var lavaWalk = new LavaWalkListener(plugin, plugin.getTemporaryBlocks());
        plugin.setLavaWalk(lavaWalk);
        registerListener(lavaWalk, plugin);
        registerListener(new SpecialSpongeListener(plugin), plugin);
        registerListener(new ToolPlaceGuard(), plugin);
        registerListener(new ItemSealListener(), plugin);
        var builderWand = new BuilderWandListener();
        plugin.setBuilderWand(builderWand);
        registerListener(builderWand, plugin);
        builderWand.start(plugin);
        registerListener(new RandomPlaceListener(), plugin);
        registerListener(new AreaPlantListener(), plugin);
        var measure = new MeasureListener();
        plugin.setMeasure(measure);
        registerListener(measure, plugin);
        measure.start(plugin);
        for (SealType sealType : SealTypes.all()) registerListener(sealType.listener(), plugin);
        registerListener(new InventoryTransformMechanic.InventoryTransformMechanicListener(), plugin);
        registerListener(new ContainerSortMechanic.ContainerSortMechanicListener(), plugin);
        registerListener(new zone.vao.nexoAddon.items.storage.ItemStorageListener(), plugin);
        registerListener(new zone.vao.nexoAddon.items.biomes.BiomeLocatorListener(), plugin);
        registerListener(new DurabilityRegenMechanic.DurabilityRegenMechanicListener(), plugin);
        registerListener(new EventTriggerMechanic.EventTriggerMechanicListener(), plugin);
        DamageGuardListener damageGuard = new DamageGuardListener();
        plugin.setDamageGuard(damageGuard);
        registerListener(damageGuard, plugin);
        var lifeSteal = new LifeSteal.LifeStealListener(damageGuard);
        plugin.setLifeSteals(lifeSteal);
        registerListener(lifeSteal, plugin);
        var projectileReflect = new ProjectileReflectListener();
        plugin.setProjectileReflect(projectileReflect);
        registerListener(projectileReflect, plugin);
        registerListener(new EffectResistanceListener(), plugin);
        registerListener(new IncomingDamageListener(damageGuard), plugin);
        var shields = new AbsorptionShieldManager();
        plugin.setAbsorptionShields(shields);
        registerListener(shields, plugin);
        plugin.getServer().getOnlinePlayers().forEach(shields::recover);
        registerListener(new AbsorptionShieldListener(shields), plugin);
        var chargedAbilities = new ChargedAbilityListener(damageGuard, shields);
        plugin.setChargedAbilities(chargedAbilities);
        registerListener(chargedAbilities, plugin);
        var lowHealth = new LowHealthTriggerListener(damageGuard, shields);
        plugin.setLowHealthTriggers(lowHealth);
        registerListener(lowHealth, plugin);
        plugin.getServer().getOnlinePlayers().forEach(lowHealth::recover);
        var reactive = new ReactiveEffectListener(damageGuard);
        plugin.setReactiveEffects(reactive);
        registerListener(reactive, plugin);
        var retaliation = new RetaliationPulseListener(damageGuard);
        plugin.setRetaliationPulses(retaliation);
        registerListener(retaliation, plugin);
        var hitCombos = new HitComboListener(damageGuard);
        plugin.setHitCombos(hitCombos);
        registerListener(hitCombos, plugin);
        var meleeHits = new ConfirmedMeleeHits(damageGuard);
        plugin.setMeleeHits(meleeHits);
        registerListener(meleeHits, plugin);
        var bleeding = new BleedingListener(meleeHits);
        plugin.setBleeding(bleeding);
        registerListener(bleeding, plugin);
        var doubleStrike = new DoubleStrikeListener(meleeHits);
        plugin.setDoubleStrike(doubleStrike);
        registerListener(doubleStrike, plugin);
        var recovery = new CombatRecoveryListener(damageGuard);
        plugin.setCombatRecovery(recovery);
        registerListener(recovery, plugin);
        plugin.getServer().getOnlinePlayers().forEach(recovery::recover);
        var hunger = new HungerEfficiencyListener();
        plugin.setHungerEfficiency(hunger);
        registerListener(hunger, plugin);
        final var foodRegen = new FoodRegenListener();
        plugin.setFoodRegen(foodRegen);
        registerListener(foodRegen, plugin);
        final var placedBlocks = new PlacedBlockTracker();
        registerListener(placedBlocks, plugin);
        final var bonusLoot = new BonusLootListener(placedBlocks);
        plugin.setBonusLoot(bonusLoot);
        registerListener(bonusLoot, plugin);
        bonusLoot.reload(plugin.getMechanics().values());
        var airSupply = new AirSupplyListener();
        plugin.setAirSupply(airSupply);
        registerListener(airSupply, plugin);
        registerListener(new MobWardListener(), plugin);
        final var periodicBoon = new PeriodicBoonListener();
        plugin.setPeriodicBoon(periodicBoon);
        registerListener(periodicBoon, plugin);
        final var piercingStrike = new PiercingStrikeListener(meleeHits);
        plugin.setPiercingStrike(piercingStrike);
        registerListener(piercingStrike, plugin);
        registerListener(new FishingBoostListener(), plugin);
        registerListener(new TotemMechanic.TotemMechanicListener(), plugin);
        registerListener(new GrowthMechanic.GrowthMechanicListener(), plugin);
        registerListener(new ModeSwitchMechanic.ModeSwitchMechanicListener(), plugin);
        registerListener(new PortableInventoryMechanic.PortableInventoryMechanicListener(), plugin);
        TotemMechanic.TotemMechanicListener.startLoreInitTask();
        // Lyndara-JobSystem (optional): hooks first so config validation can check job names.
        JobBoostMechanic.registerHook(plugin);
        JobTriggerMechanic.registerHook(plugin);
    }

    private static void registerListener(Listener listener, NexoAddon plugin) {
        plugin.getServer().getPluginManager().registerEvents(listener, plugin);
    }
}
