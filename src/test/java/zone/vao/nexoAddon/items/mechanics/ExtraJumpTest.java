package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.GameMode;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExtraJumpTest {
    static {
        var ignored = IncomingDamageListenerTest.EFFECT;
        doAnswer(c -> mock(io.papermc.paper.datacomponent.DataComponentType.Valued.class,
            withSettings().extraInterfaces(io.papermc.paper.datacomponent.DataComponentType.NonValued.class)))
            .when(Registry.DATA_COMPONENT_TYPE).getOrThrow(any(net.kyori.adventure.key.Key.class));
    }
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, ExtraJumpMechanic> configs = new HashMap<>();
    private final Map<String, Set<String>> memberships = new HashMap<>();
    private final Map<NamespacedKey, Long> deadlines = new HashMap<>();
    private final List<Vector> impulses = new ArrayList<>();
    private Player player;
    private World world;
    private ExtraJumpListener listener;
    private boolean ground, allowed;
    private int tick;
    private long now;
    private Vector velocity;
    private Location location;
    private Runnable onAccess;

    @BeforeEach void setup() {
        tick = 100; now = 10000; ground = true; allowed = true; velocity = new Vector(); onAccess = () -> {};
        player = mock(Player.class); when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true); when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        world = mock(World.class); when(world.getName()).thenReturn("world"); when(player.getWorld()).thenReturn(world);
        location = new Location(world, .5, 64, .5, 0, 0);
        when(player.getLocation()).thenAnswer(c -> location.clone()); when(player.getVelocity()).thenAnswer(c -> velocity.clone());
        doAnswer(c -> { velocity = ((Vector)c.getArgument(0)).clone(); impulses.add(velocity.clone()); return null; }).when(player).setVelocity(any());
        var inventory = mock(PlayerInventory.class); when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(c -> equipment.get(c.getArgument(0)));
        var pdc = mock(PersistentDataContainer.class); when(player.getPersistentDataContainer()).thenReturn(pdc);
        when(pdc.get(any(NamespacedKey.class), eq(PersistentDataType.LONG))).thenAnswer(c -> deadlines.get(c.getArgument(0)));
        doAnswer(c -> { deadlines.put(c.getArgument(0), c.getArgument(2)); return null; }).when(pdc).set(any(), eq(PersistentDataType.LONG), anyLong());
        doAnswer(c -> { deadlines.remove(c.getArgument(0)); return null; }).when(pdc).remove(any());
        equip("boots", EquipmentSlot.FEET); configs.put("boots", config(1, 0)); listener = create();
    }
    private ExtraJumpListener create() {
        return new ExtraJumpListener(ids::get, configs::get, id -> memberships.getOrDefault(id, Set.of()), i -> i,
            p -> ground, (p, from, v) -> { onAccess.run(); return allowed; }, () -> tick, () -> now);
    }
    private ExtraJumpMechanic config(int count, int cooldown) {
        return new ExtraJumpMechanic("armor_feet", count, .6, .25, cooldown, MechanicLimits.NONE, List.of());
    }
    private ItemStack equip(String id, EquipmentSlot physical) {
        var item = mock(ItemStack.class); when(item.getType()).thenReturn(Material.LEATHER_BOOTS); when(item.getAmount()).thenReturn(1);
        equipment.put(physical, item); ids.put(item, id); return item;
    }
    private void observe() { tick++; listener.observe(player); }
    private void land() { ground = true; observe(); observe(); }
    private void air() { ground = false; observe(); }
    private void input(boolean jump) {
        var input = mock(Input.class); when(input.isJump()).thenReturn(jump);
        listener.onInput(new PlayerInputEvent(player, input));
    }
    private void pair() { input(false); input(true); input(false); tick++; input(true); input(false); }

    @Test void exactlyOneExtraJumpPerLandingAndOneImpulsePerPair() {
        land(); air(); pair(); pair(); pair(); assertEquals(1, impulses.size());
        land(); air(); pair(); assertEquals(2, impulses.size());
    }
    @Test void configurableCountNeedsANewPairForEveryJump() {
        configs.put("boots", config(3, 0)); land(); air();
        pair(); tick++; input(true); input(false); assertEquals(1, impulses.size());
        tick++; input(true); input(false); assertEquals(2, impulses.size());
        pair(); pair(); assertEquals(3, impulses.size());
    }
    @Test void heldJumpAndOtherInputChangesDoNotBecomeEdges() {
        land(); air(); input(true); tick++; input(true); tick++; input(true); assertTrue(impulses.isEmpty());
        input(false); tick++; input(true); assertEquals(1, impulses.size());
    }
    @Test void heldInputAtSessionCreationRequiresTwoFreshPresses() {
        var held = mock(Input.class); when(held.isJump()).thenReturn(true); when(player.getCurrentInput()).thenReturn(held);
        land(); air(); input(true); input(false); tick++; input(true); input(false);
        assertTrue(impulses.isEmpty()); tick++; input(true); assertEquals(1, impulses.size());
    }
    @Test void sameTickAndExpiredPairsDoNotJump() {
        land(); air(); input(true); input(false); input(true); assertTrue(impulses.isEmpty());
        input(false); tick += 8; input(true); assertTrue(impulses.isEmpty());
    }
    @Test void doubleTapBoundaryIsSevenTicks() {
        land(); air(); input(true); input(false); tick += 7; input(true); assertEquals(1, impulses.size());
    }
    @Test void groundPressCanBeFirstTapButNeverLaunchesOnGround() {
        land(); pair(); assertTrue(impulses.isEmpty());
        air(); input(true); assertEquals(1, impulses.size());
    }
    @Test void initialAirborneObservationAndSingleGroundSampleNeverGrantJumps() {
        air(); pair(); assertTrue(impulses.isEmpty());
        ground = true; observe(); air(); pair(); assertTrue(impulses.isEmpty());
    }
    @Test void repeatedObservationWithinOneTickDoesNotConfirmLanding() {
        listener.observe(player); listener.observe(player); ground = false; pair(); assertTrue(impulses.isEmpty());
    }
    @Test void skippedTicksAndChangingHeightDoNotConfirmLanding() {
        listener.observe(player); tick += 2; listener.observe(player); air(); pair(); assertTrue(impulses.isEmpty());
        ground = true; observe(); location.add(0, .1, 0); observe(); air(); pair(); assertTrue(impulses.isEmpty());
    }
    @Test void wallContactAndFakeGroundFlagAreInsufficientWithoutAHorizontalSurface() {
        var feet = new BoundingBox(0, 10, 0, .6, 11.8, .6);
        assertFalse(ExtraJumpGround.supports(feet, new BoundingBox(.6, 9, 0, 1.6, 11, 1)));
        assertFalse(ExtraJumpGround.supports(feet, new BoundingBox(-1, 0, -1, 1, 9, 1)));
        assertFalse(ExtraJumpGround.supports(feet, new BoundingBox(-1, 9, -1, 1, 10.1, 1)));
        assertTrue(ExtraJumpGround.supports(feet, new BoundingBox(-1, 9.5, -1, 1, 10, 1)));
        when(player.isOnGround()).thenReturn(false); assertFalse(ExtraJumpGround.supported(player));
        when(player.isOnGround()).thenReturn(true); velocity.setY(.2); assertFalse(ExtraJumpGround.supported(player));
    }
    @Test void unequipReequipAndHigherCountInAirCannotRefillOrIncreaseBudget() {
        land(); air(); pair(); equipment.clear(); pair(); equip("boots", EquipmentSlot.FEET);
        configs.put("boots", config(8, 0)); pair(); assertEquals(1, impulses.size());
        land(); air(); pair(); pair(); assertEquals(3, impulses.size());
    }
    @Test void equippingForFirstTimeInAirDoesNotGrantBudget() {
        equipment.clear(); land(); air(); equip("boots", EquipmentSlot.FEET); pair(); assertTrue(impulses.isEmpty());
    }
    @Test void lowerCountAfterSwapRestrictsRemainingBudget() {
        configs.put("boots", config(3, 0)); land(); air(); pair();
        configs.put("boots", config(1, 0)); pair(); assertEquals(1, impulses.size());
    }
    @Test void multipleMatchingItemsSelectOneSourceAndNeverMultiplyImpulseOrBudget() {
        configs.put("boots", new ExtraJumpMechanic("any", 1, .6, .25, 0, MechanicLimits.NONE, List.of()));
        equip("boots", EquipmentSlot.HAND); equip("boots", EquipmentSlot.OFF_HAND); land(); air(); pair(); pair();
        assertEquals(1, impulses.size()); assertEquals(new Vector(0, .6, .25), impulses.getFirst());
    }
    @Test void worldSlotAndSetConditionsAreSharedAndRecheckedBeforeJump() {
        var y = new YamlConfiguration(); y.set("worlds.allow", List.of("elsewhere"));
        configs.put("boots", new ExtraJumpMechanic("armor_feet", 1, .6, 0, 0, MechanicLimits.fromSection(y), List.of()));
        land(); air(); pair(); assertTrue(impulses.isEmpty());
        configs.put("boots", config(1, 0)); land(); air();
        var set = new zone.vao.nexoAddon.items.conditions.EquipmentSetCondition("wind", 2, Set.of(EquipmentSlot.FEET, EquipmentSlot.HEAD), Set.of());
        configs.put("boots", new ExtraJumpMechanic("armor_feet", 1, .6, 0, 0, MechanicLimits.NONE, List.of(set)));
        pair(); assertTrue(impulses.isEmpty()); memberships.put("boots", Set.of("wind"));
        equip("boots", EquipmentSlot.HEAD); pair(); assertEquals(1, impulses.size());
    }
    @Test void prerequisitesAndExactItemAreRecheckedAfterProtectionCallback() {
        land(); air(); onAccess = () -> equip("boots", EquipmentSlot.FEET); pair(); assertTrue(impulses.isEmpty());
    }
    @Test void definitionReplacementDuringProtectionCallbackRejectsJump() {
        land(); air(); onAccess = () -> configs.put("boots", config(1, 0)); pair(); assertTrue(impulses.isEmpty());
    }
    @Test void protectionDenialDoesNotSpendBudgetOrCooldown() {
        configs.put("boots", config(1, 10)); land(); air(); allowed = false; pair(); assertTrue(deadlines.isEmpty());
        allowed = true; pair(); assertEquals(1, impulses.size());
    }
    @Test void reentrantInputCannotDuplicateTheImpulse() {
        land(); air(); onAccess = this::pair; pair(); assertEquals(1, impulses.size());
    }
    @Test void teleportDuringProtectionCallbackInvalidatesCapturedSession() {
        land(); air(); onAccess = () -> listener.onTeleport(new PlayerTeleportEvent(player, location, location.clone().add(0, 20, 0)));
        pair(); assertTrue(impulses.isEmpty());
    }
    @Test void foreignFlightRightsAreNeverChangedIncludingWhenGrantedDuringCallback() {
        land(); air(); when(player.getAllowFlight()).thenReturn(true); pair(); assertTrue(impulses.isEmpty());
        when(player.getAllowFlight()).thenReturn(false); pair(); assertTrue(impulses.isEmpty());
        land(); air(); onAccess = () -> when(player.getAllowFlight()).thenReturn(true); pair(); assertTrue(impulses.isEmpty());
        listener.reload(); listener.close(); verify(player, never()).setAllowFlight(anyBoolean()); verify(player, never()).setFlying(anyBoolean());
    }
    @Test void creativeSpectatorAndPluginFlightAreExcluded() {
        for (GameMode mode : List.of(GameMode.CREATIVE, GameMode.SPECTATOR)) {
            when(player.getGameMode()).thenReturn(mode); land(); air(); pair();
        }
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL); when(player.isFlying()).thenReturn(true);
        land(); air(); pair(); assertTrue(impulses.isEmpty());
    }
    @Test void glidingAndWornGlidersKeepTheirNativeDoubleTap() {
        land(); air(); when(player.isGliding()).thenReturn(true); pair(); assertTrue(impulses.isEmpty());
        when(player.isGliding()).thenReturn(false); var chest = equip("elytra", EquipmentSlot.CHEST);
        when(chest.hasData(DataComponentTypes.GLIDER)).thenReturn(true); land(); air(); pair(); assertTrue(impulses.isEmpty());
        equipment.remove(EquipmentSlot.CHEST); pair(); assertTrue(impulses.isEmpty());
    }
    @Test void vehiclesSwimmingWaterLavaAndRiptideAreExcluded() {
        when(player.isInsideVehicle()).thenReturn(true); assertFalse(ExtraJumpListener.eligible(player));
        when(player.isInsideVehicle()).thenReturn(false); when(player.isSwimming()).thenReturn(true); assertFalse(ExtraJumpListener.eligible(player));
        when(player.isSwimming()).thenReturn(false); when(player.isInWater()).thenReturn(true); assertFalse(ExtraJumpListener.eligible(player));
        when(player.isInWater()).thenReturn(false); when(player.isInLava()).thenReturn(true); assertFalse(ExtraJumpListener.eligible(player));
        when(player.isInLava()).thenReturn(false); when(player.isRiptiding()).thenReturn(true); assertFalse(ExtraJumpListener.eligible(player));
    }
    @Test void teleportsWorldChangeAndRespawnNeedNewConfirmedGround() {
        land(); air(); listener.onTeleport(new PlayerTeleportEvent(player, location, location.clone().add(0, 10, 0)));
        pair(); assertTrue(impulses.isEmpty()); land(); air(); pair(); assertEquals(1, impulses.size());
        listener.onWorld(new PlayerChangedWorldEvent(player, world)); pair(); assertEquals(1, impulses.size());
        land(); air(); listener.onRespawn(mockRespawn()); pair(); assertEquals(1, impulses.size());
    }
    private PlayerRespawnEvent mockRespawn() { var e = mock(PlayerRespawnEvent.class); when(e.getPlayer()).thenReturn(player); return e; }
    @Test void quitJoinDeathReloadAndListenerReplacementCannotRearmInAir() {
        land(); air(); var quit = mock(PlayerQuitEvent.class); when(quit.getPlayer()).thenReturn(player); listener.onQuit(quit);
        var join = mock(PlayerJoinEvent.class); when(join.getPlayer()).thenReturn(player); listener.onJoin(join); pair(); assertTrue(impulses.isEmpty());
        land(); air(); var death = mock(PlayerDeathEvent.class); when(death.getEntity()).thenReturn(player); listener.onDeath(death); pair(); assertTrue(impulses.isEmpty());
        land(); air(); listener.reload(); pair(); assertTrue(impulses.isEmpty());
        land(); air(); listener.close(); listener = create(); pair(); assertTrue(impulses.isEmpty());
    }
    @Test void cooldownSurvivesLandingsEquipmentChangeAndListenerReplacement() {
        configs.put("boots", config(2, 10)); land(); air(); pair(); land(); air(); pair(); assertEquals(1, impulses.size());
        listener.close(); listener = create(); configs.put("boots", config(8, 0)); land(); air(); pair(); assertEquals(1, impulses.size());
        now += 9999; pair(); assertEquals(1, impulses.size()); now++; pair(); assertEquals(2, impulses.size());
    }
    @Test void nativeFallDistanceIsNeverResetAndNoFlightOrImmunityIsWritten() {
        when(player.getFallDistance()).thenReturn(18.0f); land(); air(); pair(); assertEquals(18, player.getFallDistance());
        verify(player, never()).setFallDistance(anyFloat()); verify(player, never()).setAllowFlight(anyBoolean());
        verify(player, never()).setFlying(anyBoolean()); verify(player, never()).setInvulnerable(anyBoolean());
    }
    @Test void horizontalImpulseAddsOnceAndCapsSpeedWhileVerticalStrengthIsExact() {
        velocity = new Vector(.2, -1, .4); land(); air(); pair(); assertEquals(new Vector(.2, .6, .65), impulses.getFirst());
        var v = ExtraJumpListener.impulse(new Vector(10, -5, 10), new Vector(0, 1, 0), config(1, 0));
        assertEquals(2, v.clone().setY(0).length(), 1e-9); assertEquals(.6, v.getY());
        assertNull(ExtraJumpListener.impulse(new Vector(Double.NaN, 0, 0), new Vector(), config(1, 0)));
    }
    @Test void closedOfflineAndDeadPlayersNeverJump() {
        land(); air(); when(player.isOnline()).thenReturn(false); pair(); when(player.isOnline()).thenReturn(true);
        when(player.isDead()).thenReturn(true); land(); air(); pair(); when(player.isDead()).thenReturn(false);
        land(); air(); listener.close(); pair(); listener.observe(player); assertTrue(impulses.isEmpty());
    }
    @Test void invalidConfigFailsClosedAndDefaultsAreFinite() {
        var y = new YamlConfiguration(); var m = ExtraJumpMechanic.fromSection(y);
        assertEquals(1, m.count()); assertEquals("armor_feet", m.slot()); assertEquals(.6, m.verticalStrength());
        for (var entry : Map.<String, Object>of("count", 1.5, "vertical_strength", Double.NaN, "horizontal_impulse", -1,
            "slot", "inventory", "conditions", "bad", "cooldown", -1, "uses", Map.of("max", 3)).entrySet()) {
            y = new YamlConfiguration(); y.set(entry.getKey(), entry.getValue()); var invalid = y;
            assertThrows(IllegalArgumentException.class, () -> ExtraJumpMechanic.fromSection(invalid), entry.getKey());
        }
    }

    @Test void shippedWindsprungExampleLoadsWithOneExtraJump() throws Exception {
        try (var stream = getClass().getResourceAsStream("/examples/EXTRA_JUMP_CONFIG_EXAMPLE.yml")) {
            assertNotNull(stream);
            var yaml = YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(stream, java.nio.charset.StandardCharsets.UTF_8));
            var m = ExtraJumpMechanic.fromSection(yaml.getConfigurationSection("windsprung_stiefel.Mechanics.extra_jump"));
            assertEquals(1, m.count()); assertEquals("armor_feet", m.slot()); assertEquals(0, m.cooldownSeconds());
        }
    }
}
