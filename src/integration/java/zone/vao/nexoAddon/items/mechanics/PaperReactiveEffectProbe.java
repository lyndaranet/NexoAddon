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
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;

/** Opt-in native Paper damage/effect/resistance paths; synthetic players, no Nexo bootstrap. */
public final class PaperReactiveEffectProbe extends JavaPlugin implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("reactiveprobe", "id");
    private final List<Runnable> watchers = new ArrayList<>();
    private final Map<String, ReactiveEffectMechanic> configs = new HashMap<>();
    private final Map<String, EffectResistanceMechanic> resistances = new HashMap<>();
    private ReactiveEffectListener listener;
    private ServerPlayer handle;
    private Player player, shooter;
    private Zombie mob;
    private long now;
    private int assertions, attempts;
    private boolean cancel, zero, rejectPotion, recurse, permitted = true;

    private void require(boolean condition, String message) {
        assertions++;
        if (!condition) throw new IllegalStateException(message + "; health=" + player.getHealth() + "; attempts=" + attempts);
    }
    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                setup();
                // Moonrise activates newly loaded entity chunks on a later server tick.
                Bukkit.getScheduler().runTaskLater(this, this::verify, 5L);
            } catch (Throwable error) { failed(error); Bukkit.shutdown(); }
        }, 40L);
    }
    private void verify() {
        try {
            require(mob.isValid(), "spawned native mob belongs to an active chunk");
            runProbe(); listener.close();
            Files.writeString(Path.of("PASS"), "PASS " + assertions + " native reactive-effect assertions; " + Bukkit.getVersion()
                + "; native melee/projectile/absorption/potions/resistance; synthetic players; manual watcher ticks; injected protection decision; no Nexo bootstrap");
        } catch (Throwable error) { failed(error); }
        finally { Bukkit.shutdown(); }
    }
    private void failed(Throwable error) {
        getLogger().log(java.util.logging.Level.SEVERE, "REACTIVE EFFECT PROBE FAILED", error);
        try { Files.writeString(Path.of("FAILED"), error.toString()); } catch (Exception ignored) {}
    }
    @SuppressWarnings("unchecked") private ServerPlayer connected(String name) throws Exception {
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        var world = ((CraftWorld) Bukkit.getWorlds().getFirst()).getHandle();
        var profile = new GameProfile(UUID.randomUUID(), name);
        var result = new ServerPlayer(server, world, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND); connection.channel = new EmbeddedChannel();
        result.connection = new ServerGamePacketListenerImpl(server, connection, result, CommonListenerCookie.createInitial(profile, false));
        var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID"); byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(profile.id(), result);
        result.valid = true;
        result.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        return result;
    }
    private void setup() throws Exception {
        handle = connected("ReactiveVictim"); player = handle.getBukkitEntity(); shooter = connected("ReactiveShooter").getBukkitEntity();
        player.getAttribute(Attribute.MAX_ABSORPTION).setBaseValue(40);
        var world = Bukkit.getWorlds().getFirst();
        world.setDifficulty(Difficulty.NORMAL);
        world.getChunkAt(0, 0).setForceLoaded(true);
        mob = world.spawn(new Location(world, 0, 100, 0), Zombie.class); mob.setAI(false); mob.setSilent(true);
        listener = newListener();
        Bukkit.getPluginManager().registerEvents(listener, this);
        Bukkit.getPluginManager().registerEvents(new EffectResistanceListener(this::id, resistances::get, id -> Set.of(), PotionApplications::nativeApply), this);
        Bukkit.getPluginManager().registerEvents(this, this);
        configure("SLOWNESS", false, "any"); equip(player, "frost", EquipmentSlot.HAND);
        require(player.isOnline() && player.isValid() && shooter.isOnline() && shooter.isValid(), "native fixtures eligible");
    }
    private ReactiveEffectListener newListener() {
        return new ReactiveEffectListener(this::id, configs::get, id -> Set.of(), CraftItemStack::unwrap,
            (p, action) -> { watchers.add(action); return () -> watchers.remove(action); },
            (p, effect) -> { attempts++; return PotionApplications.apply(p, effect, EntityPotionEffectEvent.Cause.PLUGIN); },
            (p, target) -> permitted, target -> true, () -> now, () -> 0, event -> {}, error -> { throw new IllegalStateException(error); });
    }
    private String id(ItemStack stack) { return stack.getPersistentDataContainer().get(ID, PersistentDataType.STRING); }
    private void configure(String type, boolean pvp, String slot) {
        var y = new YamlConfiguration(); y.set("id", "frost"); y.set("slot", slot); y.set("cooldown", "10s"); y.set("targets.pvp", pvp);
        y.set("effect.type", type); y.set("effect.duration", 3); y.set("effect.amplifier", 0);
        configs.put("frost", ReactiveEffectMechanic.fromSection(y, name -> switch (name) {
            case "SLOWNESS" -> PotionEffectType.SLOWNESS; case "POISON" -> PotionEffectType.POISON; default -> null;
        }));
    }
    private void equip(Player target, String id, EquipmentSlot slot) {
        var item = new ItemStack(Material.AMETHYST_SHARD); var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, id); item.setItemMeta(meta); target.getInventory().setItem(slot, item);
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void late(EntityDamageEvent event) {
        if (event.getEntity() != player) return;
        if (cancel) event.setCancelled(true);
        if (zero) event.setDamage(0);
    }
    @EventHandler(priority = EventPriority.HIGH)
    public void potion(EntityPotionEffectEvent event) {
        if (event.getNewEffect() == null || event.getCause() != EntityPotionEffectEvent.Cause.PLUGIN) return;
        if (rejectPotion) event.setCancelled(true);
        if (recurse) { recurse = false; hit(mob, 1); }
    }
    private void hit(Entity source, double amount) {
        handle.invulnerableTime = 0; player.setNoDamageTicks(0);
        player.damage(amount, source);
    }
    private void arrow(Arrow arrow, Entity causing) {
        handle.invulnerableTime = 0; player.setNoDamageTicks(0);
        var source = DamageSource.builder(DamageType.ARROW).withDirectEntity(arrow);
        if (causing != null) source.withCausingEntity(causing);
        player.damage(2, source.build());
    }
    private void tick() { new ArrayList<>(watchers).forEach(Runnable::run); }
    private boolean cooling() { return PersistentCooldowns.active(player, PersistentCooldowns.key("reactive_effect", "frost"), now); }
    private void reset() {
        listener.reload(); player.setHealth(20); player.setAbsorptionAmount(0); now += 10001;
        for (LivingEntity target : List.of(player, shooter, mob)) target.getActivePotionEffects().forEach(e -> target.removePotionEffect(e.getType()));
        attempts = 0; resistances.clear(); permitted = true; rejectPotion = recurse = cancel = zero = false;
        player.getInventory().clear(); shooter.getInventory().clear(); equip(player, "frost", EquipmentSlot.HAND); configure("SLOWNESS", false, "any");
    }
    private void runProbe() {
        hit(mob, 2); require(attempts == 0 && player.getHealth() == 18, "wait for native health loss"); tick();
        require(attempts == 1 && cooling() && mob.getPotionEffect(PotionEffectType.SLOWNESS).getDuration() == 60
            && mob.getPotionEffect(PotionEffectType.SLOWNESS).getAmplifier() == 0, "melee attacker receives three seconds slowness I");
        hit(mob, 2); tick(); require(attempts == 1, "persistent deadline prevents second hit");
        reset(); cancel = true; hit(mob, 2); cancel = false; tick(); require(attempts == 0 && !cooling(), "late cancellation does not trigger");
        zero = true; hit(mob, 2); zero = false; tick(); require(attempts == 0 && !cooling(), "fully blocked final damage does not trigger");
        player.setAbsorptionAmount(10); hit(mob, 2); tick(); require(attempts == 0 && player.getHealth() == 20, "full native absorption does not trigger");
        player.setAbsorptionAmount(1); hit(mob, 2); tick(); require(attempts == 1 && player.getHealth() == 19, "partial absorption with actual health loss triggers");
        reset(); var arrow = mob.getWorld().spawn(mob.getLocation(), Arrow.class); arrow.setShooter(mob);
        arrow(arrow, mob); arrow.remove(); tick(); require(attempts == 1 && mob.hasPotionEffect(PotionEffectType.SLOWNESS), "projectile targets living shooter after arrow removal");
        reset(); arrow = mob.getWorld().spawn(mob.getLocation(), Arrow.class);
        arrow(arrow, null); tick(); require(attempts == 0 && !cooling(), "unknown projectile shooter ignored"); arrow.remove();
        reset(); hit(player, 2); tick(); require(attempts == 0, "self damage ignored");
        handle.invulnerableTime = 0; player.setNoDamageTicks(0); player.damage(2); tick(); require(attempts == 0, "environment damage ignored");
        reset(); hit(shooter, 2); tick(); require(attempts == 0, "pvp disabled by default");
        reset(); configure("SLOWNESS", true, "any"); hit(shooter, 2); tick(); require(attempts == 1 && shooter.hasPotionEffect(PotionEffectType.SLOWNESS), "explicit pvp targets player");
        reset(); permitted = false; hit(mob, 2); tick(); require(attempts == 0 && !cooling(), "protection decision prevents directed effect");
        reset(); rejectPotion = true; hit(mob, 2); tick(); require(attempts == 1 && !cooling() && !mob.hasPotionEffect(PotionEffectType.SLOWNESS), "cancelled native potion truthfully reports failure");
        reset(); configure("POISON", false, "any"); hit(mob, 2); tick(); require(attempts == 1 && !cooling() && !mob.hasPotionEffect(PotionEffectType.POISON), "native undead immunity prevents cooldown");
        reset(); configure("SLOWNESS", true, "any"); equip(shooter, "immune", EquipmentSlot.HEAD);
        resistances.put("immune", new EffectResistanceMechanic("armor_head", Map.of(PotionEffectType.SLOWNESS,
            new EffectResistanceMechanic.Resistance(true, 0, 0)), Set.of(), MechanicLimits.NONE, List.of()));
        hit(shooter, 2); tick(); require(attempts == 1 && !cooling() && !shooter.hasPotionEffect(PotionEffectType.SLOWNESS), "equipment immunity denies targeted native effect");
        reset(); configure("SLOWNESS", true, "any"); equip(shooter, "short", EquipmentSlot.HEAD);
        resistances.put("short", new EffectResistanceMechanic("armor_head", Map.of(PotionEffectType.SLOWNESS,
            new EffectResistanceMechanic.Resistance(false, .5, 0)), Set.of(), MechanicLimits.NONE, List.of()));
        hit(shooter, 2); tick(); require(attempts == 1 && cooling() && shooter.getPotionEffect(PotionEffectType.SLOWNESS).getDuration() == 30, "shortened native replacement starts cooldown on success");
        reset(); equip(player, "frost", EquipmentSlot.OFF_HAND); hit(mob, 2); tick(); require(attempts == 1, "duplicate equipment executes once");
        reset(); hit(mob, 2); player.getInventory().clear(); tick(); require(attempts == 0 && !cooling(), "unequip invalidates captured source");
        reset(); recurse = true; hit(mob, 2); tick(); tick(); require(attempts == 1 && watchers.isEmpty(), "synchronous damage callback cannot recursively trigger");
        reset(); hit(mob, 2); tick(); listener.reload(); require(cooling(), "reload retains native PDC cooldown");
        listener.onQuit(new PlayerQuitEvent(player, net.kyori.adventure.text.Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        require(cooling(), "quit retains native PDC cooldown");
        listener.close(); HandlerList.unregisterAll(listener); listener = newListener(); Bukkit.getPluginManager().registerEvents(listener, this);
        player.getInventory().clear(); equip(player, "frost", EquipmentSlot.HAND); hit(mob, 2); tick(); require(attempts == 1 && cooling(), "listener replacement and re-equip retain deadline");
        reset(); hit(mob, 2); listener.reload(); tick(); require(attempts == 0 && !cooling(), "reload invalidates pending native hit");
        reset(); hit(mob, 2); listener.close(); tick(); require(attempts == 0 && !cooling(), "close invalidates pending native hit");
    }
}
