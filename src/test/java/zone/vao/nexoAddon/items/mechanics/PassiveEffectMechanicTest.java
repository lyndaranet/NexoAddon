package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static zone.vao.nexoAddon.items.mechanics.PassiveEffectMechanic.PassiveAttributeModifier;
import static zone.vao.nexoAddon.items.mechanics.PassiveEffectMechanic.PassiveConditions;
import static zone.vao.nexoAddon.items.mechanics.PassiveEffectMechanic.PassiveEffectMechanicListener;
import static zone.vao.nexoAddon.items.mechanics.PassiveEffectMechanic.PassivePotionEffect;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

class PassiveEffectMechanicTest {
    static final PotionEffectType SPEED = IncomingDamageListenerTest.EFFECT;
    static final PotionEffectType REGEN = mock(PotionEffectType.class);
    private Player player;
    private PassiveEffectMechanicListener listener;
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, PassiveEffectMechanic> mechanics = new HashMap<>();
    private final Map<String, Set<String>> memberships = new HashMap<>();
    private final Map<PotionEffectType, PotionEffect> effects = new HashMap<>();
    private final Map<org.bukkit.NamespacedKey, AttributeModifier> modifiers = new HashMap<>();
    private final List<Runnable> tasks = new ArrayList<>();
    private int tick;
    private Attribute attribute;
    private boolean cancelAdd;
    private boolean cancelRemove;
    private EffectResistanceListener resistance;

    @BeforeEach void setup() {
        // Reuse the existing API registry fixture, then supply Attribute's registry entries.
        doAnswer(call -> mock(Attribute.class)).when(Registry.ATTRIBUTE).getOrThrow(any(net.kyori.adventure.key.Key.class));
        attribute = Attribute.MAX_HEALTH;
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.getHealth()).thenReturn(20.0);
        World world = mock(World.class);
        when(world.getName()).thenReturn("world");
        when(player.getWorld()).thenReturn(world);
        PlayerInventory inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(call -> equipment.get(call.getArgument(0)));
        AttributeInstance instance = mock(AttributeInstance.class);
        when(player.getAttribute(any())).thenReturn(instance);
        when(instance.getValue()).thenReturn(20.0);
        when(instance.getModifiers()).thenAnswer(call -> new ArrayList<>(modifiers.values()));
        doAnswer(call -> {
            AttributeModifier m = call.getArgument(0);
            assertNull(modifiers.putIfAbsent(m.getKey(), m), "duplicate modifier key");
            return null;
        }).when(instance).addTransientModifier(any());
        doAnswer(call -> { modifiers.remove(((AttributeModifier) call.getArgument(0)).getKey()); return null; })
            .when(instance).removeModifier(any(AttributeModifier.class));
        when(player.getPotionEffect(any())).thenAnswer(call -> effects.get(call.getArgument(0)));
        listener = new PassiveEffectMechanicListener(ids::get, mechanics::get, memberships::get, (p, task) -> tasks.add(task), () -> tick);
        when(player.addPotionEffect(any())).thenAnswer(call -> add(call.getArgument(0), EntityPotionEffectEvent.Cause.PLUGIN, cancelAdd));
        doAnswer(call -> {
            PotionEffectType type = call.getArgument(0);
            PotionEffect old = effects.get(type);
            if (old != null) {
                var event = new EntityPotionEffectEvent(player, old, null, EntityPotionEffectEvent.Cause.PLUGIN,
                    EntityPotionEffectEvent.Action.REMOVED, false);
                event.setCancelled(cancelRemove);
                listener.onPotionChange(event);
                if (!event.isCancelled()) effects.remove(type);
            }
            return null;
        }).when(player).removePotionEffect(any());
    }

    private boolean add(PotionEffect effect, EntityPotionEffectEvent.Cause cause, boolean cancelled) {
        PotionEffect old = effects.get(effect.getType());
        boolean override = old == null || effect.getAmplifier() > old.getAmplifier()
            || (effect.getAmplifier() == old.getAmplifier() && lifetime(effect) > lifetime(old))
            || (old.isAmbient() && !effect.isAmbient()) || old.hasParticles() != effect.hasParticles()
            || old.hasIcon() != effect.hasIcon();
        var event = new EntityPotionEffectEvent(player, old, effect, cause,
            old == null ? EntityPotionEffectEvent.Action.ADDED : EntityPotionEffectEvent.Action.CHANGED, override);
        event.setCancelled(cancelled);
        if (resistance != null) resistance.onChange(event);
        listener.onPotionChange(event);
        if (!event.isCancelled() && override) {
            if (old != null && (old.getAmplifier() > effect.getAmplifier()
                || (old.getAmplifier() == effect.getAmplifier() && lifetime(old) > lifetime(effect)))) {
                effects.put(effect.getType(), new PotionEffect(effect.getType(), old.getDuration(), old.getAmplifier(),
                    old.isAmbient() && effect.isAmbient(), effect.hasParticles(), effect.hasIcon()));
            } else effects.put(effect.getType(), effect);
        }
        return !event.isCancelled() && override;
    }

    private static long lifetime(PotionEffect effect) { return effect.getDuration() == -1 ? Long.MAX_VALUE : effect.getDuration(); }

    private PassiveEffectMechanic config(String slot, int amplifier) {
        return new PassiveEffectMechanic(slot, 40, List.of(new PassivePotionEffect(SPEED, amplifier)), List.of(),
            new PassiveConditions(false, false, 100, Set.of(), "any"), null, null, null);
    }

    private void equip(String id, EquipmentSlot slot, PassiveEffectMechanic mechanic) {
        ItemStack item = mock(ItemStack.class);
        when(item.getType()).thenReturn(Material.STICK);
        when(item.getAmount()).thenReturn(1);
        ids.put(item, id);
        equipment.put(slot, item);
        mechanics.put(id, mechanic);
    }

    private void advance(int ticks) {
        tick += ticks;
        effects.replaceAll((type, effect) -> new PotionEffect(type,
            effect.getDuration() == -1 ? -1 : Math.max(0, effect.getDuration() - ticks), effect.getAmplifier(),
            effect.isAmbient(), effect.hasParticles(), effect.hasIcon()));
        effects.values().removeIf(effect -> effect.getDuration() == 0);
    }

    private void refresh() { listener.refresh(player); }

    @Test void resistanceLeavesManagedPassiveUpdatesAndRestoredForeignLifetimesUnchanged() {
        var rule = new EffectResistanceMechanic("armor_head", Map.of(SPEED,
            new EffectResistanceMechanic.Resistance(false, .5, 0)), Set.of(), MechanicLimits.NONE, List.of());
        resistance = new EffectResistanceListener(ids::get, id -> id.equals("filter") ? rule : null, memberships::get,
            (p, effect, cause) -> add(effect, cause, false));
        equip("filter", EquipmentSlot.HEAD, null);
        effects.put(SPEED, new PotionEffect(SPEED, 900, 0));
        equip("passive", EquipmentSlot.HAND, config("mainhand", 3)); refresh();
        assertEquals(60, effects.get(SPEED).getDuration());
        add(new PotionEffect(SPEED, 500, 1), EntityPotionEffectEvent.Cause.POTION_DRINK, false);
        equipment.remove(EquipmentSlot.HAND); refresh();
        assertEquals(1, effects.get(SPEED).getAmplifier());
        assertEquals(250, effects.get(SPEED).getDuration()); // restore does not shorten this to 125
    }

    @Test void resistanceBlockingForeignReplacementPreservesPassiveOwnershipAndOriginalForeignBackup() {
        var rule = new EffectResistanceMechanic("armor_head", Map.of(SPEED,
            new EffectResistanceMechanic.Resistance(true, 0, 0)), Set.of(), MechanicLimits.NONE, List.of());
        resistance = new EffectResistanceListener(ids::get, id -> id.equals("filter") ? rule : null, memberships::get,
            (p, effect, cause) -> add(effect, cause, false));
        effects.put(SPEED, new PotionEffect(SPEED, 900, 0));
        equip("filter", EquipmentSlot.HEAD, null);
        equip("passive", EquipmentSlot.HAND, config("mainhand", 3)); refresh();
        assertEquals(3, effects.get(SPEED).getAmplifier());
        add(new PotionEffect(SPEED, 500, 5), EntityPotionEffectEvent.Cause.PLUGIN, false);
        assertEquals(3, effects.get(SPEED).getAmplifier());
        advance(40); refresh(); assertEquals(60, effects.get(SPEED).getDuration());
        equipment.remove(EquipmentSlot.HAND); refresh();
        assertEquals(0, effects.get(SPEED).getAmplifier()); assertEquals(860, effects.get(SPEED).getDuration());
    }

    @Test void setSnapshotCountsSlotsInsteadOfStackSizeAndIgnoresEmptyAirAndNonNexoItems() {
        equip("stack", EquipmentSlot.HAND, null);
        when(equipment.get(EquipmentSlot.HAND).getAmount()).thenReturn(64);
        equip("empty", EquipmentSlot.OFF_HAND, null);
        when(equipment.get(EquipmentSlot.OFF_HAND).getAmount()).thenReturn(0);
        equip("air", EquipmentSlot.HEAD, null);
        Material air = mock(Material.class);
        when(air.isAir()).thenReturn(true);
        when(equipment.get(EquipmentSlot.HEAD).getType()).thenReturn(air);
        equip("vanilla", EquipmentSlot.CHEST, null);
        ids.remove(equipment.get(EquipmentSlot.CHEST));
        var snapshot = EquipmentSetEvaluator.snapshot(player, ids::get);
        assertEquals(Map.of(EquipmentSlot.HAND, "stack"), snapshot);
        var two = new EquipmentSetCondition("set", 2, Set.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND), Set.of());
        assertFalse(EquipmentSetEvaluator.matches(List.of(two), snapshot, id -> Set.of("set")));
    }

    private PassiveEffectMechanic requiring(PassiveEffectMechanic mechanic, EquipmentSetCondition... sets) {
        var c = mechanic.conditions();
        return new PassiveEffectMechanic(mechanic.slot(), mechanic.reapplyTicks(), mechanic.potionEffects(),
            mechanic.attributeModifiers(), new PassiveConditions(c.onSneak(), c.onSprint(), c.healthBelowPercent(),
            c.biomes(), c.worldTime(), List.of(sets)), null, null, null);
    }

    private EquipmentSetCondition armorSet(String set, int min, String... required) {
        return new EquipmentSetCondition(set, min,
            Set.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET), Set.of(required));
    }

    @Test void partialAndFullBonusesFallBackThroughOwnSourcesToForeignEffectImmediately() {
        effects.put(SPEED, new PotionEffect(SPEED, 900, 0, false, true, false));
        memberships.put("helm", Set.of("guardian")); memberships.put("chest", Set.of("guardian"));
        memberships.put("legs", Set.of("guardian")); memberships.put("boots", Set.of("guardian"));
        equip("helm", EquipmentSlot.HEAD, requiring(config("armor_head", 1), armorSet("guardian", 2)));
        equip("chest", EquipmentSlot.CHEST, requiring(config("armor_chest", 3),
            armorSet("guardian", 4, "helm", "chest", "legs", "boots")));
        refresh(); assertEquals(1, effects.get(SPEED).getAmplifier());
        // Members need no passive mechanic of their own.
        equip("legs", EquipmentSlot.LEGS, null); equip("boots", EquipmentSlot.FEET, null);
        advance(1); refresh(); assertEquals(3, effects.get(SPEED).getAmplifier());
        advance(1); equipment.remove(EquipmentSlot.FEET); refresh();
        assertEquals(1, effects.get(SPEED).getAmplifier());
        advance(1); equipment.remove(EquipmentSlot.CHEST); equipment.remove(EquipmentSlot.LEGS); refresh();
        assertEquals(0, effects.get(SPEED).getAmplifier());
        assertEquals(897, effects.get(SPEED).getDuration());
        assertTrue(effects.get(SPEED).hasParticles());
    }

    @Test void mixedSetRequirementsAndLegacyConditionsMustAllHold() {
        var c = config("armor_head", 3);
        c = new PassiveEffectMechanic(c.slot(), 1, c.potionEffects(), c.attributeModifiers(),
            new PassiveConditions(true, false, 100, Set.of(), "any"), null, null, null);
        equip("helm", EquipmentSlot.HEAD, requiring(c, armorSet("guardian", 2),
            new EquipmentSetCondition("mage", 2, Set.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND), Set.of("staff"))));
        memberships.put("helm", Set.of("guardian")); memberships.put("chest", Set.of("guardian"));
        memberships.put("staff", Set.of("mage")); memberships.put("ring", Set.of("mage"));
        equip("chest", EquipmentSlot.CHEST, null); equip("staff", EquipmentSlot.HAND, null);
        equip("ring", EquipmentSlot.OFF_HAND, null);
        refresh(); assertTrue(effects.isEmpty());
        when(player.isSneaking()).thenReturn(true); advance(1); refresh();
        assertEquals(3, effects.get(SPEED).getAmplifier());
        equipment.remove(EquipmentSlot.OFF_HAND); refresh(); assertTrue(effects.isEmpty());
        equip("ring", EquipmentSlot.OFF_HAND, null); refresh(); assertFalse(effects.isEmpty());
        when(player.isSneaking()).thenReturn(false); advance(1); refresh(); assertTrue(effects.isEmpty());
    }

    @Test void supportSlotSwapAndMembershipReloadRemoveBonusesWithoutWaitingForReapply() {
        memberships.put("helm", Set.of("guardian")); memberships.put("ring", Set.of("guardian"));
        equip("helm", EquipmentSlot.HEAD, requiring(config("armor_head", 2),
            new EquipmentSetCondition("guardian", 2, Set.of(EquipmentSlot.HEAD, EquipmentSlot.OFF_HAND), Set.of("ring"))));
        equip("ring", EquipmentSlot.OFF_HAND, null); refresh(); assertFalse(effects.isEmpty());
        var swap = mock(org.bukkit.event.player.PlayerSwapHandItemsEvent.class);
        when(swap.getPlayer()).thenReturn(player);
        listener.onSwapHands(swap);
        ItemStack ring = equipment.remove(EquipmentSlot.OFF_HAND); equipment.put(EquipmentSlot.HAND, ring);
        tasks.removeFirst().run(); assertTrue(effects.isEmpty());
        equipment.remove(EquipmentSlot.HAND); equipment.put(EquipmentSlot.OFF_HAND, ring);
        refresh(); assertFalse(effects.isEmpty());
        memberships.put("ring", Set.of("other")); refresh(); assertTrue(effects.isEmpty());
        memberships.put("ring", Set.of("guardian")); refresh(); assertFalse(effects.isEmpty());
        equip("replacement", EquipmentSlot.OFF_HAND, null); refresh(); assertTrue(effects.isEmpty());
    }

    @Test void repeatedSetCompletionAndSlotChangesNeverDuplicateModifiersOrHeal() {
        double[] health = {15};
        when(player.getHealth()).thenAnswer(call -> health[0]);
        doAnswer(call -> { health[0] = call.getArgument(0); return null; }).when(player).setHealth(anyDouble());
        when(player.getAttribute(attribute).getValue()).thenAnswer(call ->
            20 + modifiers.values().stream().mapToDouble(AttributeModifier::getAmount).sum());
        var modifier = new PassiveAttributeModifier(attribute, AttributeModifier.Operation.ADD_NUMBER, 8);
        var bonus = requiring(new PassiveEffectMechanic("any", 40, List.of(), List.of(modifier),
            config("", 0).conditions(), null, null, null), armorSet("guardian", 2));
        memberships.put("helm", Set.of("guardian")); memberships.put("chest", Set.of("guardian"));
        equip("helm", EquipmentSlot.HEAD, null);
        equip("amulet", EquipmentSlot.HAND, bonus);
        for (int cycle = 0; cycle < 10; cycle++) {
            equip("chest", EquipmentSlot.CHEST, null); refresh(); refresh();
            assertEquals(1, modifiers.size()); assertEquals(15, health[0]);
            ItemStack amulet = equipment.remove(EquipmentSlot.HAND); equipment.put(EquipmentSlot.OFF_HAND, amulet);
            refresh(); assertEquals(1, modifiers.size()); assertEquals(15, health[0]);
            equipment.remove(EquipmentSlot.OFF_HAND); equipment.put(EquipmentSlot.HAND, amulet);
            equipment.remove(EquipmentSlot.CHEST); refresh();
            assertTrue(modifiers.isEmpty()); assertEquals(15, health[0]);
        }
        equip("chest", EquipmentSlot.CHEST, null); refresh();
        health[0] = 27; equipment.remove(EquipmentSlot.CHEST); refresh();
        assertEquals(20, health[0]);
        equip("chest", EquipmentSlot.CHEST, null); refresh(); assertEquals(20, health[0]);
        health[0] = 27; listener.deactivateFor(player); assertEquals(20, health[0]);
        assertTrue(modifiers.isEmpty());
    }

    @Test void handAndSeveralArmorPiecesApplyTogetherAndStrongestFallsBackImmediately() {
        equip("hand", EquipmentSlot.HAND, config("mainhand", 1));
        equip("head", EquipmentSlot.HEAD, config("armor_head", 3));
        equip("chest", EquipmentSlot.CHEST, config("armor_chest", 2));
        equip("boots", EquipmentSlot.FEET, new PassiveEffectMechanic("armor_feet", 40,
            List.of(new PassivePotionEffect(REGEN, 0)), List.of(), config("", 0).conditions(), null, null, null));
        refresh();
        assertEquals(3, effects.get(SPEED).getAmplifier());
        assertEquals(0, effects.get(REGEN).getAmplifier());
        equipment.remove(EquipmentSlot.HEAD);
        refresh();
        assertEquals(2, effects.get(SPEED).getAmplifier());
        equipment.remove(EquipmentSlot.CHEST);
        refresh();
        assertEquals(1, effects.get(SPEED).getAmplifier());
        equipment.clear(); refresh();
        assertTrue(effects.isEmpty());
    }

    @Test void slotsAnyAndDuplicateIdsRemainIndependent() {
        PassiveEffectMechanic any = config("any", 1);
        equip("copy", EquipmentSlot.HAND, any);
        equip("copy", EquipmentSlot.OFF_HAND, any);
        equip("wrong", EquipmentSlot.HEAD, config("any", 8));
        refresh(); assertEquals(1, effects.get(SPEED).getAmplifier());
        equipment.remove(EquipmentSlot.HAND); refresh();
        assertEquals(1, effects.get(SPEED).getAmplifier());
        equipment.remove(EquipmentSlot.OFF_HAND); refresh();
        assertFalse(effects.containsKey(SPEED));
    }

    @Test void tiesUsePhysicalOrderEvenAfterReequipping() {
        PassiveEffectMechanic hand = config("mainhand", 2);
        PassiveEffectMechanic head = new PassiveEffectMechanic("armor_head", 100, hand.potionEffects(), List.of(),
            hand.conditions(), null, null, null);
        equip("head", EquipmentSlot.HEAD, head); refresh();
        equip("hand", EquipmentSlot.HAND, hand); refresh();
        assertEquals(60, effects.get(SPEED).getDuration());
        equipment.remove(EquipmentSlot.HAND); refresh();
        advance(100); refresh();
        assertEquals(120, effects.get(SPEED).getDuration());
    }

    @Test void conditionsAreEvaluatedPerSourceIncludingPreviouslyDisabledSources() {
        equip("weak", EquipmentSlot.HAND, config("mainhand", 0));
        PassiveEffectMechanic strong = config("armor_head", 3);
        equip("strong", EquipmentSlot.HEAD, new PassiveEffectMechanic(strong.slot(), 2, strong.potionEffects(), List.of(),
            new PassiveConditions(true, false, 100, Set.of(), "any"), null, null, null));
        refresh(); assertEquals(0, effects.get(SPEED).getAmplifier());
        when(player.isSneaking()).thenReturn(true);
        advance(2); refresh(); assertEquals(3, effects.get(SPEED).getAmplifier());
        when(player.isSneaking()).thenReturn(false);
        advance(2); refresh(); assertEquals(0, effects.get(SPEED).getAmplifier());
    }

    @Test void attributesUseSourceSlotAndEntryIndexAndNeverAccumulate() {
        var first = new PassiveAttributeModifier(attribute, AttributeModifier.Operation.ADD_NUMBER, 2);
        var second = new PassiveAttributeModifier(attribute, AttributeModifier.Operation.ADD_SCALAR, .1);
        var mechanic = new PassiveEffectMechanic("any", 40, List.of(), List.of(first, second),
            config("", 0).conditions(), null, null, null);
        for (int cycle = 0; cycle < 20; cycle++) {
            equip("copy", EquipmentSlot.HAND, mechanic);
            equip("copy", EquipmentSlot.OFF_HAND, mechanic);
            refresh(); refresh();
            assertEquals(4, modifiers.size());
            equipment.remove(EquipmentSlot.HAND); refresh(); assertEquals(2, modifiers.size());
            equipment.clear(); refresh(); assertTrue(modifiers.isEmpty());
        }
    }

    @Test void configReloadWithSameIdReplacesAmountsEffectsAndSlotRules() {
        equip("item", EquipmentSlot.HAND, config("mainhand", 1)); refresh();
        mechanics.put("item", config("mainhand", 4)); refresh();
        assertEquals(4, effects.get(SPEED).getAmplifier());
        mechanics.put("item", config("offhand", 4)); refresh();
        assertFalse(effects.containsKey(SPEED));
    }

    @Test void foreignStrongerAndEqualEffectsAreUntouched() {
        for (int amplifier : List.of(1, 4)) {
            PotionEffect foreign = new PotionEffect(SPEED, 900, amplifier, false, true, false);
            effects.put(SPEED, foreign);
            equip("item", EquipmentSlot.HAND, config("mainhand", 1)); refresh();
            assertSame(foreign, effects.get(SPEED));
            equipment.clear(); refresh(); assertSame(foreign, effects.get(SPEED));
        }
        verify(player, never()).removePotionEffect(any());
    }

    @Test void displacedForeignEffectReturnsWithElapsedLifetimeAfterSeveralSourceChanges() {
        effects.put(SPEED, new PotionEffect(SPEED, 900, 0, false, true, false));
        equip("weak", EquipmentSlot.HAND, config("mainhand", 1));
        equip("strong", EquipmentSlot.HEAD, config("armor_head", 3)); refresh();
        advance(5); equipment.remove(EquipmentSlot.HEAD); refresh();
        assertEquals(1, effects.get(SPEED).getAmplifier());
        advance(5); equipment.clear(); refresh();
        PotionEffect restored = effects.get(SPEED);
        assertEquals(0, restored.getAmplifier()); assertEquals(890, restored.getDuration());
        assertTrue(restored.hasParticles()); assertFalse(restored.hasIcon());
    }

    @Test void foreignIdenticalReplacementRelinquishesOwnershipAndIsNeverRemoved() {
        equip("item", EquipmentSlot.HAND, config("mainhand", 1)); refresh();
        PotionEffect foreign = new PotionEffect(SPEED, 600, 1, true, false, true);
        assertTrue(add(foreign, EntityPotionEffectEvent.Cause.PLUGIN, false));
        equipment.clear(); refresh(); assertSame(foreign, effects.get(SPEED));
        verify(player, never()).removePotionEffect(any());
    }

    @Test void cancelledForeignReplacementDoesNotTransferOwnership() {
        equip("item", EquipmentSlot.HAND, config("mainhand", 1)); refresh();
        add(new PotionEffect(SPEED, 600, 5), EntityPotionEffectEvent.Cause.POTION_DRINK, true);
        equipment.clear(); refresh(); assertTrue(effects.isEmpty());
    }

    @Test void hiddenForeignWeakerEffectIsRestoredAndExpiredBackupIsNotResurrected() {
        equip("item", EquipmentSlot.HAND, config("mainhand", 3)); refresh();
        add(new PotionEffect(SPEED, 500, 1), EntityPotionEffectEvent.Cause.POTION_DRINK, false);
        advance(10); equipment.clear(); refresh();
        assertEquals(1, effects.get(SPEED).getAmplifier()); assertEquals(490, effects.get(SPEED).getDuration());
        effects.put(SPEED, new PotionEffect(SPEED, 3, 0));
        equip("item", EquipmentSlot.HAND, config("mainhand", 3)); refresh();
        advance(4); equipment.clear(); refresh(); assertTrue(effects.isEmpty());
    }

    @Test void infiniteForeignEffectKeepsItsLifetime() {
        effects.put(SPEED, new PotionEffect(SPEED, -1, 0));
        equip("item", EquipmentSlot.HAND, config("mainhand", 1)); refresh();
        advance(5); equipment.clear(); refresh(); assertEquals(-1, effects.get(SPEED).getDuration());
    }

    @Test void preexistingForeignHiddenChainIsRestoredWithRemainingLifetimes() {
        PotionEffect visible = new PotionEffect(SPEED, 100, 1);
        PotionEffect hidden = new PotionEffect(SPEED, 500, 0);
        effects.put(SPEED, visible);
        try (var access = mockStatic(PassivePotionAccess.class)) {
            access.when(() -> PassivePotionAccess.snapshot(player, visible)).thenReturn(List.of(visible, hidden));
            equip("item", EquipmentSlot.HAND, config("mainhand", 3)); refresh();
            advance(110); // Keep the lease renewed as it would be on the server.
            effects.put(SPEED, new PotionEffect(SPEED, 50, 3, true, false, true));
            equipment.clear(); refresh();
            assertEquals(0, effects.get(SPEED).getAmplifier());
            assertEquals(390, effects.get(SPEED).getDuration());
        }
    }

    @Test void foreignMilkRemovalClearsBackupAndEquipmentCanReapply() {
        effects.put(SPEED, new PotionEffect(SPEED, 900, 0));
        equip("item", EquipmentSlot.HAND, config("mainhand", 2)); refresh();
        var event = new EntityPotionEffectEvent(player, effects.get(SPEED), null, EntityPotionEffectEvent.Cause.MILK,
            EntityPotionEffectEvent.Action.CLEARED, false);
        listener.onPotionChange(event); effects.clear();
        refresh(); assertEquals(2, effects.get(SPEED).getAmplifier());
        equipment.clear(); refresh(); assertTrue(effects.isEmpty());
    }

    @Test void cancelledApplicationOrRemovalDoesNotClaimOrDeleteForeignEffects() {
        PotionEffect foreign = new PotionEffect(SPEED, 900, 0);
        effects.put(SPEED, foreign); cancelAdd = true;
        equip("item", EquipmentSlot.HAND, config("mainhand", 2)); refresh();
        equipment.clear(); refresh(); assertSame(foreign, effects.get(SPEED));
        cancelAdd = false; equip("item", EquipmentSlot.HAND, config("mainhand", 2)); refresh();
        cancelRemove = true; equipment.clear(); refresh(); assertEquals(2, effects.get(SPEED).getAmplifier());
    }

    @Test void delayedEquipmentEventUsesCommittedInventoryAndQuitDeathAndRespawnCleanUp() {
        var held = mock(PlayerItemHeldEvent.class); when(held.getPlayer()).thenReturn(player);
        listener.onItemHeld(held); assertTrue(effects.isEmpty());
        equip("item", EquipmentSlot.HAND, config("mainhand", 2)); tasks.removeFirst().run();
        assertEquals(2, effects.get(SPEED).getAmplifier());
        var death = mock(PlayerDeathEvent.class); when(death.getEntity()).thenReturn(player);
        listener.onDeath(death); assertTrue(effects.isEmpty());
        var respawn = mock(PlayerRespawnEvent.class); when(respawn.getPlayer()).thenReturn(player);
        listener.onRespawn(respawn); tasks.removeFirst().run(); assertFalse(effects.isEmpty());
        var quit = mock(PlayerQuitEvent.class); when(quit.getPlayer()).thenReturn(player);
        listener.onQuit(quit); assertTrue(effects.isEmpty());
    }

    @Test void noEffectIsAppliedToOfflineOrDeadPlayer() {
        equip("item", EquipmentSlot.HAND, config("mainhand", 2));
        when(player.isOnline()).thenReturn(false); refresh(); assertTrue(effects.isEmpty());
        when(player.isOnline()).thenReturn(true); when(player.isDead()).thenReturn(true);
        refresh(); assertTrue(effects.isEmpty());
    }

    @Test void allSixSlotRulesAreExclusiveAndAnyRemainsHandsOnly() {
        Map<String, EquipmentSlot> slots = Map.of("mainhand", EquipmentSlot.HAND, "offhand", EquipmentSlot.OFF_HAND,
            "armor_head", EquipmentSlot.HEAD, "armor_chest", EquipmentSlot.CHEST,
            "armor_legs", EquipmentSlot.LEGS, "armor_feet", EquipmentSlot.FEET);
        slots.forEach((name, expected) -> slots.values().forEach(slot ->
            assertEquals(expected == slot, PassiveEffectMechanicListener.slotMatches(name.toUpperCase(Locale.ROOT), slot))));
        slots.values().forEach(slot -> assertEquals(slot == EquipmentSlot.HAND || slot == EquipmentSlot.OFF_HAND,
            PassiveEffectMechanicListener.slotMatches("any", slot)));
    }

    @Test void repeatedPotionEquipCyclesLeaveNoEffectsAndDirectReplacementReconciles() {
        for (int cycle = 0; cycle < 20; cycle++) {
            equip("first", EquipmentSlot.HAND, config("mainhand", 2)); refresh();
            equip("second", EquipmentSlot.HAND, config("mainhand", 0)); refresh();
            assertEquals(0, effects.get(SPEED).getAmplifier());
            mechanics.clear(); refresh(); assertTrue(effects.isEmpty());
        }
    }

    @Test void foreignStrongerReplacementSurvivesUnequipping() {
        equip("item", EquipmentSlot.HAND, config("mainhand", 1)); refresh();
        PotionEffect foreign = new PotionEffect(SPEED, 500, 4);
        add(foreign, EntityPotionEffectEvent.Cause.POTION_DRINK, false);
        refresh(); equipment.clear(); refresh();
        assertSame(foreign, effects.get(SPEED));
        verify(player, never()).removePotionEffect(any());
    }

    @Test void foreignFlagMergesDoNotClaimTheLongerOrStrongerOwnEffect() {
        for (int amplifier : List.of(1, 3)) {
            equip("item", EquipmentSlot.HAND, config("mainhand", 3)); refresh();
            add(new PotionEffect(SPEED, 30, amplifier, false, true, false), EntityPotionEffectEvent.Cause.POTION_DRINK, false);
            assertEquals(3, effects.get(SPEED).getAmplifier());
            assertEquals(60, effects.get(SPEED).getDuration());
            equipment.clear(); refresh();
            assertEquals(amplifier, effects.get(SPEED).getAmplifier());
            assertEquals(30, effects.get(SPEED).getDuration());
            effects.clear();
        }
    }

    @Test void foreignClearAfterTakeoverDoesNotResurrectAnyDisplacedEffects() {
        effects.put(SPEED, new PotionEffect(SPEED, 900, 0));
        equip("item", EquipmentSlot.HAND, config("mainhand", 2)); refresh();
        add(new PotionEffect(SPEED, 500, 4), EntityPotionEffectEvent.Cause.POTION_DRINK, false);
        var milk = new EntityPotionEffectEvent(player, effects.get(SPEED), null, EntityPotionEffectEvent.Cause.MILK,
            EntityPotionEffectEvent.Action.CLEARED, false);
        listener.onPotionChange(milk); effects.clear();
        equipment.clear(); refresh(); assertTrue(effects.isEmpty());
    }

    @Test void attributeReloadChangesValuesAndConditionsRemoveOnlyOwnModifiers() {
        var foreign = new AttributeModifier(new org.bukkit.NamespacedKey("other", "bonus"), 9,
            AttributeModifier.Operation.ADD_NUMBER);
        modifiers.put(foreign.getKey(), foreign);
        for (double amount : List.of(2.0, 5.0)) {
            equip("item", EquipmentSlot.HAND, new PassiveEffectMechanic("mainhand", 1, List.of(),
                List.of(new PassiveAttributeModifier(attribute, AttributeModifier.Operation.ADD_NUMBER, amount)),
                new PassiveConditions(true, false, 100, Set.of(), "any"), null, null, null));
            when(player.isSneaking()).thenReturn(true); refresh();
            assertEquals(amount + 9, modifiers.values().stream().mapToDouble(AttributeModifier::getAmount).sum());
        }
        when(player.isSneaking()).thenReturn(false); advance(1); refresh();
        assertEquals(Map.of(foreign.getKey(), foreign), modifiers);
        equipment.clear(); refresh(); assertEquals(Map.of(foreign.getKey(), foreign), modifiers);
    }

    @Test void shutdownRemovesOwnEffectsAndModifiersAndIgnoresQueuedRefresh() {
        equip("item", EquipmentSlot.HAND, new PassiveEffectMechanic("mainhand", 40,
            config("", 0).potionEffects(),
            List.of(new PassiveAttributeModifier(attribute, AttributeModifier.Operation.ADD_NUMBER, 2)),
            config("", 0).conditions(), null, null, null));
        refresh();
        var held = mock(PlayerItemHeldEvent.class); when(held.getPlayer()).thenReturn(player);
        listener.onItemHeld(held);
        try (var bukkit = mockStatic(org.bukkit.Bukkit.class)) {
            bukkit.when(() -> org.bukkit.Bukkit.getPlayer(player.getUniqueId())).thenReturn(player);
            listener.close();
        }
        tasks.forEach(Runnable::run);
        assertTrue(effects.isEmpty()); assertTrue(modifiers.isEmpty());
    }
}
