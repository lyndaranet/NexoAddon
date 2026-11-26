package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.Repair.RepairListener;
import zone.vao.nexoAddon.items.mechanics.Repair.RepairListener.Attempt;
import zone.vao.nexoAddon.items.mechanics.Repair.RepairListener.Result;
import zone.vao.nexoAddon.utils.ItemConfigUtil;

/** Runs the production activation path, including inventory writes, real MechanicLimits and XP/cooldown booking. */
class RepairTest {
    private Player player;
    private Inventory inventory;
    private InventoryClickEvent event;
    private final AtomicInteger xp = new AtomicInteger(100);
    private Stack source;
    private Stack target;
    private ItemStack writtenSource;
    private ItemStack writtenTarget;

    @BeforeEach
    void setup() {
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.calculateTotalExperiencePoints()).thenAnswer(call -> xp.get());
        doAnswer(call -> { xp.addAndGet(call.getArgument(0)); return null; })
            .when(player).giveExp(anyInt(), eq(false));
        World world = mock(World.class);
        when(world.getName()).thenReturn("farmwelt");
        when(player.getWorld()).thenReturn(world);
        inventory = mock(Inventory.class);
        event = mock(InventoryClickEvent.class);
        when(event.getClickedInventory()).thenReturn(inventory);
        when(event.getSlot()).thenReturn(4);
        doAnswer(call -> { writtenTarget = call.getArgument(1); return null; })
            .when(inventory).setItem(eq(4), any());
        doAnswer(call -> { writtenSource = call.getArgument(0); return null; })
            .when(player).setItemOnCursor(any());
        source = new Stack(Material.PAPER, 3, 0, 0);
        target = new Stack(Material.DIAMOND_PICKAXE, 1, 80, 1561);
    }

    private Repair repair(double ratio, int amount, int cost, int cooldown, MechanicLimits limits) {
        return new Repair(ratio, amount, List.of(), List.of(), List.of(), List.of(), cost, cooldown, limits);
    }

    private Repair repair(int cost, MechanicLimits limits) { return repair(0, 50, cost, 10, limits); }

    private Attempt activate(Repair repair, long now) {
        return RepairListener.activate(player, source.item, target.item, "test_kit", repair, event, now);
    }

    private static MechanicLimits limits(int max, String onEmpty) throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString("uses:\n  max: " + max + "\n  on_empty: " + onEmpty);
        return MechanicLimits.fromSection(config);
    }

    private void assertUnchanged(int expectedXp) {
        assertEquals(expectedXp, xp.get());
        assertNull(writtenSource);
        assertNull(writtenTarget);
        assertEquals(3, source.amount);
        verify(player, never()).giveExp(anyInt(), anyBoolean());
        verify(player, never()).updateInventory();
    }

    @Test
    void sufficientPointsRepairAndChargeExactlyOnce() {
        xp.set(25);
        assertEquals(Result.SUCCESS, activate(repair(17, MechanicLimits.NONE), 1000).result());
        assertEquals(8, xp.get());
        assertEquals(30, ((Damageable) writtenTarget.getItemMeta()).getDamage());
        assertEquals(2, writtenSource.getAmount());
        assertEquals(80, target.damage, "Prepare must use copies");
        verify(player).giveExp(-17, false);
        verify(player, never()).getTotalExperience();
    }

    @Test
    void missingPointsDoNotRepairConsumeUsesOrStartCooldown() throws Exception {
        MechanicLimits limits = limits(3, "keep");
        Repair repair = repair(25, limits);
        xp.set(24);
        assertEquals(Result.INSUFFICIENT_XP, activate(repair, 1000).result());
        assertUnchanged(24);
        assertEquals(80, target.damage);
        assertTrue(source.pdcValues.isEmpty(), "No lazy uses initialization on failed attempt");
        xp.set(25);
        assertEquals(Result.SUCCESS, activate(repair, 1001).result());
        assertEquals(0, xp.get());
        assertEquals(2, limits.getUses(writtenSource));
    }

    @Test
    void fullyRepairedEquipmentIsFreeAndDoesNotStartCooldown() {
        target.damage = 0;
        Repair repair = repair(25, MechanicLimits.NONE);
        assertEquals(Result.NO_REPAIR, activate(repair, 1000).result());
        assertUnchanged(100);
        target.damage = 1;
        assertEquals(Result.SUCCESS, activate(repair, 1001).result());
    }

    @Test
    void nearMaximumDurabilityClampsDamageToZeroButChargesFullActivation() {
        target.damage = 1;
        assertEquals(Result.SUCCESS, activate(repair(25, MechanicLimits.NONE), 1000).result());
        assertEquals(0, ((Damageable) writtenTarget.getItemMeta()).getDamage());
        assertEquals(75, xp.get());
    }

    @Test
    void nonDamageableAndItemsWithoutMaximumDurabilityAreIneligible() {
        target = new Stack(Material.PAPER, 1, 3, 0);
        assertEquals(Result.NO_REPAIR, activate(repair(25, MechanicLimits.NONE), 1000).result());
        when(target.item.getItemMeta()).thenReturn(mock(ItemMeta.class));
        assertEquals(Result.NO_REPAIR, activate(repair(25, MechanicLimits.NONE), 1001).result());
        assertUnchanged(100);
    }

    @Test
    void noRepairAmountNeverChargesOrStartsCooldown() throws Exception {
        MechanicLimits limits = limits(3, "keep");
        assertEquals(Result.NO_REPAIR, activate(repair(0, 0, 25, 10, limits), 1000).result());
        assertUnchanged(100);
        assertTrue(source.pdcValues.isEmpty());
        assertEquals(Result.SUCCESS, activate(repair(25, limits), 1001).result());
    }

    @Test
    void rejectedTargetMetaDoesNotChargeOrConsumeUses() throws Exception {
        target.acceptMeta = false;
        MechanicLimits limits = limits(3, "keep");
        assertEquals(Result.NO_REPAIR, activate(repair(25, limits), 1000).result());
        assertUnchanged(100);
        assertEquals(80, target.damage);
        assertTrue(source.pdcValues.isEmpty());
    }

    @Test
    void usesAndXpChargeTogetherAndCooldownOnlyFollowsSuccess() throws Exception {
        MechanicLimits limits = limits(3, "keep");
        Repair repair = repair(25, limits);
        assertEquals(Result.SUCCESS, activate(repair, 1000).result());
        assertEquals(2, limits.getUses(writtenSource));
        assertEquals(3, writtenSource.getAmount(), "Explicit uses replace the legacy charge");
        ItemStack successfulSource = writtenSource;
        ItemStack successfulTarget = writtenTarget;
        assertEquals(Result.COOLDOWN, activate(repair, 1001).result());
        assertSame(successfulSource, writtenSource);
        assertSame(successfulTarget, writtenTarget);
        assertEquals(75, xp.get());
        verify(player, times(1)).giveExp(-25, false);
        assertEquals(Result.SUCCESS, activate(repair, 11000).result());
        assertEquals(50, xp.get());
    }

    @Test
    void exhaustedUsesLeaveXpAndEquipmentAndCooldownUntouched() throws Exception {
        MechanicLimits limits = limits(1, "keep");
        assertEquals(MechanicLimits.UseResult.LAST_USE, limits.tryUse(source.item));
        assertEquals(Result.EMPTY, activate(repair(25, limits), 1000).result());
        assertUnchanged(100);
        assertEquals(80, target.damage);
        assertEquals(0, limits.getUses(source.item));
        source = new Stack(Material.PAPER, 3, 0, 0);
        assertEquals(Result.SUCCESS, activate(repair(25, limits), 1001).result());
    }

    @Test
    void lastUseModesCommitOnlyAlongsideRepairAndXp() throws Exception {
        for (String mode : List.of("destroy", "keep", "consume")) {
            when(player.getUniqueId()).thenReturn(UUID.randomUUID());
            source = new Stack(Material.PAPER, 3, 0, 0);
            MechanicLimits limits = limits(1, mode);
            assertEquals(Result.SUCCESS, activate(repair(10, limits), 1000).result(), mode);
            assertEquals(mode.equals("destroy") ? 0 : mode.equals("consume") ? 2 : 3, writtenSource.getAmount());
            if (!mode.equals("destroy")) assertEquals(mode.equals("keep") ? 0 : 1, limits.getUses(writtenSource));
        }
        assertEquals(70, xp.get());
    }

    @Test
    void absentXpOptionPreservesFreeLegacyConsumableAndDurableKit() {
        Repair legacy = new Repair(0, 50, List.of(), List.of(), List.of(), List.of());
        xp.set(0);
        assertEquals(Result.SUCCESS, activate(legacy, 1000).result());
        assertEquals(2, writtenSource.getAmount());
        source = new Stack(Material.DIAMOND_PICKAXE, 2, 1, 2);
        assertEquals(Result.SUCCESS, activate(legacy, 1001).result());
        assertEquals(1, writtenSource.getAmount());
        assertEquals(0, ((Damageable) writtenSource.getItemMeta()).getDamage());
        verify(player, never()).calculateTotalExperiencePoints();
        verify(player, never()).giveExp(anyInt(), anyBoolean());
    }

    @Test
    void ratioKeepsPrecedenceAndRoundsUp() {
        target.damage = 3;
        assertEquals(Result.SUCCESS, activate(repair(0.5, 50, 25, 0, MechanicLimits.NONE), 1000).result());
        assertEquals(1, ((Damageable) writtenTarget.getItemMeta()).getDamage());
    }

    @Test
    void customMaximumOnNonToolMaterialIsSupported() {
        target = new Stack(Material.PAPER, 1, 2, 100);
        assertEquals(Result.SUCCESS, activate(repair(25, MechanicLimits.NONE), 1000).result());
        assertEquals(0, ((Damageable) writtenTarget.getItemMeta()).getDamage());
    }

    @Test
    void forbiddenWorldDoesNotBookAnything() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString("worlds:\n  deny: [farmwelt]");
        assertEquals(Result.DENIED, activate(repair(25, MechanicLimits.fromSection(config)), 1000).result());
        assertUnchanged(100);
    }

    @Test
    void actualExampleYamlLoadsCostsCooldownFiltersAndLimits() throws Exception {
        YamlConfiguration config;
        try (var reader = new InputStreamReader(getClass().getResourceAsStream("/repair-xp.yml"), StandardCharsets.UTF_8)) {
            config = YamlConfiguration.loadConfiguration(reader);
        }
        Mechanics mechanics = new Mechanics("xp_repair_kit");
        var loader = ItemConfigUtil.class.getDeclaredMethod("loadRepairMechanic",
            org.bukkit.configuration.ConfigurationSection.class, Mechanics.class);
        loader.setAccessible(true);
        loader.invoke(null, config.getConfigurationSection("xp_repair_kit"), mechanics);
        Repair repair = mechanics.getRepair();
        assertNotNull(repair);
        assertEquals(25, repair.xpCost());
        assertEquals(10, repair.cooldownSeconds());
        assertEquals(50, repair.fixedAmount());
        assertEquals(List.of(Material.DIAMOND_PICKAXE, Material.IRON_SWORD), repair.materials());
        assertEquals(3, repair.limits().getUses(source.item));
        assertEquals(Result.SUCCESS, activate(repair, 1000).result());

        var section = config.getConfigurationSection("xp_repair_kit.Mechanics.repair");
        section.set("xp_cost", null);
        section.set("cooldown_seconds", null);
        section.set("uses", null);
        loader.invoke(null, config.getConfigurationSection("xp_repair_kit"), mechanics);
        assertEquals(0, mechanics.getRepair().xpCost());
        assertEquals(0, mechanics.getRepair().cooldownSeconds());
        assertFalse(mechanics.getRepair().limits().hasUses());
    }

    @Test
    void targetFiltersKeepVanillaAndResolvedNexoIdsWithBlacklistPrecedence() {
        Repair byMaterial = new Repair(0, 50, List.of(Material.DIAMOND_PICKAXE), List.of(), List.of(), List.of());
        assertTrue(RepairListener.isItemAllowed(target.item, byMaterial, null));
        Repair byId = new Repair(0, 50, List.of(), List.of("custom_tool"), List.of(), List.of());
        assertTrue(RepairListener.isItemAllowed(target.item, byId, "custom_tool"));
        assertFalse(RepairListener.isItemAllowed(target.item, byId, null));
        assertFalse(RepairListener.isItemAllowed(target.item, byId, "other_tool"));
        Repair blockedId = new Repair(0, 50, List.of(Material.DIAMOND_PICKAXE), List.of(), List.of(), List.of("custom_tool"));
        assertFalse(RepairListener.isItemAllowed(target.item, blockedId, "custom_tool"));
        Repair blockedMaterial = new Repair(0, 50, List.of(), List.of("custom_tool"), List.of(Material.DIAMOND_PICKAXE), List.of());
        assertFalse(RepairListener.isItemAllowed(target.item, blockedMaterial, "custom_tool"));
        assertUnchanged(100);
    }

    /** Small stateful Bukkit doubles: clone copies meta/PDC, so tests detect accidental writes to originals. */
    private static class Stack {
        final ItemStack item = mock(ItemStack.class);
        final Damageable meta = mock(Damageable.class);
        final Map<NamespacedKey, Object> pdcValues = new HashMap<>();
        Material material;
        int amount;
        int damage;
        final int max;
        boolean acceptMeta = true;

        Stack(Material material, int amount, int damage, int max) {
            this.material = material;
            this.amount = amount;
            this.damage = damage;
            this.max = max;
            PersistentDataContainer pdc = mock(PersistentDataContainer.class, call -> {
                NamespacedKey key = call.getArguments().length > 0 && call.getArgument(0) instanceof NamespacedKey k ? k : null;
                return switch (call.getMethod().getName()) {
                    case "getOrDefault" -> pdcValues.getOrDefault(key, call.getArgument(2));
                    case "get" -> pdcValues.get(key);
                    case "set" -> { pdcValues.put(key, call.getArgument(2)); yield null; }
                    case "has" -> pdcValues.containsKey(key);
                    default -> RETURNS_DEFAULTS.answer(call);
                };
            });
            when(meta.getPersistentDataContainer()).thenReturn(pdc);
            when(meta.getDamage()).thenAnswer(call -> this.damage);
            when(meta.hasMaxDamage()).thenReturn(true);
            when(meta.getMaxDamage()).thenReturn(max);
            doAnswer(call -> { this.damage = call.getArgument(0); return null; }).when(meta).setDamage(anyInt());
            when(item.getType()).thenAnswer(call -> this.material);
            when(item.getAmount()).thenAnswer(call -> this.amount);
            when(item.getItemMeta()).thenReturn(meta);
            when(item.setItemMeta(any())).thenAnswer(call -> acceptMeta);
            doAnswer(call -> { this.amount = call.getArgument(0); return null; }).when(item).setAmount(anyInt());
            doAnswer(call -> { this.material = call.getArgument(0); return null; }).when(item).setType(any());
            when(item.clone()).thenAnswer(call -> {
                Stack copy = new Stack(this.material, this.amount, this.damage, this.max);
                copy.pdcValues.putAll(pdcValues);
                copy.acceptMeta = acceptMeta;
                return copy.item;
            });
        }
    }
}
