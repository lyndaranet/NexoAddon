package zone.vao.nexoAddon.items.mechanics;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.data.type.Slab;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

/** Native Paper fixtures and serverbound input packets, without a real network client or Nexo bootstrap. */
public final class PaperExtraJumpProbe extends JavaPlugin implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("jumpprobe", "id");
    private Player player;
    private ServerPlayer handle;
    private ExtraJumpListener listener;
    private ExtraJumpMechanic config;
    private int tick = 100, assertions, inputEvents, fallEvents;
    private boolean denied, cancelTeleport;
    private final List<Boolean> flightFlags = new ArrayList<>();

    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                setup(); runProbe(); listener.close();
                Files.writeString(Path.of("PASS"), "PASS " + assertions + " native extra-jump assertions; " + Bukkit.getVersion()
                    + "; synthetic player, serverbound input packets, collision shapes, native fall damage; no real client or Nexo bootstrap");
            } catch (Throwable failure) {
                getLogger().log(java.util.logging.Level.SEVERE, "EXTRA JUMP PROBE FAILED", failure);
                try { Files.writeString(Path.of("FAILED"), failure.toString()); } catch (Exception ignored) {}
            } finally { Bukkit.shutdown(); }
        }, 40L);
    }

    @SuppressWarnings("unchecked") private void setup() throws Exception {
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        var world = ((CraftWorld) Bukkit.getWorlds().getFirst()).getHandle();
        var profile = new GameProfile(UUID.randomUUID(), "JumpProbe");
        handle = new ServerPlayer(server, world, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND); connection.channel = new EmbeddedChannel();
        handle.connection = new ServerGamePacketListenerImpl(server, connection, handle, CommonListenerCookie.createInitial(profile, false));
        var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID"); byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(profile.id(), handle);
        handle.valid = true; player = handle.getBukkitEntity();
        handle.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        player.setGameMode(GameMode.SURVIVAL);
        var bukkitWorld = player.getWorld(); bukkitWorld.getChunkAt(0, 0).setForceLoaded(true);
        bukkitWorld.getBlockAt(4, 99, 4).setType(Material.STONE);
        bukkitWorld.getBlockAt(5, 99, 4).setType(Material.STONE_SLAB);
        var slab = (Slab) bukkitWorld.getBlockAt(5, 99, 4).getBlockData(); slab.setType(Slab.Type.BOTTOM);
        bukkitWorld.getBlockAt(5, 99, 4).setBlockData(slab);
        bukkitWorld.getBlockAt(6, 99, 4).setType(Material.OAK_FENCE);
        config = config(1, "armor_feet"); equip(EquipmentSlot.FEET);
        listener = new ExtraJumpListener(i -> i.getPersistentDataContainer().get(ID, PersistentDataType.STRING),
            id -> "boots".equals(id) ? config : null, id -> Set.of(), CraftItemStack::unwrap,
            ExtraJumpGround::supported, (p, from, v) -> !denied, () -> tick, System::currentTimeMillis);
        Bukkit.getPluginManager().registerEvents(listener, this); Bukkit.getPluginManager().registerEvents(this, this);
    }

    private ExtraJumpMechanic config(int count, String slot) {
        return new ExtraJumpMechanic(slot, count, .6, .25, 0, MechanicLimits.NONE, List.of());
    }
    private void equip(EquipmentSlot slot) {
        var item = new ItemStack(Material.LEATHER_BOOTS); var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, "boots"); item.setItemMeta(meta);
        player.getInventory().setItem(slot, item);
    }
    private void require(boolean condition, String message) {
        assertions++; if (!condition) throw new IllegalStateException(message + "; velocity=" + player.getVelocity());
    }
    private void pose(double x, double y, double z, boolean ground) {
        handle.setPos(x, y, z); handle.setOnGround(ground); player.setVelocity(new Vector(0, -.0784, 0));
    }
    private void observe() { tick++; listener.observe(player); flightFlags.add(player.getAllowFlight()); }
    private void land() { pose(4.5, 100, 4.5, true); observe(); observe(); }
    private void air() { pose(4.5, 105, 4.5, false); observe(); }
    private void input(boolean pressed) {
        handle.connection.handlePlayerInput(new ServerboundPlayerInputPacket(
            new net.minecraft.world.entity.player.Input(false, false, false, false, pressed, false, false)));
    }
    private void pair() { input(false); input(true); input(false); tick++; input(true); input(false); }
    private boolean jumped() { return Math.abs(player.getVelocity().getY() - .6) < 1e-6; }
    @EventHandler public void onInput(PlayerInputEvent event) { if (event.getPlayer() == player) inputEvents++; }
    @EventHandler public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() == player && event.getCause() == EntityDamageEvent.DamageCause.FALL) fallEvents++;
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void onTeleport(PlayerTeleportEvent event) {
        if (cancelTeleport && event.getPlayer() == player) event.setCancelled(true);
    }

    private void runProbe() {
        require(player.isOnline(), "synthetic player online");
        land(); require(ExtraJumpGround.supported(player), "real stone collision and normal negative ground velocity");
        air(); pair(); require(inputEvents >= 4 && jumped(), "native input packet handler emits events and applies jump");
        require(!player.getAllowFlight() && !player.isFlying(), "jump does not grant flight");
        player.setVelocity(new Vector(0, -.4, 0)); pair(); require(!jumped(), "limit blocks second jump");
        land(); air(); pair(); require(jumped(), "confirmed physical landing replenishes budget");
        player.setVelocity(new Vector(0, -.4, 0)); player.getInventory().setItem(EquipmentSlot.FEET, null); pair();
        equip(EquipmentSlot.FEET); pair(); require(!jumped(), "unequip and reequip in air never replenish");
        config = config(8, "armor_feet"); pair(); require(!jumped(), "higher count item in air cannot increase landing budget");
        config = config(1, "armor_feet"); listener.reload(); air(); pair(); require(!jumped(), "reload in air requires landing");
        pose(4.5, 100, 4.5, true); observe(); air(); pair(); require(!jumped(), "one floor sample is insufficient");
        pose(4.5, 105, 4.5, true); observe(); observe(); pair(); require(!jumped(), "spoofed ground bit without floor grants nothing");
        pose(3.7, 99.5, 4.5, true); observe(); observe(); require(!ExtraJumpGround.supported(player), "wall contact is not support");
        pair(); require(!jumped(), "wall cannot rearm budget");
        pose(5.5, 99.5, 4.5, true); require(ExtraJumpGround.supported(player), "bottom slab uses partial collision shape");
        observe(); observe(); air(); pair(); require(jumped(), "slab landing replenishes budget");
        pose(6.5, 100.5, 4.5, true); require(ExtraJumpGround.supported(player), "fence top can support feet");
        observe(); observe(); air(); pair(); require(jumped(), "fence landing replenishes budget");
        require(flightFlags.stream().noneMatch(Boolean::booleanValue), "ordinary observations never grant flight");
        land(); air(); player.setAllowFlight(true); observe(); pair(); require(!jumped() && player.getAllowFlight(), "foreign flight entitlement wins");
        listener.reload(); require(player.getAllowFlight(), "reload preserves foreign entitlement");
        player.setAllowFlight(false); flightFlags.clear(); pair(); require(!jumped(), "revoking foreign entitlement in air does not seed budget");
        land(); air(); player.getInventory().setChestplate(new ItemStack(Material.ELYTRA)); observe(); pair();
        require(!jumped(), "worn Elytra reserves native glide activation");
        player.setGliding(true); pair(); require(!jumped() && player.isGliding(), "active glide unchanged");
        player.setGliding(false); player.getInventory().setChestplate(null); pair(); require(!jumped(), "removing Elytra in air does not seed budget");
        land(); air(); player.setSwimming(true); observe(); pair(); require(!jumped(), "swimming blocks jump"); player.setSwimming(false);
        land(); air(); cancelTeleport = true;
        boolean cancelled = !player.teleport(player.getLocation().add(0, 2, 0)); cancelTeleport = false;
        pair(); require(cancelled && jumped(), "cancelled native teleport preserves current budget");
        land(); air(); require(player.teleport(player.getLocation().add(0, 2, 0)), "native teleport succeeds");
        pair(); require(!jumped(), "native teleport to air invalidates budget");
        land(); air(); listener.onQuit(new PlayerQuitEvent(player, (net.kyori.adventure.text.Component)null));
        pair(); require(!jumped(), "new session in air has no grant");
        land(); air(); denied = true; pair(); require(!jumped(), "protection denial blocks impulse");
        denied = false; pair(); require(jumped(), "denial does not debit jump");
        config = config(1, "any"); player.getInventory().setItem(EquipmentSlot.FEET, null);
        equip(EquipmentSlot.HAND); equip(EquipmentSlot.OFF_HAND); land(); air(); pair();
        require(jumped() && Math.abs(player.getVelocity().clone().setY(0).length() - .25) < 1e-6, "multiple sources apply one impulse");
        player.setVelocity(new Vector(0, -.4, 0)); pair(); require(!jumped(), "multiple sources share single budget");
        land(); air(); player.setFallDistance(18); pair(); require(jumped() && player.getFallDistance() == 18, "fall distance preserved across jump");
        handle.invulnerableTime = 0; player.setNoDamageTicks(0); player.setHealth(20);
        handle.causeFallDamage(18, 1, handle.damageSources().fall());
        require(fallEvents == 1 && player.getHealth() < 20, "native fall damage event and health loss remain active");
        require(flightFlags.stream().noneMatch(Boolean::booleanValue), "ordinary observations never grant flight");
        player.setAllowFlight(true); listener.close(); require(player.getAllowFlight(), "shutdown preserves foreign flight");
    }
}
