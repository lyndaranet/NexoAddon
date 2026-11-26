package zone.vao.nexoAddon.items.mechanics;

import static org.bukkit.inventory.EquipmentSlot.CHEST;
import static org.bukkit.inventory.EquipmentSlot.HAND;
import static org.bukkit.inventory.EquipmentSlot.HEAD;
import static org.bukkit.inventory.EquipmentSlot.OFF_HAND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Warden;
import org.bukkit.entity.Wither;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.BlockProjectileSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;

class ReactiveEffectTest {
    private static final PotionEffectType SLOW = IncomingDamageListenerTest.EFFECT;
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, ReactiveEffectMechanic> configs = new HashMap<>();
    private final Map<String, Set<String>> memberships = new HashMap<>();
    private final Map<NamespacedKey, Object> data = new HashMap<>();
    private final List<Runnable> watchers = new ArrayList<>();
    private final List<PotionEffect> effects = new ArrayList<>();
    private final List<LivingEntity> targets = new ArrayList<>();
    private Player player;
    private LivingEntity attacker;
    private World world;
    private double health;
    private long now;
    private int rolls;
    private boolean access, owned;
    private BiPredicate<LivingEntity, PotionEffect> apply;
    private ReactiveEffectListener listener;

    @BeforeEach void setup() {
        health = 20; now = 1000; access = owned = true;
        world = mock(World.class); when(world.getName()).thenReturn("world");
        player = living(Player.class, EntityType.PLAYER); when(player.isOnline()).thenReturn(true);
        when(player.getHealth()).thenAnswer(c -> health);
        var inventory = mock(PlayerInventory.class); when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(c -> equipment.get(c.getArgument(0)));
        var pdc = mock(PersistentDataContainer.class, c -> switch(c.getMethod().getName()) {
            case "get" -> data.get(c.getArgument(0));
            case "set" -> { data.put(c.getArgument(0), c.getArgument(2)); yield null; }
            case "remove" -> { data.remove(c.getArgument(0)); yield null; }
            default -> RETURNS_DEFAULTS.answer(c);
        });
        when(player.getPersistentDataContainer()).thenReturn(pdc);
        attacker = living(Zombie.class, EntityType.ZOMBIE);
        apply = (p, e) -> true; listener = listener();
        equip("frost", CHEST); configs.put("frost", parse(yaml()));
    }
    private <T extends LivingEntity> T living(Class<T> type, EntityType entityType) {
        T entity = mock(type); when(entity.getUniqueId()).thenReturn(UUID.randomUUID());
        when(entity.isValid()).thenReturn(true); when(entity.getHealth()).thenReturn(20.0);
        when(entity.getWorld()).thenReturn(world); when(entity.getType()).thenReturn(entityType); return entity;
    }
    private ReactiveEffectListener listener() {
        return new ReactiveEffectListener(ids::get, configs::get, id -> memberships.getOrDefault(id, Set.of()), i -> i,
            (p, task) -> { watchers.add(task); return () -> watchers.remove(task); },
            (target, effect) -> { targets.add(target); effects.add(effect); return apply.test(target, effect); },
            (p, t) -> access, t -> owned, () -> now, () -> { rolls++; return .5; }, event -> {}, error -> { throw new AssertionError(error); });
    }
    private ItemStack equip(String id, EquipmentSlot slot) {
        var item = mock(ItemStack.class); when(item.getAmount()).thenReturn(1); when(item.getType()).thenReturn(Material.LEATHER_CHESTPLATE);
        equipment.put(slot, item); ids.put(item, id); return item;
    }
    private YamlConfiguration yaml() {
        var y = new YamlConfiguration(); y.set("id", "frost"); y.set("slot", "armor_chest"); y.set("cooldown", "10s");
        y.set("effect.type", "SLOWNESS"); y.set("effect.amplifier", 0); y.set("effect.duration", 3); return y;
    }
    private ReactiveEffectMechanic parse(YamlConfiguration y) { return ReactiveEffectMechanic.fromSection(y, name -> name.equals("SLOWNESS") ? SLOW : null); }
    private EntityDamageByEntityEvent event(Entity source, EntityDamageEvent.DamageCause cause, double amount) {
        var event = mock(EntityDamageByEntityEvent.class); when(event.getEntity()).thenReturn(player); when(event.getDamager()).thenReturn(source);
        when(event.getCause()).thenReturn(cause); when(event.getFinalDamage()).thenReturn(amount); listener.onDamage(event); return event;
    }
    private EntityDamageByEntityEvent damage() { return event(attacker, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 2); }
    private void hit() { damage(); health -= 2; tick(); }
    private void tick() { new ArrayList<>(watchers).forEach(Runnable::run); }
    private boolean cooling() { return PersistentCooldowns.active(player, PersistentCooldowns.key("reactive_effect", "frost"), now); }

    @Test void meleeRequiresActualHealthLossAndAppliesConfiguredEffect() {
        damage(); assertTrue(effects.isEmpty()); health = 18; tick();
        assertEquals(List.of(attacker), targets); assertEquals(60, effects.getFirst().getDuration());
        assertEquals(0, effects.getFirst().getAmplifier()); assertTrue(cooling()); assertTrue(watchers.isEmpty());
    }
    @Test void nonAppliedCancelledBlockedAndAbsorbedHitsHaveNoCooldown() {
        damage(); tick(); assertTrue(effects.isEmpty());
        var event = damage(); when(event.isCancelled()).thenReturn(true); health -= 2; tick();
        event = damage(); when(event.getFinalDamage()).thenReturn(0.0); health -= 2; tick();
        damage(); tick(); assertTrue(effects.isEmpty()); assertFalse(cooling());
    }
    @Test void partiallyAbsorbedHitWithHealthLossWorks() { hit(); assertEquals(1, effects.size()); }
    @Test void livingProjectileShooterIsTargetAndProjectileNeedNotSurvive() {
        var projectile = mock(Arrow.class); when(projectile.getShooter()).thenReturn(attacker);
        event(projectile, EntityDamageEvent.DamageCause.PROJECTILE, 2); health -= 2; tick(); assertEquals(List.of(attacker), targets);
    }
    @Test void reflectedArrowCannotStartRetaliation() {
        var arrow = mock(Arrow.class); when(arrow.getShooter()).thenReturn(attacker);
        var pdc = ProjectileReflectTest.pdc(); when(arrow.getPersistentDataContainer()).thenReturn(pdc);
        pdc.set(ProjectileReflectListener.REFLECTOR, org.bukkit.persistence.PersistentDataType.STRING, attacker.getUniqueId().toString());
        event(arrow, EntityDamageEvent.DamageCause.PROJECTILE, 2); health -= 2; tick();
        assertTrue(effects.isEmpty()); assertFalse(cooling());
    }
    @Test void missingBlockDeadOfflineSelfAndRemoteShootersAreIgnored() {
        var projectile = mock(Arrow.class);
        event(projectile, EntityDamageEvent.DamageCause.PROJECTILE, 2); health -= 2; tick();
        when(projectile.getShooter()).thenReturn(mock(BlockProjectileSource.class));
        event(projectile, EntityDamageEvent.DamageCause.PROJECTILE, 2); health -= 2; tick();
        when(projectile.getShooter()).thenReturn(attacker); when(attacker.isDead()).thenReturn(true);
        event(projectile, EntityDamageEvent.DamageCause.PROJECTILE, 2); health -= 2; tick();
        when(projectile.getShooter()).thenReturn(player); event(projectile, EntityDamageEvent.DamageCause.PROJECTILE, 2); health -= 2; tick();
        owned = false; damage(); health -= 2; tick(); assertTrue(effects.isEmpty());
        owned = true; var p = living(Player.class, EntityType.PLAYER); var y = yaml(); y.set("targets.pvp", true); configs.put("frost", parse(y));
        event(p, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 1); health -= 1; tick(); assertTrue(effects.isEmpty());
    }
    @Test void environmentUnknownAndThornsNeverAcquireAnAttacker() {
        var e = mock(EntityDamageEvent.class); when(e.getEntity()).thenReturn(player); when(e.getFinalDamage()).thenReturn(2.0);
        listener.onDamage(e); health -= 2; tick();
        event(mock(Entity.class), EntityDamageEvent.DamageCause.ENTITY_ATTACK, 2); health -= 2; tick();
        event(attacker, EntityDamageEvent.DamageCause.THORNS, 2); health -= 2; tick(); assertTrue(effects.isEmpty());
    }
    @Test void targetAndProtectionAreRecheckedAfterDamage() {
        damage(); access = false; health -= 2; tick(); assertTrue(effects.isEmpty()); assertFalse(cooling());
        access = true; damage(); when(attacker.isValid()).thenReturn(false); health -= 2; tick(); assertTrue(effects.isEmpty());
        when(attacker.isValid()).thenReturn(true); damage(); owned = false; health -= 2; tick(); assertTrue(effects.isEmpty());
    }
    @Test void pvpDefaultsOffAndTamedAnimalsAlwaysExcluded() {
        var p = living(Player.class, EntityType.PLAYER); when(p.isOnline()).thenReturn(true);
        event(p, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 2); health -= 2; tick(); assertTrue(effects.isEmpty());
        var wolf = living(Wolf.class, EntityType.WOLF); when(wolf.isTamed()).thenReturn(true);
        event(wolf, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 2); health -= 2; tick(); assertTrue(effects.isEmpty());
        var y = yaml(); y.set("targets.pvp", true); configs.put("frost", parse(y));
        event(p, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 2); health -= 2; tick(); assertEquals(List.of(p), targets);
    }
    @Test void allowDenyAndVanillaBossFilters() {
        var y = yaml(); y.set("targets.allow", List.of("SKELETON")); configs.put("frost", parse(y)); hit(); assertTrue(effects.isEmpty());
        y.set("targets.allow", List.of("ZOMBIE")); y.set("targets.deny", List.of("ZOMBIE")); configs.put("frost", parse(y)); hit(); assertTrue(effects.isEmpty());
        configs.put("frost", parse(yaml())); attacker = living(Wither.class, EntityType.WITHER); hit(); assertTrue(effects.isEmpty());
        attacker = living(Warden.class, EntityType.WARDEN); hit(); assertEquals(1, effects.size()); // no invented boss classification
    }
    @Test void unsuccessfulImmuneOrCancelledApplicationDoesNotStartCooldown() {
        apply = (p, e) -> false; hit(); assertFalse(cooling());
        apply = (p, e) -> true; hit(); assertTrue(cooling()); assertEquals(2, effects.size());
    }
    @Test void duplicateEquipmentDispatchAndChanceRollOnlyOnce() {
        var y = yaml(); y.set("slot", "any"); y.set("chance", .6); var m = parse(y);
        equipment.clear(); equip("frost", HAND); equip("other", OFF_HAND); configs.put("frost", m); configs.put("other", m);
        var e = damage(); listener.onDamage(e); health -= 2; tick(); assertEquals(1, effects.size()); assertEquals(1, rolls);
    }
    @Test void failedRollDoesNotRerollOnSecondSource() {
        var y = yaml(); y.set("slot", "any"); y.set("chance", .4); var m = parse(y);
        equipment.clear(); equip("frost", HAND); equip("other", OFF_HAND); configs.put("frost", m); configs.put("other", m);
        hit(); assertTrue(effects.isEmpty()); assertEquals(1, rolls); assertFalse(cooling());
    }
    @Test void zeroChanceAndCooldownPreventAttempts() {
        var y = yaml(); y.set("chance", 0); configs.put("frost", parse(y)); hit(); assertTrue(effects.isEmpty());
        configs.put("frost", parse(yaml())); hit(); hit(); assertEquals(1, effects.size()); now += 10000; hit(); assertEquals(2, effects.size());
    }
    @Test void equipmentReplacementAndConfigReplacementInvalidateCapturedSource() {
        damage(); equip("frost", CHEST); health -= 2; tick(); assertTrue(effects.isEmpty());
        damage(); configs.put("frost", parse(yaml())); health -= 2; tick(); assertTrue(effects.isEmpty());
    }
    @Test void alternativeOriginalSourceCanStillExecute() {
        var y = yaml(); y.set("slot", "any"); var m = parse(y); equipment.clear(); equip("frost", HAND); equip("other", OFF_HAND);
        configs.put("frost", m); configs.put("other", m); damage(); equipment.remove(HAND); health -= 2; tick(); assertEquals(1, effects.size());
    }
    @Test void worldAndSetRequirementsAreRechecked() {
        var y = yaml(); y.set("worlds.allow", List.of("world")); configs.put("frost", parse(y));
        damage(); var other = mock(World.class); when(other.getName()).thenReturn("other"); when(player.getWorld()).thenReturn(other);
        health -= 2; tick(); assertTrue(effects.isEmpty()); when(player.getWorld()).thenReturn(world);
        y.set("conditions.sets", List.of(Map.of("set", "ice", "min_parts", 2, "slots", List.of("armor_chest", "armor_head"))));
        configs.put("frost", parse(y)); equip("hat", HEAD); memberships.put("frost", Set.of("ice")); memberships.put("hat", Set.of("ice"));
        damage(); equipment.remove(HEAD); health -= 2; tick(); assertTrue(effects.isEmpty());
    }
    @Test void synchronousCrossPlayerRetaliationsCannotEnqueueRecursion() {
        var otherListener = listener();
        apply = (p, e) -> {
            var nested = mock(EntityDamageByEntityEvent.class); when(nested.getEntity()).thenReturn(player);
            when(nested.getDamager()).thenReturn(attacker); when(nested.getCause()).thenReturn(EntityDamageEvent.DamageCause.ENTITY_ATTACK);
            when(nested.getFinalDamage()).thenReturn(1.0); otherListener.onDamage(nested); listener.onDamage(nested); health -= 1; return true;
        };
        hit(); tick(); assertEquals(1, effects.size()); assertTrue(watchers.isEmpty());
    }
    @Test void laterHitCannotLendHealthLossToEarlierUnappliedHit() {
        damage(); damage(); health -= 2; tick(); assertEquals(1, effects.size());
    }
    @Test void reactiveAndExistingOnDamageActionsCannotQueueEachOther() {
        var queued = new ArrayList<Runnable>();
        var reaction = new EventTriggerMechanic(null, null, new EventTriggerMechanic.OnDamage("armor_chest", Set.of(), 0, 1, 0,
            List.of(new OnHitMechanic.OnHitEffect(SLOW, 0, 1)), MechanicLimits.NONE));
        var nested = mock(EntityDamageByEntityEvent.class); when(nested.getEntity()).thenReturn(player); when(nested.getDamager()).thenReturn(attacker);
        when(nested.getCause()).thenReturn(EntityDamageEvent.DamageCause.ENTITY_ATTACK); when(nested.getFinalDamage()).thenReturn(1.0);
        var incoming = new IncomingDamageListener(ids::get, id -> reaction, i -> i, (p, action) -> queued.add(action), () -> now, () -> 0,
            (p, effect) -> { listener.onDamage(nested); health -= 1; return true; });
        apply = (p, e) -> { incoming.onDamage(nested); health -= 1; return true; };
        hit(); assertTrue(queued.isEmpty()); assertFalse(TriggerEvents.reacting());
        // In the reverse direction a normal on_damage buff must not enqueue reactive retaliation.
        var initial = mock(EntityDamageEvent.class); when(initial.getEntity()).thenReturn(player); when(initial.getFinalDamage()).thenReturn(1.0);
        incoming.onDamage(initial); assertEquals(1, queued.size()); queued.getFirst().run();
        assertTrue(watchers.isEmpty()); assertFalse(TriggerEvents.reacting());
    }
    @Test void finiteEquipmentActionsSuppressReactiveFollowupsAndRestoreNestedScope() {
        assertTrue(EquippedActions.execute(player, List.of(new OnHitMechanic.OnHitEffect(SLOW, 0, 1)), null, null,
            "test", () -> true, (p, e) -> { damage(); health -= 2; return true; }, error -> fail(error)));
        tick(); assertTrue(effects.isEmpty()); assertFalse(TriggerEvents.reacting());
        assertThrows(IllegalStateException.class, () -> TriggerEvents.reaction(() -> { throw new IllegalStateException(); }));
        assertFalse(TriggerEvents.reacting());
    }
    @Test void healingBoundaryPreservesConfirmedHit() {
        damage(); health -= 2; var heal = mock(EntityRegainHealthEvent.class); when(heal.getEntity()).thenReturn(player);
        listener.onHeal(heal); health = 20; tick(); assertEquals(1, effects.size());
    }
    @Test void cooldownSurvivesUnequipReconnectReloadAndListenerReplacement() {
        hit(); equipment.clear(); listener.reload(); listener.onQuit(new PlayerQuitEvent(player, net.kyori.adventure.text.Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        listener.close(); listener = listener(); equip("frost", CHEST); hit(); assertTrue(cooling()); assertEquals(1, effects.size());
        now += 10000; hit(); assertEquals(2, effects.size());
    }
    @Test void pendingCallbacksAreInvalidAfterQuitReloadDeathAndClose() {
        damage(); health -= 2; var old = new ArrayList<>(watchers); listener.reload(); old.forEach(Runnable::run); assertTrue(effects.isEmpty());
        damage(); health -= 2; listener.onQuit(new PlayerQuitEvent(player, net.kyori.adventure.text.Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED)); tick(); assertTrue(effects.isEmpty());
        damage(); health -= 2; var death = mock(PlayerDeathEvent.class); when(death.getEntity()).thenReturn(player); listener.onDeath(death); tick(); assertTrue(effects.isEmpty());
        damage(); health -= 2; old = new ArrayList<>(watchers); listener.close(); old.forEach(Runnable::run); assertTrue(effects.isEmpty()); assertFalse(cooling());
    }
    @Test void successfulCallbackUnequipStillStartsCooldown() {
        apply = (p, e) -> { equipment.clear(); return true; }; hit(); assertTrue(cooling());
    }
    @Test void independentIdsAndConflictingDefinitions() {
        var y = yaml(); y.set("id", "second"); y.set("slot", "armor_head"); configs.put("second", parse(y)); equip("second", HEAD);
        hit(); assertEquals(2, effects.size());
        var a = new Mechanics("a"); var b = new Mechanics("b"); a.setReactiveEffectMechanic(parse(yaml()));
        y = yaml(); y.set("effect.duration", 4); b.setReactiveEffectMechanic(parse(y)); var warnings = new ArrayList<String>();
        ReactiveEffectMechanic.validateDefinitions(List.of(a, b), warnings::add); assertNull(a.getReactiveEffectMechanic()); assertNull(b.getReactiveEffectMechanic()); assertEquals(2, warnings.size());
    }
    @Test void strictConfigAndBeneficialActionRulesStaySeparate() {
        for (String key : List.of("typo", "uses.max", "effect.chance", "conditions.typo", "targets.typo")) {
            var y = yaml(); y.set(key, 1); assertThrows(IllegalArgumentException.class, () -> parse(y), key);
        }
        for (Object value : List.of(-1, 2, Double.NaN, true)) { var y = yaml(); y.set("chance", value); assertThrows(IllegalArgumentException.class, () -> parse(y)); }
        var y = yaml(); y.set("targets.allow", List.of("ARROW")); assertThrows(IllegalArgumentException.class, () -> parse(y));
        var invalid = yaml(); invalid.set("effect.type", "UNKNOWN"); assertThrows(IllegalArgumentException.class, () -> parse(invalid));
        when(SLOW.getEffectCategory()).thenReturn(PotionEffectType.Category.HARMFUL);
        assertNotNull(parse(yaml())); var action = new YamlConfiguration(); action.set("effects", List.of(Map.of("type", "SLOWNESS")));
        assertThrows(IllegalArgumentException.class, () -> EquippedActions.parse(action, name -> SLOW));
    }
    @Test void shippedFrostArmorParses() throws Exception {
        try (var stream = getClass().getClassLoader().getResourceAsStream("examples/REACTIVE_EFFECT_CONFIG_EXAMPLE.yml")) {
            assertNotNull(stream); var y = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
            var m = parseSection(y.getConfigurationSection("frostpanzer.Mechanics.reactive_effect"));
            assertEquals(3, m.ability().effect().durationSeconds()); assertEquals(0, m.ability().effect().amplifier()); assertEquals(10, m.ability().cooldownSeconds());
        }
    }
    private ReactiveEffectMechanic parseSection(org.bukkit.configuration.ConfigurationSection section) { return ReactiveEffectMechanic.fromSection(section, name -> SLOW); }
}
