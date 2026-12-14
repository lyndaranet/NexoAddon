package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.destroystokyo.paper.event.entity.PhantomPreSpawnEvent;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Player;
import org.bukkit.entity.Skeleton;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@SuppressWarnings({"removal", "deprecation"})
class MobWardTest {
    static {
        var ignored = IncomingDamageListenerTest.EFFECT;
    }

    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private final Map<ItemStack, String> ids = new IdentityHashMap<>();
    private final Map<String, MobWardMechanic> configs = new HashMap<>();
    private final MobWardListener listener = new MobWardListener(ids::get, configs::get);
    private Player player;

    @BeforeEach
    void setup() {
        player = mock(Player.class);
        final var inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(call -> equipment.get(call.getArgument(0)));
        final var world = mock(World.class);
        when(world.getName()).thenReturn("world");
        when(player.getWorld()).thenReturn(world);
    }

    private static MobWardMechanic parse(final Object mobs, final String extraKey) {
        final var yaml = new YamlConfiguration();
        yaml.set("mobs", mobs);
        if (extraKey != null) {
            yaml.set(extraKey, 1);
        }
        return MobWardMechanic.fromSection(yaml);
    }

    private void equip(final EquipmentSlot slot) {
        final var item = mock(ItemStack.class);
        when(item.getAmount()).thenReturn(1);
        when(item.getType()).thenReturn(Material.PAPER);
        ids.put(item, "talisman");
        equipment.clear();
        equipment.put(slot, item);
        configs.put("talisman", parse(List.of("phantom", "minecraft:skeleton"), null));
    }

    @Test
    void invalidConfigIsRejected() {
        assertEquals(Set.of(EntityType.PHANTOM), parse(List.of("PHANTOM"), null).mobs());
        assertThrows(IllegalArgumentException.class, () -> parse(null, null));
        assertThrows(IllegalArgumentException.class, () -> parse(List.of(), null));
        assertThrows(IllegalArgumentException.class, () -> parse(List.of("PHANTON"), null));
        assertThrows(IllegalArgumentException.class, () -> parse(List.of("PLAYER"), null));
        assertThrows(IllegalArgumentException.class, () -> parse(List.of("PHANTOM"), "mob"));
    }

    @Test
    void phantomSpawnIsBlockedOnlyForTheWearerInTheConfiguredSlot() {
        equip(EquipmentSlot.HAND);
        assertEquals(false, spawn().isCancelled());
        equip(EquipmentSlot.OFF_HAND);
        final var event = spawn();
        assertEquals(true, event.isCancelled());
        assertEquals(true, event.shouldAbortSpawn());
    }

    private PhantomPreSpawnEvent spawn() {
        final var event = new PhantomPreSpawnEvent(mock(Location.class), player, CreatureSpawnEvent.SpawnReason.NATURAL);
        listener.onPhantomSpawn(event);
        return event;
    }

    @Test
    void listedMobsCannotTargetTheWearer() {
        equip(EquipmentSlot.OFF_HAND);
        final var phantom = mock(Phantom.class);
        when(phantom.getType()).thenReturn(EntityType.PHANTOM);
        final var event = mock(EntityTargetEvent.class);
        when(event.getTarget()).thenReturn(player);
        when(event.getEntity()).thenReturn(phantom);
        listener.onTarget(event);
        when(phantom.getType()).thenReturn(EntityType.ZOMBIE);
        listener.onTarget(event);
        verify(event, times(1)).setCancelled(true);
    }

    @Test
    void damageFromListedMobsAndTheirProjectilesIsCancelled() {
        equip(EquipmentSlot.OFF_HAND);
        final var phantom = mock(Phantom.class);
        when(phantom.getType()).thenReturn(EntityType.PHANTOM);
        when(phantom.getTarget()).thenReturn(player);
        final var melee = mock(EntityDamageByEntityEvent.class);
        when(melee.getEntity()).thenReturn(player);
        when(melee.getDamager()).thenReturn(phantom);
        listener.onDamage(melee);
        verify(melee).setCancelled(true);
        verify(phantom).setTarget(null);

        final var skeleton = mock(Skeleton.class);
        when(skeleton.getType()).thenReturn(EntityType.SKELETON);
        final var arrow = mock(Arrow.class);
        when(arrow.getShooter()).thenReturn(skeleton);
        final var shot = mock(EntityDamageByEntityEvent.class);
        when(shot.getEntity()).thenReturn(player);
        when(shot.getDamager()).thenReturn(arrow);
        listener.onDamage(shot);
        verify(shot).setCancelled(true);

        equipment.clear();
        final var unprotected = mock(EntityDamageByEntityEvent.class);
        when(unprotected.getEntity()).thenReturn(player);
        when(unprotected.getDamager()).thenReturn(phantom);
        listener.onDamage(unprotected);
        verify(unprotected, never()).setCancelled(true);
    }
}
