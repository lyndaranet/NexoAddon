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
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Real Paper scalar/attribute/potion/damage paths; synthetic connected ServerPlayer, injected clock. */
public final class PaperAbsorptionShieldProbe extends JavaPlugin implements Listener {
    private final Map<UUID, Runnable> watchers = new HashMap<>();
    private AbsorptionShieldManager shields;
    private ServerPlayer handle;
    private Player player;
    private long now;
    private boolean cancel, bAllowed = true;
    private int assertions;

    private void require(boolean condition, String message) {
        assertions++;
        if (!condition) throw new IllegalStateException(message + "; absorption=" + player.getAbsorptionAmount());
    }

    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                setup(); runProbe(); shields.close();
                Files.writeString(Path.of("PASS"), "PASS " + assertions + " native Paper absorption assertions; " + Bukkit.getVersion()
                    + "; real damage/potions/attributes; synthetic ServerPlayer; injected clock; no Nexo bootstrap");
            } catch (Throwable error) {
                getLogger().log(java.util.logging.Level.SEVERE, "SHIELD PROBE FAILED", error);
                try { Files.writeString(Path.of("FAILED"), error.toString()); } catch (Exception ignored) {}
            } finally { Bukkit.shutdown(); }
        }, 40L);
    }

    @SuppressWarnings("unchecked") private void setup() throws Exception {
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        var world = ((CraftWorld) Bukkit.getWorlds().getFirst()).getHandle();
        var profile = new GameProfile(UUID.randomUUID(), "ShieldProbe");
        handle = new ServerPlayer(server, world, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND); connection.channel = new EmbeddedChannel();
        handle.connection = new ServerGamePacketListenerImpl(server, connection, handle, CommonListenerCookie.createInitial(profile, false));
        var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID"); byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(profile.id(), handle);
        handle.valid = true;
        player = handle.getBukkitEntity();
        handle.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        shields = new AbsorptionShieldManager(new ShieldAbsorptionAccess(), () -> now, (p, task) -> {
            watchers.put(p.getUniqueId(), task); return () -> watchers.remove(p.getUniqueId());
        });
        Bukkit.getPluginManager().registerEvents(shields, this); Bukkit.getPluginManager().registerEvents(this, this);
        require(player.isOnline() && player.isValid(), "synthetic fixture is eligible");
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void cancel(EntityDamageEvent event) { if (cancel && event.getEntity() == player) event.setCancelled(true); }
    private void tick() { new ArrayList<>(watchers.values()).forEach(Runnable::run); }
    private boolean grant(String id, double points) { return shields.activate(player, id, new AbsorptionShieldMechanic.Shield(points, 10), () -> !id.equals("b") || bAllowed); }
    private void hit(double amount) {
        handle.invulnerableTime = 0; player.setNoDamageTicks(0); player.setHealth(20);
        player.damage(amount, DamageSource.builder(DamageType.GENERIC).build()); tick();
    }
    private void expire() { now += 10000; tick(); }

    private void runProbe() throws Exception {
        require(player.getAttribute(Attribute.MAX_ABSORPTION).getValue() == 0, "normal player starts with zero absorption capacity");
        player.setAbsorptionAmount(8); require(player.getAbsorptionAmount() == 0, "Paper clamps direct grants without capacity");
        require(grant("partial", 8), "grant four hearts via measured API increase"); hit(3);
        require(player.getHealth() == 20 && player.getAbsorptionAmount() == 5 && shields.remaining(player, "partial") == 5, "real damage spends three own points");
        require(!grant("partial", 8), "running partial source cannot refill"); expire();
        require(player.getAbsorptionAmount() == 0 && player.getAttribute(Attribute.MAX_ABSORPTION).getModifier(ShieldAbsorptionAccess.CAPACITY) == null, "expiry removes five remaining points and own capacity");

        require(grant("full", 8), "full-consumption grant"); hit(12);
        require(player.getAbsorptionAmount() == 0 && player.getHealth() == 16, "eight absorbed and four real health damage");
        require(!grant("full", 8), "depleted source remains locked"); expire();

        require(PotionApplications.apply(player, new PotionEffect(PotionEffectType.ABSORPTION, 2000, 0), org.bukkit.event.entity.EntityPotionEffectEvent.Cause.PLUGIN), "real foreign absorption potion accepted");
        require(player.getAbsorptionAmount() == 4, "foreign potion grants two hearts");
        require(grant("foreign_before", 8), "own shield coexists with existing foreign absorption"); hit(3); expire();
        require(player.getAbsorptionAmount() == 4 && player.hasPotionEffect(PotionEffectType.ABSORPTION), "partial expiry preserves existing foreign absorption and effect");
        player.removePotionEffect(PotionEffectType.ABSORPTION);

        require(grant("foreign_after", 8), "shield before foreign potion");
        PotionApplications.apply(player, new PotionEffect(PotionEffectType.ABSORPTION, 2000, 0), org.bukkit.event.entity.EntityPotionEffectEvent.Cause.PLUGIN);
        require(player.getAbsorptionAmount() == 4 && shields.remaining(player, "foreign_after") == 0, "foreign potion supersedes ours before native max merge");
        expire(); require(player.getAbsorptionAmount() == 4, "later own expiry never removes the foreign potion hearts"); player.removePotionEffect(PotionEffectType.ABSORPTION);

        require(grant("a", 8) && !grant("weak", 4) && grant("b", 12), "multiple sources use max rather than sum"); hit(4);
        require(shields.remaining(player, "a") == 4 && shields.remaining(player, "b") == 8 && player.getAbsorptionAmount() == 8, "real damage depletes both source budgets");
        bAllowed = false; tick(); require(player.getAbsorptionAmount() == 4, "removing strongest source reveals depleted fallback only");
        bAllowed = true; require(!grant("b", 12), "source switch cannot refill the stronger shield"); expire();

        grant("cancelled", 8); cancel = true; hit(4); cancel = false;
        require(player.getAbsorptionAmount() == 8 && shields.remaining(player, "cancelled") == 8, "cancelled real damage consumes no shield"); expire();

        grant("raw_gain", 8); player.getAttribute(Attribute.MAX_ABSORPTION).setBaseValue(20); player.setAbsorptionAmount(12); tick(); expire();
        require(player.getAbsorptionAmount() == 4, "foreign direct increase survives own expiry");
        player.setAbsorptionAmount(0); player.getAttribute(Attribute.MAX_ABSORPTION).setBaseValue(0);

        grant("raw_replace", 8); player.setAbsorptionAmount(2); tick(); expire();
        require(player.getAbsorptionAmount() == 2, "opaque foreign replacement is never removed later");
        player.setAbsorptionAmount(0); tick();

        var opaque = net.minecraft.world.entity.player.Player.class.getDeclaredMethod("internalSetAbsorptionAmount", float.class); opaque.setAccessible(true); opaque.invoke(handle, 20f);
        require(player.getAbsorptionAmount() == 20 && player.getAttribute(Attribute.MAX_ABSORPTION).getValue() == 0, "opaque NMS fixture exceeds native capacity");
        require(!grant("opaque_over_limit", 8) && player.getAbsorptionAmount() == 20, "rejected grant leaves inconsistent foreign value untouched");
        player.setAbsorptionAmount(0);

        grant("reload", 8); hit(2); shields.reload(); require(player.getAbsorptionAmount() == 0 && !grant("reload", 8), "reload removes remaining shield without deleting its source lock");
        chargeProbe();
    }

    private void chargeProbe() {
        var id = new NamespacedKey("shieldprobe", "id");
        var item = new ItemStack(Material.DIAMOND_PICKAXE); var meta = item.getItemMeta(); meta.getPersistentDataContainer().set(id, PersistentDataType.STRING, "steinpanzer"); item.setItemMeta(meta);
        player.getInventory().setItemInMainHand(item);
        var yaml = new YamlConfiguration(); yaml.set("id", "steinpanzer"); yaml.set("threshold", 30); yaml.set("cooldown", 20);
        yaml.set("triggers", List.of(Map.of("event", "block_break", "blocks", List.of("STONE"))));
        yaml.set("action.type", "absorption_shield"); yaml.set("action.points", 8); yaml.set("action.duration", 10);
        var config = ChargedAbilityMechanic.fromSection(yaml, block -> false, name -> null);
        List<Runnable> queued = new ArrayList<>();
        var charged = new ChargedAbilityListener(stack -> stack.getPersistentDataContainer().get(id, PersistentDataType.STRING),
            name -> name.equals("steinpanzer") ? config : null, name -> Set.of(), block -> null,
            (p, task) -> { queued.add(task); return () -> queued.remove(task); }, (p, effect) -> false, () -> now, getLogger()::warning, event -> {});
        charged.attachShields(shields, CraftItemStack::unwrap);
        var block = player.getWorld().getBlockAt(0, 100, 0);
        for (int i = 0; i < 30; i++) {
            block.setType(Material.STONE); charged.onBreak(new BlockBreakEvent(block, player)); block.setType(Material.AIR);
            var batch = new ArrayList<>(queued); queued.clear(); batch.forEach(Runnable::run);
            if (i == 28) require(charged.charges(player, "steinpanzer") == 29 && player.getAbsorptionAmount() == 0, "29 stone receipts do not grant a shield");
        }
        require(player.getAbsorptionAmount() == 8 && charged.charges(player, "steinpanzer") == 0, "30th valid stone receipt grants four native protection hearts and consumes charges");
        require(PersistentCooldowns.active(player, PersistentCooldowns.key("charged_ability", "steinpanzer"), now), "successful shield starts existing persistent ability cooldown");
        player.getInventory().clear(); tick(); require(player.getAbsorptionAmount() == 0, "removing original real equipment ends the shield"); charged.close();
    }
}
