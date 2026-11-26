package zone.vao.nexoAddon.items.mechanics;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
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
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/** Real native damage and ordinary heal events; deterministic clock and per-entity observer ticks. */
public final class PaperCombatRecoveryProbe extends JavaPlugin implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("recoveryprobe", "id");
    private final Map<LivingEntity, List<Runnable>> watchers = new IdentityHashMap<>();
    private final Map<String, CombatRecoveryMechanic> configs = new HashMap<>();
    private CombatRecoveryListener listener;
    private ServerPlayer handle;
    private Player player;
    private Zombie mob;
    private long now;
    private int assertions, healEvents;
    private boolean cancelDamage, zeroDamage, cancelHeal, interrupt, foreignHeal;
    private Double healAmount, healMaximum;

    private void require(boolean condition, String message) {
        assertions++;
        if (!condition) throw new IllegalStateException(message + "; health=" + player.getHealth() + "; healEvents=" + healEvents);
    }
    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try { setup(); Bukkit.getScheduler().runTaskLater(this, this::verify, 5L); }
            catch (Throwable error) { failed(error); Bukkit.shutdown(); }
        }, 40L);
    }
    private void verify() {
        try {
            require(mob.isValid() && player.isOnline() && player.isValid(), "native fixtures eligible");
            runProbe(); listener.close();
            Files.writeString(Path.of("PASS"), "PASS " + assertions + " native combat-recovery assertions; " + Bukkit.getVersion()
                + "; native damage/projectiles/absorption and ordinary heal events; synthetic player; manual per-entity ticks; no Nexo bootstrap");
        } catch (Throwable error) { failed(error); }
        finally { Bukkit.shutdown(); }
    }
    private void failed(Throwable error) {
        getLogger().log(java.util.logging.Level.SEVERE, "COMBAT RECOVERY PROBE FAILED", error);
        try { Files.writeString(Path.of("FAILED"), error.toString()); } catch (Exception ignored) {}
    }
    @SuppressWarnings("unchecked") private void setup() throws Exception {
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        var world = ((CraftWorld) Bukkit.getWorlds().getFirst()).getHandle();
        var profile = new GameProfile(UUID.randomUUID(), "RecoveryProbe");
        handle = new ServerPlayer(server, world, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND); connection.channel = new EmbeddedChannel();
        handle.connection = new ServerGamePacketListenerImpl(server, connection, handle, CommonListenerCookie.createInitial(profile, false));
        var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID"); byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(profile.id(), handle);
        handle.valid = true; player = handle.getBukkitEntity();
        handle.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        player.getAttribute(Attribute.MAX_ABSORPTION).setBaseValue(40);
        var bukkitWorld = Bukkit.getWorlds().getFirst(); bukkitWorld.setDifficulty(Difficulty.NORMAL); bukkitWorld.getChunkAt(0, 0).setForceLoaded(true);
        mob = bukkitWorld.spawn(new Location(bukkitWorld, 0, 100, 0), Zombie.class); mob.setAI(false); mob.setSilent(true);
        listener = createListener(); Bukkit.getPluginManager().registerEvents(listener, this); Bukkit.getPluginManager().registerEvents(this, this);
        configure(1, 6, "30s"); equip(EquipmentSlot.HAND); player.setHealth(10); listener.recover(player);
    }
    private CombatRecoveryListener createListener() {
        return new CombatRecoveryListener(stack -> stack.getPersistentDataContainer().get(ID, PersistentDataType.STRING), configs::get,
            id -> Set.of(), CraftItemStack::unwrap, (entity, task) -> {
                watchers.computeIfAbsent(entity, k -> new ArrayList<>()).add(task); return () -> watchers.get(entity).remove(task);
            }, entity -> true, RecoveryHealing::apply, () -> now, event -> {}, error -> { throw new IllegalStateException(error); });
    }
    private void configure(double amount, double budget, String duration) {
        var y = new YamlConfiguration(); y.set("id", "medic"); y.set("slot", "any"); y.set("wait", "8s"); y.set("amount", amount);
        y.set("interval", "2s"); y.set("budget", budget); y.set("max_duration", duration); configs.put("medic", CombatRecoveryMechanic.fromSection(y));
    }
    private void equip(EquipmentSlot slot) {
        var item = new ItemStack(Material.AMETHYST_SHARD); var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, "medic"); item.setItemMeta(meta); player.getInventory().setItem(slot, item);
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void lateDamage(EntityDamageEvent event) {
        if (event.getEntity() != player && event.getEntity() != mob) return;
        if (cancelDamage) event.setCancelled(true);
        if (zeroDamage) event.setDamage(0);
    }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void healing(EntityRegainHealthEvent event) {
        if (event.getEntity() != player || event.getRegainReason() != EntityRegainHealthEvent.RegainReason.CUSTOM) return;
        healEvents++;
        if (cancelHeal) event.setCancelled(true);
        if (healAmount != null) event.setAmount(healAmount);
        if (healMaximum != null) player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(healMaximum);
        if (foreignHeal) player.setHealth(player.getHealth() + 2);
        if (interrupt) { interrupt = false; incoming(); }
    }
    private void incoming() { handle.invulnerableTime = 0; player.setNoDamageTicks(0); player.damage(2, mob); }
    private void outgoing() { mob.setHealth(20); mob.setNoDamageTicks(0); mob.damage(2, player); }
    private void tick() {
        for (int pass = 0; pass < 2; pass++) for (var entity : new ArrayList<>(watchers.keySet()))
            new ArrayList<>(watchers.get(entity)).forEach(Runnable::run);
    }
    private void advance(long millis) { now += millis; tick(); }
    private void reset() {
        listener.reload(); now += 100000; player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(20); player.setHealth(10); player.setAbsorptionAmount(0);
        player.getInventory().clear(); equip(EquipmentSlot.HAND); configure(1, 6, "30s");
        cancelDamage = zeroDamage = cancelHeal = interrupt = foreignHeal = false; healAmount = healMaximum = null; healEvents = 0;
        listener.recover(player);
    }
    private void runProbe() {
        advance(60000); require(player.getHealth() == 10 && healEvents == 0, "missing health never arms a phase");
        incoming(); tick(); require(player.getHealth() == 8 && healEvents == 0, "native health loss confirmed without immediate healing");
        advance(7999); require(healEvents == 0, "eight second quiet time is strict"); advance(1); require(player.getHealth() == 9 && healEvents == 1, "first point exactly at eight seconds");
        for (int i = 0; i < 5; i++) advance(2000); require(player.getHealth() == 14 && healEvents == 6, "six health points total budget");
        advance(10000); require(player.getHealth() == 14 && healEvents == 6, "exhausted phase never restarts from missing health");
        reset(); outgoing(); tick(); advance(8000); require(player.getHealth() == 11, "native outgoing damage arms recovery");
        incoming(); tick(); advance(7999); require(player.getHealth() == 9, "new incoming combat interrupts and delays healing"); advance(1); require(player.getHealth() == 10, "new quiet period grants next phase");
        reset(); outgoing(); tick(); advance(8000); handle.invulnerableTime = 0; player.setNoDamageTicks(0);
        player.damage(2, DamageSource.builder(DamageType.FALL).build()); tick(); advance(7999); require(player.getHealth() == 9, "environment damage restarts wait");
        advance(1); require(player.getHealth() == 10, "environment damage permits recovery only after new wait");
        reset(); cancelDamage = true; incoming(); outgoing(); cancelDamage = false; tick(); advance(10000); require(healEvents == 0, "late cancelled incoming and outgoing damage ignored");
        zeroDamage = true; incoming(); outgoing(); zeroDamage = false; tick(); advance(10000); require(healEvents == 0, "zero final damage ignored");
        player.setAbsorptionAmount(10); incoming(); tick(); advance(10000); require(healEvents == 0 && player.getHealth() == 10, "fully absorbed native hit ignored");
        player.setAbsorptionAmount(1); incoming(); tick(); advance(8000); require(player.getHealth() == 10 && healEvents == 1, "partial absorption with health loss counts");
        reset(); var arrow = mob.getWorld().spawn(mob.getLocation(), Arrow.class); arrow.setShooter(player); mob.setNoDamageTicks(0);
        mob.damage(2, DamageSource.builder(DamageType.ARROW).withDirectEntity(arrow).withCausingEntity(player).build()); arrow.remove(); tick(); advance(8000);
        require(player.getHealth() == 11, "real projectile credits living shooter after projectile removal");
        reset(); arrow = mob.getWorld().spawn(mob.getLocation(), Arrow.class); mob.setNoDamageTicks(0);
        mob.damage(2, DamageSource.builder(DamageType.ARROW).withDirectEntity(arrow).build()); arrow.remove(); tick(); advance(10000); require(healEvents == 0, "unknown projectile shooter grants no outgoing credit");
        reset(); cancelHeal = true; outgoing(); tick(); advance(8000); advance(2000); require(player.getHealth() == 10 && healEvents == 2, "real cancelled heal events grant nothing");
        cancelHeal = false; for (int i = 0; i < 6; i++) advance(2000); require(player.getHealth() == 16, "cancelled healing spends no budget");
        reset(); healAmount = .5; outgoing(); tick(); for (int i = 0; i < 12; i++) advance(i == 0 ? 8000 : 2000);
        require(player.getHealth() == 16 && healEvents == 12, "modified half point events debit only actual healing");
        reset(); healAmount = 4.0; outgoing(); tick(); advance(8000); require(player.getHealth() == 14, "larger heal event respected"); advance(2000); require(player.getHealth() == 16, "larger event is capped by remaining budget");
        reset(); foreignHeal = true; outgoing(); tick(); advance(8000); foreignHeal = false; for (int i = 0; i < 5; i++) advance(2000);
        require(player.getHealth() == 18, "foreign listener healing does not debit own budget");
        reset(); player.setHealth(19.5); outgoing(); tick(); advance(8000); require(player.getHealth() == 20, "heal caps to current maximum");
        player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(40); advance(10000); require(player.getHealth() == 20, "maximum increase cannot restart completed phase");
        reset(); healMaximum = 10.25; outgoing(); tick(); advance(8000); require(player.getHealth() == 10.25, "maximum changed inside heal event respected");
        reset(); player.setHealth(20); outgoing(); tick(); player.setHealth(10); advance(10000); require(healEvents == 0, "full health ends waiting phase permanently");
        reset(); configure(1, 6, "4s"); outgoing(); tick(); advance(8000); advance(4000); require(player.getHealth() == 11, "runtime expires at exact boundary without catch-up");
        reset(); configure(.1, .3, "30s"); outgoing(); tick(); for (int i = 0; i < 15; i++) advance(i == 0 ? 8000 : 2000);
        require(player.getHealth() <= 10.3 && player.getHealth() > 10.29, "native float rounding never overspends fractional budget");
        reset(); equip(EquipmentSlot.OFF_HAND); outgoing(); tick(); for (int i = 0; i < 6; i++) advance(i == 0 ? 8000 : 2000);
        require(player.getHealth() == 16 && healEvents == 6, "multiple equipment pieces share phase and budget");
        reset(); outgoing(); tick(); advance(8000); player.getInventory().clear(); tick(); equip(EquipmentSlot.HAND); advance(10000);
        require(player.getHealth() == 11 && healEvents == 1, "unequip/re-equip cannot resume or refill phase");
        reset(); interrupt = true; outgoing(); tick(); advance(8000); require(player.getHealth() == 8, "damage inside heal callback prevents own heal");
        advance(7999); require(player.getHealth() == 8, "callback damage restarts quiet time"); advance(1); require(player.getHealth() == 9, "callback interruption grants fresh phase only after wait");
        reset(); outgoing(); tick(); advance(8000); listener.reload(); listener.recover(player); advance(10000); require(player.getHealth() == 11, "reload grants no fresh budget");
        reset(); outgoing(); tick(); advance(8000); listener.onQuit(new PlayerQuitEvent(player, net.kyori.adventure.text.Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        listener.recover(player); advance(10000); require(player.getHealth() == 11, "session reset grants no new phase");
        reset(); outgoing(); tick(); advance(8000); listener.close(); HandlerList.unregisterAll(listener); listener = createListener();
        Bukkit.getPluginManager().registerEvents(listener, this); listener.recover(player); advance(10000); require(player.getHealth() == 11, "listener replacement grants no fresh budget");
        reset(); outgoing(); listener.reload(); listener.recover(player); tick(); advance(10000); require(healEvents == 0, "pending receipts invalidated by reload");
        reset(); outgoing(); tick(); handle.invulnerableTime = 0; player.setNoDamageTicks(0); player.damage(100, mob); tick(); advance(10000);
        require(player.isDead() && healEvents == 0, "native death ends phase without resurrection");
    }
}
