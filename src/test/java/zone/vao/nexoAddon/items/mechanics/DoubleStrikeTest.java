package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wither;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;

class DoubleStrikeTest {
    private static final Object REGISTRY = IncomingDamageListenerTest.EFFECT; // Registry mock for Material#isAir
    private final Map<String, DoubleStrikeMechanic> configs = new HashMap<>();
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<NamespacedKey, Object> data = new HashMap<>();
    private final List<Runnable> hitWatchers = new ArrayList<>(), strikeWatchers = new ArrayList<>();
    private final List<Double> strikes = new ArrayList<>();
    private final Set<LivingEntity> denied = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<LivingEntity, double[]> health = new IdentityHashMap<>();
    private World world;
    private long now;
    private double roll, distance;
    private boolean frames, cancelStrike, reacting, recurse;
    private Player player;
    private Zombie target;
    private ConfirmedMeleeHits hits;
    private DoubleStrikeListener listener;

    private <T extends LivingEntity> T living(Class<T> type, EntityType entityType) {
        T e = mock(type); when(e.getUniqueId()).thenReturn(UUID.randomUUID()); when(e.isValid()).thenReturn(true);
        double[] h = {20}; health.put(e, h); when(e.getHealth()).thenAnswer(c -> h[0]);
        when(e.getWorld()).thenReturn(world); when(e.getType()).thenReturn(entityType); return e;
    }
    private ItemStack equip(String id, EquipmentSlot slot) {
        var item = mock(ItemStack.class); when(item.getAmount()).thenReturn(1); when(item.getType()).thenReturn(Material.LEATHER_CHESTPLATE);
        equipment.put(slot, item); ids.put(item, id); return item;
    }
    @BeforeEach void setup() {
        now = 1000; roll = .5; distance = 9; frames = false;
        world = mock(World.class); when(world.getName()).thenReturn("world");
        player = living(Player.class, EntityType.PLAYER); when(player.isOnline()).thenReturn(true);
        var inventory = mock(PlayerInventory.class); when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(c -> equipment.get(c.getArgument(0)));
        var pdc = mock(PersistentDataContainer.class, c -> switch (c.getMethod().getName()) {
            case "get" -> data.get(c.getArgument(0));
            case "set" -> { data.put(c.getArgument(0), c.getArgument(2)); yield null; }
            case "remove" -> { data.remove(c.getArgument(0)); yield null; }
            default -> RETURNS_DEFAULTS.answer(c);
        });
        when(player.getPersistentDataContainer()).thenReturn(pdc);
        target = living(Zombie.class, EntityType.ZOMBIE);
        equip("blade", EquipmentSlot.HAND); configs.put("blade", parse(yaml()));
        hits = new ConfirmedMeleeHits((e, r) -> { hitWatchers.add(r); return () -> hitWatchers.remove(r); }, e -> true, ev -> {},
            error -> { throw new AssertionError(error); });
        listener = listener(); hits.register(listener);
    }
    private DoubleStrikeListener listener() {
        return new DoubleStrikeListener(ids::get, configs::get, id -> Set.of(), i -> i,
            (p, r) -> { strikeWatchers.add(r); return () -> strikeWatchers.remove(r); }, e -> true, (p, t) -> !denied.contains(t),
            (p, t) -> distance, t -> !frames, (p, t, amount) -> {
                reacting = TriggerEvents.reacting();
                if (cancelStrike) return 0;
                double[] h = health.get(t); double before = h[0]; h[0] = Math.max(0, h[0] - amount); strikes.add(amount);
                if (recurse) { recurse = false; strikeAs(EntityDamageEvent.DamageCause.ENTITY_ATTACK); }
                return before - h[0];
            }, () -> now, () -> roll, error -> { throw new AssertionError(error); });
    }
    private YamlConfiguration yaml() {
        var y = new YamlConfiguration(); y.set("id", "blade"); y.set("delay_ticks", 12); y.set("damage_factor", .5);
        y.set("max_damage", 10); y.set("range", 4.5); y.set("cooldown", 0); return y;
    }
    private DoubleStrikeMechanic parse(ConfigurationSection y) { return DoubleStrikeMechanic.fromSection(y); }
    private EntityDamageByEntityEvent strikeAs(EntityDamageEvent.DamageCause cause) {
        var event = mock(EntityDamageByEntityEvent.class); when(event.getEntity()).thenReturn(target); when(event.getDamager()).thenReturn(player);
        when(event.getCause()).thenReturn(cause); when(event.getFinalDamage()).thenReturn(2.0); when(event.getDamage()).thenReturn(4.0);
        hits.onDamage(event); return event;
    }
    private void hit() { strikeAs(EntityDamageEvent.DamageCause.ENTITY_ATTACK); health.get(target)[0] -= 2; new ArrayList<>(hitWatchers).forEach(Runnable::run); }
    private void tick(int n) { for (int i = 0; i < n; i++) new ArrayList<>(strikeWatchers).forEach(Runnable::run); }
    private boolean cooling() { return PersistentCooldowns.active(player, PersistentCooldowns.key("double_strike", "blade"), now); }

    @Test void confirmedHitSchedulesOneDelayedStrikeBasedOnTheBaseDamage() {
        hit(); assertEquals(1, strikeWatchers.size()); tick(11); assertTrue(strikes.isEmpty());
        tick(1); assertEquals(List.of(2.0), strikes); assertTrue(reacting); assertTrue(strikeWatchers.isEmpty()); tick(50); assertEquals(1, strikes.size());
    }
    @Test void damageCapAppliesToTheExtraAmount() {
        var y = yaml(); y.set("damage_factor", 2); y.set("max_damage", 5); configs.put("blade", parse(y)); hit(); tick(12); assertEquals(List.of(5.0), strikes);
        var low = yaml(); low.set("max_damage", .5); low.set("damage_factor", 2); configs.put("blade", parse(low)); hit(); tick(12); assertEquals(0.5, strikes.get(1), 1e-9);
    }
    @Test void unconfirmedSweepAndNonMeleeHitsNeverSchedule() {
        strikeAs(EntityDamageEvent.DamageCause.ENTITY_ATTACK); new ArrayList<>(hitWatchers).forEach(Runnable::run); // no health loss
        strikeAs(EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK); health.get(target)[0] -= 2; new ArrayList<>(hitWatchers).forEach(Runnable::run);
        strikeAs(EntityDamageEvent.DamageCause.PROJECTILE); health.get(target)[0] -= 2; new ArrayList<>(hitWatchers).forEach(Runnable::run);
        assertTrue(strikeWatchers.isEmpty());
    }
    @Test void chanceIsRolledAtPlanning() {
        var y = yaml(); y.set("chance", .4); configs.put("blade", parse(y)); hit(); assertTrue(strikeWatchers.isEmpty());
        roll = .1; hit(); assertEquals(1, strikeWatchers.size());
    }
    @Test void lostTargetsAreSkippedWithoutCooldown() {
        var y = yaml(); y.set("cooldown", "5s"); configs.put("blade", parse(y));
        hit(); when(target.isDead()).thenReturn(true); tick(12); assertTrue(strikes.isEmpty()); assertFalse(cooling());
        when(target.isDead()).thenReturn(false); hit(); when(target.isValid()).thenReturn(false); tick(12); assertTrue(strikes.isEmpty());
        when(target.isValid()).thenReturn(true); health.get(target)[0] = 0; hit(); tick(12); assertTrue(strikes.isEmpty());
    }
    @Test void everythingIsCheckedAgainBeforeExecution() {
        hit(); denied.add(target); tick(12); assertTrue(strikes.isEmpty()); denied.clear();           // protection changed
        hit(); distance = 100; tick(12); assertTrue(strikes.isEmpty()); distance = 9;                 // out of range
        var elsewhere = mock(World.class); when(elsewhere.getName()).thenReturn("elsewhere");
        hit(); when(player.getWorld()).thenReturn(elsewhere); tick(12); assertTrue(strikes.isEmpty()); when(player.getWorld()).thenReturn(world);
        hit(); equipment.clear(); tick(12); assertTrue(strikes.isEmpty()); equip("blade", EquipmentSlot.HAND);              // weapon removed
        hit(); when(player.isDead()).thenReturn(true); tick(12); assertTrue(strikes.isEmpty()); when(player.isDead()).thenReturn(false);
        hit(); tick(12); assertEquals(1, strikes.size());                                               // still works afterwards
    }
    @Test void worldRestrictionsAndRequirementsApply() {
        var y = yaml(); y.set("worlds.deny", List.of("world")); configs.put("blade", parse(y)); hit(); assertTrue(strikeWatchers.isEmpty());
    }
    @Test void cancelledStrikeStartsNoCooldownAndPlanningResumes() {
        var y = yaml(); y.set("cooldown", "5s"); configs.put("blade", parse(y)); cancelStrike = true;
        hit(); tick(12); assertFalse(cooling()); cancelStrike = false; hit(); tick(12); assertEquals(1, strikes.size()); assertTrue(cooling());
        hit(); assertTrue(strikeWatchers.isEmpty()); now += 5000; hit(); assertEquals(1, strikeWatchers.size());
    }
    @Test void invulnerabilityFramesAreRespectedNotReset() {
        frames = true; hit(); tick(12 + DoubleStrikeListener.GRACE_TICKS - 1); assertTrue(strikes.isEmpty()); assertEquals(1, strikeWatchers.size());
        frames = false; tick(1); assertEquals(1, strikes.size());
        frames = true; hit(); tick(12 + DoubleStrikeListener.GRACE_TICKS); assertEquals(1, strikes.size()); assertTrue(strikeWatchers.isEmpty()); // gave up
    }
    @Test void extraStrikeNeverChains() {
        hit(); recurse = true; tick(12); assertEquals(1, strikes.size()); assertTrue(hitWatchers.isEmpty()); assertTrue(strikeWatchers.isEmpty());
    }
    @Test void pendingStrikeBlocksFurtherPlanningAndDuplicatesRollOnce() {
        int[] rolls = {0}; var y = yaml(); y.set("slot", "any"); y.set("chance", .5); configs.put("blade", parse(y)); equip("blade", EquipmentSlot.OFF_HAND);
        var counting = new DoubleStrikeListener(ids::get, configs::get, id -> Set.of(), i -> i, (p, r) -> { strikeWatchers.add(r); return () -> strikeWatchers.remove(r); },
            e -> true, (p, t) -> true, (p, t) -> 1, t -> true, (p, t, a) -> 1, () -> now, () -> { rolls[0]++; return 0; }, error -> { throw new AssertionError(error); });
        hits = new ConfirmedMeleeHits((e, r) -> { hitWatchers.add(r); return () -> hitWatchers.remove(r); }, e -> true, ev -> {}, error -> { throw new AssertionError(error); });
        hits.register(counting); hit(); assertEquals(1, rolls[0]); assertEquals(1, strikeWatchers.size());
        hit(); assertEquals(1, rolls[0]); assertEquals(1, strikeWatchers.size()); // blocked while pending
        tick(12); assertTrue(strikeWatchers.isEmpty()); hit(); assertEquals(2, rolls[0]);
    }
    private void attack(LivingEntity victim) {
        var event = mock(EntityDamageByEntityEvent.class); when(event.getEntity()).thenReturn(victim); when(event.getDamager()).thenReturn(player);
        when(event.getCause()).thenReturn(EntityDamageEvent.DamageCause.ENTITY_ATTACK); when(event.getFinalDamage()).thenReturn(2.0); when(event.getDamage()).thenReturn(4.0);
        hits.onDamage(event); health.get(victim)[0] -= 2; new ArrayList<>(hitWatchers).forEach(Runnable::run);
    }
    @Test void pvpPetsAndBossesStayFiltered() {
        var victim = living(Player.class, EntityType.PLAYER); when(victim.isOnline()).thenReturn(true);
        attack(victim); assertTrue(strikeWatchers.isEmpty());
        var wolf = living(Wolf.class, EntityType.WOLF); when(wolf.isTamed()).thenReturn(true); attack(wolf); assertTrue(strikeWatchers.isEmpty());
        attack(living(Wither.class, EntityType.WITHER)); assertTrue(strikeWatchers.isEmpty());
        var y = yaml(); y.set("targets.pvp", true); configs.put("blade", parse(y)); attack(victim); assertEquals(1, strikeWatchers.size());
    }
    @Test void quitDeathReloadAndCloseDiscardPendingStrikes() {
        hit(); var quit = mock(PlayerQuitEvent.class); when(quit.getPlayer()).thenReturn(player); listener.onQuit(quit); assertTrue(strikeWatchers.isEmpty());
        hit(); var death = mock(EntityDeathEvent.class); when(death.getEntity()).thenReturn(target); listener.onDeath(death); assertTrue(strikeWatchers.isEmpty());
        hit(); listener.reload(); assertTrue(strikeWatchers.isEmpty()); tick(30); assertTrue(strikes.isEmpty());
        hit(); listener.close(); assertTrue(strikeWatchers.isEmpty());
    }
    @Test void defaultsAndValidation() {
        var y = new YamlConfiguration(); y.set("id", "x"); var a = parse(y).ability();
        assertEquals(1, a.chance()); assertEquals(12, a.delayTicks()); assertEquals(.5, a.damageFactor()); assertEquals(10, a.maxDamage());
        assertEquals(4.5, a.range()); assertEquals(0, a.cooldownSeconds()); assertFalse(a.targets().pvp()); assertEquals("mainhand", parse(y).slot());
        assertEquals(10, a.amount(100), 0); assertEquals(2, a.amount(4), 0); assertEquals(0, a.amount(Double.NaN), 0);
        for (var entry : Map.<String, Object>of("chance", 2, "delay_ticks", 9, "damage_factor", 0, "max_damage", 0, "range", 9,
            "unknown", 1, "cooldown", -1, "slot", "foot", "uses", 3).entrySet()) {
            var bad = yaml(); bad.set(entry.getKey(), entry.getValue()); assertThrows(IllegalArgumentException.class, () -> parse(bad), entry.getKey());
        }
        var frac = yaml(); frac.set("delay_ticks", 12.5); assertThrows(IllegalArgumentException.class, () -> parse(frac));
    }
    @Test void conflictingDefinitionsOfOneIdAreNotLoaded() {
        var a = new Mechanics("a"); var b = new Mechanics("b"); a.setDoubleStrikeMechanic(parse(yaml()));
        var y = yaml(); y.set("max_damage", 3); b.setDoubleStrikeMechanic(parse(y)); var warnings = new ArrayList<String>();
        DoubleStrikeMechanic.validateDefinitions(List.of(a, b), warnings::add);
        assertNull(a.getDoubleStrikeMechanic()); assertNull(b.getDoubleStrikeMechanic()); assertEquals(2, warnings.size());
    }
    @Test void shippedExampleParses() throws Exception {
        try (var stream = getClass().getClassLoader().getResourceAsStream("examples/DOUBLE_STRIKE_CONFIG_EXAMPLE.yml")) {
            assertNotNull(stream); var y = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
            var a = parse(y.getConfigurationSection("schattenklinge.Mechanics.double_strike")).ability();
            assertEquals(.2, a.chance()); assertEquals(12, a.delayTicks()); assertEquals(8, a.maxDamage()); assertEquals(6, a.cooldownSeconds());
        }
    }
    @Test void itemsWithoutTheMechanicAreUnaffected() { configs.clear(); hit(); assertTrue(strikeWatchers.isEmpty()); assertTrue(hitWatchers.isEmpty()); }
}
