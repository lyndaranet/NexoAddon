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
import org.bukkit.configuration.file.YamlConfiguration;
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
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;

/** Opt-in real native damage/totem/potion paths, synthetic connected player, deterministic watcher ticks. */
public final class PaperLowHealthTriggerProbe extends JavaPlugin implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("lowhealthprobe", "id");
    private final List<Runnable> watchers = new ArrayList<>();
    private final Map<String, LowHealthTriggerMechanic> configs = new HashMap<>();
    private LowHealthTriggerListener listener;
    private AbsorptionShieldManager shields;
    private ServerPlayer handle;
    private Player player;
    private long now;
    private int assertions, attempts;
    private boolean cancel, zero, rejectPotion, recurse;

    private void require(boolean condition, String message) {
        assertions++;
        if (!condition) throw new IllegalStateException(message + "; health=" + player.getHealth() + "; attempts=" + attempts);
    }
    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                setup(); runProbe(); listener.close(); shields.close();
                Files.writeString(Path.of("PASS"), "PASS " + assertions + " native low-health assertions; " + Bukkit.getVersion()
                    + "; real damage/totems/effects/shields; synthetic player; manual watcher ticks; no Nexo bootstrap");
            } catch (Throwable error) {
                getLogger().log(java.util.logging.Level.SEVERE, "LOW HEALTH PROBE FAILED", error);
                try { Files.writeString(Path.of("FAILED"), error.toString()); } catch (Exception ignored) {}
            } finally { Bukkit.shutdown(); }
        }, 40L);
    }
    @SuppressWarnings("unchecked") private void setup() throws Exception {
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        var world = ((CraftWorld) Bukkit.getWorlds().getFirst()).getHandle();
        var profile = new GameProfile(UUID.randomUUID(), "LowHealthProbe");
        handle = new ServerPlayer(server, world, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND); connection.channel = new EmbeddedChannel();
        handle.connection = new ServerGamePacketListenerImpl(server, connection, handle, CommonListenerCookie.createInitial(profile, false));
        var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID"); byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(profile.id(), handle);
        handle.valid = true; player = handle.getBukkitEntity();
        handle.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        shields = new AbsorptionShieldManager(new ShieldAbsorptionAccess(), () -> now, (p, task) -> {
            watchers.add(task); return () -> watchers.remove(task);
        });
        listener = new LowHealthTriggerListener(stack -> stack.getPersistentDataContainer().get(ID, PersistentDataType.STRING),
            configs::get, id -> Set.of(), CraftItemStack::unwrap, (p, task) -> {
                watchers.add(task); return () -> watchers.remove(task);
            }, (p, effect) -> {
                attempts++;
                return PotionApplications.apply(p, effect, EntityPotionEffectEvent.Cause.PLUGIN);
            }, () -> now, getLogger()::warning, event -> {}, shields);
        Bukkit.getPluginManager().registerEvents(shields, this);
        Bukkit.getPluginManager().registerEvents(listener, this);
        Bukkit.getPluginManager().registerEvents(this, this);
        listener.recover(player);
        require(player.isOnline() && player.isValid(), "native fixture is eligible");
        var yaml = new YamlConfiguration(); yaml.set("id", "second_wind"); yaml.set("slot", "any");
        yaml.set("threshold", "30%"); yaml.set("recovery", "60%"); yaml.set("cooldown", "90s");
        yaml.set("action.effects", List.of(Map.of("type", "REGENERATION", "amplifier", 1, "duration", 5)));
        configs.put("wind", LowHealthTriggerMechanic.fromSection(yaml, name -> PotionEffectType.REGENERATION));
        equip();
    }
    private void equip() {
        var item = new ItemStack(Material.AMETHYST_SHARD); var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, "wind"); item.setItemMeta(meta);
        player.getInventory().setItemInMainHand(item);
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void late(EntityDamageEvent event) {
        if (event.getEntity() != player) return;
        if (cancel) event.setCancelled(true);
        if (zero) event.setDamage(0);
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void potion(EntityPotionEffectEvent event) {
        if (event.getEntity() != player || event.getNewEffect() == null || event.getCause() != EntityPotionEffectEvent.Cause.PLUGIN) return;
        if (rejectPotion) event.setCancelled(true);
        if (recurse) {
            recurse = false; player.setHealth(20); hit(15); // must not enqueue another low-health receipt
        }
    }
    private void tick() { new ArrayList<>(watchers).forEach(Runnable::run); }
    private void hit(double amount) {
        handle.invulnerableTime = 0; player.setNoDamageTicks(0);
        player.damage(amount, DamageSource.builder(DamageType.GENERIC).build());
    }
    private void reset() {
        player.removePotionEffect(PotionEffectType.REGENERATION); player.removePotionEffect(PotionEffectType.ABSORPTION);
        player.setAbsorptionAmount(0); player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(20);
        player.setHealth(20); now += 100000; tick(); attempts = 0;
    }
    private boolean cooling() { return PersistentCooldowns.active(player, PersistentCooldowns.key("low_health_trigger", "second_wind"), now); }
    private void runProbe() {
        hit(14); require(attempts == 0 && player.getHealth() == 6, "effects wait until native damage has completed"); tick();
        require(attempts == 1 && player.getPotionEffect(PotionEffectType.REGENERATION).getAmplifier() == 1
            && player.getPotionEffect(PotionEffectType.REGENERATION).getDuration() == 100 && cooling(), "exact 30% grants five seconds regeneration II");
        now += 100000; player.removePotionEffect(PotionEffectType.REGENERATION); hit(1); tick();
        require(attempts == 1, "low health and expired cooldown cannot repeat");
        player.setHealth(11.99); tick(); hit(6); tick(); require(attempts == 1, "59.95% does not rearm");
        player.setHealth(12); tick(); hit(6); tick(); require(attempts == 2, "exact 60% rearms");

        reset(); cancel = true; hit(15); cancel = false; tick(); require(attempts == 0 && player.getHealth() == 20 && !cooling(), "late cancellation prevents action");
        zero = true; hit(15); zero = false; tick(); require(attempts == 0 && player.getHealth() == 20, "late zero damage prevents action");
        require(shields.activate(player, "full", new AbsorptionShieldMechanic.Shield(20, 5), () -> true), "native shield granted");
        hit(15); tick(); require(attempts == 0 && player.getHealth() == 20, "fully absorbed native damage does not trigger");
        now += 6000; tick();
        require(shields.activate(player, "partial", new AbsorptionShieldMechanic.Shield(4, 5), () -> true), "partial shield granted");
        hit(18); tick(); require(attempts == 1 && player.getHealth() == 6, "only real health loss after partial absorption crosses");

        reset(); player.getInventory().setItemInOffHand(player.getInventory().getItemInMainHand().clone()); hit(14); tick();
        require(attempts == 1, "duplicate native equipment executes one action"); player.getInventory().setItemInOffHand(null);
        reset(); player.setHealth(5); tick(); hit(1); tick(); require(attempts == 0, "equipping or observing low health grants no rescue");
        reset(); hit(14); player.getInventory().clear(); tick(); require(attempts == 0, "equipment rechecked after native damage");
        equip(); player.setHealth(8); hit(2); tick(); require(attempts == 0, "unequip cannot reset recovery");
        player.setHealth(12); tick(); now += 100000; hit(6); tick(); require(attempts == 1, "recovery allows a fresh native crossing");

        reset(); rejectPotion = true; hit(14); tick(); rejectPotion = false;
        require(attempts == 1 && !cooling() && !player.hasPotionEffect(PotionEffectType.REGENERATION), "cancelled native potion has truthful failure and no cooldown");
        tick(); player.setHealth(8); hit(2); tick(); require(attempts == 1, "rejected action has no retry");
        reset(); recurse = true; hit(14); tick(); tick(); require(attempts == 1, "synchronous followup damage cannot recurse");

        reset(); player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(40); hit(8); tick(); require(attempts == 1 && player.getHealth() == 12, "percentage follows current maximum of 40");
        now += 100000; player.removePotionEffect(PotionEffectType.REGENERATION); player.setHealth(20); tick(); hit(8); tick(); require(attempts == 1, "40 max requires 24 health for recovery");
        player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(20); player.setHealth(12); tick(); hit(6); tick(); require(attempts == 2, "maximum change updates recovery threshold");

        reset(); hit(14); tick(); listener.reload(); listener.recover(player); now += 100000;
        player.removePotionEffect(PotionEffectType.REGENERATION); player.setHealth(8); hit(2); tick(); require(attempts == 1, "reload preserves recovery obligation");
        reset(); hit(14); tick(); listener.close(); HandlerList.unregisterAll(listener);
        // The persisted cooldown and recovery data are independent of listener identity.
        require(cooling(), "cooldown stored on native player survives listener close");
        reset(); // closed listener cannot act; use a fresh one by re-running setup's constructor shape
        listener = new LowHealthTriggerListener(stack -> stack.getPersistentDataContainer().get(ID, PersistentDataType.STRING), configs::get,
            id -> Set.of(), CraftItemStack::unwrap, (p, action) -> { watchers.add(action); return () -> watchers.remove(action); },
            (p, e) -> { attempts++; return PotionApplications.apply(p, e, EntityPotionEffectEvent.Cause.PLUGIN); }, () -> now, getLogger()::warning, event -> {}, shields);
        Bukkit.getPluginManager().registerEvents(listener, this); listener.recover(player); tick();
        player.getInventory().setItemInOffHand(new ItemStack(Material.TOTEM_OF_UNDYING)); hit(100); tick();
        require(!player.isDead() && player.getHealth() == 1 && attempts == 1, "native vanilla totem survivor is checked at its actual final health");
        require(!cooling(), "stronger vanilla totem regeneration rejects weaker new effect without cooldown");
        reset(); player.getInventory().setItemInOffHand(null); hit(100); tick();
        require(player.isDead() && attempts == 0 && !cooling(), "native lethal damage never grants rescue");
    }
}
