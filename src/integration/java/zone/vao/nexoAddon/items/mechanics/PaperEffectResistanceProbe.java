package zone.vao.nexoAddon.items.mechanics;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Files;
import java.nio.file.Path;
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
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent.Cause;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import zone.vao.nexoAddon.items.conditions.EquipmentSetCondition;

import static org.bukkit.inventory.EquipmentSlot.CHEST;
import static org.bukkit.inventory.EquipmentSlot.HAND;
import static org.bukkit.inventory.EquipmentSlot.HEAD;
import static org.bukkit.inventory.EquipmentSlot.OFF_HAND;
import static zone.vao.nexoAddon.items.mechanics.PassiveEffectMechanic.PassiveConditions;
import static zone.vao.nexoAddon.items.mechanics.PassiveEffectMechanic.PassiveEffectMechanicListener;
import static zone.vao.nexoAddon.items.mechanics.PassiveEffectMechanic.PassivePotionEffect;

/** Real Paper addEffect/update/hidden chains; no Nexo bootstrap or client needed. */
public final class PaperEffectResistanceProbe extends JavaPlugin implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("resistanceprobe", "id");
    private final Map<String, EffectResistanceMechanic> configs = new HashMap<>();
    private final Map<String, PassiveEffectMechanic> passiveConfigs = new HashMap<>();
    private final Map<String, Set<String>> memberships = new HashMap<>();
    private PassiveEffectMechanicListener passive;
    private Player player;
    private ServerPlayer handle;
    private Cause acceptedCause;
    private boolean cancel;
    private boolean vetoShortened;
    private int assertions;

    private void require(boolean condition, String message) {
        assertions++;
        if (!condition) throw new IllegalStateException(message);
    }

    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                setup(); runProbe();
                Files.writeString(Path.of("PASS"), "PASS " + assertions + " native Paper effect assertions; real hidden chains and passive tracker; synthetic player; no Nexo bootstrap");
            } catch (Throwable error) {
                getLogger().log(java.util.logging.Level.SEVERE, "RESISTANCE PROBE FAILED", error);
                try { Files.writeString(Path.of("FAILED"), error.toString()); } catch (Exception ignored) {}
            } finally { Bukkit.shutdown(); }
        }, 40L);
    }

    @SuppressWarnings("unchecked") private void setup() throws Exception {
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        var world = ((CraftWorld) Bukkit.getWorlds().getFirst()).getHandle();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "ResistanceProbe");
        handle = new ServerPlayer(server, world, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND); connection.channel = new EmbeddedChannel();
        handle.connection = new ServerGamePacketListenerImpl(server, connection, handle, CommonListenerCookie.createInitial(profile, false));
        var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID"); byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(profile.id(), handle);
        player = handle.getBukkitEntity();
        handle.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        var resistance = new EffectResistanceListener(this::id, configs::get, memberships::get, PotionApplications::nativeApply);
        passive = new PassiveEffectMechanicListener(this::id, passiveConfigs::get, memberships::get, (p, task) -> {}, () -> 0);
        Bukkit.getPluginManager().registerEvents(resistance, this);
        Bukkit.getPluginManager().registerEvents(passive, this);
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    private String id(ItemStack item) { return item.getPersistentDataContainer().get(ID, PersistentDataType.STRING); }

    @EventHandler(priority = EventPriority.HIGH)
    public void veto(EntityPotionEffectEvent event) {
        if (event.getEntity() == player && event.getNewEffect() != null
            && (cancel || (vetoShortened && event.getNewEffect().getDuration() == 70))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void accepted(EntityPotionEffectEvent event) {
        if (event.getEntity() == player && event.getNewEffect() != null) acceptedCause = event.getCause();
    }

    private void equip(String id, EquipmentSlot slot) {
        var item = new ItemStack(Material.AMETHYST_SHARD); var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, id); item.setItemMeta(meta);
        player.getInventory().setItem(slot, item);
    }

    private EffectResistanceMechanic resistance(String slot, PotionEffectType type, boolean immune, double factor, int min) {
        return new EffectResistanceMechanic(slot, Map.of(type, new EffectResistanceMechanic.Resistance(immune, factor, min)),
            Set.of(), MechanicLimits.NONE, List.of());
    }

    private void apply(PotionEffectType type, int duration, int amplifier) {
        PotionApplications.nativeApply(player, new PotionEffect(type, duration, amplifier, true, false, false), Cause.ATTACK);
    }

    private PotionEffect effect(PotionEffectType type) { return player.getPotionEffect(type); }
    private List<PotionEffect> chain(PotionEffectType type) {
        return effect(type) == null ? List.of() : PassivePotionAccess.snapshot(player, effect(type));
    }

    private void clear() {
        passive.deactivateFor(player); player.getInventory().clear(); configs.clear(); passiveConfigs.clear(); memberships.clear();
        player.getActivePotionEffects().forEach(effect -> player.removePotionEffect(effect.getType()));
    }

    private void runProbe() throws Exception {
        var wither = PotionEffectType.WITHER; var poison = PotionEffectType.POISON; var speed = PotionEffectType.SPEED;
        configs.put("ash", resistance("offhand", wither, false, .7, 0)); equip("ash", OFF_HAND);
        for (int i = 0; i < 10; i++) {
            apply(wither, 100, 2);
            require(effect(wither).getDuration() == 70 && effect(wither).getAmplifier() == 2, "each new wither application shortened once, strength unchanged");
        }
        require(acceptedCause == Cause.ATTACK, "replacement retains original cause");
        require(effect(wither).isAmbient() && !effect(wither).hasParticles() && !effect(wither).hasIcon(), "flags preserved"); clear();

        configs.put("decimal", resistance("offhand", wither, false, .7, 0)); equip("decimal", OFF_HAND);
        apply(wither, 90, 0); require(effect(wither).getDuration() == 63, "decimal factors do not lose an extra tick to binary rounding"); clear();

        configs.put("min", resistance("offhand", wither, false, .7, 20)); equip("min", OFF_HAND);
        apply(wither, 21, 0); require(effect(wither).getDuration() == 20, "minimum ticks applied");
        player.removePotionEffect(wither); apply(wither, 10, 0); require(effect(wither).getDuration() == 10, "minimum does not lengthen input"); clear();

        apply(poison, 500, 0); apply(poison, 100, 2); var before = chain(poison);
        require(before.size() == 2, "preexisting native hidden chain fixture");
        configs.put("antidote", resistance("armor_head", poison, true, 0, 0)); equip("antidote", HEAD);
        require(chain(poison).equals(before), "equipping does not modify running or hidden effects");
        apply(poison, 400, 4); require(chain(poison).equals(before), "immune blocks stronger new effect without removing any old source");
        apply(poison, 900, 0); require(chain(poison).equals(before), "immune also blocks new hidden weaker effect");
        apply(poison, -1, 4); require(chain(poison).equals(before), "immune blocks infinite new effect without deleting old chain");
        player.getInventory().setHelmet(null); apply(poison, 400, 4);
        require(effect(poison).getAmplifier() == 4, "unequipping affects only future applications"); clear();

        apply(speed, 100, 4);
        configs.put("background", resistance("offhand", speed, false, .5, 0)); equip("background", OFF_HAND);
        apply(speed, 500, 0);
        require(effect(speed).getDuration() == 100 && effect(speed).getAmplifier() == 4, "weaker new effect leaves visible stronger source unchanged");
        require(chain(speed).get(1).getDuration() == 250, "weaker application shortened before entering hidden chain");
        apply(speed, 60, 5); require(effect(speed).getDuration() == 30 && effect(speed).getAmplifier() == 5, "stronger replacement shortened with unchanged strength");
        var tickEffects = net.minecraft.world.entity.LivingEntity.class.getDeclaredMethod("tickEffects"); tickEffects.setAccessible(true);
        for (int i = 0; i < 31; i++) tickEffects.invoke(handle);
        require(effect(speed).getAmplifier() == 4 && effect(speed).getDuration() > 60, "promotion of already running hidden effect is not shortened again"); clear();

        configs.put("infinite", resistance("offhand", speed, false, 0, 50)); equip("infinite", OFF_HAND);
        apply(speed, -1, 0); require(effect(speed).getDuration() == -1, "factor zero still leaves an infinite application infinite"); clear();

        configs.put("first", resistance("mainhand", speed, false, .5, 80)); equip("first", HAND);
        configs.put("second", resistance("offhand", speed, false, .7, 0)); equip("second", OFF_HAND);
        apply(speed, 100, 0); require(effect(speed).getDuration() == 70, "strongest resulting duration wins instead of multiplying factors");
        configs.put("immune", resistance("armor_head", speed, true, 0, 0)); equip("immune", HEAD);
        before = chain(speed); apply(speed, 500, 5); require(chain(speed).equals(before), "immunity wins over all finite reductions"); clear();

        configs.put("filter", resistance("offhand", speed, false, .7, 0)); equip("filter", OFF_HAND);
        cancel = true; apply(speed, 100, 0); cancel = false;
        require(effect(speed) == null, "already cancelled application respected");
        vetoShortened = true; apply(speed, 100, 0); vetoShortened = false;
        require(effect(speed) == null, "other listener may veto the shortened replacement");
        require(PotionApplications.apply(player, new PotionEffect(speed, 100, 0), Cause.PLUGIN), "shared application helper reports accepted replacement to resource callers");
        require(effect(speed).getDuration() == 70, "other plugin cause is not globally exempt");
        var r = configs.get("filter"); configs.put("filter", new EffectResistanceMechanic(r.slot(), r.effects(), Set.of(Cause.PLUGIN), r.limits(), r.sets()));
        require(PotionApplications.apply(player, new PotionEffect(speed, 100, 1), Cause.PLUGIN), "explicit cause exemption accepted");
        require(effect(speed).getDuration() == 100, "reliably reported cause exemption applied"); clear();

        r = resistance("armor_head", wither, false, .7, 0);
        configs.put("setfilter", new EffectResistanceMechanic(r.slot(), r.effects(), Set.of(), r.limits(),
            List.of(new EquipmentSetCondition("ash", 2, Set.of(HEAD, CHEST), Set.of("setfilter")))));
        memberships.put("setfilter", Set.of("ash")); memberships.put("support", Set.of("ash")); equip("setfilter", HEAD);
        apply(wither, 100, 0); require(effect(wither).getDuration() == 100, "incomplete set does not resist");
        equip("support", CHEST); apply(wither, 100, 1); require(effect(wither).getDuration() == 70, "complete set resists future application");
        player.getInventory().setChestplate(null); apply(wither, 100, 2); require(effect(wither).getDuration() == 100, "set loss affects only future applications");
        equip("support", CHEST); var filter = player.getInventory().getHelmet(); player.getInventory().setHelmet(null); player.getInventory().setItemInOffHand(filter);
        apply(wither, 100, 3); require(effect(wither).getDuration() == 100, "wrong physical slot disables resistance"); clear();

        apply(speed, 900, 0);
        configs.put("filter", resistance("armor_head", speed, false, .5, 0)); equip("filter", HEAD);
        passiveConfigs.put("own", new PassiveEffectMechanic("mainhand", 40, List.of(new PassivePotionEffect(speed, 3)), List.of(),
            new PassiveConditions(false, false, 100, Set.of(), "any"), null, null, null)); equip("own", HAND); passive.refresh(player);
        require(effect(speed).getAmplifier() == 3 && effect(speed).getDuration() == 60, "passive source update is not resisted");
        apply(speed, 500, 1); player.getInventory().setItemInMainHand(null); passive.refresh(player);
        require(effect(speed).getAmplifier() == 1 && effect(speed).getDuration() == 250, "passive restore preserves already shortened foreign lifetime");
        configs.put("filter", resistance("armor_head", speed, true, 0, 0)); equip("own", HAND); passive.refresh(player);
        require(effect(speed).getAmplifier() == 3, "managed passive source also bypasses immunity");
        apply(speed, 500, 5); require(effect(speed).getAmplifier() == 3, "blocked foreign replacement does not steal passive ownership");
        player.getInventory().setItemInMainHand(null); passive.refresh(player);
        require(effect(speed).getAmplifier() == 1 && effect(speed).getDuration() == 250, "original foreign backup survives immune interception"); clear();
    }
}
