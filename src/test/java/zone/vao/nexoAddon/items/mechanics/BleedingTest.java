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
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;

class BleedingTest {
    // Initialises the shared Registry mock so Material#isAir works without a server.
    private static final Object REGISTRY = IncomingDamageListenerTest.EFFECT;
    private final Map<String, BleedingMechanic> configs = new HashMap<>();
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final List<Runnable> hitWatchers = new ArrayList<>(), bleedWatchers = new ArrayList<>();
    private final List<String> damage = new ArrayList<>();
    private final Set<LivingEntity> denied = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<LivingEntity, double[]> health = new IdentityHashMap<>();
    private World world;
    private long now;
    private double roll;
    private boolean cancelDamage, reacting, recursed;
    private Player owner, other;
    private Zombie target;
    private ConfirmedMeleeHits hits;
    private BleedingListener listener;

    private final class Actor {
        final Player player; Actor(Player player) { this.player = player; }
        final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
        final Map<NamespacedKey, Object> data = new HashMap<>();
    }
    private final Map<Player, Actor> actors = new IdentityHashMap<>();

    private <T extends LivingEntity> T living(Class<T> type, EntityType entityType) {
        T e = mock(type); when(e.getUniqueId()).thenReturn(UUID.randomUUID()); when(e.isValid()).thenReturn(true);
        double[] h = {20}; health.put(e, h); when(e.getHealth()).thenAnswer(c -> h[0]);
        when(e.getWorld()).thenReturn(world); when(e.getType()).thenReturn(entityType); return e;
    }
    private Player newPlayer(String itemId) {
        Player p = living(Player.class, EntityType.PLAYER); when(p.isOnline()).thenReturn(true);
        Actor actor = new Actor(p); actors.put(p, actor);
        var inventory = mock(PlayerInventory.class); when(p.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(c -> actor.equipment.get(c.getArgument(0)));
        var pdc = mock(PersistentDataContainer.class, c -> switch (c.getMethod().getName()) {
            case "get" -> actor.data.get(c.getArgument(0));
            case "set" -> { actor.data.put(c.getArgument(0), c.getArgument(2)); yield null; }
            case "remove" -> { actor.data.remove(c.getArgument(0)); yield null; }
            default -> RETURNS_DEFAULTS.answer(c);
        });
        when(p.getPersistentDataContainer()).thenReturn(pdc);
        var item = mock(ItemStack.class); when(item.getAmount()).thenReturn(1); when(item.getType()).thenReturn(Material.LEATHER_CHESTPLATE);
        actor.equipment.put(EquipmentSlot.HAND, item); ids.put(item, itemId);
        return p;
    }
    @BeforeEach void setup() {
        now = 1000; roll = .5;
        world = mock(World.class); when(world.getName()).thenReturn("world");
        owner = newPlayer("blade"); other = newPlayer("blade");
        target = living(Zombie.class, EntityType.ZOMBIE); when(target.isDead()).thenReturn(false);
        configs.put("blade", parse(yaml()));
        hits = new ConfirmedMeleeHits((e, r) -> { hitWatchers.add(r); return () -> hitWatchers.remove(r); }, e -> true, ev -> {},
            error -> { throw new AssertionError(error); });
        listener = listener(); hits.register(listener);
    }
    private BleedingListener listener() {
        return new BleedingListener(ids::get, configs::get, id -> Set.of(), i -> i,
            (e, r) -> { bleedWatchers.add(r); return () -> bleedWatchers.remove(r); }, e -> true,
            (p, t) -> !denied.contains(t), (p, t, amount) -> {
                reacting = TriggerEvents.reacting();
                if (cancelDamage) return 0;
                double[] h = health.get(t); double before = h[0]; h[0] = Math.max(0, h[0] - amount);
                damage.add(actors.get(p) == null ? "?" : (p == owner ? "owner" : "other") + ":" + amount);
                if (recursed) { recursed = false; strikeAs(p, t); }
                return before - h[0];
            }, () -> now, () -> roll, error -> { throw new AssertionError(error); });
    }
    private YamlConfiguration yaml() {
        var y = new YamlConfiguration(); y.set("id", "blade"); y.set("duration", "3s"); y.set("interval_ticks", 20);
        y.set("damage", 1); y.set("cooldown", 0); return y;
    }
    private BleedingMechanic parse(ConfigurationSection y) { return BleedingMechanic.fromSection(y); }
    private EntityDamageByEntityEvent strikeAs(Player attacker, LivingEntity victim) {
        var event = mock(EntityDamageByEntityEvent.class); when(event.getEntity()).thenReturn(victim); when(event.getDamager()).thenReturn(attacker);
        when(event.getCause()).thenReturn(EntityDamageEvent.DamageCause.ENTITY_ATTACK); when(event.getFinalDamage()).thenReturn(2.0);
        when(event.getDamage()).thenReturn(4.0); hits.onDamage(event); return event;
    }
    /** Confirmed hit: damage event, health loss, next-tick confirmation. */
    private void hit(Player attacker) { strikeAs(attacker, target); health.get(target)[0] -= 2; new ArrayList<>(hitWatchers).forEach(Runnable::run); }
    private void tick(int n) { for (int i = 0; i < n; i++) new ArrayList<>(bleedWatchers).forEach(Runnable::run); }

    @Test void confirmedHitStartsBleedingThatDamagesEveryIntervalThenEnds() {
        hit(owner); assertEquals(1, bleedWatchers.size()); tick(19); assertTrue(damage.isEmpty());
        tick(1); assertEquals(List.of("owner:1.0"), damage); tick(40); assertEquals(3, damage.size()); assertTrue(bleedWatchers.isEmpty());
        tick(100); assertEquals(3, damage.size());
    }
    @Test void unconfirmedHitsNeverBleed() {
        strikeAs(owner, target); new ArrayList<>(hitWatchers).forEach(Runnable::run); // no health change
        var event = strikeAs(owner, target); when(event.isCancelled()).thenReturn(true); health.get(target)[0] -= 2; new ArrayList<>(hitWatchers).forEach(Runnable::run);
        assertTrue(bleedWatchers.isEmpty());
    }
    @Test void chanceIsRolledOncePerHit() {
        var y = yaml(); y.set("chance", .4); configs.put("blade", parse(y)); hit(owner); assertTrue(bleedWatchers.isEmpty());
        roll = .3; hit(owner); assertEquals(1, bleedWatchers.size());
    }
    @Test void reapplicationOnlyRefreshesRuntimeAndNeverStacks() {
        hit(owner); tick(40); assertEquals(2, damage.size()); hit(owner); tick(20); assertEquals(3, damage.size());
        assertTrue(bleedWatchers.isEmpty()); tick(60); assertEquals(3, damage.size()); // refresh never replenishes the original budget
        assertTrue(damage.stream().allMatch(d -> d.equals("owner:1.0")));
    }
    @Test void secondAttackerRefreshesButKeepsFirstOwnerAndAttribution() {
        hit(owner); tick(20); hit(other); tick(20); tick(20);
        assertEquals(List.of("owner:1.0", "owner:1.0", "owner:1.0"), damage); assertTrue(bleedWatchers.isEmpty());
        tick(20); assertEquals(3, damage.size()); // other attackers cannot replenish the budget
    }
    @Test void totalDamageIsCappedPerState() {
        var y = yaml(); y.set("duration", "10s"); y.set("max_total_damage", 2.5); configs.put("blade", parse(y));
        hit(owner); tick(200); assertEquals(List.of("owner:1.0", "owner:1.0", "owner:0.5"), damage); assertTrue(bleedWatchers.isEmpty());
    }
    @Test void refreshExtendsRuntimeWithoutResettingTheIntervalOrDamageBudget() {
        hit(owner); cancelDamage = true; tick(45); hit(other); cancelDamage = false;
        tick(14); assertTrue(damage.isEmpty()); tick(1); assertEquals(1, damage.size());
        tick(40); assertEquals(3, damage.size()); assertTrue(bleedWatchers.isEmpty());
    }
    @Test void firstOwnerLogoutEndsAStateRefreshedByAnotherAttacker() {
        hit(owner); tick(10); hit(other);
        var quit = mock(PlayerQuitEvent.class); when(quit.getPlayer()).thenReturn(owner); listener.onQuit(quit);
        tick(100); assertTrue(bleedWatchers.isEmpty()); assertTrue(damage.isEmpty());
    }
    @Test void cancelledDamageCostsNoBudgetButTimeStillRunsOut() {
        cancelDamage = true; hit(owner); tick(20); assertTrue(damage.isEmpty()); cancelDamage = false; tick(20); assertEquals(1, damage.size());
        tick(60); assertEquals(2, damage.size()); assertTrue(bleedWatchers.isEmpty());
    }
    @Test void protectionChangeEndsTheBleeding() {
        hit(owner); tick(20); assertEquals(1, damage.size()); denied.add(target); tick(20); assertEquals(1, damage.size()); assertTrue(bleedWatchers.isEmpty());
    }
    @Test void deadOrRemovedTargetsAreRemoved() {
        hit(owner); when(target.isDead()).thenReturn(true); tick(1); assertTrue(bleedWatchers.isEmpty()); assertTrue(damage.isEmpty());
        when(target.isDead()).thenReturn(false); hit(owner); when(target.isValid()).thenReturn(false); tick(1); assertTrue(bleedWatchers.isEmpty());
    }
    @Test void lethalBleedTickEndsTheStateImmediately() {
        hit(owner); health.get(target)[0] = 1; tick(20); assertEquals(1, damage.size()); assertTrue(bleedWatchers.isEmpty());
    }
    @Test void bleedingDamageIsAReactionAndNeverChains() {
        hit(owner); recursed = true; tick(20); assertTrue(reacting); assertEquals(1, damage.size());
        assertTrue(hitWatchers.isEmpty(), "damage inside a tick must not register a new confirmation");
        assertEquals(1, bleedWatchers.size()); tick(40); assertEquals(3, damage.size());
    }
    @Test void pvpIsOffByDefaultAndOptIn() {
        var victim = newPlayer("none"); when(victim.isOnline()).thenReturn(true);
        strikeAs(owner, victim); health.get(victim)[0] -= 2; new ArrayList<>(hitWatchers).forEach(Runnable::run); assertTrue(bleedWatchers.isEmpty());
        var y = yaml(); y.set("targets.pvp", true); configs.put("blade", parse(y));
        strikeAs(owner, victim); health.get(victim)[0] -= 2; new ArrayList<>(hitWatchers).forEach(Runnable::run); assertEquals(1, bleedWatchers.size());
    }
    @Test void petsAndBossesStayFiltered() {
        var wolf = living(Wolf.class, EntityType.WOLF); when(wolf.isTamed()).thenReturn(true);
        strikeAs(owner, wolf); health.get(wolf)[0] -= 2; new ArrayList<>(hitWatchers).forEach(Runnable::run);
        var wither = living(Wither.class, EntityType.WITHER);
        strikeAs(owner, wither); health.get(wither)[0] -= 2; new ArrayList<>(hitWatchers).forEach(Runnable::run);
        assertTrue(bleedWatchers.isEmpty());
    }
    @Test void ownerLogoutDeathAndReloadClearTheState() {
        hit(owner); var quit = mock(PlayerQuitEvent.class); when(quit.getPlayer()).thenReturn(owner); listener.onQuit(quit);
        assertTrue(bleedWatchers.isEmpty());
        hit(owner); listener.reload(); assertTrue(bleedWatchers.isEmpty()); tick(100); assertTrue(damage.isEmpty());
        hit(owner); listener.close(); assertTrue(bleedWatchers.isEmpty());
    }
    @Test void ownerLeavingTheWorldEndsTheStateAtTheNextTick() {
        hit(owner); var elsewhere = mock(World.class); when(owner.getWorld()).thenReturn(elsewhere); tick(1); assertTrue(bleedWatchers.isEmpty());
    }
    @Test void worldRestrictionIsHonoured() {
        var y = yaml(); y.set("worlds.deny", List.of("world")); configs.put("blade", parse(y)); hit(owner); assertTrue(bleedWatchers.isEmpty());
    }
    @Test void noCatchUpAfterPauses() {
        hit(owner); tick(3); assertTrue(damage.isEmpty()); tick(100); assertEquals(3, damage.size()); // exactly the configured takte
    }
    @Test void cooldownStartsOnApplicationAndBlocksNextOne() {
        var y = yaml(); y.set("cooldown", "10s"); configs.put("blade", parse(y)); hit(owner); tick(60); assertTrue(bleedWatchers.isEmpty());
        hit(owner); assertTrue(bleedWatchers.isEmpty()); now += 10_000; hit(owner); assertEquals(1, bleedWatchers.size());
    }
    @Test void differentAbilitiesCoexistUpToTheHardLimit() {
        List<String> slots = List.of("mainhand", "offhand", "armor_head", "armor_chest", "armor_legs", "armor_feet");
        for (int i = 0; i < 6; i++) {
            var y = yaml(); y.set("id", "a" + i); y.set("slot", slots.get(i)); configs.put("w" + i, parse(y));
            var item = mock(ItemStack.class); when(item.getAmount()).thenReturn(1); when(item.getType()).thenReturn(Material.LEATHER_CHESTPLATE);
            actors.get(owner).equipment.put(List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET).get(i), item); ids.put(item, "w" + i);
        }
        configs.remove("blade"); actors.get(owner).equipment.remove(EquipmentSlot.HAND); actors.get(owner).equipment.put(EquipmentSlot.HAND, actors.get(owner).equipment.get(EquipmentSlot.HAND));
        hit(owner); tick(20); assertEquals(BleedingListener.MAX_PER_TARGET, damage.size());
    }
    @Test void duplicateEquipmentOfOneAbilityRollsOnce() {
        int[] rolls = {0}; var counting = new BleedingListener(ids::get, configs::get, id -> Set.of(), i -> i,
            (e, r) -> { bleedWatchers.add(r); return () -> bleedWatchers.remove(r); }, e -> true, (p, t) -> true,
            (p, t, a) -> 0, () -> now, () -> { rolls[0]++; return 0; }, error -> { throw new AssertionError(error); });
        var y = yaml(); y.set("slot", "any"); y.set("chance", .5); configs.put("blade", parse(y));
        var off = mock(ItemStack.class); when(off.getAmount()).thenReturn(1); when(off.getType()).thenReturn(Material.LEATHER_CHESTPLATE);
        actors.get(owner).equipment.put(EquipmentSlot.OFF_HAND, off); ids.put(off, "blade");
        var fresh = new ConfirmedMeleeHits((e, r) -> { hitWatchers.add(r); return () -> hitWatchers.remove(r); }, e -> true, ev -> {}, error -> { throw new AssertionError(error); });
        fresh.register(counting); hits = fresh; hit(owner); assertEquals(1, rolls[0]);
    }
    @Test void defaultsAndValidation() {
        var y = new YamlConfiguration(); y.set("id", "x"); var a = parse(y).ability();
        assertEquals(1, a.chance()); assertEquals(5, a.durationSeconds()); assertEquals(20, a.intervalTicks()); assertEquals(1, a.damage());
        assertEquals(5, a.ticks()); assertEquals(5, a.budget()); assertFalse(a.targets().pvp()); assertEquals("mainhand", parse(y).slot());
        for (var entry : Map.<String, Object>of("chance", 2, "duration", 0, "interval_ticks", 5, "damage", 0, "max_total_damage", 0.01,
            "unknown", 1, "cooldown", -1, "slot", "foot", "uses", 3).entrySet()) {
            var bad = yaml(); bad.set(entry.getKey(), entry.getValue()); assertThrows(IllegalArgumentException.class, () -> parse(bad), entry.getKey());
        }
        var longInterval = yaml(); longInterval.set("duration", "1s"); longInterval.set("interval_ticks", 40); assertThrows(IllegalArgumentException.class, () -> parse(longInterval));
        var noId = yaml(); noId.set("id", " "); assertThrows(IllegalArgumentException.class, () -> parse(noId));
    }
    @Test void conflictingDefinitionsOfOneIdAreNotLoaded() {
        var a = new Mechanics("a"); var b = new Mechanics("b"); a.setBleedingMechanic(parse(yaml()));
        var y = yaml(); y.set("damage", 2); b.setBleedingMechanic(parse(y)); var warnings = new ArrayList<String>();
        BleedingMechanic.validateDefinitions(List.of(a, b), warnings::add);
        assertNull(a.getBleedingMechanic()); assertNull(b.getBleedingMechanic()); assertEquals(2, warnings.size());
    }
    @Test void shippedExampleParses() throws Exception {
        try (var stream = getClass().getClassLoader().getResourceAsStream("examples/BLEEDING_CONFIG_EXAMPLE.yml")) {
            assertNotNull(stream); var y = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
            var a = parse(y.getConfigurationSection("blutklinge.Mechanics.bleeding")).ability();
            assertEquals(6, a.durationSeconds()); assertEquals(4, a.maxTotalDamage()); assertEquals(8, a.cooldownSeconds()); assertEquals(4, a.budget());
        }
    }
    @Test void itemsWithoutTheMechanicAreUnaffected() { configs.clear(); hit(owner); assertTrue(bleedWatchers.isEmpty()); assertTrue(hitWatchers.isEmpty()); }
}
