package zone.vao.nexoAddon.items.mechanics;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import net.kyori.adventure.text.Component;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityAirChangeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Native Paper: real LivingEntity#baseTick air rules, real equipment/air events, real PDC marker and real player-data
 * persistence of the maximum. Synthetic player, no Nexo bootstrap, no real client.
 */
public final class PaperAirSupplyProbe extends JavaPlugin implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("airprobe", "id");
    private Player player;
    private ServerPlayer handle;
    private final Map<String, AirSupplyMechanic> configs = new HashMap<>();
    private AirSupplyListener listener;
    private int assertions, fakeTick = 1000, raised;
    private int lastAir;
    private ServerLevelHolder level;

    private record ServerLevelHolder(World world, int x, int z) {}

    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                setup(); int tasks = Bukkit.getScheduler().getPendingTasks().size(); runProbe();
                require(Bukkit.getScheduler().getPendingTasks().size() <= tasks, "air_supply creates no scheduler tasks");
                Files.writeString(Path.of("PASS"), "PASS " + assertions + " native air-supply assertions; " + Bukkit.getVersion()
                    + "; synthetic player, native baseTick/equipment/air events and player-data save; no real client or Nexo bootstrap");
            } catch (Throwable failure) {
                getLogger().log(java.util.logging.Level.SEVERE, "AIR SUPPLY PROBE FAILED", failure);
                try { Files.writeString(Path.of("FAILED"), failure.toString()); } catch (Exception ignored) {}
            } finally { Bukkit.shutdown(); }
        }, 40L);
    }

    @SuppressWarnings("unchecked") private void setup() throws Exception {
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        var world = ((CraftWorld) Bukkit.getWorlds().getFirst()).getHandle();
        var profile = new GameProfile(UUID.randomUUID(), "AirProbe");
        handle = new ServerPlayer(server, world, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND); connection.channel = new EmbeddedChannel();
        handle.connection = new ServerGamePacketListenerImpl(server, connection, handle, CommonListenerCookie.createInitial(profile, false));
        var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID"); byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(profile.id(), handle);
        handle.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket()); // else players stay invulnerable
        handle.valid = true; player = handle.getBukkitEntity(); player.setGameMode(GameMode.SURVIVAL);
        level = new ServerLevelHolder(Bukkit.getWorlds().getFirst(), 10, 10);
        newListener(); Bukkit.getPluginManager().registerEvents(this, this);
    }

    private void newListener() {
        if (listener != null) HandlerList.unregisterAll(listener);
        listener = new AirSupplyListener(i -> i.getPersistentDataContainer().get(ID, PersistentDataType.STRING), configs::get, id -> Set.of(),
            new AirSupplyListener.PdcMarker(), () -> fakeTick);
        Bukkit.getPluginManager().registerEvents(listener, this);
    }

    @EventHandler(priority = EventPriority.MONITOR) public void air(EntityAirChangeEvent event) {
        if (event.getEntity() != player || event.isCancelled()) return;
        if (event.getAmount() > lastAir) raised++;
        lastAir = event.getAmount();
    }

    private AirSupplyMechanic config(int ticks) { return new AirSupplyMechanic("armor_head", ticks, MechanicLimits.NONE, List.of()); }
    private void equip(EquipmentSlot slot, String id) {
        var item = new ItemStack(Material.TURTLE_HELMET); var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, id); item.setItemMeta(meta);
        player.getInventory().setItem(slot, item); handle.detectEquipmentUpdates(); // the real equipment event
    }
    private void unequip(EquipmentSlot slot) { player.getInventory().setItem(slot, null); handle.detectEquipmentUpdates(); }
    private void require(boolean condition, String message) { assertions++; if (!condition) throw new IllegalStateException(message); }
    private void eq(int expected, int actual, String message) { require(expected == actual, message + " expected " + expected + " got " + actual); }

    private void place(Material material, int dy) {
        level.world().getBlockAt(level.x(), -52 + dy, level.z()).setType(material, false);
    }
    private void prepareArea() {
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = -4; dy <= 6; dy++)
            level.world().getBlockAt(level.x() + dx, -52 + dy, level.z() + dz).setType(dy <= 1 ? Material.WATER : Material.AIR, false);
        handle.setPos(level.x() + .5, -52.0 - 1.0, level.z() + .5); // eye ~0.62 above feet-level -> inside the water column
    }
    /** Engine-driven air: submerged -> drown rules, otherwise refill. */
    private void baseTicks(int times) { for (int i = 0; i < times; i++) { fakeTick++; handle.baseTick(); } }
    private void surface() { handle.setPos(level.x() + .5, -52.0 + 3.0, level.z() + .5); }
    private void dive() { handle.setPos(level.x() + .5, -52.0 - 1.0, level.z() + .5); }

    private void runProbe() throws Exception {
        prepareArea(); dive(); player.setHealth(20);
        eq(300, player.getMaximumAir(), "vanilla maximum"); eq(300, player.getRemainingAir(), "vanilla air");
        baseTicks(1); require(handle.isEyeInFluid(net.minecraft.tags.FluidTags.WATER), "probe geometry: eye is under water"); // fluid-on-eyes is refreshed by baseTick
        player.setRemainingAir(300); lastAir = player.getRemainingAir(); baseTicks(100); eq(200, player.getRemainingAir(), "vanilla drain is 1 per tick");
        // Raw API semantic the mechanic relies on: raising the maximum does not create air.
        player.setMaximumAir(500); eq(200, player.getRemainingAir(), "raw setMaximumAir does not fill"); player.setMaximumAir(300);

        // equip under water: capacity only
        configs.put("helm", config(300)); equip(EquipmentSlot.HEAD, "helm");
        eq(600, player.getMaximumAir(), "capacity after equip"); eq(200, player.getRemainingAir(), "equip under water creates no air");
        raised = 0; baseTicks(50); eq(150, player.getRemainingAir(), "engine drain unchanged by capacity"); eq(0, raised, "no air created while diving");
        // breathing refills +4/tick up to the NEW maximum
        surface(); baseTicks(40); eq(310, player.getRemainingAir(), "regular breathing refills 4 per tick"); baseTicks(100); eq(600, player.getRemainingAir(), "refill capped at the raised maximum");
        // full drain budget of the raised maximum
        dive(); baseTicks(599); eq(1, player.getRemainingAir(), "600 ticks of air"); baseTicks(1); eq(0, player.getRemainingAir(), "air at zero");
        // no suffocation immunity: drowning still starts below zero
        require(handle.connection.hasClientLoaded(), "probe: player can take damage"); double health = player.getHealth(); baseTicks(19); require(player.getHealth() == health, "no damage before the vanilla threshold");
        baseTicks(2); require(player.getHealth() < health, "drowning damage still applies: " + player.getHealth()); eq(600, player.getMaximumAir(), "maximum unchanged by drowning");
        player.setHealth(20);

        // respiration/oxygen attribute reduces CONSUMPTION, independent of capacity
        surface(); baseTicks(200); eq(600, player.getRemainingAir(), "refilled");
        var oxygen = player.getAttribute(Attribute.OXYGEN_BONUS);
        oxygen.addTransientModifier(new AttributeModifier(new NamespacedKey("airprobe", "oxygen"), 3, AttributeModifier.Operation.ADD_NUMBER));
        dive(); baseTicks(400); int used = 600 - player.getRemainingAir();
        require(used > 40 && used < 200, "oxygen bonus 3 uses ~1/4 of the air per tick: used " + used); eq(600, player.getMaximumAir(), "oxygen attribute does not touch capacity");
        oxygen.removeModifier(new NamespacedKey("airprobe", "oxygen"));

        // water breathing: vanilla refills even while submerged, up to the raised maximum
        player.addPotionEffect(new PotionEffect(PotionEffectType.WATER_BREATHING, 4000, 0));
        baseTicks(150); eq(600, player.getRemainingAir(), "water breathing refills to the (raised) maximum as in vanilla"); player.removePotionEffect(PotionEffectType.WATER_BREATHING);

        // bubble column: vanilla treats it as breathable
        player.setRemainingAir(100); place(Material.BUBBLE_COLUMN, 0); place(Material.BUBBLE_COLUMN, 1); place(Material.BUBBLE_COLUMN, -1);
        handle.setPos(level.x() + .5, -52.0 - 1.0, level.z() + .5); baseTicks(30);
        require(player.getRemainingAir() > 100, "bubble column refills: " + player.getRemainingAir()); baseTicks(200); eq(600, player.getRemainingAir(), "bubble column capped at the raised maximum");
        prepareArea(); dive();

        // unequip under water: capped, never raised
        player.setRemainingAir(550); unequip(EquipmentSlot.HEAD); eq(300, player.getMaximumAir(), "released"); eq(300, player.getRemainingAir(), "capped to the new maximum");
        equip(EquipmentSlot.HEAD, "helm"); player.setRemainingAir(-5); unequip(EquipmentSlot.HEAD); eq(-5, player.getRemainingAir(), "negative air stays");
        player.setRemainingAir(120); equip(EquipmentSlot.HEAD, "helm"); eq(120, player.getRemainingAir(), "equip keeps air"); unequip(EquipmentSlot.HEAD); eq(120, player.getRemainingAir(), "release keeps lower air");

        // source swap
        configs.put("big", config(500)); player.setRemainingAir(250); equip(EquipmentSlot.HEAD, "helm"); equip(EquipmentSlot.HEAD, "big");
        eq(800, player.getMaximumAir(), "swap to the stronger source"); eq(250, player.getRemainingAir(), "swap creates no air");
        equip(EquipmentSlot.HEAD, "helm"); eq(600, player.getMaximumAir(), "swap back"); player.setRemainingAir(590); equip(EquipmentSlot.HEAD, "big"); equip(EquipmentSlot.HEAD, "helm");
        eq(590, player.getRemainingAir(), "590 fits the 600 maximum"); unequip(EquipmentSlot.HEAD); eq(300, player.getRemainingAir(), "capped on removal");

        // two sources never add
        player.getInventory().setItem(EquipmentSlot.HEAD, null); configs.put("hand", new AirSupplyMechanic("mainhand", 200, MechanicLimits.NONE, List.of()));
        equip(EquipmentSlot.HEAD, "helm"); equip(EquipmentSlot.HAND, "hand"); eq(600, player.getMaximumAir(), "strongest wins, 300 and 200 do not add");
        unequip(EquipmentSlot.HEAD); eq(500, player.getMaximumAir(), "next source takes over"); unequip(EquipmentSlot.HAND); eq(300, player.getMaximumAir(), "all gone");

        // foreign changes
        equip(EquipmentSlot.HEAD, "helm"); player.setMaximumAir(player.getMaximumAir() + 100); // another plugin read-modify-write
        equip(EquipmentSlot.HEAD, "big"); eq(900, player.getMaximumAir(), "recomputed from the live value"); unequip(EquipmentSlot.HEAD); eq(400, player.getMaximumAir(), "foreign +100 survives");
        player.setMaximumAir(300); equip(EquipmentSlot.HEAD, "helm"); player.setMaximumAir(300); unequip(EquipmentSlot.HEAD); eq(300, player.getMaximumAir(), "foreign reset is respected, never below it");
        configs.put("huge", config(2000)); player.setMaximumAir(32_000); equip(EquipmentSlot.HEAD, "huge"); eq(Short.MAX_VALUE, player.getMaximumAir(), "total capped to the saved short"); unequip(EquipmentSlot.HEAD); eq(32_000, player.getMaximumAir(), "released");
        player.setMaximumAir(300);

        // persistence: Paper stores the maximum; the marker lets a crash be repaired
        equip(EquipmentSlot.HEAD, "helm"); player.setRemainingAir(450); player.saveData();
        var file = playerFile();
        String saved = nbtText(file);
        require(saved.contains("Bukkit.MaxAirSupply"), "Paper persists the raised maximum with the player");
        require(saved.contains("air_supply_grant"), "marker is persisted with the player");
        // Simulated crash + new session: a fresh listener has no state, the entity still carries max 600 plus the PDC marker.
        newListener(); fakeTick += 100; listener.recover(player);
        eq(300, player.getMaximumAir(), "leftover share removed on join"); eq(300, player.getRemainingAir(), "air capped, not refilled");
        require(player.getPersistentDataContainer().getKeys().stream().noneMatch(k -> k.getKey().equals("air_supply_grant")), "marker cleared");
        listener.onEquipmentChanged(equipmentEvent()); eq(600, player.getMaximumAir(), "worn item re-applies without filling"); eq(300, player.getRemainingAir(), "no free air from join");

        // real quit event
        player.setRemainingAir(590); Bukkit.getPluginManager().callEvent(new PlayerQuitEvent(player, Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        eq(300, player.getMaximumAir(), "quit releases"); eq(300, player.getRemainingAir(), "quit caps air"); player.saveData(); saved = nbtText(file);
        require(!saved.contains("Bukkit.MaxAirSupply") && !saved.contains("air_supply_grant"), "saved data is clean after quit");

        // real death
        unequip(EquipmentSlot.HEAD); newListener(); equip(EquipmentSlot.HEAD, "helm"); eq(600, player.getMaximumAir(), "re-equipped"); // an identical stack is no equipment change
        player.setHealth(0); eq(300, player.getMaximumAir(), "death releases the share"); require(player.getPersistentDataContainer().getKeys().stream().noneMatch(k -> k.getKey().equals("air_supply_grant")), "death clears the marker");
        // vanilla respawn fills to the entity's CURRENT maximum: a fresh entity starts at the default
        handle.reset(); eq(300, player.getRemainingAir(), "respawn fill is vanilla 300");

        // reload and close
        handle.setHealth(20f); unequip(EquipmentSlot.HEAD); newListener(); equip(EquipmentSlot.HEAD, "helm"); player.setRemainingAir(580);
        configs.put("helm", config(100)); var m = new zone.vao.nexoAddon.items.Mechanics("helm"); m.setAirSupplyMechanic(config(100));
        listener.reload(List.of(m), List.of(player)); eq(400, player.getMaximumAir(), "reload applies the new value"); eq(400, player.getRemainingAir(), "reload caps the air");
        configs.clear(); listener.reload(List.of(new zone.vao.nexoAddon.items.Mechanics("none")), List.of(player)); eq(300, player.getMaximumAir(), "reload releases a removed mechanic");
        configs.put("helm", config(300)); newListener(); listener.onEquipmentChanged(equipmentEvent()); eq(600, player.getMaximumAir(), "applied"); player.setRemainingAir(599);
        listener.close(); eq(300, player.getMaximumAir(), "close releases"); eq(300, player.getRemainingAir(), "close caps");
    }

    /** The folder layout of player data differs between versions: locate the saved file instead of assuming it. */
    private Path playerFile() throws Exception {
        try (var walk = Files.walk(Path.of("").toAbsolutePath())) {
            return walk.filter(p -> p.getFileName().toString().equals(player.getUniqueId() + ".dat")).findFirst()
                .orElseThrow(() -> new IllegalStateException("player data file not written"));
        }
    }

    private io.papermc.paper.event.entity.EntityEquipmentChangedEvent equipmentEvent() {
        return new io.papermc.paper.event.entity.EntityEquipmentChangedEvent(player, Map.of());
    }

    /** Player data is gzip-compressed NBT; names are stored as plain modified-UTF8 strings. */
    private static String nbtText(Path file) throws Exception {
        try (var in = new GZIPInputStream(new ByteArrayInputStream(Files.readAllBytes(file)))) {
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }
}
