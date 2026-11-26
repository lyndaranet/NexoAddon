package zone.vao.nexoAddon.items.mechanics;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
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

/** Opt-in native Paper damage/area/effect/resistance paths; synthetic players, no Nexo bootstrap. */
public final class PaperRetaliationPulseProbe extends JavaPlugin implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("retaliationprobe", "id");
    private final List<Runnable> watchers = new ArrayList<>();
    private final Map<String, RetaliationPulseMechanic> configs = new HashMap<>();
    private final Map<String, EffectResistanceMechanic> resistances = new HashMap<>();
    private RetaliationPulseListener listener;
    private ServerPlayer handle;
    private Player player, shooter;
    private Zombie mob;
    private final List<Zombie> extras = new ArrayList<>();
    private World world;
    private long now;
    private int assertions, attempts;
    private boolean cancel, zero, rejectPotion, recurse, permitted = true;
    private final Set<UUID> denied = new HashSet<>();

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
            Files.writeString(Path.of("PASS"), "PASS " + assertions + " native retaliation-pulse assertions; " + Bukkit.getVersion()
                + "; native melee/absorption/line-of-sight/potions/resistance; synthetic players; manual watcher ticks; injected protection decision; no Nexo bootstrap");
        } catch (Throwable error) { failed(error); }
        finally { Bukkit.shutdown(); }
    }
    private void failed(Throwable error) {
        getLogger().log(java.util.logging.Level.SEVERE, "RETALIATION PULSE PROBE FAILED", error);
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
        handle = connected("PulseVictim"); player = handle.getBukkitEntity(); shooter = connected("PulseOther").getBukkitEntity();
        player.getAttribute(Attribute.MAX_ABSORPTION).setBaseValue(40);
        world = Bukkit.getWorlds().getFirst();
        world.setDifficulty(Difficulty.NORMAL); world.setTime(18000);
        world.getChunkAt(0, 0).setForceLoaded(true);
        handle.setPos(8.5, 100, 8.5); ((org.bukkit.craftbukkit.entity.CraftPlayer) shooter).getHandle().setPos(7.5, 100, 10);
        mob = mobAt(1, 0);
        listener = newListener();
        Bukkit.getPluginManager().registerEvents(listener, this);
        Bukkit.getPluginManager().registerEvents(new EffectResistanceListener(this::id, resistances::get, id -> Set.of(), PotionApplications::nativeApply), this);
        Bukkit.getPluginManager().registerEvents(this, this);
        configure("SLOWNESS", 5, false); equip(player, "frost", EquipmentSlot.HAND);
        require(player.isOnline() && player.isValid() && shooter.isOnline() && shooter.isValid(), "native fixtures eligible");
    }
    private Zombie mobAt(double dx, double dz) {
        var m = world.spawn(new Location(world, 8.5 + dx, 100, 8.5 + dz), Zombie.class);
        m.setAI(false); m.setSilent(true); m.setGravity(false); extras.add(m); return m;
    }
    /** Real production scan; the synthetic second player is not in the world entity index, so it is added by hand. */
    private java.util.Collection<LivingEntity> neighbours(Player p, double radius) {
        var result = new ArrayList<>(RetaliationPulseListener.loadedNeighbours(p, radius));
        if (!result.contains(shooter) && p.getLocation().distanceSquared(shooter.getLocation()) <= radius * radius) result.add(shooter);
        return result;
    }
    private RetaliationPulseListener newListener() {
        return new RetaliationPulseListener(this::id, configs::get, id -> Set.of(), CraftItemStack::unwrap,
            (p, action) -> { watchers.add(action); return () -> watchers.remove(action); },
            (target, effect) -> { attempts++; return PotionApplications.apply(target, effect, EntityPotionEffectEvent.Cause.PLUGIN); },
            (p, target) -> permitted && !denied.contains(target.getUniqueId()), target -> true,
            this::neighbours, (p, t) -> p.getLocation().distanceSquared(t.getLocation()), Player::hasLineOfSight,
            () -> now, () -> 0, event -> {}, error -> { throw new IllegalStateException(error); });
    }
    private String id(ItemStack stack) { return stack.getPersistentDataContainer().get(ID, PersistentDataType.STRING); }
    private void configure(String type, int maxTargets, boolean playersOnly) {
        var y = new YamlConfiguration(); y.set("id", "frost"); y.set("slot", "any"); y.set("cooldown", "10s"); y.set("radius", 3); y.set("max_targets", maxTargets);
        y.set("effects", List.of(Map.of("type", type, "duration", 3, "amplifier", 0)));
        if (playersOnly) { y.set("targets.hostile_only", false); y.set("targets.pvp", true); y.set("targets.allow", List.of("PLAYER")); }
        configs.put("frost", RetaliationPulseMechanic.fromSection(y, name -> switch (name) {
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
    private boolean cooling() { return PersistentCooldowns.active(player, PersistentCooldowns.key("retaliation_pulse", "frost"), now); }
    private void reset() {
        listener.reload(); player.setHealth(20); player.setAbsorptionAmount(0); now += 10001;
        var all = new ArrayList<LivingEntity>(List.of(player, shooter)); all.addAll(extras);
        for (LivingEntity target : all) target.getActivePotionEffects().forEach(e -> target.removePotionEffect(e.getType()));
        attempts = 0; resistances.clear(); permitted = true; rejectPotion = recurse = cancel = zero = false; denied.clear();
        player.getInventory().clear(); shooter.getInventory().clear(); equip(player, "frost", EquipmentSlot.HAND); configure("SLOWNESS", 5, false);
    }
    private boolean slowed(LivingEntity target) { return target.hasPotionEffect(PotionEffectType.SLOWNESS); }
    private void runProbe() {
        var near = mobAt(0, 2); var mid = mobAt(-2.5, 0); var out = mobAt(3.5, 0);
        int chunks = world.getLoadedChunks().length;
        hit(mob, 2); require(attempts == 0 && player.getHealth() == 18, "wait for native health loss"); tick();
        require(attempts == 3 && cooling() && slowed(mob) && slowed(near) && slowed(mid) && !slowed(out) && !slowed(player) && !slowed(shooter),
            "wave reaches the three mobs inside three blocks and nothing else");
        require(mob.getPotionEffect(PotionEffectType.SLOWNESS).getDuration() == 60 && mob.getPotionEffect(PotionEffectType.SLOWNESS).getAmplifier() == 0, "three seconds slowness I");
        require(world.getLoadedChunks().length == chunks, "wave loads no chunks");
        hit(mob, 2); tick(); require(attempts == 3, "persistent deadline prevents second wave");
        reset(); cancel = true; hit(mob, 2); cancel = false; tick(); require(attempts == 0 && !cooling(), "late cancellation does not pulse");
        zero = true; hit(mob, 2); zero = false; tick(); require(attempts == 0 && !cooling(), "fully blocked final damage does not pulse");
        player.setAbsorptionAmount(10); hit(mob, 2); tick(); require(attempts == 0 && player.getHealth() == 20, "full native absorption does not pulse");
        player.setAbsorptionAmount(1); hit(mob, 2); tick(); require(attempts == 3 && player.getHealth() == 19, "partial absorption with actual health loss pulses");
        reset(); configure("SLOWNESS", 2, false); hit(mob, 2); tick();
        require(attempts == 2 && slowed(mob) && slowed(near) && !slowed(mid), "target limit keeps the nearest two");
        reset(); denied.add(mob.getUniqueId()); configure("SLOWNESS", 2, false); hit(mob, 2); tick();
        require(attempts == 2 && !slowed(mob) && slowed(near) && slowed(mid), "protection refusal is per target and frees the slot");
        reset(); permitted = false; hit(mob, 2); tick(); require(attempts == 0 && !cooling(), "all refused starts no cooldown");
        reset(); var wall = new ArrayList<Block>();
        for (int y = 99; y <= 102; y++) for (int z = 7; z <= 9; z++) { var b = world.getBlockAt(7, y, z); b.setType(Material.STONE); wall.add(b); }
        var hidden = mobAt(-2, 0); configure("SLOWNESS", 5, false); hit(near, 2); tick();
        require(slowed(near) && !slowed(hidden), "stone wall denies line of sight"); wall.forEach(b -> b.setType(Material.AIR)); hidden.remove(); extras.remove(hidden);
        reset(); hit(shooter, 2); tick(); require(attempts == 3 && !slowed(shooter), "attacking player is not a default target");
        reset(); configure("SLOWNESS", 5, true); hit(mob, 2); tick(); require(attempts == 1 && slowed(shooter) && !slowed(mob), "explicit pvp opt-in selects only the allowed player type");
        reset(); configure("POISON", 5, false); hit(mob, 2); tick(); require(attempts == 3 && !cooling() && !mob.hasPotionEffect(PotionEffectType.POISON), "native undead immunity starts no cooldown");
        reset(); configure("SLOWNESS", 5, true); equip(shooter, "immune", EquipmentSlot.HEAD);
        resistances.put("immune", new EffectResistanceMechanic("armor_head", Map.of(PotionEffectType.SLOWNESS,
            new EffectResistanceMechanic.Resistance(true, 0, 0)), Set.of(), MechanicLimits.NONE, List.of()));
        hit(mob, 2); tick(); require(attempts == 1 && !cooling() && !slowed(shooter), "equipment immunity denies the effect and the cooldown");
        reset(); configure("SLOWNESS", 5, true); equip(shooter, "short", EquipmentSlot.HEAD);
        resistances.put("short", new EffectResistanceMechanic("armor_head", Map.of(PotionEffectType.SLOWNESS,
            new EffectResistanceMechanic.Resistance(false, .5, 0)), Set.of(), MechanicLimits.NONE, List.of()));
        hit(mob, 2); tick(); require(attempts == 1 && cooling() && shooter.getPotionEffect(PotionEffectType.SLOWNESS).getDuration() == 30, "shortened native replacement counts as success");
        reset(); rejectPotion = true; hit(mob, 2); tick(); require(attempts == 3 && !cooling() && !slowed(mob), "cancelled native potion events report failure");
        reset(); equip(player, "frost", EquipmentSlot.OFF_HAND); hit(mob, 2); tick(); require(attempts == 3, "duplicate equipment pulses once");
        reset(); hit(mob, 2); player.getInventory().clear(); tick(); require(attempts == 0 && !cooling(), "unequip invalidates captured source");
        reset(); recurse = true; hit(mob, 2); tick(); tick(); require(attempts == 3 && watchers.isEmpty(), "damage inside our own effect callback cannot start another wave");
        reset(); hit(mob, 2); hit(mob, 2); tick(); require(attempts == 3, "two hits in one tick share the cooldown");
        reset(); hit(mob, 2); tick(); listener.reload(); require(cooling(), "reload retains native PDC cooldown");
        listener.onQuit(new PlayerQuitEvent(player, net.kyori.adventure.text.Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        require(cooling(), "quit retains native PDC cooldown");
        listener.close(); HandlerList.unregisterAll(listener); listener = newListener(); Bukkit.getPluginManager().registerEvents(listener, this);
        player.getInventory().clear(); equip(player, "frost", EquipmentSlot.HAND); hit(mob, 2); tick(); require(attempts == 3 && cooling(), "listener replacement and re-equip retain deadline");
        reset(); hit(mob, 2); listener.reload(); tick(); require(attempts == 0 && !cooling(), "reload invalidates pending native hit");
        reset(); hit(mob, 2); listener.onQuit(new PlayerQuitEvent(player, net.kyori.adventure.text.Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        tick(); require(attempts == 0 && !cooling(), "quit invalidates pending native hit");
        reset(); hit(mob, 2); listener.close(); tick(); require(attempts == 0 && !cooling(), "close invalidates pending native hit");
    }
}
