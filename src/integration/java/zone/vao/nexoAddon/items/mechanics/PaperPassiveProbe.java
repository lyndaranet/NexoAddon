package zone.vao.nexoAddon.items.mechanics;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;

import static zone.vao.nexoAddon.items.mechanics.PassiveEffectMechanic.PassiveAttributeModifier;
import static zone.vao.nexoAddon.items.mechanics.PassiveEffectMechanic.PassiveConditions;
import static zone.vao.nexoAddon.items.mechanics.PassiveEffectMechanic.PassiveEffectMechanicListener;
import static zone.vao.nexoAddon.items.mechanics.PassiveEffectMechanic.PassivePotionEffect;

/** Opt-in native Paper probe, using the existing synthetic ServerPlayer pattern. No Nexo bootstrap. */
public final class PaperPassiveProbe extends JavaPlugin implements Listener {
    private final Map<String, PassiveEffectMechanic> configs = new HashMap<>();
    private final Map<String, Set<String>> memberships = new HashMap<>();
    private final List<Runnable> queued = new ArrayList<>();
    private static final NamespacedKey ID = new NamespacedKey("passiveprobe", "id");
    private PassiveEffectMechanicListener listener;
    private Player player;
    private boolean cancel;
    private int assertions;

    private void require(boolean value, String message) {
        assertions++;
        if (!value) throw new IllegalStateException(message);
    }

    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                setup(); runProbe();
                Files.writeString(Path.of("PASS"), "PASS " + assertions + " native Paper assertions; synthetic player; no Nexo bootstrap");
            } catch (Throwable error) {
                getLogger().log(java.util.logging.Level.SEVERE, "PASSIVE PROBE FAILED", error);
                try { Files.writeString(Path.of("FAILED"), error.toString()); } catch (Exception ignored) {}
            } finally { Bukkit.shutdown(); }
        }, 40L);
    }

    @SuppressWarnings("unchecked") private void setup() throws Exception {
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        var world = ((CraftWorld) Bukkit.getWorlds().getFirst()).getHandle();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "PassiveProbe");
        var handle = new ServerPlayer(server, world, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        connection.channel = new EmbeddedChannel();
        handle.connection = new ServerGamePacketListenerImpl(server, connection, handle, CommonListenerCookie.createInitial(profile, false));
        var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");
        byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(profile.id(), handle);
        player = handle.getBukkitEntity();
        listener = new PassiveEffectMechanicListener(item -> item.getPersistentDataContainer().get(ID, PersistentDataType.STRING),
            configs::get, memberships::get, (p, task) -> queued.add(task), Bukkit::getCurrentTick);
        Bukkit.getPluginManager().registerEvents(listener, this);
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void cancel(EntityPotionEffectEvent event) { if (cancel) event.setCancelled(true); }

    private PassiveEffectMechanic config(String slot, int amplifier, double health) {
        return new PassiveEffectMechanic(slot, 40, List.of(new PassivePotionEffect(PotionEffectType.SPEED, amplifier)),
            health == 0 ? List.of() : List.of(new PassiveAttributeModifier(Attribute.MAX_HEALTH, AttributeModifier.Operation.ADD_NUMBER, health)),
            new PassiveConditions(false, false, 100, Set.of(), "any"), null, null, null);
    }

    private void equip(String id, EquipmentSlot slot, PassiveEffectMechanic config) {
        configs.put(id, config);
        var item = new ItemStack(Material.STICK);
        var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        player.getInventory().setItem(slot, item);
    }

    private void refresh() { listener.refresh(player); }
    private PotionEffect speed() { return player.getPotionEffect(PotionEffectType.SPEED); }
    private void clear() { player.getInventory().clear(); refresh(); player.removePotionEffect(PotionEffectType.SPEED); }

    private void runProbe() {
        equip("hand", EquipmentSlot.HAND, config("mainhand", 1, 2));
        equip("head", EquipmentSlot.HEAD, config("armor_head", 3, 4));
        equip("chest", EquipmentSlot.CHEST, config("armor_chest", 2, 6));
        refresh();
        require(speed().getAmplifier() == 3, "all slots: strongest wins");
        require(player.getAttribute(Attribute.MAX_HEALTH).getValue() == 32, "attributes from three items");
        player.getInventory().setHelmet(null); refresh();
        require(speed().getAmplifier() == 2, "armor fallback");
        player.getInventory().setChestplate(null); refresh();
        require(speed().getAmplifier() == 1, "hand fallback"); clear();
        require(player.getAttribute(Attribute.MAX_HEALTH).getValue() == 20, "all own attributes removed");

        for (int i = 0; i < 10; i++) {
            equip("copy", EquipmentSlot.HAND, config("any", 1, 2));
            equip("copy", EquipmentSlot.OFF_HAND, config("any", 1, 2)); refresh(); refresh();
            require(player.getAttribute(Attribute.MAX_HEALTH).getValue() == 24, "same id in both hands, no duplicates");
            clear(); require(speed() == null, "no potion after unequip");
        }

        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 500, 0));
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 1));
        equip("strong", EquipmentSlot.HAND, config("mainhand", 3, 0)); refresh();
        player.getInventory().clear(); refresh();
        var chain = PassivePotionAccess.snapshot(player, speed());
        require(chain.size() == 2 && chain.get(0).getAmplifier() == 1 && chain.get(1).getAmplifier() == 0,
            "preexisting foreign hidden chain preserved"); clear();

        equip("own", EquipmentSlot.HAND, config("mainhand", 2, 0)); refresh();
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 600, 2, true, false, true));
        player.getInventory().clear(); refresh();
        require(speed().getDuration() == 600 && speed().getAmplifier() == 2, "identical foreign replacement preserved"); clear();

        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 500, 0));
        equip("own", EquipmentSlot.HAND, config("mainhand", 2, 0)); refresh();
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 10, 4));
        player.getInventory().clear(); refresh();
        chain = PassivePotionAccess.snapshot(player, speed());
        require(chain.getFirst().getAmplifier() == 4, "stronger foreign visible effect preserved");
        require(chain.stream().noneMatch(effect -> effect.getAmplifier() == 2), "retired own hidden effect removed");
        require(chain.stream().anyMatch(effect -> effect.getAmplifier() == 0), "original foreign backup preserved"); clear();

        equip("own", EquipmentSlot.HAND, config("mainhand", 3, 0)); refresh();
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 500, 1, false, true, true));
        player.getInventory().clear(); refresh();
        require(speed().getAmplifier() == 1 && speed().getDuration() == 500,
            "weaker foreign flag merge does not relinquish ownership of own strength"); clear();

        equip("own", EquipmentSlot.HAND, config("mainhand", 3, 0)); refresh();
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 30, 3, false, true, true));
        player.getInventory().clear(); refresh();
        require(speed().getAmplifier() == 3 && speed().getDuration() == 30,
            "shorter equal foreign effect keeps only its own lifetime"); clear();

        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 900, 0));
        cancel = true;
        equip("own", EquipmentSlot.HAND, config("mainhand", 3, 0)); refresh();
        cancel = false;
        player.getInventory().clear(); refresh();
        require(speed().getAmplifier() == 0 && speed().getDuration() == 900, "cancelled add never claims foreign effect"); clear();

        runSetProbe();

        equip("own", EquipmentSlot.HAND, config("mainhand", 2, 2)); refresh();
        listener.close(); queued.forEach(Runnable::run);
        require(speed() == null && player.getAttribute(Attribute.MAX_HEALTH).getValue() == 20, "shutdown cleans own state");
    }

    private PassiveEffectMechanic requiring(PassiveEffectMechanic mechanic, EquipmentSetCondition... requirements) {
        return new PassiveEffectMechanic(mechanic.slot(), mechanic.reapplyTicks(), mechanic.potionEffects(), mechanic.attributeModifiers(),
            new PassiveConditions(false, false, 100, Set.of(), "any", List.of(requirements)), null, null, null);
    }

    private void runSetProbe() {
        var armor = Set.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
        for (String id : List.of("set_head", "set_chest", "set_legs", "set_feet")) memberships.put(id, Set.of("guardian"));
        var partial = requiring(config("armor_head", 1, 0), new EquipmentSetCondition("guardian", 2, armor, Set.of()));
        var full = requiring(config("armor_chest", 3, 8),
            new EquipmentSetCondition("guardian", 4, armor, Set.of("set_head", "set_chest", "set_legs", "set_feet")));
        player.setHealth(15);
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 900, 0));
        equip("set_head", EquipmentSlot.HEAD, partial); refresh();
        require(speed().getAmplifier() == 0, "one part keeps foreign effect");
        equip("set_chest", EquipmentSlot.CHEST, full); refresh();
        require(speed().getAmplifier() == 1, "two-piece bonus");
        equip("set_legs", EquipmentSlot.LEGS, null); equip("set_feet", EquipmentSlot.FEET, null); refresh();
        require(speed().getAmplifier() == 3, "full set stronger bonus");
        require(player.getAttribute(Attribute.MAX_HEALTH).getValue() == 28 && player.getHealth() == 15,
            "full set max health creates no healing");
        refresh(); refresh();
        require(player.getAttribute(Attribute.MAX_HEALTH).getModifiers().size() == 1, "full set modifier never duplicates");
        player.setHealth(27);
        player.getInventory().setBoots(null); refresh();
        require(speed().getAmplifier() == 1 && player.getHealth() == 20, "losing full set falls back and clamps health");
        equip("set_feet", EquipmentSlot.FEET, null); refresh();
        require(player.getHealth() == 20, "re-equipping does not restore lost health");
        player.getInventory().setChestplate(null); player.getInventory().setLeggings(null); player.getInventory().setBoots(null); refresh();
        require(speed().getAmplifier() == 0 && speed().getDuration() == 900, "losing partial set restores foreign effect");
        clear();

        memberships.put("staff", Set.of("mage")); memberships.put("ring", Set.of("mage"));
        var mixed = requiring(config("mainhand", 2, 0), new EquipmentSetCondition("guardian", 2, armor, Set.of()),
            new EquipmentSetCondition("mage", 2, Set.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND), Set.of("staff", "ring")));
        equip("set_head", EquipmentSlot.HEAD, null); equip("set_chest", EquipmentSlot.CHEST, null);
        equip("staff", EquipmentSlot.HAND, mixed); equip("ring", EquipmentSlot.OFF_HAND, null); refresh();
        require(speed().getAmplifier() == 2, "mixed requirements combined");
        memberships.put("ring", Set.of("other")); refresh();
        require(speed() == null, "membership reload removes mixed bonus immediately");
        memberships.put("ring", Set.of("mage")); refresh();
        require(speed().getAmplifier() == 2, "membership reload reactivates bonus");
        var ring = player.getInventory().getItemInOffHand(); player.getInventory().setItemInOffHand(null);
        player.getInventory().setBoots(ring); refresh();
        require(speed() == null, "support slot change removes mixed bonus"); clear();
    }
}
