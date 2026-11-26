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
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityExhaustionEvent;
import org.bukkit.event.entity.EntityExhaustionEvent.ExhaustionReason;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/** Native Paper exhaustion events from the real vanilla food-exhaustion path; synthetic player, no Nexo bootstrap. */
public final class PaperHungerEfficiencyProbe extends JavaPlugin implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("hungerprobe", "id");
    private Player player;
    private ServerPlayer handle;
    private final Map<String, HungerEfficiencyMechanic> configs = new HashMap<>();
    private int assertions;
    private boolean cancelAtNormal, addAtLow;
    private final List<ExhaustionReason> seen = new ArrayList<>();

    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                setup(); runProbe();
                Files.writeString(Path.of("PASS"), "PASS " + assertions + " native hunger-efficiency assertions; " + Bukkit.getVersion()
                    + "; synthetic player, native causeFoodExhaustion/jumpFromGround events; no real client or Nexo bootstrap");
            } catch (Throwable failure) {
                getLogger().log(java.util.logging.Level.SEVERE, "HUNGER EFFICIENCY PROBE FAILED", failure);
                try { Files.writeString(Path.of("FAILED"), failure.toString()); } catch (Exception ignored) {}
            } finally { Bukkit.shutdown(); }
        }, 40L);
    }

    @SuppressWarnings("unchecked") private void setup() throws Exception {
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        var world = ((CraftWorld) Bukkit.getWorlds().getFirst()).getHandle();
        var profile = new GameProfile(UUID.randomUUID(), "HungerProbe");
        handle = new ServerPlayer(server, world, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND); connection.channel = new EmbeddedChannel();
        handle.connection = new ServerGamePacketListenerImpl(server, connection, handle, CommonListenerCookie.createInitial(profile, false));
        var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID"); byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(profile.id(), handle);
        handle.valid = true; player = handle.getBukkitEntity(); player.setGameMode(GameMode.SURVIVAL);
        var listener = new HungerEfficiencyListener(i -> i.getPersistentDataContainer().get(ID, PersistentDataType.STRING),
            configs::get, id -> Set.of());
        Bukkit.getPluginManager().registerEvents(listener, this); Bukkit.getPluginManager().registerEvents(this, this);
    }

    @EventHandler(priority = EventPriority.NORMAL) public void normal(EntityExhaustionEvent event) {
        if (event.getEntity() != player) return;
        seen.add(event.getExhaustionReason());
        if (cancelAtNormal) event.setCancelled(true);
    }
    @EventHandler(priority = EventPriority.LOW) public void low(EntityExhaustionEvent event) {
        if (addAtLow && event.getEntity() == player) event.setExhaustion(event.getExhaustion() * 2); // foreign plugin change before us
    }

    private HungerEfficiencyMechanic config(double global, Map<ExhaustionReason, Double> causes, String slot) {
        return new HungerEfficiencyMechanic(slot, global, causes, MechanicLimits.NONE, List.of());
    }
    private void equip(EquipmentSlot slot, String id) {
        var item = new ItemStack(Material.LEATHER_BOOTS); var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, id); item.setItemMeta(meta);
        player.getInventory().setItem(slot, item);
    }
    private void require(boolean condition, String message) { assertions++; if (!condition) throw new IllegalStateException(message); }
    /** Native vanilla entry point: fires Paper's EntityExhaustionEvent and adds the final value to the food data. */
    private float gain(ExhaustionReason reason, float amount) {
        player.setExhaustion(0f); player.setFoodLevel(20); player.setSaturation(5f);
        handle.causeFoodExhaustion(amount, reason);
        return player.getExhaustion();
    }
    private void near(float expected, float actual, String message) { require(Math.abs(expected - actual) < 1e-5, message + " expected " + expected + " got " + actual); }

    private void runProbe() {
        near(.1f, gain(ExhaustionReason.SPRINT, .1f), "no items: untouched");
        configs.put("hike", config(0, Map.of(ExhaustionReason.SPRINT, 30.0, ExhaustionReason.JUMP_SPRINT, 30.0), "armor_feet")); equip(EquipmentSlot.FEET, "hike");
        near(.07f, gain(ExhaustionReason.SPRINT, .1f), "sprint reduced by 30%");
        near(.35f, gain(ExhaustionReason.JUMP_SPRINT, .5f), "sprint jump reduced by 30%");
        near(.2f, gain(ExhaustionReason.JUMP, .2f), "plain jump not covered");
        near(.1f, gain(ExhaustionReason.SWIM, .1f), "swim not covered");
        near(.3f, gain(ExhaustionReason.BLOCK_MINED, .3f), "block mining not covered");
        require(player.getFoodLevel() == 20 && player.getSaturation() == 5f, "food and saturation never written by the mechanic");
        // The real vanilla jump with the sprint flag: verifies the cause mapping of the engine itself.
        player.setExhaustion(0f); player.setSprinting(true); seen.clear(); handle.jumpFromGround();
        require(seen.contains(ExhaustionReason.JUMP_SPRINT), "vanilla sprint jump fires JUMP_SPRINT: " + seen);
        near(.2f * .7f, player.getExhaustion(), "vanilla sprint jump exhaustion reduced");
        player.setSprinting(false); player.setExhaustion(0f); seen.clear(); handle.jumpFromGround();
        require(seen.contains(ExhaustionReason.JUMP), "vanilla jump fires JUMP: " + seen); near(.05f, player.getExhaustion(), "plain vanilla jump untouched");

        configs.put("hike", config(100, Map.of(), "armor_feet")); near(0f, gain(ExhaustionReason.SPRINT, 1f), "100% prevents this gain");
        near(0f, gain(ExhaustionReason.ATTACK, .1f), "100% global prevents every cause");
        player.setExhaustion(1f); player.setFoodLevel(15); handle.causeFoodExhaustion(0f, ExhaustionReason.SPRINT);
        require(player.getFoodLevel() == 15 && player.getExhaustion() == 1f, "100% leaves existing exhaustion and food alone");
        configs.put("hike", config(0, Map.of(), "armor_feet")); near(.5f, gain(ExhaustionReason.SPRINT, .5f), "0% changes nothing");

        configs.put("hike", config(10, Map.of(), "armor_feet")); configs.put("pants", config(40, Map.of(), "armor_legs")); equip(EquipmentSlot.LEGS, "pants");
        near(.6f, gain(ExhaustionReason.SPRINT, 1f), "strongest of two sources, not multiplied");
        player.getInventory().setLeggings(null); near(.9f, gain(ExhaustionReason.SPRINT, 1f), "unequip applies immediately");
        equip(EquipmentSlot.LEGS, "pants"); near(.6f, gain(ExhaustionReason.SPRINT, 1f), "re-equip applies immediately");
        configs.put("pants", config(40, Map.of(), "armor_chest")); near(.9f, gain(ExhaustionReason.SPRINT, 1f), "wrong slot ignored");
        configs.put("pants", config(40, Map.of(), "armor_legs"));

        cancelAtNormal = true; seen.clear(); near(0f, gain(ExhaustionReason.SPRINT, 1f), "cancelled event adds nothing and is not revived"); cancelAtNormal = false;
        addAtLow = true; near(1.2f, gain(ExhaustionReason.SPRINT, 1f), "foreign doubling at LOW (2.0) is then reduced by 40%"); addAtLow = false;
        player.setGameMode(GameMode.CREATIVE); near(0f, gain(ExhaustionReason.SPRINT, 1f), "vanilla creative exhaustion path unchanged"); player.setGameMode(GameMode.SURVIVAL);
    }
}
