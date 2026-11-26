package zone.vao.nexoAddon.items.mechanics;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/** Real crop loot, inventory overflow, damage and Bukkit event dispatch; no production server/Nexo boot. */
public final class PaperAreaHarvestProbe extends JavaPlugin implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("harvestprobe", "tool");
    private World world;
    private Player player;
    private AreaHarvestMechanic mechanic;
    private AreaHarvestListener listener;
    private final List<HarvestContext> completions = new ArrayList<>();
    private final Set<Integer> protectedX = new HashSet<>(), cancelledX = new HashSet<>();
    private int assertions, attempts, worldItems, reserved, observedLoot;
    private boolean suppressDrops, recurse, reserve, damaged;
    private Telekinesis telekinesis;

    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                setup(); runProbe();
                Files.writeString(Path.of("PASS"), "PASS " + assertions + " native area-harvest assertions; " + Bukkit.getVersion()
                    + "; real crop loot/Fortune/damage/inventory; synthetic player; injected protection/ownership; no Nexo bootstrap");
            } catch (Throwable error) {
                getLogger().log(java.util.logging.Level.SEVERE, "AREA HARVEST PROBE FAILED", error);
                try { Files.writeString(Path.of("FAILED"), error.toString()); } catch (Exception ignored) {}
            } finally { Bukkit.shutdown(); }
        }, 40L);
    }
    private void require(boolean value, String label) { assertions++; if (!value) throw new IllegalStateException(label); }
    @SuppressWarnings("unchecked") private void setup() throws Exception {
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        world = Bukkit.getWorlds().getFirst(); world.getChunkAt(0, 0).setForceLoaded(true);
        var profile = new GameProfile(UUID.randomUUID(), "HarvestProbe");
        var handle = new ServerPlayer(server, ((CraftWorld) world).getHandle(), profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND); connection.channel = new EmbeddedChannel();
        handle.connection = new ServerGamePacketListenerImpl(server, connection, handle, CommonListenerCookie.createInitial(profile, false));
        var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID"); byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(profile.id(), handle);
        handle.valid = true; player = handle.getBukkitEntity();
        handle.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        listener = new AreaHarvestListener(new AreaHarvestListener.Access() {
            public String itemId(ItemStack stack) { return stack.getPersistentDataContainer().get(ID, PersistentDataType.STRING); }
            public AreaHarvestMechanic mechanic(String id) { return mechanic; }
            public Set<String> memberships(String id) { return Set.of(); }
            public Object identity(ItemStack stack) { return CraftItemStack.unwrap(stack); }
            public boolean owns(World w, int x, int z) { return w.isChunkLoaded(x >> 4, z >> 4) && x >= 0; }
            public boolean vanilla(Block block) { return true; }
            public boolean mayBreak(Player p, Block block) { return !protectedX.contains(block.getX()); }
            public Telekinesis telekinesis(ItemStack tool) { return telekinesis; }
            public void event(Event event) { Bukkit.getPluginManager().callEvent(event); }
            public long now() { return 1000L; }
        });
        Bukkit.getPluginManager().registerEvents(listener, this);
        Bukkit.getPluginManager().registerEvents(this, this);
    }
    private void configure(int radius, int max, int uses, boolean consume) {
        var yaml = new YamlConfiguration(); yaml.set("radius", radius); yaml.set("max_blocks", max); yaml.set("consume_durability", consume);
        if (uses > 0) { yaml.set("uses.max", uses); yaml.set("uses.on_empty", "keep"); yaml.set("uses.lore", ""); }
        mechanic = AreaHarvestMechanic.fromSection(yaml);
    }
    private void equip(Material material) {
        player.getInventory().clear(); var stack = new ItemStack(material); var meta = stack.getItemMeta();
        meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, "sickle"); stack.setItemMeta(meta);
        player.getInventory().setItemInMainHand(stack);
    }
    private Block crop(int x, int z, Material material, boolean mature) {
        Block block = world.getBlockAt(x, 100, z); world.getBlockAt(x, 99, z).setType(Material.FARMLAND, false);
        block.setType(material, false); Ageable age = (Ageable) block.getBlockData(); age.setAge(mature ? age.getMaximumAge() : 0); block.setBlockData(age, false); return block;
    }
    private Block plane() {
        for (int x = 0; x <= 2; x++) for (int z = 0; z <= 2; z++) crop(x, z, Material.WHEAT, true);
        return world.getBlockAt(1, 100, 1);
    }
    private void click(Block block) {
        var event = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, player.getInventory().getItemInMainHand(), block, BlockFace.UP, EquipmentSlot.HAND);
        Bukkit.getPluginManager().callEvent(event);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void cancel(BlockBreakEvent event) {
        if (!(event instanceof HarvestContext.BreakAttempt)) return;
        attempts++; if (cancelledX.contains(event.getBlock().getX())) event.setCancelled(true);
        if (suppressDrops) event.setDropItems(false);
    }
    @EventHandler public void completed(AreaHarvestEvent event) {
        HarvestContext c = event.context(); completions.add(c);
        observedLoot += c.drops().stream().mapToInt(ItemStack::getAmount).sum();
        require(c.original().getType() != Material.AIR, "original crop snapshot retained");
        if (reserve) {
            int before = c.drops().stream().filter(s -> s.getType() == Material.CARROT).mapToInt(ItemStack::getAmount).sum();
            var seed = c.reserve(Material.CARROT, 1); require(seed.isPresent(), "seed available from same loot roll"); reserved++;
            require(c.drops().stream().filter(s -> s.getType() == Material.CARROT).mapToInt(ItemStack::getAmount).sum() == before - 1, "reserved seed deducted");
            require(c.reserve(Material.CARROT, 9999).isEmpty(), "reservation atomic when insufficient");
            c.release(seed.orElseThrow()); require(c.drops().stream().filter(s -> s.getType() == Material.CARROT).mapToInt(ItemStack::getAmount).sum() == before, "failed replant restores seed");
            try { c.release(seed.orElseThrow()); throw new IllegalStateException("reservation released twice"); }
            catch (IllegalArgumentException expected) { require(true, "duplicate reservation release rejected"); }
            c.reserve(Material.CARROT, 1); // leave exactly one reserved
        }
        if (recurse) click(world.getBlockAt(1, 100, 1));
    }
    @EventHandler public void spawned(ItemSpawnEvent event) { worldItems += event.getEntity().getItemStack().getAmount(); }
    @EventHandler public void damage(org.bukkit.event.player.PlayerItemDamageEvent event) { if (event.getPlayer() == player) damaged = true; }

    private void reset() { completions.clear(); protectedX.clear(); cancelledX.clear(); attempts = worldItems = reserved = observedLoot = 0;
        suppressDrops = recurse = reserve = damaged = false; telekinesis = null;
        player.getPersistentDataContainer().remove(PersistentCooldowns.key("area_harvest", "sickle")); }
    private void runProbe() {
        require(player.isOnline() && player.isValid(), "native synthetic player valid");
        configure(1, 9, 0, true); equip(Material.IRON_HOE); reset();
        Block origin = plane(); crop(0, 0, Material.BEETROOTS, false); protectedX.add(2); cancelledX.add(0);
        click(origin); require(completions.size() == 3, "mixed protection/cancel/immaturity: exactly three successes");
        require(attempts == 5, "unripe/protected crops never dispatch attempts");
        require(((Damageable) player.getInventory().getItemInMainHand().getItemMeta()).getDamage() == 3, "durability only three successes");
        require(world.getBlockAt(2, 100, 1).getType() == Material.WHEAT, "protected crop unchanged");
        require(world.getBlockAt(0, 100, 1).getType() == Material.WHEAT, "cancelled crop unchanged");
        require(world.getBlockAt(0, 100, 0).getType() == Material.BEETROOTS, "unripe crop unchanged");

        configure(0, 1, 0, true);
        for (Material material : AreaHarvestMechanic.DEFAULT_CROPS) {
            reset(); equip(Material.IRON_HOE); Block block = crop(1, 1, material, false); click(block);
            require(completions.isEmpty() && !damaged, "unripe " + material + " costs nothing");
            crop(1, 1, material, true); click(block); require(completions.size() == 1, "mature " + material + " harvested");
        }

        reset(); equip(Material.IRON_HOE); configure(1, 2, 0, true); origin = plane(); recurse = true; click(origin);
        require(completions.size() == 2 && attempts == 2, "success cap and recursive area suppression");
        reset(); equip(Material.IRON_HOE); configure(1, 9, 0, true); origin = plane();
        var item = player.getInventory().getItemInMainHand(); var meta = (Damageable) item.getItemMeta(); meta.setDamage(Material.IRON_HOE.getMaxDurability() - 1); item.setItemMeta(meta);
        click(origin); require(completions.size() == 1, "stop at real native tool break");
        require(player.getInventory().getItemInMainHand().isEmpty(), "broken tool never resurrected");

        reset(); equip(Material.IRON_HOE); configure(1, 9, 2, true); origin = plane(); click(origin);
        require(completions.size() == 2 && mechanic.limits().getUses(player.getInventory().getItemInMainHand()) == 0, "one use per success and stop at last use");
        int previous = attempts; click(world.getBlockAt(0, 100, 0)); require(attempts == previous, "empty keep item does not attempt another harvest");

        reset(); equip(Material.IRON_HOE); configure(1, 9, 2, true); origin = plane();
        cancelledX.addAll(Set.of(0, 1, 2)); click(origin);
        require(completions.isEmpty() && mechanic.limits().getUses(player.getInventory().getItemInMainHand()) == 2,
            "cancelled area consumes no uses");
        require(!damaged, "cancelled area consumes no native durability");

        reset(); equip(Material.DIAMOND_HOE); configure(0, 1, 0, false);
        var timed = new YamlConfiguration(); timed.set("radius", 0); timed.set("cooldown", 3); mechanic = AreaHarvestMechanic.fromSection(timed);
        cancelledX.add(1); click(crop(1, 1, Material.CARROTS, true));
        require(!PersistentCooldowns.active(player, PersistentCooldowns.key("area_harvest", "sickle"), 1000), "cancelled harvest consumes no cooldown");
        cancelledX.clear(); click(world.getBlockAt(1, 100, 1));
        require(PersistentCooldowns.active(player, PersistentCooldowns.key("area_harvest", "sickle"), 1000), "successful harvest starts persistent cooldown");
        configure(0, 1, 0, false);

        reset(); equip(Material.DIAMOND_HOE); configure(0, 1, 0, false); telekinesis = new Telekinesis(true, List.of(), List.of(), null);
        for (int i = 1; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Material.COBBLESTONE, 64));
        reserve = true; Block carrots = crop(1, 1, Material.CARROTS, true); click(carrots);
        require(completions.size() == 1 && reserved == 1, "shared context supports seed reservation");
        require(worldItems == observedLoot - 1, "full inventory preserves exact unreserved loot as overflow");
        try { completions.getFirst().reserve(Material.CARROT, 1); throw new IllegalStateException("reservation remained open"); }
        catch (IllegalStateException expected) { require(expected.getMessage().contains("already delivered"), "context sealed after delivery"); }
        try { completions.getFirst().seal(); throw new IllegalStateException("double delivery allowed"); }
        catch (IllegalStateException expected) { require(expected.getMessage().contains("twice"), "double delivery rejected"); }

        reset(); equip(Material.DIAMOND_HOE); telekinesis = new Telekinesis(true, List.of(), List.of(), null);
        click(crop(1, 1, Material.CARROTS, true)); require(worldItems == 0, "free inventory collects telekinesis loot");
        require(player.getInventory().contains(Material.CARROT), "telekinesis credits native inventory");
        reset(); equip(Material.DIAMOND_HOE); suppressDrops = true; click(crop(1, 1, Material.WHEAT, true));
        require(completions.size() == 1 && observedLoot == 0 && worldItems == 0, "setDropItems false no extra loot");

        reset(); equip(Material.DIAMOND_HOE); player.getInventory().getItemInMainHand().addUnsafeEnchantment(Enchantment.FORTUNE, 3);
        int largest = 0;
        for (int i = 0; i < 64; i++) {
            click(crop(1, 1, Material.WHEAT, true)); var c = completions.getLast();
            require(c.tool().getEnchantmentLevel(Enchantment.FORTUNE) == 3, "original Fortune III tool passed into loot context");
            largest = Math.max(largest, c.drops().stream().filter(s -> s.getType() == Material.WHEAT_SEEDS).mapToInt(ItemStack::getAmount).sum());
        }
        require(largest > 4, "native Fortune increases wheat seed loot beyond unenchanted maximum");
        require(completions.size() == 64 && attempts == 64, "exactly one event/completion per harvest");
        reset(); equip(Material.DIAMOND_HOE); player.getInventory().getItemInMainHand().addUnsafeEnchantment(Enchantment.SILK_TOUCH, 1);
        click(crop(1, 1, Material.WHEAT, true)); require(completions.getFirst().tool().containsEnchantment(Enchantment.SILK_TOUCH), "Silk Touch kept in native loot tool");
        require(completions.getFirst().drops().stream().anyMatch(s -> s.getType() == Material.WHEAT), "Silk Touch follows native crop loot");
    }
}
