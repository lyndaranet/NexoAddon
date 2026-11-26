package zone.vao.nexoAddon.items.mechanics;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Files;
import java.nio.file.Path;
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
import org.bukkit.World;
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
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/** Native Paper damage and healing, including actual absorption, lethal hits and nested dispatch. */
public final class PaperLifeStealProbe extends JavaPlugin implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("lifestealprobe", "id");
    private LifeStealListener listener;
    private LifeSteal config;
    private Player player, victim;
    private ServerPlayer handle, victimHandle;
    private Villager mob;
    private World world;
    private long now = 1000;
    private int assertions, healEvents;
    private boolean permitted = true, cancelDamage, zeroDamage, cancelHeal, recurse, nested;
    private Double changedHeal, changedMax;

    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try { setup(); Bukkit.getScheduler().runTaskLater(this, this::verify, 5L); }
            catch (Throwable error) { fail(error); Bukkit.shutdown(); }
        }, 40L);
    }
    private void require(boolean condition, String message) { assertions++; if (!condition) throw new IllegalStateException(message + "; player=" + player.getHealth() + "; heals=" + healEvents); }
    private void health(double expected, String message) { require(Math.abs(player.getHealth() - expected) < .00002, message); }
    private void verify() {
        try {
            runProbe(); listener.close();
            Files.writeString(Path.of("PASS"), "PASS " + assertions + " native lifesteal assertions; " + Bukkit.getVersion()
                + "; native damage/absorption/lethal/nested/ordinary heal events; synthetic connected players/bow event; injected protection; manual clock/flush; no Nexo bootstrap");
        } catch (Throwable error) { fail(error); }
        finally { Bukkit.shutdown(); }
    }
    private void fail(Throwable error) {
        getLogger().log(java.util.logging.Level.SEVERE, "LIFESTEAL PROBE FAILED", error);
        try { Files.writeString(Path.of("FAILED"), error.toString()); } catch (Exception ignored) {}
    }
    @SuppressWarnings("unchecked") private ServerPlayer connected(String name) throws Exception {
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        var level = ((CraftWorld) world).getHandle();
        var profile = new GameProfile(UUID.randomUUID(), name);
        var result = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND); connection.channel = new EmbeddedChannel();
        result.connection = new ServerGamePacketListenerImpl(server, connection, result, CommonListenerCookie.createInitial(profile, false));
        var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID"); byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(profile.id(), result); result.valid = true;
        result.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        result.setPos(4, 100, 4); return result;
    }
    private void setup() throws Exception {
        world = Bukkit.getWorlds().getFirst(); world.setDifficulty(Difficulty.NORMAL); world.setPVP(true); world.getChunkAt(0, 0).setForceLoaded(true);
        handle = connected("LifeStealOwner"); player = handle.getBukkitEntity();
        victimHandle = connected("LifeStealVictim"); victim = victimHandle.getBukkitEntity();
        victim.getAttribute(Attribute.MAX_ABSORPTION).setBaseValue(40);
        mob = world.spawn(new Location(world, 4, 100, 6), Villager.class); mob.setAI(false); mob.setGravity(false);
        config = LifeSteal.fromSection(yaml("percentage: 10")); listener = newListener();
        Bukkit.getPluginManager().registerEvents(listener, this); Bukkit.getPluginManager().registerEvents(this, this);
        equip(EquipmentSlot.HAND, Material.DIAMOND_SWORD); player.setHealth(10);
        require(player.isOnline() && victim.isOnline(), "synthetic native players connected");
    }
    private LifeStealListener newListener() {
        return new LifeStealListener(i -> i == null ? null : i.getPersistentDataContainer().get(ID, PersistentDataType.STRING),
            id -> "vampire".equals(id) ? config : null, id -> Set.of(), CraftItemStack::unwrap, (p, t) -> permitted,
            RecoveryHealing::apply, () -> now, () -> 0, e -> {}, error -> { throw new IllegalStateException(error); });
    }
    private YamlConfiguration yaml(String text) {
        var y = new YamlConfiguration(); try { y.loadFromString(text); } catch (Exception error) { throw new IllegalArgumentException(error); } return y;
    }
    private void configure(String text) { config = LifeSteal.fromSection(yaml(text)); }
    private void equip(EquipmentSlot slot, Material material) {
        var item = new ItemStack(material); var meta = item.getItemMeta(); meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, "vampire"); item.setItemMeta(meta);
        player.getInventory().setItem(slot, item);
    }
    private void hit(LivingEntity target, double amount) {
        if (target == victim) victimHandle.invulnerableTime = 0;
        target.setNoDamageTicks(0); target.damage(amount, player);
    }
    private void arrow(Arrow arrow, double amount) {
        mob.setNoDamageTicks(0); mob.damage(amount, DamageSource.builder(DamageType.ARROW).withDirectEntity(arrow).withCausingEntity(player).build());
    }
    private Arrow launch(boolean capture) {
        var arrow = world.spawn(mob.getLocation(), Arrow.class); arrow.setShooter(player);
        if (capture) Bukkit.getPluginManager().callEvent(new EntityShootBowEvent(player, player.getInventory().getItemInMainHand(), new ItemStack(Material.ARROW), arrow, EquipmentSlot.HAND, 1, true));
        return arrow;
    }
    @EventHandler(priority = EventPriority.HIGH)
    public void nest(EntityDamageByEntityEvent event) {
        if (nested && event.getEntity() == mob) { nested = false; hit(mob, 2); }
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void late(EntityDamageEvent event) {
        if (event.getEntity() != mob && event.getEntity() != victim) return;
        if (cancelDamage) event.setCancelled(true);
        if (zeroDamage) event.setDamage(0);
    }
    @EventHandler(priority = EventPriority.HIGH)
    public void healing(EntityRegainHealthEvent event) {
        if (event.getEntity() != player || event.getRegainReason() != EntityRegainHealthEvent.RegainReason.CUSTOM) return;
        healEvents++;
        if (cancelHeal) event.setCancelled(true);
        if (changedHeal != null) event.setAmount(changedHeal);
        if (changedMax != null) player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(changedMax);
        if (recurse) { recurse = false; hit(mob, 2); listener.flush(); }
    }
    private void reset() {
        listener.reload(); now += 10000; player.getPersistentDataContainer().remove(LifeStealListener.COOLDOWN);
        player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(20); player.setHealth(10); player.getInventory().clear(); equip(EquipmentSlot.HAND, Material.DIAMOND_SWORD);
        if (!mob.isValid() || mob.isDead()) { mob.remove(); mob = world.spawn(new Location(world, 4, 100, 6), Villager.class); mob.setAI(false); mob.setGravity(false); }
        mob.setHealth(20); mob.setNoDamageTicks(0); victim.setHealth(20); victim.setAbsorptionAmount(0); victimHandle.invulnerableTime = 0;
        configure("percentage: 10"); permitted = true; cancelDamage = zeroDamage = cancelHeal = recurse = nested = false;
        changedHeal = changedMax = null; healEvents = 0;
    }
    private boolean cooling() { return PersistentCooldowns.active(player, LifeStealListener.COOLDOWN, now); }
    private void runProbe() {
        require(mob.isValid(), "native mob active");
        hit(mob, 4); health(10, "healing waits for confirmed native health loss"); listener.flush(); health(10.4, "old minimal configuration heals ten percent");
        require(healEvents == 1 && !cooling(), "old default has ordinary event and no cooldown");
        reset(); configure("percentage: 10\nmin_heal: 5"); zeroDamage = true; hit(mob, 4); zeroDamage = false; listener.flush(); health(10, "zero native loss never grants minimum");
        require(healEvents == 0, "zero damage does not even emit a heal event");
        cancelDamage = true; hit(mob, 4); cancelDamage = false; listener.flush(); health(10, "late cancellation ignored");
        reset(); victim.setAbsorptionAmount(10); hit(victim, 4); listener.flush(); health(10, "full native absorption grants no healing");
        require(victim.getHealth() == 20 && victim.getAbsorptionAmount() < 10 && healEvents == 0, "actual absorption was consumed");
        victim.setAbsorptionAmount(1); hit(victim, 4); listener.flush(); health(10.3, "partial absorption heals only three actual health points");
        require(victim.getHealth() == 17, "native partial absorption health boundary");
        reset(); mob.setHealth(1); hit(mob, 100); listener.flush(); health(10.1, "lethal overkill grants only one point times ten percent");
        require(mob.isDead() && healEvents == 1, "lethal receipt survives native death callback");
        reset(); configure("percentage: 10\nmin_heal: 5"); mob.setHealth(.25); hit(mob, 100); listener.flush(); health(10.25, "minimum is capped by quarter-point actual loss");
        reset(); hit(mob, 4); hit(mob, 6); listener.flush(); health(11, "same-tick hits are credited separately exactly once");
        require(healEvents == 2, "two native hits produce two events without duplicate health credit"); listener.flush(); health(11, "flushing again grants nothing");
        reset(); nested = true; hit(mob, 4); double lost = 20 - mob.getHealth(); listener.flush();
        require(lost == 6, "nested native hits actually lost six health points"); health(10.6, "nested events do not double count or misattribute their loss");
        reset(); hit(mob, 4); mob.setNoDamageTicks(0); mob.damage(3); listener.flush(); health(10.4, "later foreign damage cannot be stolen by prior lifesteal hit");
        reset(); configure("percentage: 10\nmax_heal: 2\ncooldown: 2s"); player.setHealth(20); hit(mob, 2); listener.flush();
        require(healEvents == 0 && !cooling(), "full owner health grants no event or cooldown");
        player.setHealth(10); cancelHeal = true; hit(mob, 2); listener.flush(); health(10, "cancelled native healing grants nothing"); require(!cooling(), "cancelled heal spends no cooldown");
        cancelHeal = false; changedHeal = 0.0; hit(mob, 2); listener.flush(); require(!cooling(), "modified zero healing spends no cooldown");
        changedHeal = .5; hit(mob, 2); listener.flush(); health(10.5, "heal event amount changes are honored"); require(cooling(), "successful modified healing starts cooldown");
        listener.reload(); equip(EquipmentSlot.HAND, Material.DIAMOND_SWORD); hit(mob, 2); listener.flush(); health(10.5, "equipment replacement and reload preserve cooldown");
        listener.onQuit(new PlayerQuitEvent(player, net.kyori.adventure.text.Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        listener.close(); HandlerList.unregisterAll(listener); listener = newListener(); Bukkit.getPluginManager().registerEvents(listener, this);
        require(cooling(), "native player PDC survives quit and listener replacement");
        now += 1999; changedHeal = null; hit(mob, 2); now++; listener.flush(); health(10.5, "hit during cooldown cannot queue healing until expiry");
        hit(mob, 2); listener.flush(); health(10.7, "cooldown expires exactly at deadline");
        reset(); configure("percentage: 10\nmax_heal: 2"); changedHeal = 10.0; hit(mob, 2); listener.flush(); health(12, "event increase remains capped at configured two points");
        reset(); changedHeal = 10.0; changedMax = 10.25; hit(mob, 2); listener.flush(); health(10.25, "current maximum changed inside event is honored");
        reset(); player.setHealth(19.95); hit(mob, 2); listener.flush(); health(20, "native maximum clamp");
        reset(); configure("percentage: 10\nchance: 0\ncooldown: 2"); hit(mob, 2); listener.flush(); require(healEvents == 0 && !cooling(), "optional chance zero is effective");
        reset(); permitted = false; hit(mob, 2); listener.flush(); health(10, "protection decision refuses life steal");
        permitted = true; hit(mob, 2); permitted = false; listener.flush(); health(10, "protection rechecked before healing");
        reset(); configure("percentage: 10\ntargets:\n  pvp: false"); hit(victim, 2); listener.flush(); health(10, "explicit PvP exclusion applies");
        reset(); hit(victim, 2); listener.flush(); health(10.2, "legacy default continues to allow permitted PvP");
        reset(); configure("percentage: 10\nslot: any"); equip(EquipmentSlot.OFF_HAND, Material.DIAMOND_SWORD); hit(mob, 2); listener.flush(); health(10.2, "multiple equipped sources do not stack"); require(healEvents == 1, "one native hit produces one heal");
        reset(); var arrow = launch(true); arrow(arrow, 2); arrow.remove(); listener.flush(); health(10, "legacy default ignores projectiles");
        reset(); configure("percentage: 10\nprojectiles: true\nmelee: false"); equip(EquipmentSlot.HAND, Material.BOW);
        arrow = launch(false); arrow(arrow, 2); arrow.remove(); listener.flush(); health(10, "projectile without launch binding ignored");
        arrow = launch(true); arrow(arrow, 2); arrow.remove(); listener.flush(); health(10.2, "optional bound projectile heals after native projectile removal");
        hit(mob, 2); listener.flush(); health(10.2, "explicit melee false excludes direct hits");
        arrow = launch(true); equip(EquipmentSlot.HAND, Material.BOW); arrow(arrow, 2); arrow.remove(); listener.flush(); health(10.2, "replacement of launch weapon prevents projectile credit");
        arrow = launch(true); arrow.getPersistentDataContainer().set(ProjectileReflectListener.REFLECTOR, PersistentDataType.STRING, player.getUniqueId().toString());
        arrow(arrow, 2); arrow.remove(); listener.flush(); health(10.2, "reflected projectile provenance excludes life steal");
        reset(); recurse = true; hit(mob, 2); listener.flush(); listener.flush(); health(10.2, "heal callback extra damage does not create a life-steal chain"); require(healEvents == 1, "reentrant chain emits one heal only");
        reset(); TriggerEvents.reaction(() -> { hit(mob, 2); return true; }); listener.flush(); health(10, "own secondary damage provenance ignored");
        reset(); hit(mob, 2); equip(EquipmentSlot.HAND, Material.STICK); listener.flush(); health(10.2, "earned melee hit survives later equipment change without rebinding");
        reset(); configure("percentage: 150"); hit(mob, 2); listener.flush(); health(13, "historical percent above one hundred remains supported");
    }
}
