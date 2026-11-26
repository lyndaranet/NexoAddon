package zone.vao.nexoAddon.items.mechanics;

import static org.bukkit.inventory.EquipmentSlot.CHEST;
import static org.bukkit.inventory.EquipmentSlot.FEET;
import static org.bukkit.inventory.EquipmentSlot.HAND;
import static org.bukkit.inventory.EquipmentSlot.HEAD;
import static org.bukkit.inventory.EquipmentSlot.OFF_HAND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent.Cause;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;

class EffectResistanceListenerTest {
    private static final PotionEffectType EFFECT = IncomingDamageListenerTest.EFFECT;
    private static final PotionEffectType OTHER = mock(PotionEffectType.class);
    private Player player;
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, EffectResistanceMechanic> mechanics = new HashMap<>();
    private final Map<String, Set<String>> memberships = new HashMap<>();
    private final List<PotionEffect> applied = new ArrayList<>();
    private final List<Cause> appliedCauses = new ArrayList<>();
    private final Map<PotionEffectType, PotionEffect> running = new HashMap<>();
    private EffectResistanceListener listener;
    private boolean vetoReplacement;

    @BeforeEach void setup() {
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        var world = mock(World.class); when(world.getName()).thenReturn("world"); when(player.getWorld()).thenReturn(world);
        var inventory = mock(PlayerInventory.class); when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(call -> equipment.get(call.getArgument(0)));
        listener = new EffectResistanceListener(ids::get, mechanics::get, memberships::get, (p, effect, cause) -> {
            applied.add(effect); appliedCauses.add(cause);
            var nested = event(effect, cause);
            listener.onChange(nested);
            assertFalse(nested.isCancelled(), "our own replacement must not be shortened again");
            if (vetoReplacement) return false;
            var old = running.get(effect.getType());
            if (old == null || effect.getAmplifier() > old.getAmplifier()
                || (effect.getAmplifier() == old.getAmplifier() && effect.getDuration() > old.getDuration())) {
                running.put(effect.getType(), effect);
            }
            return true;
        });
    }

    private EffectResistanceMechanic mechanic(String slot, boolean immune, double factor, int min) {
        return new EffectResistanceMechanic(slot, Map.of(EFFECT, new EffectResistanceMechanic.Resistance(immune, factor, min)),
            Set.of(), MechanicLimits.NONE, List.of());
    }

    private void equip(String id, EquipmentSlot slot, EffectResistanceMechanic mechanic) {
        ItemStack item = new IncomingDamageListenerTest.Stack(1).item;
        ids.put(item, id); equipment.put(slot, item);
        if (mechanic != null) mechanics.put(id, mechanic);
    }

    private EntityPotionEffectEvent event(PotionEffect effect, Cause cause) {
        PotionEffect old = running.get(effect.getType());
        return new EntityPotionEffectEvent(player, old, effect, cause, old == null
            ? EntityPotionEffectEvent.Action.ADDED : EntityPotionEffectEvent.Action.CHANGED, true);
    }

    private EntityPotionEffectEvent incoming(int duration, int amplifier) {
        var event = event(new PotionEffect(EFFECT, duration, amplifier, true, false, false), Cause.POTION_DRINK);
        listener.onChange(event); return event;
    }

    @Test void shortensOncePreservingAmplifierFlagsAndOriginalApplicationCause() {
        equip("filter", OFF_HAND, mechanic("offhand", false, .7, 0));
        assertTrue(incoming(100, 3).isCancelled());
        assertEquals(List.of(new PotionEffect(EFFECT, 70, 3, true, false, false)), applied);
        assertEquals(List.of(Cause.POTION_DRINK), appliedCauses);
        verify(player, never()).removePotionEffect(any());
    }

    @Test void repeatedNewApplicationsAreEachShortenedFromTheirOwnInputAndDuplicateDispatchIsIgnored() {
        equip("filter", OFF_HAND, mechanic("offhand", false, .7, 0));
        for (int i = 0; i < 10; i++) {
            var event = incoming(100, 1);
            listener.onChange(event);
        }
        assertEquals(10, applied.size());
        assertTrue(applied.stream().allMatch(effect -> effect.getDuration() == 70));
        var replay = event(new PotionEffect(EFFECT, 100, 1), Cause.PLUGIN);
        listener.onChange(replay); replay.setCancelled(false); listener.onChange(replay);
        assertEquals(11, applied.size());
    }

    @Test void strongestResultWinsWithoutMultiplyingAndImmunityHasPriority() {
        equip("main", HAND, mechanic("mainhand", false, .5, 80));
        equip("off", OFF_HAND, mechanic("offhand", false, .7, 0));
        equip("head", HEAD, mechanic("armor_head", false, .8, 0));
        incoming(100, 1); assertEquals(70, applied.getFirst().getDuration());
        equip("boots", FEET, mechanic("armor_feet", true, 0, 0));
        assertTrue(incoming(100, 1).isCancelled()); assertEquals(1, applied.size());
        equipment.remove(FEET); mechanics.put("main", mechanic("mainhand", false, .7, 0));
        incoming(100, 1); assertEquals(70, applied.getLast().getDuration());
    }

    @Test void durationFloorRoundsDownCapsAtOriginalAndZeroDurationBlocksOnlyTheNewApplication() {
        equip("filter", OFF_HAND, mechanic("offhand", false, .7, 20));
        incoming(21, 1); assertEquals(20, applied.getLast().getDuration());
        assertFalse(incoming(10, 1).isCancelled()); assertEquals(1, applied.size());
        mechanics.put("filter", mechanic("offhand", false, .7, 0));
        incoming(9, 1); assertEquals(6, applied.getLast().getDuration());
        assertTrue(incoming(1, 1).isCancelled()); assertEquals(2, applied.size());
    }

    @Test void infiniteApplicationsRemainInfiniteForFactorsAndAreBlockedByImmunity() {
        equip("filter", OFF_HAND, mechanic("offhand", false, 0, 20));
        assertFalse(incoming(-1, 1).isCancelled()); assertTrue(applied.isEmpty());
        mechanics.put("filter", mechanic("offhand", true, 0, 0));
        assertTrue(incoming(-1, 1).isCancelled()); assertTrue(applied.isEmpty());
    }

    @Test void equipAndImmunityDoNotRemoveOrModifyPreexistingStrongerWeakerOrSameStrengthEffects() {
        for (int amplifier : List.of(0, 2, 4)) {
            var existing = new PotionEffect(EFFECT, 900, amplifier);
            running.put(EFFECT, existing);
            equip("filter", OFF_HAND, mechanic("offhand", true, 0, 0));
            assertSame(existing, running.get(EFFECT));
            assertTrue(incoming(100, 2).isCancelled());
            assertSame(existing, running.get(EFFECT));
        }
        assertTrue(applied.isEmpty()); verify(player, never()).removePotionEffect(any());
    }

    @Test void weakApplicationsEnteringHiddenChainAreHandledEvenWithoutOverride() {
        var stronger = new PotionEffect(EFFECT, 100, 4); running.put(EFFECT, stronger);
        equip("filter", OFF_HAND, mechanic("offhand", false, .5, 0));
        var event = event(new PotionEffect(EFFECT, 500, 0), Cause.ATTACK); event.setOverride(false);
        listener.onChange(event);
        assertTrue(event.isCancelled()); assertEquals(250, applied.getFirst().getDuration());
        assertSame(stronger, running.get(EFFECT));
    }

    @Test void cancelledChangesRemovalsAndPromotionOfAlreadyRunningHiddenEffectAreIgnored() {
        equip("filter", OFF_HAND, mechanic("offhand", true, 0, 0));
        var cancelled = event(new PotionEffect(EFFECT, 100, 0), Cause.PLUGIN); cancelled.setCancelled(true); listener.onChange(cancelled);
        var promotion = event(new PotionEffect(EFFECT, 300, 0), Cause.EXPIRATION); listener.onChange(promotion);
        assertFalse(promotion.isCancelled());
        var removal = new EntityPotionEffectEvent(player, new PotionEffect(EFFECT, 100, 0), null,
            Cause.MILK, EntityPotionEffectEvent.Action.CLEARED, false); listener.onChange(removal);
        assertFalse(removal.isCancelled()); assertTrue(applied.isEmpty());
    }

    @Test void onlyMatchingSlotsTypesAndConfiguredCausesAreAffected() {
        equip("wrong", HEAD, mechanic("any", true, 0, 0));
        assertFalse(incoming(100, 0).isCancelled());
        equip("filter", OFF_HAND, new EffectResistanceMechanic("offhand", mechanic("", true, 0, 0).effects(),
            Set.of(Cause.POTION_DRINK), MechanicLimits.NONE, List.of()));
        assertFalse(incoming(100, 0).isCancelled());
        var other = event(new PotionEffect(OTHER, 100, 0), Cause.PLUGIN); listener.onChange(other); assertFalse(other.isCancelled());
        var plugin = event(new PotionEffect(EFFECT, 100, 0), Cause.PLUGIN); listener.onChange(plugin); assertTrue(plugin.isCancelled());
    }

    @Test void slotSetMembershipAndConfigChangesAffectOnlyFutureApplications() {
        var sets = List.of(new EquipmentSetCondition("ash", 2, Set.of(HEAD, CHEST), Set.of("helm")));
        equip("filter", OFF_HAND, new EffectResistanceMechanic("offhand", mechanic("", false, .7, 0).effects(),
            Set.of(), MechanicLimits.NONE, sets));
        memberships.put("helm", Set.of("ash")); memberships.put("chest", Set.of("ash"));
        equip("helm", HEAD, null); assertFalse(incoming(100, 0).isCancelled());
        equip("chest", CHEST, null); incoming(100, 0); assertEquals(70, applied.getLast().getDuration());
        var current = running.get(EFFECT);
        memberships.put("chest", Set.of("other")); assertFalse(incoming(100, 0).isCancelled()); assertSame(current, running.get(EFFECT));
        memberships.put("chest", Set.of("ash"));
        ItemStack filter = equipment.remove(OFF_HAND); equipment.put(HAND, filter);
        assertFalse(incoming(100, 0).isCancelled());
        equipment.remove(HAND); equipment.put(OFF_HAND, filter); mechanics.clear();
        assertFalse(incoming(100, 0).isCancelled());
    }

    @Test void existingWorldAndJobPrerequisitesAreRequiredBeforeResistance() {
        MechanicLimits limits = mock(MechanicLimits.class);
        equip("filter", OFF_HAND, new EffectResistanceMechanic("offhand", mechanic("", true, 0, 0).effects(), Set.of(), limits, List.of()));
        assertFalse(incoming(100, 0).isCancelled());
        when(limits.isAllowedFor(player)).thenReturn(true);
        assertTrue(incoming(100, 0).isCancelled());
        verify(limits, never()).tryUse(any());
    }

    @Test void internalProvenanceIsScopedAndDoesNotExemptOtherPluginApplications() {
        equip("filter", OFF_HAND, mechanic("offhand", false, .7, 0));
        var own = new PotionEffect(EFFECT, 100, 0);
        PotionApplications.internal(player, own, Cause.PLUGIN, () -> {
            var event = event(own, Cause.PLUGIN); listener.onChange(event); assertFalse(event.isCancelled()); return true;
        });
        assertTrue(applied.isEmpty());
        var foreign = event(own, Cause.PLUGIN); listener.onChange(foreign); assertTrue(foreign.isCancelled());
        assertEquals(70, applied.getFirst().getDuration());
        assertThrows(IllegalStateException.class, () -> PotionApplications.internal(player, own, Cause.PLUGIN, () -> { throw new IllegalStateException(); }));
        var afterFailure = event(own, Cause.PLUGIN); listener.onChange(afterFailure); assertTrue(afterFailure.isCancelled());
    }

    @Test void foreignVetoOfReplacementNeverRemovesOldEffectOrRetriesOriginalDuration() {
        var old = new PotionEffect(EFFECT, 900, 1); running.put(EFFECT, old);
        equip("filter", OFF_HAND, mechanic("offhand", false, .7, 0));
        vetoReplacement = true; assertTrue(incoming(100, 3).isCancelled());
        assertSame(old, running.get(EFFECT)); assertEquals(1, applied.size());
        verify(player, never()).removePotionEffect(any());
    }

    @Test void separateReentrantApplicationCannotInheritAnAlreadyBoundInternalOrigin() {
        equip("filter", OFF_HAND, mechanic("offhand", false, .7, 0));
        var effect = new PotionEffect(EFFECT, 100, 0);
        PotionApplications.internal(player, effect, Cause.PLUGIN, () -> {
            var own = event(effect, Cause.PLUGIN); listener.onStart(own);
            var foreign = event(effect, Cause.PLUGIN); listener.onChange(foreign);
            assertTrue(foreign.isCancelled());
            listener.onChange(own); assertFalse(own.isCancelled());
            return true;
        });
        assertEquals(70, applied.getFirst().getDuration());
    }
}
