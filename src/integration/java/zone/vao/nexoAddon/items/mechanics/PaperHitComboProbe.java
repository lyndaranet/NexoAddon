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
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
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

/** Native damage, potions, resistance and PDC; explicit launch events, synthetic players and manual ticks. */
public final class PaperHitComboProbe extends JavaPlugin implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("comboprobe", "id");
    private final List<Runnable> watchers = new ArrayList<>();
    private final Map<String, HitComboMechanic> configs = new HashMap<>();
    private final Map<String, EffectResistanceMechanic> resistances = new HashMap<>();
    private HitComboListener listener;
    private Player player, other;
    private Zombie mob, second;
    private LivingEntity target;
    private long now;
    private int assertions, attempts;
    private boolean cancel, zero, rejectPotion, recurse, permitted = true;

    private void require(boolean condition, String message) {
        assertions++;
        if (!condition) throw new IllegalStateException(message + "; target health=" + target.getHealth() + "; attempts=" + attempts);
    }
    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try { setup(); Bukkit.getScheduler().runTaskLater(this, this::verify, 5L); }
            catch (Throwable error) { failed(error); Bukkit.shutdown(); }
        }, 40L);
    }
    private void verify() {
        try {
            require(mob.isValid() && second.isValid(), "native mobs in active chunk");
            runProbe(); listener.close();
            Files.writeString(Path.of("PASS"), "PASS " + assertions + " native hit-combo assertions; " + Bukkit.getVersion()
                + "; native damage/projectiles/absorption/potions/resistance/PDC; explicit launch events; synthetic players; manual ticks; injected protection; no Nexo bootstrap");
        } catch (Throwable error) { failed(error); }
        finally { Bukkit.shutdown(); }
    }
    private void failed(Throwable error) {
        getLogger().log(java.util.logging.Level.SEVERE, "HIT COMBO PROBE FAILED", error);
        try { Files.writeString(Path.of("FAILED"), error.toString()); } catch (Exception ignored) {}
    }
    @SuppressWarnings("unchecked") private Player connected(String name) throws Exception {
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
        return result.getBukkitEntity();
    }
    private void setup() throws Exception {
        player = connected("ComboHunter"); other = connected("ComboTarget");
        var world = Bukkit.getWorlds().getFirst(); world.setDifficulty(Difficulty.NORMAL); world.getChunkAt(0, 0).setForceLoaded(true);
        mob = world.spawn(new Location(world, 0, 100, 0), Zombie.class);
        second = world.spawn(new Location(world, 1, 100, 0), Zombie.class);
        for (var entity : List.of(mob, second, player, other)) {
            entity.getAttribute(Attribute.MAX_HEALTH).setBaseValue(1000); entity.setHealth(1000);
            entity.getAttribute(Attribute.MAX_ABSORPTION).setBaseValue(40);
            if (entity instanceof Mob m) { m.setAI(false); m.setSilent(true); }
        }
        target = mob; listener = newListener();
        Bukkit.getPluginManager().registerEvents(listener, this);
        Bukkit.getPluginManager().registerEvents(new EffectResistanceListener(this::id, resistances::get, id -> Set.of(), PotionApplications::nativeApply), this);
        Bukkit.getPluginManager().registerEvents(this, this);
        configure("SLOWNESS", false, false); equip("hunter", EquipmentSlot.HAND);
        require(player.isOnline() && player.isValid() && other.isOnline(), "native connected fixtures");
    }
    private HitComboListener newListener() {
        return new HitComboListener(this::id, configs::get, id -> Set.of(), CraftItemStack::unwrap,
            (p, action) -> { watchers.add(action); return () -> watchers.remove(action); }, t -> true,
            (p, t) -> permitted, (p, effect) -> { attempts++; return PotionApplications.apply(p, effect, EntityPotionEffectEvent.Cause.PLUGIN); },
            () -> now, e -> {}, error -> { throw new IllegalStateException(error); });
    }
    private String id(ItemStack stack) { return stack == null ? null : stack.getPersistentDataContainer().get(ID, PersistentDataType.STRING); }
    private void configure(String type, boolean pvp, boolean self) {
        var y = new YamlConfiguration(); y.set("id", "hunter"); y.set("slot", "any"); y.set("hits", 3); y.set("max_interval", "4s"); y.set("cooldown", "10s"); y.set("targets.pvp", pvp);
        y.set("action.target", self ? "self" : "target"); y.set("action.effects", List.of(Map.of("type", type, "duration", 3, "amplifier", 1)));
        configs.put("hunter", HitComboMechanic.fromSection(y, name -> switch (name) {
            case "SLOWNESS" -> PotionEffectType.SLOWNESS; case "POISON" -> PotionEffectType.POISON; case "SPEED" -> PotionEffectType.SPEED; default -> null;
        }));
    }
    private void equip(String id, EquipmentSlot slot) {
        var item = new ItemStack(Material.BOW); var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, id); item.setItemMeta(meta); player.getInventory().setItem(slot, item);
    }
    @EventHandler(priority = EventPriority.MONITOR) public void late(EntityDamageEvent event) {
        if (event.getEntity() != target) return;
        if (cancel) event.setCancelled(true); if (zero) event.setDamage(0);
    }
    @EventHandler(priority = EventPriority.HIGH) public void potion(EntityPotionEffectEvent event) {
        if (event.getNewEffect() == null || event.getCause() != EntityPotionEffectEvent.Cause.PLUGIN) return;
        if (rejectPotion) event.setCancelled(true);
        if (recurse) { recurse = false; hit(); }
    }
    private void hit() { target.setNoDamageTicks(0); target.damage(2, player); }
    private void counted() { hit(); tick(); }
    private void triple() { counted(); counted(); counted(); }
    private Arrow launch(EquipmentSlot slot) {
        var arrow = mob.getWorld().spawn(mob.getLocation(), Arrow.class); arrow.setShooter(player);
        var held = player.getInventory().getItem(slot);
        org.bukkit.craftbukkit.event.CraftEventFactory.callEntityShootBowEvent(
            ((org.bukkit.craftbukkit.entity.CraftPlayer) player).getHandle(), CraftItemStack.unwrap(held),
            net.minecraft.world.item.ItemStack.EMPTY, ((org.bukkit.craftbukkit.entity.CraftEntity) arrow).getHandle(),
            slot == EquipmentSlot.HAND ? net.minecraft.world.InteractionHand.MAIN_HAND : net.minecraft.world.InteractionHand.OFF_HAND, 1, true);
        return arrow;
    }
    private void arrow(Arrow arrow) {
        target.setNoDamageTicks(0);
        target.damage(2, DamageSource.builder(DamageType.ARROW).withDirectEntity(arrow).withCausingEntity(player).build()); tick();
    }
    private void tick() { new ArrayList<>(watchers).forEach(Runnable::run); }
    private boolean cooling() { return PersistentCooldowns.active(player, PersistentCooldowns.key("hit_combo", "hunter"), now); }
    private void reset() {
        listener.reload(); now += 10001; attempts = 0; resistances.clear(); permitted = true; rejectPotion = recurse = cancel = zero = false;
        for (var entity : List.of(mob, second, player, other)) {
            entity.getActivePotionEffects().forEach(e -> entity.removePotionEffect(e.getType())); entity.setHealth(1000); entity.setAbsorptionAmount(0);
        }
        player.getInventory().clear(); other.getInventory().clear(); target = mob; configure("SLOWNESS", false, false); equip("hunter", EquipmentSlot.HAND);
    }
    private void runProbe() {
        counted(); counted(); require(attempts == 0, "first two health losses only collect"); hit(); require(attempts == 0, "third hit waits for confirmation"); tick();
        require(attempts == 1 && cooling() && mob.getPotionEffect(PotionEffectType.SLOWNESS).getDuration() == 60
            && mob.getPotionEffect(PotionEffectType.SLOWNESS).getAmplifier() == 1, "third native hit: slowness II for three seconds");
        counted(); counted(); now += 10000; counted(); counted(); require(attempts == 1, "cooldown hits never collect"); counted(); require(attempts == 2, "three fresh hits after cooldown");
        reset(); counted(); counted(); target = second; counted(); target = mob; counted(); counted(); require(attempts == 0, "target switch resets"); counted(); require(attempts == 1, "switched target needs three fresh hits");
        reset(); hit(); hit(); target = second; hit(); target = mob; hit(); tick(); require(attempts == 0, "same-tick interleaving keeps hit order"); counted(); counted(); require(attempts == 1, "interleaved final target retained one hit");
        reset(); counted(); now += 4000; counted(); now += 4000; counted(); require(attempts == 1, "four-second gaps inclusive");
        reset(); counted(); counted(); now += 4001; tick(); require(watchers.isEmpty(), "timeout clears idle state"); counted(); counted(); require(attempts == 0, "expired combo reset"); counted(); require(attempts == 1, "new combo after timeout");
        reset(); cancel = true; triple(); cancel = false; require(attempts == 0 && !cooling(), "late cancelled hits ignored");
        zero = true; triple(); zero = false; require(attempts == 0, "native zero damage ignored");
        mob.setAbsorptionAmount(10); triple(); require(attempts == 0 && mob.getHealth() == 1000, "full absorption never collects");
        mob.setAbsorptionAmount(1); triple(); require(attempts == 1 && mob.getHealth() < 1000, "partial absorption permits real health losses");
        reset(); equip("hunter", EquipmentSlot.OFF_HAND); counted(); counted(); require(attempts == 0, "duplicate equipment does not double count"); counted(); require(attempts == 1, "duplicate equipment executes once");
        reset(); var arrow = launch(EquipmentSlot.HAND); arrow(arrow); arrow(arrow); arrow(arrow); require(attempts == 1 && cooling(), "launch provenance counts native projectile damage"); arrow.remove();
        reset(); equip("plain", EquipmentSlot.HAND); arrow = launch(EquipmentSlot.HAND); equip("hunter", EquipmentSlot.HAND); arrow(arrow); arrow(arrow); arrow(arrow); require(attempts == 0, "equipping combo bow cannot claim foreign projectile"); arrow.remove();
        reset(); equip("hunter", EquipmentSlot.OFF_HAND); equip("plain", EquipmentSlot.HAND); arrow = launch(EquipmentSlot.HAND); arrow(arrow); arrow(arrow); arrow(arrow); require(attempts == 0, "unrelated firing hand cannot borrow offhand combo"); arrow.remove();
        reset(); arrow = launch(EquipmentSlot.HAND); counted(); counted(); equip("plain", EquipmentSlot.HAND); tick(); equip("hunter", EquipmentSlot.HAND); arrow(arrow); require(attempts == 0, "weapon replacement ends combo and invalidates in-flight source"); arrow.remove();
        reset(); arrow = launch(EquipmentSlot.HAND); arrow(arrow); arrow(arrow); target.setNoDamageTicks(0);
        target.damage(2, DamageSource.builder(DamageType.ARROW).withDirectEntity(arrow).withCausingEntity(player).build()); arrow.remove(); tick(); require(attempts == 1, "receipt survives projectile removal after damage");
        reset(); permitted = false; triple(); require(attempts == 0 && !cooling(), "shared protection decision denies collection");
        reset(); rejectPotion = true; triple(); require(attempts == 1 && !cooling() && !mob.hasPotionEffect(PotionEffectType.SLOWNESS), "native cancelled effect has no cooldown");
        rejectPotion = false; counted(); counted(); require(attempts == 1, "failed effect reset combo"); counted(); require(attempts == 2 && cooling(), "fresh combo can succeed after refused effect");
        reset(); configure("POISON", false, false); triple(); require(attempts == 1 && !cooling() && !mob.hasPotionEffect(PotionEffectType.POISON), "native undead immunity refuses cooldown");
        reset(); target = other; triple(); require(attempts == 0, "pvp defaults disabled");
        configure("SLOWNESS", true, false); triple(); require(attempts == 1 && other.hasPotionEffect(PotionEffectType.SLOWNESS), "explicit pvp opt-in");
        reset(); target = other; configure("SLOWNESS", true, false); var item = new ItemStack(Material.DIAMOND_HELMET); var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, "immune"); item.setItemMeta(meta); other.getInventory().setHelmet(item);
        resistances.put("immune", new EffectResistanceMechanic("armor_head", Map.of(PotionEffectType.SLOWNESS,
            new EffectResistanceMechanic.Resistance(true, 0, 0)), Set.of(), MechanicLimits.NONE, List.of()));
        triple(); require(attempts == 1 && !cooling() && !other.hasPotionEffect(PotionEffectType.SLOWNESS), "existing resistance immunity denies combo action");
        reset(); configure("SPEED", false, true); triple(); require(attempts == 1 && cooling() && player.hasPotionEffect(PotionEffectType.SPEED), "existing positive self action");
        reset(); recurse = true; triple(); tick(); require(attempts == 1 && !TriggerEvents.reacting(), "synchronous potion callback damage cannot recurse");
        now += 10000; counted(); counted(); require(attempts == 1, "recursive damage did not seed a combo");
        reset(); counted(); counted(); listener.reload(); counted(); counted(); require(attempts == 0, "reload clears partial combo"); counted(); require(cooling(), "fresh combo succeeds after reload");
        listener.reload(); listener.onQuit(new PlayerQuitEvent(player, net.kyori.adventure.text.Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED)); require(cooling(), "reload and quit preserve native cooldown PDC");
        listener.close(); HandlerList.unregisterAll(listener); listener = newListener(); Bukkit.getPluginManager().registerEvents(listener, this); triple(); require(attempts == 1 && cooling(), "listener replacement preserves cooldown");
        reset(); counted(); counted(); hit(); listener.reload(); tick(); require(attempts == 0 && !cooling(), "reload invalidates pending third hit");
        reset(); arrow = launch(EquipmentSlot.HAND); now += 60001; tick(); require(watchers.isEmpty(), "projectile provenance expires promptly"); arrow.remove();
        reset(); counted(); counted(); mob.setHealth(1); hit(); tick(); require(mob.isDead() && attempts == 0 && !cooling(), "target death ends combo without applying action");
    }
}
