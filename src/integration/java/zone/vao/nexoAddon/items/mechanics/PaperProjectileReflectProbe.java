package zone.vao.nexoAddon.items.mechanics;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Files;
import java.nio.file.Path;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.entity.CraftAbstractArrow;
import org.bukkit.craftbukkit.entity.CraftLivingEntity;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.SpectralArrow;
import org.bukkit.entity.SplashPotion;
import org.bukkit.entity.Trident;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

/** Native blocking state, collision, damage, spectral effect and pickup; deterministic clock/observer. */
public final class PaperProjectileReflectProbe extends JavaPlugin implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("reflectprobe", "id");
    private ProjectileReflectListener listener;
    private ProjectileReflectMechanic config;
    private ServerPlayer handle;
    private Player player;
    private Zombie shooter;
    private World world;
    private Location origin;
    private boolean permitted = true;
    private long now = 1000;
    private int assertions, damageEvents;
    private Entity responsible;

    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try { setup(); Bukkit.getScheduler().runTaskLater(this, this::verify, 5L); }
            catch (Throwable error) { fail(error); Bukkit.shutdown(); }
        }, 40L);
    }
    private void require(boolean condition, String message) {
        assertions++; if (!condition) throw new IllegalStateException(message);
    }
    private void verify() {
        try {
            runProbe(); listener.close();
            Files.writeString(Path.of("PASS"), "PASS " + assertions + " native projectile-reflect assertions; " + Bukkit.getVersion()
                + "; native block state/collision/damage/spectral/pickup; synthetic connected player, synthetic bow event; injected protection; manual observer/clock; no Nexo bootstrap");
        } catch (Throwable error) { fail(error); }
        finally { Bukkit.shutdown(); }
    }
    private void fail(Throwable error) {
        getLogger().log(java.util.logging.Level.SEVERE, "PROJECTILE REFLECT PROBE FAILED", error);
        try { Files.writeString(Path.of("FAILED"), error.toString()); } catch (Exception ignored) {}
    }
    @SuppressWarnings("unchecked") private ServerPlayer connected() throws Exception {
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        var level = ((CraftWorld) world).getHandle();
        var profile = new GameProfile(UUID.randomUUID(), "MirrorDefender");
        var result = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND); connection.channel = new EmbeddedChannel();
        result.connection = new ServerGamePacketListenerImpl(server, connection, result, CommonListenerCookie.createInitial(profile, false));
        var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID"); byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(profile.id(), result); result.valid = true;
        result.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        return result;
    }
    private void setup() throws Exception {
        world = Bukkit.getWorlds().getFirst(); world.setDifficulty(Difficulty.NORMAL); world.getChunkAt(0, 0).setForceLoaded(true);
        origin = new Location(world, 4, 100, 4, 0, 0);
        handle = connected(); player = handle.getBukkitEntity(); handle.setPos(4, 100, 4); handle.setYRot(0); handle.setXRot(0);
        shooter = world.spawn(origin.clone().add(0, 0, 5), Zombie.class); shooter.setAI(false); shooter.setGravity(false);
        config = ProjectileReflectMechanic.fromSection(new YamlConfiguration());
        listener = new ProjectileReflectListener(this::id, key -> key.equals("mirror") ? config : null, key -> Set.of(),
            CraftItemStack::unwrap, (owner, target) -> permitted, uuid -> uuid.equals(player.getUniqueId()) ? player : null,
            ProjectileReflectListener::vanillaArrow, () -> now);
        Bukkit.getPluginManager().registerEvents(listener, this); Bukkit.getPluginManager().registerEvents(this, this);
        equip(); require(player.isOnline() && player.isValid(), "synthetic native player connected");
    }
    private String id(ItemStack item) { return item == null ? null : item.getPersistentDataContainer().get(ID, PersistentDataType.STRING); }
    private void equip() {
        var shield = new ItemStack(Material.SHIELD); var meta = shield.getItemMeta();
        meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, "mirror"); shield.setItemMeta(meta);
        player.getInventory().setItemInOffHand(shield);
    }
    private void start() {
        handle.stopUsingItem(); listener.tick(player);
        handle.startUsingItem(InteractionHand.OFF_HAND); handle.useItemRemaining -= 6;
        require(player.isBlocking(), "native shield really blocking after raise delay"); listener.tick(player);
    }
    private void reset() {
        listener.close(); HandlerList.unregisterAll(listener);
        listener = new ProjectileReflectListener(this::id, key -> "mirror".equals(key) ? config : null, key -> Set.of(),
            CraftItemStack::unwrap, (owner, target) -> permitted, uuid -> uuid.equals(player.getUniqueId()) ? player : null,
            ProjectileReflectListener::vanillaArrow, () -> now);
        Bukkit.getPluginManager().registerEvents(listener, this);
        player.getPersistentDataContainer().remove(ProjectileReflectListener.COOLDOWN);
        now += 10000; permitted = true; player.setHealth(20); handle.invulnerableTime = 0;
        handle.stopUsingItem(); player.getInventory().clear(); equip();
        shooter.setHealth(20); shooter.setFireTicks(0); shooter.setNoDamageTicks(0); shooter.removePotionEffect(org.bukkit.potion.PotionEffectType.GLOWING);
        damageEvents = 0; responsible = null;
    }
    private <T extends AbstractArrow> T arrow(Class<T> type, boolean trusted) {
        T arrow = world.spawn(player.getEyeLocation().add(0, 0, 2), type);
        arrow.setShooter(shooter); arrow.setVelocity(new Vector(0, 0, -2)); arrow.setDamage(3.25);
        if (trusted) Bukkit.getPluginManager().callEvent(new EntityShootBowEvent(shooter, new ItemStack(Material.BOW),
            new ItemStack(type == SpectralArrow.class ? Material.SPECTRAL_ARROW : Material.ARROW), arrow, EquipmentSlot.HAND, 1, true));
        return arrow;
    }
    private void contact(AbstractArrow arrow, LivingEntity target) {
        ((CraftAbstractArrow) arrow).getHandle().preHitTargetOrDeflectSelf(new EntityHitResult(((CraftLivingEntity) target).getHandle()));
    }
    private List<AbstractArrow> returned() {
        return world.getEntitiesByClass(AbstractArrow.class).stream()
            .filter(a -> a.isValid() && a.getPersistentDataContainer().has(ProjectileReflectListener.REFLECTOR)).toList();
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void damage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof AbstractArrow arrow && ProjectileReflectListener.marked(arrow)) {
            damageEvents++; responsible = event.getDamageSource().getCausingEntity();
            require(TriggerEvents.secondary(event), "native returned hit is secondary for combo/charge/reaction filters");
        }
    }
    private boolean cooling() { return PersistentCooldowns.active(player, ProjectileReflectListener.COOLDOWN, now); }
    private void runProbe() throws Exception {
        require(shooter.isValid(), "native mob in active chunk");
        handle.startUsingItem(InteractionHand.OFF_HAND); listener.tick(player);
        require(!player.isBlocking(), "right click/use before native delay does not block");
        start(); var original = arrow(Arrow.class, true); original.setCritical(true); original.setFireTicks(90); original.setPierceLevel(1);
        var crossbow = new ItemStack(Material.CROSSBOW);
        crossbow.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.PUNCH, 2);
        crossbow.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.POWER, 4);
        original.setWeapon(crossbow);
        require(ProjectileReflectListener.vanillaArrow(original), "native ordinary arrow classifier");
        contact(original, player);
        require(player.getHealth() == 20 && !original.isValid(), "parry cancels original native damage and retires original");
        require(returned().size() == 1 && cooling(), "exactly one returned arrow and success cooldown");
        AbstractArrow back = returned().getFirst();
        require(back.getShooter() == player && back.getDamage() == 3.25 && back.isCritical() && back.getPierceLevel() == 1, "native owner/base damage/critical/piercing preserved");
        require(back.getFireTicks() == 90 && back.getPickupStatus() == AbstractArrow.PickupStatus.DISALLOWED, "flame retained and pickup disabled");
        require(back.isShotFromCrossbow() && back.getWeapon().getEnchantmentLevel(org.bukkit.enchantments.Enchantment.PUNCH) == 2
            && back.getWeapon().getEnchantments().size() == 1, "modern crossbow and Punch retained with sanitized weapon");
        require(back.getVelocity().equals(new Vector(0, 0, 2)), "controlled reverse trajectory without homing");
        require(back.getPersistentDataContainer().get(ProjectileReflectListener.ORIGINAL, PersistentDataType.STRING).equals(shooter.getUniqueId().toString()), "original shooter recorded separately");
        var nativeBack = ((CraftAbstractArrow) back).getHandle(); var before = back.getLocation(); nativeBack.tick();
        require(back.getLocation().getZ() > before.getZ(), "native returned arrow actually advances outward");
        contact(back, shooter);
        require(shooter.getHealth() < 20 && responsible == player && damageEvents == 1, "native damage source attributes hit to reflector");
        var inGround = net.minecraft.world.entity.projectile.arrow.AbstractArrow.class.getDeclaredMethod("setInGround", boolean.class); inGround.setAccessible(true);
        inGround.invoke(nativeBack, true); nativeBack.shakeTime = 0; nativeBack.playerTouch(handle);
        require(!player.getInventory().contains(Material.ARROW), "returned native arrow cannot be picked up as ammunition");
        player.setGameMode(GameMode.CREATIVE); nativeBack.playerTouch(handle);
        require(!player.getInventory().contains(Material.ARROW), "creative mode cannot duplicate reflected ammunition either");
        player.setGameMode(GameMode.SURVIVAL);
        listener.cleanup(); require(returned().isEmpty(), "grounded returned state and entity promptly removed");

        reset(); start(); now += 500; original = arrow(Arrow.class, true); contact(original, player);
        require(returned().isEmpty() && !cooling(), "exact window deadline excludes reflection"); original.remove();
        now += 2000; listener.tick(player); original = arrow(Arrow.class, true); contact(original, player);
        require(returned().isEmpty(), "continuous native blocking does not reopen"); original.remove();
        start(); now += 499; original = arrow(Arrow.class, true); contact(original, player);
        require(returned().size() == 1, "last millisecond inside window accepted");
        start(); original = arrow(Arrow.class, true); contact(original, player);
        require(returned().size() == 1, "re-raising cannot bypass cooldown"); original.remove();

        reset(); start(); original = arrow(Arrow.class, true); original.setVelocity(new Vector(0, 0, 2)); contact(original, player);
        require(returned().isEmpty() && !cooling(), "outbound arrow rejected"); original.remove();
        original = arrow(Arrow.class, true); original.teleport(player.getEyeLocation().add(2, 0, 0)); contact(original, player);
        require(returned().isEmpty(), "side collision outside facing cone rejected"); original.remove();
        original = arrow(Arrow.class, false); contact(original, player);
        require(returned().isEmpty(), "unknown plugin-spawned arrow lacks trusted bow provenance"); original.remove();
        original = arrow(Arrow.class, true); original.getPersistentDataContainer().set(ID, PersistentDataType.STRING, "custom"); contact(original, player);
        require(returned().isEmpty(), "custom-marked arrow explicitly refused"); original.remove();
        original = arrow(Arrow.class, true); original.setBasePotionType(org.bukkit.potion.PotionType.POISON);
        require(!ProjectileReflectListener.vanillaArrow(original), "tipped arrow excluded from normal-arrow v1"); original.remove();
        for (Class<? extends Projectile> type : List.of(Trident.class, Fireball.class, SplashPotion.class)) {
            Projectile excluded = world.spawn(player.getEyeLocation().add(0, 0, 2), type);
            var event = new ProjectileHitEvent(excluded, player); Bukkit.getPluginManager().callEvent(event);
            require(!event.isCancelled(), "excluded native projectile ignored: " + type.getSimpleName()); excluded.remove();
        }

        reset(); start(); permitted = false; original = arrow(Arrow.class, true); contact(original, player);
        require(returned().isEmpty() && !cooling(), "parry protection refusal leaves cooldown untouched"); original.remove();
        permitted = true; original = arrow(Arrow.class, true); contact(original, player); back = returned().getFirst();
        permitted = false; contact(back, shooter);
        require(shooter.getHealth() == 20 && damageEvents == 0 && !back.isValid(), "later denied collision cancels damage and arrow effects");

        reset(); start(); var spectral = arrow(SpectralArrow.class, true); spectral.setGlowingTicks(135); contact(spectral, player);
        require(returned().getFirst() instanceof SpectralArrow s && s.getGlowingTicks() == 135, "spectral subtype and glow duration retained");
        back = returned().getFirst(); contact(back, shooter);
        require(shooter.hasPotionEffect(org.bukkit.potion.PotionEffectType.GLOWING) && responsible == player, "native spectral effect and attribution on returned impact");

        reset(); start(); listener.reload(); original = arrow(Arrow.class, true); contact(original, player);
        require(returned().isEmpty(), "reload closes held shield window"); original.remove();
        start(); var y = new YamlConfiguration(); y.set("slot", "any"); config = ProjectileReflectMechanic.fromSection(y);
        // A definition replacement invalidates the old binding; start once with the new definition.
        equip(); player.getInventory().setItemInMainHand(player.getInventory().getItemInOffHand().clone()); start();
        original = arrow(Arrow.class, true); contact(original, player); contact(original, player);
        require(returned().size() == 1 && cooling(), "multiple equipment and repeated native contact yield one reflection");
        now += 5000; start(); back = returned().getFirst(); contact(back, player);
        require(returned().isEmpty(), "reflected arrow cannot be reflected a second time");
        listener.reload(); require(cooling() == false, "successful cooldown expires exactly at native PDC deadline");
        start(); original = arrow(Arrow.class, true); contact(original, player); require(cooling(), "new reflection after deadline");
        listener.reload(); require(cooling(), "reload retains successful cooldown");
        now += 30000; listener.cleanup(); require(returned().isEmpty(), "flight timeout removes entity and transient tracking");
    }
}
