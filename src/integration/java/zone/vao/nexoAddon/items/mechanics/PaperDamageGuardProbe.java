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
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;

/** Opt-in native damage-path probe with the established synthetic ServerPlayer fixture. */
public final class PaperDamageGuardProbe extends JavaPlugin implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("guardprobe", "id");
    private final Map<String, DamageGuardMechanic> configs = new HashMap<>();
    private final Map<String, Set<String>> memberships = new HashMap<>();
    private final List<Runnable> queued = new ArrayList<>();
    private DamageGuardListener listener;
    private ServerPlayer handle;
    private Player player;
    private EntityDamageEvent last;
    private boolean cancel;
    private boolean zero;
    private long now;
    private int assertions;

    private void require(boolean condition, String message) {
        assertions++;
        if (!condition) throw new IllegalStateException(message);
    }

    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                setup(); runProbe(); listener.close();
                Files.writeString(Path.of("PASS"), "PASS " + assertions
                    + " native Paper damage-path assertions; synthetic player; injected clock; no Nexo bootstrap");
            } catch (Throwable error) {
                getLogger().log(java.util.logging.Level.SEVERE, "GUARD PROBE FAILED", error);
                try { Files.writeString(Path.of("FAILED"), error.toString()); } catch (Exception ignored) {}
            } finally { Bukkit.shutdown(); }
        }, 40L);
    }

    @SuppressWarnings("unchecked") private void setup() throws Exception {
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        var world = ((CraftWorld) Bukkit.getWorlds().getFirst()).getHandle();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "GuardProbe");
        handle = new ServerPlayer(server, world, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        connection.channel = new EmbeddedChannel();
        handle.connection = new ServerGamePacketListenerImpl(server, connection, handle, CommonListenerCookie.createInitial(profile, false));
        var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");
        byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(profile.id(), handle);
        player = handle.getBukkitEntity();
        player.getAttribute(org.bukkit.attribute.Attribute.MAX_ABSORPTION).setBaseValue(20);
        handle.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        require(handle.connection.hasClientLoaded(), "synthetic player completed Paper client-load handshake");
        newListener();
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    private void newListener() {
        listener = new DamageGuardListener(item -> item.getPersistentDataContainer().get(ID, PersistentDataType.STRING),
            configs::get, CraftItemStack::unwrap, (p, task) -> queued.add(task), () -> now, () -> 0,
            memberships::get, (p, action) -> () -> {});
        Bukkit.getPluginManager().registerEvents(listener, this);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void late(EntityDamageEvent event) {
        if (event.getEntity() != player) return;
        if (cancel) event.setCancelled(true);
        if (zero) {
            for (var modifier : EntityDamageEvent.DamageModifier.values()) {
                if (event.isApplicable(modifier)) event.setDamage(modifier, 0);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void capture(EntityDamageEvent event) { if (event.getEntity() == player) last = event; }

    private DamageGuardMechanic guard(String slot, double multiplier, boolean first) {
        return new DamageGuardMechanic(slot, Set.of(), 1, multiplier, 90, MechanicLimits.NONE,
            new DamageGuardMechanic.Window(Set.of(DamageCause.LAVA), Set.of(DamageCause.LAVA, DamageCause.FIRE, DamageCause.FIRE_TICK), 5, first), List.of());
    }

    private void equip(String id, EquipmentSlot slot, DamageGuardMechanic guard) {
        if (guard != null) configs.put(id, guard);
        var item = new ItemStack(Material.AMETHYST_SHARD);
        var meta = item.getItemMeta(); meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, id); item.setItemMeta(meta);
        player.getInventory().setItem(slot, item);
    }

    private double hit(DamageType type) { return hit(type, 0); }

    private double hit(DamageType type, double absorption) {
        player.setHealth(20); player.setAbsorptionAmount(absorption);
        if (absorption > 0) require(player.getAbsorptionAmount() == absorption, "native absorption fixture has requested capacity");
        handle.invulnerableTime = 0; player.setNoDamageTicks(0); last = null;
        player.damage(4, DamageSource.builder(type).build());
        var tasks = new ArrayList<>(queued); queued.clear(); tasks.forEach(Runnable::run);
        require(last != null, "native damage emitted a Bukkit event");
        return player.getHealth();
    }

    private void clear() { player.getInventory().clear(); listener.refresh(player); }

    private void runProbe() {
        equip("heat", EquipmentSlot.OFF_HAND, guard("any", 0, true));
        require(hit(DamageType.LAVA) == 20 && last.getFinalDamage() == 0 && !last.isCancelled(), "first lava hit fully protected without cancellation");
        for (now = 500; now < 5000; now += 500) require(hit(DamageType.LAVA) == 20, "continuous lava inside fixed window");
        now = 4999;
        require(hit(DamageType.IN_FIRE) == 20 && last.getCause() == DamageCause.FIRE, "fire protected");
        require(hit(DamageType.ON_FIRE) == 20 && last.getCause() == DamageCause.FIRE_TICK, "afterburn protected");
        now = 5000; require(hit(DamageType.LAVA) == 16, "window expires at contact + five seconds");
        now = 89999; require(hit(DamageType.LAVA) == 16, "cooldown still blocks continuous lava");
        now = 90000; require(hit(DamageType.LAVA) == 20, "reactivates at contact + ninety seconds");
        var source = player.getInventory().getItemInOffHand();
        player.getInventory().setItemInOffHand(null); player.getInventory().setItemInMainHand(source);
        require(hit(DamageType.LAVA) == 16, "even an allowed slot change ends protection"); clear();

        equip("delayed", EquipmentSlot.OFF_HAND, guard("offhand", .5, false));
        require(hit(DamageType.LAVA) == 16, "protect_trigger false leaves trigger unmodified");
        require(hit(DamageType.IN_FIRE) == 18, "subsequent protected cause receives percentage reduction"); clear();

        equip("cancelled", EquipmentSlot.OFF_HAND, guard("offhand", .5, true));
        cancel = true; require(hit(DamageType.LAVA) == 20, "late cancellation prevents native damage"); cancel = false;
        zero = true; require(hit(DamageType.LAVA) == 20, "late full prevention"); zero = false;
        require(hit(DamageType.LAVA) == 18, "cancelled/prevented contacts spent no activation"); clear();

        equip("absorbed", EquipmentSlot.OFF_HAND, guard("offhand", 0, true));
        var keysBefore = Set.copyOf(player.getPersistentDataContainer().getKeys());
        require(hit(DamageType.LAVA, 4) == 20 && player.getPersistentDataContainer().getKeys().equals(keysBefore), "fully absorbed contact costs nothing");
        require(hit(DamageType.LAVA) == 20 && last.getDamage() == 0, "unabsorbed contact may still activate"); clear();

        var setGuard = guard("offhand", 0, true);
        setGuard = new DamageGuardMechanic(setGuard.slot(), setGuard.causes(), 1, 0, 90, MechanicLimits.NONE, setGuard.window(),
            List.of(new EquipmentSetCondition("heatset", 2, Set.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST), Set.of("helm"))));
        memberships.put("helm", Set.of("heatset")); memberships.put("chest", Set.of("heatset"));
        equip("setguard", EquipmentSlot.OFF_HAND, setGuard); equip("helm", EquipmentSlot.HEAD, null);
        require(hit(DamageType.LAVA) == 16, "incomplete set cannot activate");
        equip("chest", EquipmentSlot.CHEST, null); require(hit(DamageType.LAVA) == 20, "complete set activates");
        player.getInventory().setChestplate(null); listener.refresh(player);
        equip("chest", EquipmentSlot.CHEST, null); require(hit(DamageType.LAVA) == 16, "set loss permanently ends window"); clear();

        equip("weak", EquipmentSlot.HAND, guard("mainhand", .5, true));
        equip("strong", EquipmentSlot.OFF_HAND, guard("offhand", 0, true));
        require(hit(DamageType.LAVA) == 20, "strongest item wins");
        require(hit(DamageType.LAVA) == 20, "active strongest does not also activate weaker item");
        now += 5000; require(hit(DamageType.LAVA) == 18, "weaker item remains available after stronger expires");
        listener.reload(); require(hit(DamageType.LAVA) == 16, "reload ends windows but preserves cooldowns");
        listener.close(); HandlerList.unregisterAll(listener); newListener();
        require(hit(DamageType.LAVA) == 16, "replacement listener reads persistent cooldowns"); clear();

        equip("legacy", EquipmentSlot.OFF_HAND, new DamageGuardMechanic("offhand", Set.of(DamageCause.LAVA), 1, .75, 0, MechanicLimits.NONE));
        require(hit(DamageType.LAVA) == 17, "legacy one-hit guard behavior unchanged"); clear();
    }
}
