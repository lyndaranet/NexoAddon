package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MaterialCounterMechanicTest {
    // Reuse the existing serverless Paper registry fixture used by equipment-mechanic tests.
    private static final Object REGISTRY_FIXTURE = IncomingDamageListenerTest.EFFECT;
    private final Map<Integer, ItemStack> slots = new HashMap<>();
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, MaterialCounterMechanic> mechanics = new HashMap<>();
    private final Map<String, Set<String>> memberships = new HashMap<>();
    private final List<Runnable> queued = new ArrayList<>();
    private final List<BukkitTask> tasks = new ArrayList<>();
    private final List<Component> sent = new ArrayList<>();
    private final List<Player> online = new ArrayList<>();
    private Player player;
    private PlayerInventory inventory;
    private MaterialCounterListener listener;
    private int tick;
    private int held;

    @BeforeEach void setup() {
        player = mock(Player.class);
        inventory = mock(PlayerInventory.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.getInventory()).thenReturn(inventory);
        World world = mock(World.class);
        when(world.getName()).thenReturn("world");
        when(player.getWorld()).thenReturn(world);
        when(inventory.getHeldItemSlot()).thenAnswer(call -> held);
        when(inventory.getItem(anyInt())).thenAnswer(call -> slots.get(call.getArgument(0)));
        when(inventory.getItemInMainHand()).thenAnswer(call -> slots.get(held));
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(call -> slots.get(switch ((EquipmentSlot) call.getArgument(0)) {
            case HAND -> held; case OFF_HAND -> 40; case HEAD -> 39;
            case CHEST -> 38; case LEGS -> 37; case FEET -> 36;
            default -> -1;
        }));
        doAnswer(call -> { sent.add(call.getArgument(0)); return null; }).when(player).sendActionBar(any(Component.class));
        online.add(player);
        listener = new MaterialCounterListener(ids::get, mechanics::get, memberships::get, action -> {
            queued.add(action);
            BukkitTask task = mock(BukkitTask.class);
            tasks.add(task);
            return task;
        }, () -> online, target -> Component.text(target.nexoId() == null ? target.material().name() : target.nexoId()), () -> tick);
    }

    private ItemStack item(int slot, Material material, int amount, String id) {
        ItemStack item = mock(ItemStack.class);
        Material type = material;
        if (material == Material.AIR) {
            type = mock(Material.class);
            when(type.isAir()).thenReturn(true);
        }
        when(item.getType()).thenReturn(type);
        when(item.getAmount()).thenReturn(amount);
        when(item.displayName()).thenReturn(Component.text(id == null ? material.name() : id));
        slots.put(slot, item);
        if (id != null) ids.put(item, id);
        return item;
    }

    private MaterialCounterMechanic config(String target, String... scope) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("target", target);
        if (scope.length > 0) yaml.set("scope", List.of(scope));
        return parse(yaml);
    }

    private MaterialCounterMechanic parse(YamlConfiguration yaml) {
        return MaterialCounterMechanic.fromSection(yaml, Set.of("crystal", "other")::contains,
            Set.of(Material.STONE, Material.PAPER, Material.DIAMOND, Material.SHULKER_BOX)::contains);
    }

    private void equip(MaterialCounterMechanic config) {
        item(40, Material.STICK, 1, "counter");
        mechanics.put("counter", config);
    }

    private long count(MaterialCounterMechanic m) { return m.count(inventory, m.resolve(inventory, ids::get), ids::get); }
    private Component last() { return sent.get(sent.size() - 1); }
    private Component display(String name, long amount) { return MaterialCounterListener.render(MaterialCounterMechanic.DEFAULT_ACTIONBAR, Component.text(name), amount); }
    private void flush() {
        List<Runnable> batch = new ArrayList<>(queued);
        queued.clear();
        batch.forEach(Runnable::run);
    }

    @Test void stacksSumAmountsIncludingPartialAndOversizedStacksWithoutMutatingThem() {
        ItemStack first = item(0, Material.STONE, 64, null);
        item(9, Material.STONE, 17, null);
        item(35, Material.STONE, 128, null);
        item(10, Material.DIAMOND, 64, null);
        item(11, Material.STONE, 0, null);
        item(12, Material.AIR, 64, null);
        assertEquals(209, count(config("STONE")));
        verify(first, never()).setAmount(anyInt());
        verify(first, never()).getItemMeta();
    }

    @Test void vanillaFilterExcludesEveryNexoCarrierAndExactIdIsCaseSensitive() {
        item(0, Material.PAPER, 64, null);
        item(1, Material.PAPER, 16, "crystal");
        item(2, Material.PAPER, 8, "other");
        item(3, Material.DIAMOND, 3, "crystal");
        item(4, Material.PAPER, 2, "Crystal");
        assertEquals(64, count(config("PAPER")));
        assertEquals(19, count(config("nexo:crystal")));
        var yaml = new YamlConfiguration();
        yaml.set("target", "PAPER"); yaml.set("include_nexo", true);
        assertEquals(90, count(parse(yaml)));
    }

    @Test void renamedOrTaggedVanillaStacksCountWithoutRequiringPristineMetadata() {
        ItemStack renamed = item(0, Material.STONE, 9, null);
        when(renamed.displayName()).thenReturn(Component.text("Special name"));
        assertEquals(9, count(config("STONE")));
        verify(renamed, never()).getItemMeta();
    }

    @Test void defaultRangeExcludesArmorOffhandCursorAndNestedContents() {
        item(0, Material.STONE, 3, null);
        item(9, Material.STONE, 4, null);
        item(35, Material.STONE, 5, null);
        for (int i = 36; i <= 40; i++) item(i, Material.STONE, 10, null);
        ItemStack box = item(10, Material.SHULKER_BOX, 1, null);
        assertEquals(12, count(config("STONE")));
        verify(box, never()).getItemMeta();
        verify(inventory, never()).getContents();
        verify(player, never()).getItemOnCursor();
    }

    @Test void explicitRangesAndOverlapsCountEachPhysicalSlotOnce() {
        held = 4;
        item(4, Material.STONE, 2, null);
        item(8, Material.STONE, 3, null);
        item(9, Material.STONE, 5, null);
        item(35, Material.STONE, 7, null);
        for (int i = 36; i < 40; i++) item(i, Material.STONE, 11, null);
        item(40, Material.STONE, 13, null);
        assertEquals(5, count(config("STONE", "hotbar")));
        assertEquals(12, count(config("STONE", "main_inventory")));
        assertEquals(2, count(config("STONE", "mainhand")));
        assertEquals(13, count(config("STONE", "offhand")));
        assertEquals(44, count(config("STONE", "armor")));
        assertEquals(74, count(config("STONE", "storage", "hotbar", "main_inventory", "mainhand", "offhand", "armor")));
    }

    @Test void dynamicMainhandTargetTracksMaterialAndExactCustomIdentity() {
        var dynamic = config("mainhand"); equip(dynamic);
        item(0, Material.STONE, 5, null); item(9, Material.STONE, 64, null);
        listener.refresh(player); assertEquals(display("STONE", 69), last());
        item(0, Material.PAPER, 2, "crystal"); item(1, Material.PAPER, 7, "crystal");
        item(2, Material.PAPER, 40, "other"); item(3, Material.PAPER, 60, null);
        listener.refresh(player); assertEquals(display("crystal", 9), last());
        held = 3;
        listener.refresh(player); assertEquals(display("PAPER", 60), last());
        slots.remove(3);
        listener.refresh(player); assertEquals(Component.empty(), last());
        item(3, Material.AIR, 1, null);
        assertNull(dynamic.resolve(inventory, ids::get));
    }

    @Test void fixedTargetDisplaysZeroAndRetainsItWhenAllStacksDisappear() {
        equip(config("nexo:crystal"));
        listener.refresh(player); assertEquals(display("crystal", 0), last());
        item(9, Material.PAPER, 5, "crystal");
        listener.refresh(player); assertEquals(display("crystal", 5), last());
        slots.remove(9);
        listener.refresh(player); assertEquals(display("crystal", 0), last());
    }

    @Test void templateSupportsComponentsZeroAndEscapesMaterialMarkup() {
        assertEquals(Component.text("<red>Gem = 0"), MaterialCounterListener.render("<material> = <amount>", Component.text("<red>Gem"), 0));
    }

    @Test void manyInventoryEventsCoalesceAndReadCommittedStateOnFollowingTick() {
        equip(config("STONE"));
        InventoryClickEvent click = mock(InventoryClickEvent.class); when(click.getWhoClicked()).thenReturn(player);
        InventoryDragEvent drag = mock(InventoryDragEvent.class); when(drag.getWhoClicked()).thenReturn(player);
        for (int i = 0; i < 20; i++) { listener.onClick(click); listener.onDrag(drag); }
        assertEquals(1, queued.size()); assertTrue(sent.isEmpty());
        item(0, Material.STONE, 12, null);
        flush(); assertEquals(display("STONE", 12), last());
    }

    @Test void pickupDropAndConsumptionRefreshAndCoalesceTogether() {
        equip(config("STONE")); item(9, Material.STONE, 8, null);
        EntityPickupItemEvent pickup = mock(EntityPickupItemEvent.class); when(pickup.getEntity()).thenReturn(player);
        listener.onPickup(pickup);
        when(slots.get(9).getAmount()).thenReturn(15);
        flush(); assertEquals(display("STONE", 15), last());
        PlayerDropItemEvent drop = mock(PlayerDropItemEvent.class); when(drop.getPlayer()).thenReturn(player);
        PlayerItemConsumeEvent consume = mock(PlayerItemConsumeEvent.class); when(consume.getPlayer()).thenReturn(player);
        listener.onDrop(drop); listener.onConsume(consume);
        assertEquals(1, queued.size());
        slots.remove(9);
        flush(); assertEquals(display("STONE", 0), last());
    }

    @Test void heldAndSwapEventsReevaluateSourcesAndTargets() {
        equip(config("mainhand")); item(0, Material.STONE, 6, null); item(1, Material.DIAMOND, 2, null);
        PlayerItemHeldEvent heldEvent = mock(PlayerItemHeldEvent.class); when(heldEvent.getPlayer()).thenReturn(player);
        listener.onHeld(heldEvent); held = 1;
        flush(); assertEquals(display("DIAMOND", 2), last());
        PlayerSwapHandItemsEvent swap = mock(PlayerSwapHandItemsEvent.class); when(swap.getPlayer()).thenReturn(player);
        listener.onSwap(swap);
        slots.put(1, slots.remove(40));
        flush(); assertEquals(Component.empty(), last());
    }

    @Test void shootingProjectilesAndBucketsRefreshAfterConsumption() {
        equip(config("STONE")); item(9, Material.STONE, 4, null);
        EntityShootBowEvent shoot = mock(EntityShootBowEvent.class); when(shoot.getEntity()).thenReturn(player);
        ProjectileLaunchEvent launch = mock(ProjectileLaunchEvent.class);
        org.bukkit.entity.Projectile projectile = mock(org.bukkit.entity.Projectile.class);
        when(launch.getEntity()).thenReturn(projectile); when(projectile.getShooter()).thenReturn(player);
        PlayerBucketFillEvent fill = mock(PlayerBucketFillEvent.class); when(fill.getPlayer()).thenReturn(player);
        PlayerBucketEmptyEvent empty = mock(PlayerBucketEmptyEvent.class); when(empty.getPlayer()).thenReturn(player);
        listener.onShoot(shoot); listener.onLaunch(launch); listener.onBucketFill(fill); listener.onBucketEmpty(empty);
        assertEquals(1, queued.size());
        when(slots.get(9).getAmount()).thenReturn(3);
        flush(); assertEquals(display("STONE", 3), last());
    }

    @Test void activationUsesAllExistingEquipmentSlotRulesAndIgnoresBackpackCopies() {
        Map<String, Integer> positions = Map.of("mainhand", 0, "offhand", 40, "armor_head", 39,
            "armor_chest", 38, "armor_legs", 37, "armor_feet", 36);
        for (var position : positions.entrySet()) {
            slots.clear();
            YamlConfiguration yaml = new YamlConfiguration(); yaml.set("target", "STONE"); yaml.set("slot", position.getKey());
            mechanics.put("counter", parse(yaml));
            item(9, Material.STICK, 1, "counter");
            int before = sent.size(); listener.refresh(player);
            if (before > 0) assertEquals(Component.empty(), last());
            item(position.getValue(), Material.STICK, 1, "counter");
            listener.refresh(player); assertEquals(display("STONE", 0), last());
            slots.remove(position.getValue()); listener.refresh(player); assertEquals(Component.empty(), last());
        }
        YamlConfiguration yaml = new YamlConfiguration(); yaml.set("target", "STONE"); yaml.set("slot", "any");
        mechanics.put("counter", parse(yaml));
        item(39, Material.STICK, 1, "counter");
        int before = sent.size(); listener.refresh(player); assertEquals(before, sent.size());
        item(40, Material.STICK, 1, "counter"); listener.refresh(player); assertEquals(display("STONE", 0), last());
    }

    @Test void deterministicWinnerAndFallbackNeverCreateAdditionalDisplayTasks() {
        equip(config("STONE"));
        mechanics.put("main_counter", new MaterialCounterMechanic("mainhand", new MaterialCounterMechanic.Target(Material.DIAMOND, null), Set.of("storage"), false,
            MaterialCounterMechanic.DEFAULT_ACTIONBAR, MechanicLimits.NONE, List.of()));
        item(0, Material.STICK, 1, "main_counter");
        listener.scheduleRefresh(player); listener.scheduleRefresh(player);
        assertEquals(1, tasks.size()); flush(); assertEquals(display("DIAMOND", 0), last());
        slots.remove(0);
        listener.refresh(player); assertEquals(display("STONE", 0), last());
        assertEquals(1, tasks.size());
        slots.remove(40); listener.refresh(player); assertEquals(Component.empty(), last());
        int size = sent.size(); listener.refresh(player); assertEquals(size, sent.size());
    }

    @Test void reconciliationFindsSilentChangesAndRefreshesUnchangedDisplayOnlyAfterTwentyTicks() {
        equip(config("STONE")); item(9, Material.STONE, 2, null);
        listener.reconcile(); assertEquals(display("STONE", 2), last());
        listener.refresh(player); assertEquals(1, sent.size());
        tick = 19; listener.refresh(player); assertEquals(1, sent.size());
        tick = 20; listener.reconcile(); assertEquals(2, sent.size());
        when(slots.get(9).getAmount()).thenReturn(11);
        tick = 40; listener.reconcile(); assertEquals(display("STONE", 11), last());
        slots.remove(40); tick = 60; listener.reconcile(); assertEquals(Component.empty(), last());
        equip(config("STONE")); tick = 80; listener.reconcile(); assertEquals(display("STONE", 11), last());
    }

    @Test void sharedSetAndWorldChecksActivateAndDeactivateWithoutReequipping() {
        YamlConfiguration yaml = new YamlConfiguration(); yaml.set("target", "STONE");
        yaml.set("worlds.allow", List.of("world"));
        yaml.set("conditions.sets", List.of(Map.of("set", "explorer", "min_parts", 2)));
        equip(parse(yaml)); listener.refresh(player); assertTrue(sent.isEmpty());
        item(39, Material.PAPER, 64, "hat"); memberships.put("hat", Set.of("explorer"));
        listener.refresh(player); assertTrue(sent.isEmpty()); // stack size is not a set-part count
        item(36, Material.PAPER, 1, "boots"); memberships.put("boots", Set.of("explorer"));
        listener.refresh(player); assertEquals(display("STONE", 0), last());
        when(player.getWorld().getName()).thenReturn("event");
        listener.reconcile(); assertEquals(Component.empty(), last());
        when(player.getWorld().getName()).thenReturn("world");
        listener.reconcile(); assertEquals(display("STONE", 0), last());
        slots.remove(39); listener.reconcile(); assertEquals(Component.empty(), last());
    }

    @Test void failedSharedJobOrWorldPrerequisiteAllowsNextEligibleSource() {
        equip(config("STONE"));
        MechanicLimits denied = mock(MechanicLimits.class); when(denied.isAllowedFor(player)).thenReturn(false);
        var first = new MaterialCounterMechanic("mainhand", new MaterialCounterMechanic.Target(Material.DIAMOND, null), Set.of("storage"), false,
            MaterialCounterMechanic.DEFAULT_ACTIONBAR, denied, List.of());
        mechanics.put("first", first); item(0, Material.STICK, 1, "first");
        listener.refresh(player); assertEquals(display("STONE", 0), last());
        verify(denied).isAllowedFor(player);
        when(denied.isAllowedFor(player)).thenReturn(true);
        listener.reconcile(); assertEquals(display("DIAMOND", 0), last());
    }

    @Test void logoutAndCloseCancelPendingWorkAndStaleCallbacksCannotRestoreDisplay() {
        equip(config("STONE")); listener.refresh(player); listener.scheduleRefresh(player);
        PlayerQuitEvent quit = mock(PlayerQuitEvent.class); when(quit.getPlayer()).thenReturn(player);
        listener.onQuit(quit); verify(tasks.get(0)).cancel();
        int size = sent.size(); flush(); assertEquals(size, sent.size());
        listener.scheduleRefresh(player); listener.close(); verify(tasks.get(1)).cancel();
        size = sent.size(); flush(); listener.reconcile(); listener.refresh(player); listener.reload();
        assertEquals(size, sent.size());
    }

    @Test void reloadClearsOldDisplayAndInvalidatesBatchBeforeUsingNewConfiguration() {
        equip(config("STONE")); listener.refresh(player); listener.scheduleRefresh(player);
        mechanics.put("counter", config("nexo:crystal"));
        listener.reload(); assertEquals(Component.empty(), last()); verify(tasks.get(0)).cancel();
        assertEquals(2, queued.size()); flush();
        assertEquals(display("crystal", 0), last()); assertEquals(3, sent.size());
        mechanics.clear(); listener.reload(); flush(); assertEquals(Component.empty(), last());
    }

    @Test void oneBatchServesMultiplePlayersAndQuittingOneDoesNotCancelOtherUpdates() {
        equip(config("STONE"));
        Player other = mock(Player.class); when(other.getUniqueId()).thenReturn(UUID.randomUUID());
        when(other.isOnline()).thenReturn(true); when(other.getInventory()).thenReturn(inventory);
        World world = player.getWorld();
        when(other.getWorld()).thenReturn(world); online.add(other);
        listener.scheduleRefresh(player); listener.scheduleRefresh(other);
        listener.deactivate(player); verify(tasks.get(0), never()).cancel();
        flush(); verify(other).sendActionBar(display("STONE", 0)); assertTrue(sent.isEmpty());
    }

    @Test void blankDisplayDisablesSourceAndDeathClearsItUntilRespawn() {
        YamlConfiguration yaml = new YamlConfiguration(); yaml.set("target", "STONE"); yaml.set("actionbar", "");
        equip(parse(yaml)); listener.refresh(player); assertTrue(sent.isEmpty());
        equip(config("STONE")); listener.refresh(player); assertEquals(display("STONE", 0), last());
        when(player.isDead()).thenReturn(true); listener.reconcile(); assertEquals(Component.empty(), last());
        when(player.isDead()).thenReturn(false);
        PlayerRespawnEvent event = mock(PlayerRespawnEvent.class); when(event.getPlayer()).thenReturn(player);
        listener.onRespawn(event); flush(); assertEquals(display("STONE", 0), last());
    }

    @Test void configurationDefaultsAndValidationFailClosed() {
        var defaults = parse(new YamlConfiguration());
        assertEquals("offhand", defaults.slot()); assertNull(defaults.target());
        assertEquals(Set.of("storage"), defaults.scope()); assertFalse(defaults.includeNexo());
        assertEquals(Material.STONE, config("minecraft:stone").target().material());
        for (Map.Entry<String, Object> bad : List.<Map.Entry<String, Object>>of(
            Map.entry("target", "nexo:Crystal"), Map.entry("target", "nexo:"), Map.entry("target", "AIR"),
            Map.entry("target", "no_item"), Map.entry("target", 3), Map.entry("slot", "inventory"),
            Map.entry("scope", "storage"), Map.entry("scope", List.of()), Map.entry("scope", List.of("bag")),
            Map.entry("include_nexo", "true"), Map.entry("actionbar", false), Map.entry("uses", Map.of("max", 10)),
            Map.entry("worlds", "world"), Map.entry("worlds.allow", "world"), Map.entry("conditions", false),
            Map.entry("conditions.sets", "explorer"), Map.entry("conditions.on_sneak", true))) {
            YamlConfiguration yaml = new YamlConfiguration(); yaml.set(bad.getKey(), bad.getValue());
            assertThrows(IllegalArgumentException.class, () -> parse(yaml), bad.toString());
        }
    }

    @Test void shippedExamplesParseAndReferenceAnExistingExactCustomTarget() throws Exception {
        try (var reader = new InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream("/examples/MATERIAL_COUNTER_CONFIG_EXAMPLE.yml")), StandardCharsets.UTF_8)) {
            var yaml = YamlConfiguration.loadConfiguration(reader);
            assertNotNull(MaterialCounterMechanic.fromSection(yaml.getConfigurationSection("materialblick.Mechanics.material_counter"), yaml::contains, m -> true));
            var fixed = MaterialCounterMechanic.fromSection(yaml.getConfigurationSection("kristallzaehler.Mechanics.material_counter"), yaml::contains, m -> true);
            assertEquals("lyndara_crystal", fixed.target().nexoId());
        }
    }
}
