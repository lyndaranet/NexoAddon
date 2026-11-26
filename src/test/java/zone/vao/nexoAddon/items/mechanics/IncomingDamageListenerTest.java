package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.papermc.paper.registry.RegistryAccess;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class IncomingDamageListenerTest {
    static final PotionEffectType EFFECT = effectType();

    // Supply API registries without starting a Minecraft server. The actual PotionEffect objects remain real.
    @SuppressWarnings({"rawtypes", "unchecked"})
    static PotionEffectType effectType() {
        try (var access = mockStatic(RegistryAccess.class)) {
            RegistryAccess provider = mock(RegistryAccess.class, call -> {
                if (call.getMethod().getReturnType() != Registry.class) return RETURNS_DEFAULTS.answer(call);
                return mock(Registry.class, invocation -> {
                    if (invocation.getMethod().getName().equals("getOrThrow")) return mock(PotionEffectType.class);
                    return RETURNS_DEFAULTS.answer(invocation);
                });
            });
            access.when(RegistryAccess::registryAccess).thenReturn(provider);
            return mock(PotionEffectType.class);
        }
    }

    private Player player;
    private final Map<EquipmentSlot, ItemStack> inventory = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<ItemStack, Object> identities = new IdentityHashMap<>();
    private final Map<String, EventTriggerMechanic> mechanics = new HashMap<>();
    private final List<Runnable> tasks = new ArrayList<>();
    private IncomingDamageListener listener;
    private long now;
    private double roll;
    private int rolls;
    private Stack talisman;

    @BeforeEach void setup() {
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.isValid()).thenReturn(true);
        when(player.getHealth()).thenReturn(16.0);
        when(player.addPotionEffect(any())).thenReturn(true);
        World world = mock(World.class);
        when(world.getName()).thenReturn("farmwelt");
        when(player.getWorld()).thenReturn(world);
        PlayerInventory inv = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inv);
        when(inv.getItem(any(EquipmentSlot.class))).thenAnswer(call -> inventory.get(call.getArgument(0)));
        now = 1000;
        listener = new IncomingDamageListener(ids::get, mechanics::get, identities::get,
            (p, task) -> tasks.add(task), () -> now, () -> { rolls++; return roll; }, Player::addPotionEffect);
        talisman = equip("talisman", EquipmentSlot.CHEST);
    }

    private Stack equip(String id, EquipmentSlot slot) {
        Stack stack = new Stack(1);
        ids.put(stack.item, id);
        identities.put(stack.item, new Object());
        inventory.put(slot, stack.item);
        return stack;
    }

    private void configure(String id, String slot, Set<DamageCause> causes, double minimum, double chance,
                           int cooldown, MechanicLimits limits) {
        mechanics.put(id, new EventTriggerMechanic(null, null, new EventTriggerMechanic.OnDamage(slot, causes,
            minimum, chance, cooldown, List.of(new OnHitMechanic.OnHitEffect(EFFECT, 1, 5)), limits)));
    }

    private void configure(MechanicLimits limits) { configure("talisman", "armor_chest", Set.of(), 0, 1, 10, limits); }

    private EntityDamageEvent hit(double damage, DamageCause cause) {
        EntityDamageEvent event = cause == DamageCause.ENTITY_ATTACK
            ? mock(EntityDamageByEntityEvent.class) : mock(EntityDamageEvent.class);
        when(event.getEntity()).thenReturn(player);
        when(event.getFinalDamage()).thenReturn(damage);
        when(event.getCause()).thenReturn(cause);
        listener.onDamage(event);
        return event;
    }

    private void complete() {
        List<Runnable> pending = new ArrayList<>(tasks);
        tasks.clear();
        pending.forEach(Runnable::run);
    }

    static MechanicLimits limits(int max, String mode) throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString("uses:\n  max: " + max + "\n  on_empty: " + mode);
        return MechanicLimits.fromSection(config);
    }

    @Test void lateCancellationAndDuplicateDispatchNeverApplyOrCharge() throws Exception {
        MechanicLimits limits = limits(3, "keep");
        configure(limits);
        EntityDamageEvent event = hit(4, DamageCause.ENTITY_ATTACK);
        listener.onDamage(event);
        assertEquals(1, tasks.size());
        verify(player, never()).addPotionEffect(any());
        when(event.isCancelled()).thenReturn(true); // a later MONITOR listener
        complete();
        listener.onDamage(event); // even redispatch after completion cannot reroll
        assertTrue(tasks.isEmpty());
        assertEquals(3, limits.getUses(talisman.item));
        verify(player, never()).addPotionEffect(any());
        hit(4, DamageCause.ENTITY_ATTACK);
        complete();
        verify(player).addPotionEffect(any()); // cancelled hit did not start cooldown
    }

    @Test void finalStateAfterAllListenersControlsCancellationAndDamage() throws Exception {
        MechanicLimits limits = limits(3, "keep");
        configure(limits);
        EntityDamageEvent event = hit(0, DamageCause.ENTITY_ATTACK);
        when(event.isCancelled()).thenReturn(true);
        when(event.isCancelled()).thenReturn(false); // another plugin permits it before dispatch ends
        when(event.getFinalDamage()).thenReturn(2.0);
        complete();
        assertEquals(2, limits.getUses(talisman.item));
    }

    @Test void zeroNegativeAndNonFiniteFinalDamageDoNotTriggerOrCharge() throws Exception {
        MechanicLimits limits = limits(3, "keep");
        configure(limits);
        for (double value : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY}) {
            hit(value, DamageCause.FALL);
            complete();
        }
        EntityDamageEvent changed = hit(5, DamageCause.FALL);
        when(changed.getFinalDamage()).thenReturn(0.0); // later reduction / absorption
        complete();
        assertEquals(3, limits.getUses(talisman.item));
        verify(player, never()).addPotionEffect(any());
    }

    @Test void causeAndInclusiveMinimumUseFinalDamage() throws Exception {
        MechanicLimits limits = limits(3, "keep");
        configure("talisman", "armor_chest", Set.of(DamageCause.FALL), 3, 1, 10, limits);
        hit(4, DamageCause.ENTITY_ATTACK); complete();
        hit(2.99, DamageCause.FALL); complete();
        verify(player, never()).addPotionEffect(any());
        hit(3, DamageCause.FALL); complete();
        assertEquals(2, limits.getUses(talisman.item));
        ArgumentCaptor<PotionEffect> effect = ArgumentCaptor.forClass(PotionEffect.class);
        verify(player).addPotionEffect(effect.capture());
        assertEquals(100, effect.getValue().getDuration());
        assertEquals(1, effect.getValue().getAmplifier());
    }

    @Test void chanceIsOneRollPerReactionAndFailuresCostNothing() throws Exception {
        MechanicLimits limits = limits(3, "keep");
        configure("talisman", "any", Set.of(), 0, .25, 10, limits);
        inventory.remove(EquipmentSlot.CHEST);
        inventory.put(EquipmentSlot.HAND, talisman.item);
        Stack other = equip("talisman", EquipmentSlot.OFF_HAND);
        roll = .25;
        hit(4, DamageCause.FALL); complete();
        assertEquals(1, rolls);
        assertEquals(3, limits.getUses(talisman.item));
        assertEquals(3, limits.getUses(other.item));
        roll = .249;
        hit(4, DamageCause.FALL); complete();
        assertEquals(2, rolls);
        assertEquals(2, limits.getUses(talisman.item));
        assertEquals(3, limits.getUses(other.item));
        verify(player).addPotionEffect(any());
    }

    @Test void chanceZeroNeverTriggers() {
        configure("talisman", "armor_chest", Set.of(), 0, 0, 0, MechanicLimits.NONE);
        hit(4, DamageCause.FALL); complete();
        verify(player, never()).addPotionEffect(any());
        assertEquals(0, rolls);
    }

    @Test void cooldownStartsOnlyAfterSuccessAndExpiresAtBoundary() throws Exception {
        MechanicLimits limits = limits(3, "keep");
        configure(limits);
        hit(4, DamageCause.FALL); complete();
        now = 10999;
        hit(4, DamageCause.FALL); complete();
        assertEquals(2, limits.getUses(talisman.item));
        now = 11000;
        hit(4, DamageCause.FALL); complete();
        assertEquals(1, limits.getUses(talisman.item));
        verify(player, times(2)).addPotionEffect(any());
    }

    @Test void rejectedEffectsAndEmptyDebitDoNotStartCooldown() throws Exception {
        MechanicLimits limits = limits(3, "keep");
        configure(limits);
        when(player.addPotionEffect(any())).thenReturn(false);
        hit(4, DamageCause.FALL); complete();
        assertEquals(3, limits.getUses(talisman.item));
        when(player.addPotionEffect(any())).thenReturn(true);
        hit(4, DamageCause.FALL); complete();
        assertEquals(2, limits.getUses(talisman.item));

        MechanicLimits failed = mock(MechanicLimits.class);
        when(failed.isAllowedFor(player)).thenReturn(true);
        when(failed.hasUses()).thenReturn(true);
        when(failed.getUses(any())).thenReturn(1);
        when(failed.tryUse(any())).thenReturn(MechanicLimits.UseResult.EMPTY);
        configure("talisman", "armor_chest", Set.of(), 0, 1, 10, failed);
        now = 20000;
        clearInvocations(player);
        hit(4, DamageCause.FALL); complete();
        verify(player, never()).addPotionEffect(any());
        configure(limits);
        hit(4, DamageCause.FALL); complete();
        verify(player).addPotionEffect(any());
    }

    @Test void rejectedStagedMetadataDoesNotApplyEffectsOrStartCooldown() throws Exception {
        MechanicLimits limits = limits(3, "keep");
        configure(limits);
        talisman.acceptMeta = false;
        hit(4, DamageCause.FALL); complete();
        assertEquals(3, limits.getUses(talisman.item));
        verify(player, never()).addPotionEffect(any());
        talisman.acceptMeta = true;
        hit(4, DamageCause.FALL); complete();
        assertEquals(2, limits.getUses(talisman.item));
        verify(player).addPotionEffect(any());
    }

    @Test void lastUseAppliesForDestroyKeepAndConsume() throws Exception {
        for (String mode : List.of("destroy", "keep", "consume")) {
            talisman = equip("talisman", EquipmentSlot.CHEST);
            MechanicLimits limits = limits(1, mode);
            configure("talisman", "armor_chest", Set.of(), 0, 1, 0, limits);
            clearInvocations(player);
            hit(4, DamageCause.FALL); complete();
            verify(player).addPotionEffect(any());
            if (mode.equals("keep")) assertEquals(0, limits.getUses(talisman.item));
            else assertEquals(0, talisman.amount);
            hit(4, DamageCause.FALL); complete();
            verify(player).addPotionEffect(any());
        }
    }

    @Test void consumeStackResetsUsesAfterRemovingOneItem() throws Exception {
        talisman.amount = 2;
        MechanicLimits limits = limits(1, "consume");
        configure("talisman", "armor_chest", Set.of(), 0, 1, 0, limits);
        hit(4, DamageCause.FALL); hit(4, DamageCause.FALL); complete();
        assertEquals(0, talisman.amount);
        verify(player, times(2)).addPotionEffect(any());
    }

    @Test void identicalNexoIdReplacementIsNeverCharged() throws Exception {
        MechanicLimits limits = limits(3, "keep");
        configure(limits);
        hit(4, DamageCause.FALL);
        Stack replacement = equip("talisman", EquipmentSlot.CHEST);
        complete();
        assertEquals(3, limits.getUses(talisman.item));
        assertEquals(3, limits.getUses(replacement.item));
        verify(player, never()).addPotionEffect(any());
        hit(4, DamageCause.FALL); complete();
        assertEquals(2, limits.getUses(replacement.item));
    }

    @Test void removedItemOrItemEquippedAfterHitDoesNotReact() {
        configure(MechanicLimits.NONE);
        hit(4, DamageCause.FALL);
        inventory.clear();
        complete();
        hit(4, DamageCause.FALL);
        equip("talisman", EquipmentSlot.CHEST);
        complete();
        verify(player, never()).addPotionEffect(any());
    }

    @Test void sameItemMovedIntoAnotherSlotDoesNotReact() throws Exception {
        configure("talisman", "any", Set.of(), 0, 1, 10, limits(3, "keep"));
        inventory.clear();
        inventory.put(EquipmentSlot.HAND, talisman.item);
        hit(4, DamageCause.FALL);
        inventory.remove(EquipmentSlot.HAND);
        inventory.put(EquipmentSlot.OFF_HAND, talisman.item);
        complete();
        verify(player, never()).addPotionEffect(any());
    }

    @Test void recursiveDamageFromEffectDoesNotQueueFurtherReactions() {
        configure(MechanicLimits.NONE);
        when(player.addPotionEffect(any())).thenAnswer(call -> {
            hit(2, DamageCause.MAGIC);
            return true;
        });
        hit(4, DamageCause.FALL); complete();
        assertTrue(tasks.isEmpty());
        verify(player).addPotionEffect(any());
    }

    @Test void differentBukkitMirrorsOfSamePhysicalStackRemainBound() throws Exception {
        MechanicLimits limits = limits(3, "keep");
        configure(limits);
        hit(4, DamageCause.FALL);
        Stack mirror = equip("talisman", EquipmentSlot.CHEST);
        identities.put(mirror.item, identities.get(talisman.item));
        complete();
        assertEquals(2, limits.getUses(mirror.item));
    }

    @Test void offlineDeadOrInvalidPlayerDoesNotReact() {
        configure(MechanicLimits.NONE);
        hit(4, DamageCause.FALL);
        when(player.isOnline()).thenReturn(false); complete();
        when(player.isOnline()).thenReturn(true);
        hit(4, DamageCause.FALL);
        when(player.isDead()).thenReturn(true); complete();
        when(player.isDead()).thenReturn(false);
        hit(4, DamageCause.FALL);
        when(player.isValid()).thenReturn(false); complete();
        verify(player, never()).addPotionEffect(any());
    }

    @Test void quitAndDeathInvalidatePendingEvenIfPlayerIsOnlineAgain() {
        configure(MechanicLimits.NONE);
        hit(4, DamageCause.FALL);
        PlayerQuitEvent quit = mock(PlayerQuitEvent.class);
        when(quit.getPlayer()).thenReturn(player);
        listener.onQuit(quit);
        complete();
        hit(4, DamageCause.FALL);
        PlayerDeathEvent death = mock(PlayerDeathEvent.class);
        when(death.getEntity()).thenReturn(player);
        listener.onDeath(death);
        complete();
        verify(player, never()).addPotionEffect(any());
    }

    @Test void relogAndSameIdReplacementDoNotBypassCooldown() {
        configure(MechanicLimits.NONE);
        hit(4, DamageCause.FALL); complete();
        PlayerQuitEvent quit = mock(PlayerQuitEvent.class);
        when(quit.getPlayer()).thenReturn(player);
        listener.onQuit(quit);
        equip("talisman", EquipmentSlot.CHEST);
        hit(4, DamageCause.FALL); complete();
        verify(player).addPotionEffect(any());
    }

    @Test void multipleItemsReactIndependentlyAndEmptyFirstHandDoesNotMaskSecond() throws Exception {
        MechanicLimits limits = limits(1, "keep");
        configure("talisman", "any", Set.of(), 0, 1, 10, limits);
        inventory.clear();
        Stack exhausted = equip("talisman", EquipmentSlot.HAND);
        limits.tryUse(exhausted.item);
        Stack usable = equip("talisman", EquipmentSlot.OFF_HAND);
        Stack boots = equip("boots", EquipmentSlot.FEET);
        configure("boots", "armor_feet", Set.of(), 0, 1, 10, limits);
        hit(4, DamageCause.FALL); complete();
        assertEquals(0, limits.getUses(usable.item));
        assertEquals(0, limits.getUses(boots.item));
        verify(player, times(2)).addPotionEffect(any());
    }

    @Test void deniedWorldAndRequirementsDoNotChargeOrStartCooldown() throws Exception {
        MechanicLimits limits = mock(MechanicLimits.class);
        when(limits.isAllowedFor(player)).thenReturn(false);
        configure(limits);
        hit(4, DamageCause.FALL); complete();
        verify(limits, never()).tryUse(any());
        when(limits.isAllowedFor(player)).thenReturn(true);
        when(limits.tryUse(any())).thenReturn(MechanicLimits.UseResult.UNLIMITED);
        hit(4, DamageCause.FALL); complete();
        verify(player).addPotionEffect(any());
    }

    @Test void reloadInvalidatesCapturedReaction() {
        configure(MechanicLimits.NONE);
        hit(4, DamageCause.FALL);
        configure(MechanicLimits.NONE);
        complete();
        verify(player, never()).addPotionEffect(any());
    }

    @Test void queuedSeparateHitsWithoutCooldownEachDebitTheSameInstance() throws Exception {
        MechanicLimits limits = limits(3, "keep");
        configure("talisman", "armor_chest", Set.of(), 0, 1, 0, limits);
        hit(4, DamageCause.FALL); hit(4, DamageCause.FALL); complete();
        assertEquals(1, limits.getUses(talisman.item));
        verify(player, times(2)).addPotionEffect(any());
    }

    static final class Stack {
        final ItemStack item = mock(ItemStack.class);
        ItemMeta meta = metadata(new HashMap<>());
        int amount;
        boolean acceptMeta = true;

        Stack(int amount) {
            this.amount = amount;
            when(item.getType()).thenReturn(Material.LEATHER_CHESTPLATE);
            when(item.getAmount()).thenAnswer(call -> this.amount);
            doAnswer(call -> { this.amount = call.getArgument(0); return null; }).when(item).setAmount(anyInt());
            // Bukkit returns a detached metadata copy, not a live view of the inventory item.
            when(item.getItemMeta()).thenAnswer(call -> this.meta.clone());
            when(item.hasItemMeta()).thenReturn(true);
            when(item.setItemMeta(any())).thenAnswer(call -> {
                if (!acceptMeta) return false;
                this.meta = call.getArgument(0);
                return true;
            });
            when(item.clone()).thenAnswer(call -> {
                Stack copy = new Stack(this.amount);
                copy.meta = this.meta.clone();
                copy.acceptMeta = acceptMeta;
                return copy.item;
            });
        }

        private static ItemMeta metadata(Map<NamespacedKey, Object> values) {
            ItemMeta meta = mock(ItemMeta.class);
            PersistentDataContainer pdc = mock(PersistentDataContainer.class, call -> switch (call.getMethod().getName()) {
                case "getOrDefault" -> values.getOrDefault(call.getArgument(0), call.getArgument(2));
                case "get" -> values.get(call.getArgument(0));
                case "set" -> { values.put(call.getArgument(0), call.getArgument(2)); yield null; }
                default -> RETURNS_DEFAULTS.answer(call);
            });
            when(meta.getPersistentDataContainer()).thenReturn(pdc);
            when(meta.clone()).thenAnswer(call -> metadata(new HashMap<>(values)));
            return meta;
        }
    }
}
