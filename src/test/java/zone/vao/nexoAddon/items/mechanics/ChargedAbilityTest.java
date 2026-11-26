package zone.vao.nexoAddon.items.mechanics;

import static org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK;
import static org.bukkit.event.entity.EntityDamageEvent.DamageCause.FIRE;
import static org.bukkit.event.entity.EntityDamageEvent.DamageCause.MAGIC;
import static org.bukkit.event.entity.EntityDamageEvent.DamageCause.PROJECTILE;
import static org.bukkit.event.entity.EntityDamageEvent.DamageCause.THORNS;
import static org.bukkit.inventory.EquipmentSlot.FEET;
import static org.bukkit.inventory.EquipmentSlot.HAND;
import static org.bukkit.inventory.EquipmentSlot.HEAD;
import static org.bukkit.inventory.EquipmentSlot.OFF_HAND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static zone.vao.nexoAddon.items.mechanics.ChargedAbilityMechanic.Ability;
import static zone.vao.nexoAddon.items.mechanics.ChargedAbilityMechanic.Kind;
import static zone.vao.nexoAddon.items.mechanics.ChargedAbilityMechanic.validateDefinitions;

import com.nexomc.nexo.api.events.custom_block.NexoBlockBreakEvent;
import com.nexomc.nexo.mechanics.custom_block.CustomBlockMechanic;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;

class ChargedAbilityTest {
    private static final PotionEffectType HASTE = IncomingDamageListenerTest.EFFECT;
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, ChargedAbilityMechanic> configs = new HashMap<>();
    private final Map<String, Set<String>> memberships = new HashMap<>();
    private final Map<Block, Material> blocks = new IdentityHashMap<>();
    private final Map<Block, String> blockIds = new IdentityHashMap<>();
    private final List<Runnable> queued = new ArrayList<>();
    private final List<PotionEffect> applied = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private final List<EntityDamageEvent> settled = new ArrayList<>();
    private final Map<UUID, Map<NamespacedKey, Object>> persisted = new HashMap<>();
    private Player player;
    private ChargedAbilityListener listener;
    private BiPredicate<Player, PotionEffect> effect;
    private int cancellations;
    private long now;

    @BeforeEach void setup() {
        when(HASTE.getEffectCategory()).thenReturn(PotionEffectType.Category.BENEFICIAL);
        now = 1000;
        player = player(equipment);
        effect = (p, e) -> true;
        listener = listener();
        equip("pick", HAND);
    }

    private Player player(Map<EquipmentSlot, ItemStack> equipment) {
        Player player = mock(Player.class);
        UUID uuid = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getType()).thenReturn(EntityType.PLAYER);
        when(player.isOnline()).thenReturn(true); when(player.isValid()).thenReturn(true); when(player.getHealth()).thenReturn(20.0);
        PlayerInventory inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(call -> equipment.get(call.getArgument(0)));
        World world = mock(World.class); when(world.getName()).thenReturn("farmwelt"); when(player.getWorld()).thenReturn(world);
        Map<NamespacedKey, Object> data = new HashMap<>(); persisted.put(uuid, data);
        PersistentDataContainer pdc = mock(PersistentDataContainer.class, call -> switch (call.getMethod().getName()) {
            case "get" -> data.get(call.getArgument(0));
            case "set" -> { data.put(call.getArgument(0), call.getArgument(2)); yield null; }
            case "remove" -> { data.remove(call.getArgument(0)); yield null; }
            default -> RETURNS_DEFAULTS.answer(call);
        });
        when(player.getPersistentDataContainer()).thenReturn(pdc);
        return player;
    }

    private ChargedAbilityListener listener() {
        return new ChargedAbilityListener(ids::get, configs::get, memberships::get, blockIds::get,
            (p, task) -> { queued.add(task); return () -> cancellations++; },
            (p, e) -> { applied.add(e); return effect.test(p, e); }, () -> now, warnings::add, settled::add);
    }

    private ItemStack equip(String id, EquipmentSlot slot) {
        ItemStack item = mock(ItemStack.class); when(item.getType()).thenReturn(Material.STICK); when(item.getAmount()).thenReturn(1);
        ids.put(item, id); equipment.put(slot, item); return item;
    }

    private YamlConfiguration yaml(int threshold, String... on) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("id", "miner_haste"); yaml.set("slot", "any"); yaml.set("threshold", threshold);
        yaml.set("triggers", Arrays.stream(on).map(kind -> Map.of("event", kind)).toList());
        yaml.set("action.type", "effects");
        yaml.set("action.effects", List.of(Map.of("type", "HASTE", "amplifier", 0, "duration", 5)));
        return yaml;
    }

    private ChargedAbilityMechanic parse(YamlConfiguration yaml) {
        return ChargedAbilityMechanic.fromSection(yaml, Set.of("crystal_ore")::contains,
            name -> name.equals("HASTE") ? HASTE : null, Set.of(Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE, Material.STONE, Material.NOTE_BLOCK)::contains);
    }

    private void config(int threshold, String... on) { configs.put("pick", parse(yaml(threshold, on))); }
    private int charges() { return listener.charges(player, "miner_haste"); }
    private void flush() {
        List<Runnable> tasks = new ArrayList<>(queued); queued.clear();
        tasks.forEach(Runnable::run); // deliberately execute cancelled callbacks too: session guards must reject them
    }

    private Block block(Material material, String id) {
        Block block = mock(Block.class); blocks.put(block, material); if (id != null) blockIds.put(block, id);
        when(block.getType()).thenAnswer(call -> blocks.get(block)); return block;
    }

    private BlockBreakEvent breaking(Block block, Player player, boolean removed) {
        BlockBreakEvent event = mock(BlockBreakEvent.class);
        when(event.getBlock()).thenReturn(block); when(event.getPlayer()).thenReturn(player);
        listener.onBreak(event); if (removed) blocks.put(block, Material.AIR); return event;
    }

    private BlockBreakEvent breaking() { return breaking(block(Material.DIAMOND_ORE, null), player, true); }

    private LivingEntity mob(EntityType type) {
        LivingEntity entity = mock(LivingEntity.class); when(entity.getType()).thenReturn(type); return entity;
    }

    private EntityDamageEvent damage(LivingEntity victim, Entity attacker, double amount, EntityDamageEvent.DamageCause cause) {
        EntityDamageEvent event;
        if (attacker != null) {
            EntityDamageByEntityEvent hit = mock(EntityDamageByEntityEvent.class); when(hit.getDamager()).thenReturn(attacker); event = hit;
        } else event = mock(EntityDamageEvent.class);
        when(event.getEntity()).thenReturn(victim); when(event.getFinalDamage()).thenReturn(amount); when(event.getCause()).thenReturn(cause);
        listener.onDamage(event); return event;
    }

    private boolean cooldown() { return PersistentCooldowns.active(player, PersistentCooldowns.key("charged_ability", "miner_haste"), now); }

    @Test void harvestAttemptsCountOnlyConfirmedReceiptsEvenAfterReplantAndRedispatch() {
        config(10, "block_break");
        Block crop = block(Material.WHEAT, null);
        var success = new HarvestContext.BreakAttempt(crop, player);
        listener.onBreak(success); listener.onBreak(success);
        success.succeed(); // the same material may already be replanted when the batch runs
        var cancelled = new HarvestContext.BreakAttempt(block(Material.WHEAT, null), player);
        listener.onBreak(cancelled); cancelled.setCancelled(true);
        var externallyRemoved = new HarvestContext.BreakAttempt(crop, player);
        listener.onBreak(externallyRemoved);
        flush(); assertEquals(1, charges());
        listener.onBreak(success); flush(); assertEquals(1, charges());
    }

    @Test void nativeSingleReplantKeepsExactlyOneOriginalHarvestCharge() {
        config(10, "block_break");
        Block crop = block(Material.WHEAT, null);
        BlockBreakEvent event = breaking(crop, player, false);
        HarvestContext.confirm(event); // native drop event proves removal before immediate age-zero replant
        listener.onBreak(event); flush(); assertEquals(1, charges());
        listener.onBreak(event); flush(); assertEquals(1, charges());
    }

    @Test void thresholdThirtyTriggersExistingEffectExactlyOnceAndDebitsAfterSuccess() {
        config(30, "block_break");
        for (int i = 0; i < 29; i++) breaking();
        assertEquals(1, queued.size()); flush(); assertEquals(29, charges()); assertTrue(applied.isEmpty());
        breaking(); flush(); assertEquals(0, charges()); assertEquals(1, applied.size());
        PotionEffect buff = applied.get(0); assertEquals(HASTE, buff.getType()); assertEquals(100, buff.getDuration()); assertEquals(0, buff.getAmplifier());
    }

    @Test void severalThresholdsInOneBatchAndThresholdOneDoNotLoseValidEvents() {
        config(2, "block_break");
        for (int i = 0; i < 7; i++) breaking();
        flush(); assertEquals(3, applied.size()); assertEquals(1, charges());
        configs.put("pick", parse(yaml(1, "block_break"))); listener.reload();
        breaking(); breaking(); flush(); assertEquals(5, applied.size()); assertEquals(0, charges());
    }

    @Test void vanillaAndExactNexoBlockFiltersNeverMatchEachOthersCarrier() {
        var yaml = yaml(10, "block_break"); yaml.set("triggers", List.of(Map.of("event", "block_break", "blocks", List.of("NOTE_BLOCK", "nexo:crystal_ore"))));
        configs.put("pick", parse(yaml));
        breaking(block(Material.NOTE_BLOCK, null), player, true);
        breaking(block(Material.NOTE_BLOCK, "crystal_ore"), player, true);
        breaking(block(Material.NOTE_BLOCK, "other_ore"), player, true);
        breaking(block(Material.NOTE_BLOCK, "Crystal_ore"), player, true);
        breaking(block(Material.DIAMOND_ORE, null), player, true);
        flush(); assertEquals(2, charges());
    }

    @Test void nexoNativeBreakAndBukkitBreakOfSameBlockOnlyCountOnce() {
        config(10, "block_break");
        Block block = block(Material.NOTE_BLOCK, "crystal_ore");
        BlockBreakEvent vanilla = breaking(block, player, false);
        NexoBlockBreakEvent nexo = mock(NexoBlockBreakEvent.class);
        CustomBlockMechanic mechanic = mock(CustomBlockMechanic.class); when(mechanic.getItemID()).thenReturn("crystal_ore");
        when(nexo.getBlock()).thenReturn(block); when(nexo.getPlayer()).thenReturn(player); when(nexo.getMechanic()).thenReturn(mechanic);
        listener.onNexoBreak(nexo); listener.onNexoBreak(nexo); listener.onBreak(vanilla);
        blocks.put(block, Material.AIR); flush(); assertEquals(1, charges());
    }

    @Test void cancelledOrUnremovedBlocksAndDuplicateDispatchCannotCharge() {
        config(10, "block_break");
        BlockBreakEvent cancelled = breaking(); when(cancelled.isCancelled()).thenReturn(true);
        breaking(block(Material.DIAMOND_ORE, null), player, false);
        BlockBreakEvent success = breaking(); listener.onBreak(success);
        flush(); assertEquals(1, charges());
        listener.onBreak(success); assertTrue(queued.isEmpty());
    }

    @Test void lateUncancellationCountsOnlyWhenTheBlockWasActuallyRemoved() {
        config(10, "block_break");
        Block block = block(Material.DIAMOND_ORE, null);
        BlockBreakEvent event = mock(BlockBreakEvent.class); when(event.getBlock()).thenReturn(block); when(event.getPlayer()).thenReturn(player);
        when(event.isCancelled()).thenReturn(true); listener.onBreak(event);
        when(event.isCancelled()).thenReturn(false); blocks.put(block, Material.AIR); flush(); assertEquals(1, charges());
    }

    @Test void overlappingTriggersAndManySourcesOfSameAbilityCountAnEventOnce() {
        var yaml = yaml(10, "block_break", "block_break"); var shared = parse(yaml); configs.put("pick", shared);
        equip("pick", OFF_HAND);
        configs.put("helmet", new ChargedAbilityMechanic("armor_head", shared.ability(), MechanicLimits.NONE, List.of())); equip("helmet", HEAD);
        breaking(); flush(); assertEquals(1, charges());
    }

    @Test void distinctAbilityIdsAndPlayersHaveIndependentChargeCounters() {
        var shared = parse(yaml(10, "block_break")); configs.put("pick", shared);
        var second = new Ability("second", shared.ability().triggers(), 10, 0, false, shared.ability().effects());
        configs.put("other", new ChargedAbilityMechanic("offhand", second, MechanicLimits.NONE, List.of())); equip("other", OFF_HAND);
        Player other = player(new EnumMap<>(equipment));
        breaking(); breaking(block(Material.DIAMOND_ORE, null), other, true); flush();
        assertEquals(1, charges()); assertEquals(1, listener.charges(player, "second"));
        assertEquals(1, listener.charges(other, "miner_haste")); assertEquals(1, listener.charges(other, "second"));
    }

    @Test void damageCountsOnlyFinalPositiveFiniteNonCancelledDamage() {
        config(10, "damage");
        for (double invalid : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) damage(player, null, invalid, FIRE);
        EntityDamageEvent cancelled = damage(player, null, 4, FIRE); when(cancelled.isCancelled()).thenReturn(true);
        EntityDamageEvent zero = damage(player, null, 4, FIRE); when(zero.getFinalDamage()).thenReturn(0.0);
        EntityDamageEvent valid = damage(player, null, 4, FIRE); listener.onDamage(valid);
        flush(); assertEquals(1, charges()); assertTrue(settled.contains(valid));
    }

    @Test void lateDamageChangesAreUsedAndNoDamageTargetIsReplacedByUnrelatedHealthChanges() {
        config(10, "damage");
        EntityDamageEvent event = damage(player, null, 0, FIRE);
        when(event.isCancelled()).thenReturn(true); when(event.isCancelled()).thenReturn(false); when(event.getFinalDamage()).thenReturn(3.0);
        // Like event_trigger.on_damage, use settled event data, not deltas shared by multiple hits/heals.
        when(player.getHealth()).thenReturn(20.0);
        flush(); assertEquals(1, charges());
    }

    @Test void outgoingTargetFiltersDamageMinimumAndCausesIncludeProjectileShooter() {
        var yaml = yaml(10, "hit"); yaml.set("triggers", List.of(Map.of("event", "hit", "targets", List.of("ZOMBIE"), "causes", List.of("ENTITY_ATTACK", "PROJECTILE"), "min_damage", 2)));
        configs.put("pick", parse(yaml));
        damage(mob(EntityType.ZOMBIE), player, 2, ENTITY_ATTACK);
        damage(mob(EntityType.COW), player, 5, ENTITY_ATTACK);
        damage(mob(EntityType.ZOMBIE), player, 1, ENTITY_ATTACK);
        damage(mob(EntityType.ZOMBIE), player, 5, THORNS);
        Projectile arrow = mock(Projectile.class); when(arrow.getShooter()).thenReturn(player);
        damage(mob(EntityType.ZOMBIE), arrow, 3, PROJECTILE);
        damage(player, player, 3, ENTITY_ATTACK);
        flush(); assertEquals(2, charges());
    }

    @Test void outgoingCancelledAndZeroDamageHitsCannotCharge() {
        config(10, "hit");
        var cancelled = damage(mob(EntityType.ZOMBIE), player, 3, ENTITY_ATTACK); when(cancelled.isCancelled()).thenReturn(true);
        damage(mob(EntityType.ZOMBIE), player, 0, ENTITY_ATTACK);
        flush(); assertEquals(0, charges());
    }

    @Test void incomingTargetFilterMeansAttackerAndRejectsEnvironmentalDamageWhenSet() {
        var yaml = yaml(10, "damage"); yaml.set("triggers", List.of(Map.of("event", "damage", "targets", List.of("ZOMBIE")))); configs.put("pick", parse(yaml));
        damage(player, mob(EntityType.ZOMBIE), 3, ENTITY_ATTACK);
        damage(player, mob(EntityType.COW), 3, ENTITY_ATTACK);
        damage(player, null, 3, FIRE);
        flush(); assertEquals(1, charges());
    }

    @Test void failedActionPreservesCappedChargesAndNeverSchedulesRetries() {
        var yaml = yaml(2, "block_break"); yaml.set("cooldown", 10); configs.put("pick", parse(yaml)); effect = (p, e) -> false;
        for (int i = 0; i < 20; i++) breaking();
        flush(); assertEquals(2, charges()); assertEquals(1, applied.size()); assertTrue(queued.isEmpty()); assertFalse(cooldown());
        flush(); assertEquals(1, applied.size());
        effect = (p, e) -> true; breaking(); flush(); assertEquals(0, charges()); assertEquals(2, applied.size()); assertTrue(cooldown());
    }

    @Test void effectExceptionsReleaseRecursionGuardAndDoNotConsumeOrRetry() {
        config(1, "block_break"); effect = (p, e) -> { throw new IllegalStateException("blocked"); };
        breaking(); flush(); assertEquals(1, charges()); assertTrue(queued.isEmpty()); assertFalse(cooldown()); assertEquals(1, warnings.size());
        breaking(); flush(); assertEquals(1, warnings.size()); assertEquals(2, applied.size());
        effect = (p, e) -> true; breaking(); flush(); assertEquals(0, charges()); assertEquals(3, applied.size());
    }

    @Test void partialMultiEffectSuccessConsumesOnceButTotalRejectionDoesNot() {
        var yaml = yaml(1, "block_break"); yaml.set("action.effects", List.of(Map.of("type", "HASTE", "amplifier", 0, "duration", 5), Map.of("type", "HASTE", "amplifier", 1, "duration", 5)));
        configs.put("pick", parse(yaml));
        effect = (p, e) -> e.getAmplifier() == 1;
        breaking(); flush(); assertEquals(2, applied.size()); assertEquals(0, charges());
        effect = (p, e) -> false; breaking(); flush(); assertEquals(1, charges());
    }

    @Test void ownSynchronousDamageAndBlockFollowupsCannotChargeEvenAnotherAbility() {
        config(1, "block_break");
        var reactive = yaml(1, "damage", "hit"); reactive.set("id", "reaction"); configs.put("reactive", parse(reactive)); equip("reactive", OFF_HAND);
        effect = (p, e) -> {
            breaking(); damage(player, null, 5, MAGIC); damage(mob(EntityType.ZOMBIE), player, 5, ENTITY_ATTACK); return true;
        };
        breaking(); flush(); assertEquals(1, applied.size()); assertEquals(0, charges()); assertEquals(0, listener.charges(player, "reaction")); assertTrue(queued.isEmpty());
    }

    @Test void cooldownStartsOnSuccessAndNeitherEquipSwitchNorRelogReloadOrReplacementBypassIt() {
        var yaml = yaml(1, "block_break"); yaml.set("cooldown", "10s"); configs.put("pick", parse(yaml));
        breaking(); flush(); assertTrue(cooldown());
        equipment.clear(); equip("pick", OFF_HAND); breaking(); flush(); assertEquals(1, applied.size());
        PlayerQuitEvent quit = mock(PlayerQuitEvent.class); when(quit.getPlayer()).thenReturn(player); listener.onQuit(quit);
        listener.reload(); listener.close(); listener = listener();
        breaking(); flush(); assertEquals(1, applied.size()); assertEquals(0, charges());
        now = 11000; breaking(); flush(); assertEquals(2, applied.size());
    }

    @Test void eventsObservedDuringCooldownDoNotChargeAfterCooldownExpires() {
        var yaml = yaml(1, "block_break"); yaml.set("cooldown", 10); configs.put("pick", parse(yaml));
        breaking(); flush(); now = 10999; breaking(); now = 11001; flush(); assertEquals(1, applied.size());
        breaking(); flush(); assertEquals(2, applied.size());
    }

    @Test void optionalChargingDuringCooldownCapsAtThresholdAndNeedsANewEventAfterExpiry() {
        var yaml = yaml(2, "block_break"); yaml.set("cooldown", 10); yaml.set("charge_during_cooldown", true); configs.put("pick", parse(yaml));
        breaking(); breaking(); flush(); assertTrue(cooldown());
        for (int i = 0; i < 20; i++) breaking(); flush(); assertEquals(2, charges()); assertEquals(1, applied.size());
        now = 11000; flush(); assertEquals(1, applied.size());
        breaking(); flush(); assertEquals(2, applied.size()); assertEquals(0, charges());
    }

    @Test void equippedStateAndSharedSetWorldConditionsAreRequiredAtObservationAndSettlement() {
        var yaml = yaml(10, "block_break"); yaml.set("slot", "offhand"); yaml.set("worlds.allow", List.of("farmwelt"));
        yaml.set("conditions.sets", List.of(Map.of("set", "miner", "min_parts", 2)));
        configs.put("pick", parse(yaml)); breaking(); flush(); assertEquals(0, charges());
        equip("pick", OFF_HAND); equip("helmet", HEAD); memberships.put("helmet", Set.of("miner"));
        equip("boots", FEET); memberships.put("boots", Set.of("miner"));
        breaking(); equipment.remove(HEAD); flush(); assertEquals(0, charges());
        equip("helmet", HEAD); breaking(); flush(); assertEquals(1, charges());
        when(player.getWorld().getName()).thenReturn("event"); breaking(); flush(); assertEquals(1, charges());
        when(player.getWorld().getName()).thenReturn("farmwelt");
        breaking(); equipment.remove(OFF_HAND); flush(); assertEquals(1, charges());
        equip("pick", OFF_HAND); breaking(); flush(); assertEquals(2, charges());
    }

    @Test void unequipPausesAndKeepsChargesButDeathLogoutAndReloadResetThemAndInvalidateCallbacks() {
        config(10, "block_break"); breaking(); flush(); assertEquals(1, charges());
        equipment.clear(); breaking(); flush(); assertEquals(1, charges());
        equip("pick", HAND); breaking(); flush(); assertEquals(2, charges());
        breaking(); PlayerDeathEvent death = mock(PlayerDeathEvent.class); when(death.getEntity()).thenReturn(player); listener.onDeath(death);
        flush(); assertEquals(0, charges()); assertEquals(1, cancellations);
        breaking(); flush(); assertEquals(1, charges());
        breaking(); PlayerQuitEvent quit = mock(PlayerQuitEvent.class); when(quit.getPlayer()).thenReturn(player); listener.onQuit(quit);
        flush(); assertEquals(0, charges()); assertEquals(2, cancellations);
        breaking(); listener.reload(); flush(); assertEquals(0, charges()); assertEquals(3, cancellations);
    }

    @Test void configurationReplacementAndCloseDoNotRunStaleActions() {
        config(1, "block_break"); breaking(); configs.put("pick", parse(yaml(2, "block_break"))); flush(); assertTrue(applied.isEmpty());
        breaking(); listener.close(); flush(); assertEquals(0, charges()); assertTrue(applied.isEmpty());
        breaking(); flush(); assertTrue(queued.isEmpty());
    }

    @Test void successfulPotionCallbackMayResetStateButCannotEraseItsCooldownOrResurrectCharges() {
        var yaml = yaml(1, "block_break"); yaml.set("cooldown", 10); configs.put("pick", parse(yaml));
        effect = (p, e) -> { listener.reload(); return true; };
        breaking(); flush(); assertEquals(0, charges()); assertTrue(cooldown()); assertTrue(queued.isEmpty());
    }

    @Test void damagingOrNeutralEffectsCannotCreateDelayedChargeFeedback() {
        for (var category : List.of(PotionEffectType.Category.HARMFUL, PotionEffectType.Category.NEUTRAL)) {
            PotionEffectType unsafe = mock(PotionEffectType.class); when(unsafe.getEffectCategory()).thenReturn(category);
            var config = yaml(1, "damage");
            var error = assertThrows(IllegalArgumentException.class, () -> ChargedAbilityMechanic.fromSection(config, id -> false, name -> unsafe, material -> true));
            assertTrue(error.getMessage().contains("beneficial"));
        }
    }

    @Test void effectCallbackRemovingEquipmentPreventsStaleExecutionOfAnotherAbility() {
        config(1, "block_break");
        var other = yaml(1, "block_break"); other.set("id", "second"); configs.put("other", parse(other)); equip("other", OFF_HAND);
        effect = (p, e) -> { equipment.clear(); return true; };
        breaking(); flush(); assertEquals(1, applied.size()); assertEquals(0, listener.charges(player, "second"));
    }

    @Test void sharedPrerequisiteFailureCannotChargeButAnotherUsableSourceCan() {
        var definition = parse(yaml(10, "block_break"));
        MechanicLimits denied = mock(MechanicLimits.class); when(denied.isAllowedFor(player)).thenReturn(false);
        configs.put("pick", new ChargedAbilityMechanic("mainhand", definition.ability(), denied, List.of()));
        breaking(); flush(); assertEquals(0, charges());
        configs.put("other", new ChargedAbilityMechanic("offhand", definition.ability(), MechanicLimits.NONE, List.of())); equip("other", OFF_HAND);
        breaking(); flush(); assertEquals(1, charges()); verify(denied, atLeastOnce()).isAllowedFor(player);
    }

    @Test void conflictingDefinitionsDisableAllSourcesButDifferentSlotPrerequisitesAreAllowed() {
        Mechanics a = new Mechanics("a"), b = new Mechanics("b");
        a.setChargedAbilityMechanic(parse(yaml(10, "block_break")));
        var compatible = yaml(10, "block_break"); compatible.set("slot", "armor_head"); b.setChargedAbilityMechanic(parse(compatible));
        validateDefinitions(List.of(a, b), warnings::add); assertNotNull(a.getChargedAbilityMechanic()); assertNotNull(b.getChargedAbilityMechanic()); assertTrue(warnings.isEmpty());
        b.setChargedAbilityMechanic(parse(yaml(20, "block_break")));
        validateDefinitions(List.of(a, b), warnings::add); assertNull(a.getChargedAbilityMechanic()); assertNull(b.getChargedAbilityMechanic()); assertEquals(2, warnings.size());
    }

    @Test void invalidConfigurationNeverSilentlyWidensFiltersOrChangesThresholds() {
        List<Map.Entry<String, Object>> invalid = List.of(
            Map.entry("id", ""), Map.entry("id", 2), Map.entry("slot", "bag"), Map.entry("threshold", 0), Map.entry("threshold", -1), Map.entry("threshold", 1.5), Map.entry("threshold", "30"),
            Map.entry("cooldown", -1), Map.entry("cooldown", Double.NaN), Map.entry("charge_during_cooldown", "true"), Map.entry("uses", Map.of("max", 3)),
            Map.entry("triggers", List.of()), Map.entry("triggers", "block_break"), Map.entry("triggers", List.of(Map.of("event", "typo"))),
            Map.entry("triggers", List.of(Map.of("event", "block_break", "blocks", List.of("nexo:missing")))),
            Map.entry("triggers", List.of(Map.of("event", "block_break", "blocks", List.of("nexo:Crystal_ore")))),
            Map.entry("triggers", List.of(Map.of("event", "block_break", "blocks", List.of("AIR")))),
            Map.entry("triggers", List.of(Map.of("event", "hit", "targets", List.of("ITEM")))),
            Map.entry("triggers", List.of(Map.of("event", "damage", "causes", List.of("TYPO")))),
            Map.entry("triggers", List.of(Map.of("event", "hit", "targets", List.of()))),
            Map.entry("triggers", List.of(Map.of("event", "block_break", "targets", List.of("ZOMBIE")))),
            Map.entry("action.type", "commands"), Map.entry("action.effects", List.of()), Map.entry("action.effects", List.of(Map.of("type", "TYPO"))),
            Map.entry("action.effects", List.of(Map.of("type", "HASTE", "duration", 0))), Map.entry("conditions.sets", "miner"),
            Map.entry("worlds.allow", "farmwelt"), Map.entry("requires", "miner"));
        for (var bad : invalid) {
            var yaml = yaml(30, "block_break"); yaml.set(bad.getKey(), bad.getValue());
            assertThrows(IllegalArgumentException.class, () -> parse(yaml), bad.toString());
        }
    }

    @Test void shippedOreExampleParsesAndUsesThirtyBreaksAndExistingEffectSchema() throws Exception {
        try (var reader = new InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream("/examples/CHARGED_ABILITY_CONFIG_EXAMPLE.yml")), StandardCharsets.UTF_8)) {
            var yaml = YamlConfiguration.loadConfiguration(reader);
            var m = ChargedAbilityMechanic.fromSection(yaml.getConfigurationSection("erzrausch_spitzhacke.Mechanics.charged_ability"), id -> false,
                name -> name.equals("HASTE") ? HASTE : null, material -> material.name().endsWith("_ORE") || material == Material.ANCIENT_DEBRIS);
            assertEquals(30, m.ability().threshold()); assertEquals("miner_ore_haste", m.ability().id());
            assertEquals(Kind.BLOCK_BREAK, m.ability().triggers().get(0).on()); assertEquals(5, m.ability().effects().get(0).durationSeconds());
        }
    }

    @Test void shieldActionDebitsOnlyMeasuredAdditionalProtectionAndRejectedReactivationKeepsCharges() {
        var config = yaml(30, "block_break"); config.set("action", null);
        config.set("action.type", "absorption_shield"); config.set("action.points", 8); config.set("action.duration", "10s"); config.set("cooldown", 5);
        configs.put("pick", parse(config));
        var access = new AbsorptionShieldTest.FakeAccess();
        var shields = new AbsorptionShieldManager(access, () -> now, (p, task) -> () -> {});
        listener.attachShields(shields);
        for (int i = 0; i < 30; i++) breaking(); flush(); assertEquals(8, access.current); assertEquals(0, charges()); assertTrue(cooldown());
        now = 6000;
        for (int i = 0; i < 30; i++) breaking(); flush(); assertEquals(30, charges()); assertFalse(cooldown()); assertEquals(8, access.current);
        now = 11000; shields.refresh(player); assertEquals(0, access.current);
        breaking(); flush(); assertEquals(8, access.current); assertEquals(0, charges()); assertTrue(cooldown());
        equipment.clear(); shields.refresh(player); assertEquals(0, access.current);
        equip("pick", HAND); shields.refresh(player); assertEquals(0, access.current); assertTrue(cooldown());
    }

    @Test void shieldActionDeniedByCapacityDoesNotDebitChargesOrStartCooldown() {
        var config = yaml(1, "block_break"); config.set("action", null);
        config.set("action.type", "absorption_shield"); config.set("action.points", 8); config.set("action.duration", 10); config.set("cooldown", 10);
        configs.put("pick", parse(config));
        var access = new AbsorptionShieldTest.FakeAccess(); access.serverLimit = 0;
        var shields = new AbsorptionShieldManager(access, () -> now, (p, task) -> () -> {}); listener.attachShields(shields);
        breaking(); flush(); assertEquals(1, charges()); assertFalse(cooldown()); assertEquals(0, access.current); assertTrue(queued.isEmpty());
        access.serverLimit = 20; breaking(); flush(); assertEquals(0, charges()); assertTrue(cooldown()); assertEquals(8, access.current);
    }
}
