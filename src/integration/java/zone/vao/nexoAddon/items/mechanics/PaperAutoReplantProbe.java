package zone.vao.nexoAddon.items.mechanics;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockCanBuildEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/** Native single player.breakBlock and area harvests share the same seed/loot transaction. */
public final class PaperAutoReplantProbe extends JavaPlugin implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("replantprobe", "item");
    private Player player;
    private World world;
    private AutoReplantMechanic mechanic;
    private AreaHarvestMechanic areaMechanic;
    private AutoReplantListener replant;
    private SingleHarvestListener single;
    private final List<Runnable> later = new ArrayList<>();
    private final List<HarvestContext> contexts = new ArrayList<>();
    private Telekinesis telekinesis;
    private int assertions, worldItems, loot, places, breaks, deferred;
    private boolean deny, cancelPlace, cancelBreak, suppressDrops, customDrops, changePosition, changeSoil, changeInventory, recurse;
    private boolean denyCanBuild, denyAfterPlace;
    private boolean breakNativeToolInDrops;
    private Block crop;

    private void require(boolean value, String label) { assertions++; if (!value) throw new IllegalStateException(label); }
    private String id(ItemStack stack) { return stack == null ? null : stack.getPersistentDataContainer().get(ID, PersistentDataType.STRING); }
    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                setup(); runProbe(); single.close();
                Files.writeString(Path.of("PASS"), "PASS " + assertions + " native auto-replant assertions; " + Bukkit.getVersion()
                    + "; actual player.breakBlock, crop loot, place/can-build events, area harvest, inventory/overflow/tool break; injected Nexo/protection/telekinesis lookup");
            } catch (Throwable error) {
                getLogger().log(java.util.logging.Level.SEVERE, "AUTO REPLANT PROBE FAILED", error);
                try { Files.writeString(Path.of("FAILED"), error.toString()); } catch (Exception ignored) {}
            } finally { Bukkit.shutdown(); }
        }, 40L);
    }
    @SuppressWarnings("unchecked") private void setup() throws Exception {
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        world = Bukkit.getWorlds().getFirst(); world.getChunkAt(0, 0).setForceLoaded(true);
        var profile = new GameProfile(UUID.randomUUID(), "ReplantProbe");
        var handle = new ServerPlayer(server, ((CraftWorld) world).getHandle(), profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND); connection.channel = new EmbeddedChannel();
        handle.connection = new ServerGamePacketListenerImpl(server, connection, handle, CommonListenerCookie.createInitial(profile, false));
        var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID"); byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(profile.id(), handle);
        handle.valid = true; player = handle.getBukkitEntity();
        handle.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        handle.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        replant = new AutoReplantListener(new AutoReplantListener.Access() {
            public String itemId(ItemStack stack) { return id(stack); }
            public AutoReplantMechanic mechanic(String id) { return mechanic; }
            public Set<String> memberships(String id) { return Set.of(); }
            public boolean owns(Block b) { return b.getWorld().isChunkLoaded(b.getX() >> 4, b.getZ() >> 4); }
            public boolean vanilla(Block b) { return true; }
            public boolean mayPlant(Player p, Block b) { return !deny; }
            public void event(Event event) { Bukkit.getPluginManager().callEvent(event); }
        });
        single = new SingleHarvestListener(new SingleHarvestListener.Access() {
            public String itemId(ItemStack stack) { return id(stack); }
            public AutoReplantMechanic mechanic(String id) { return mechanic; }
            public Set<String> memberships(String id) { return Set.of(); }
            public boolean owns(Block b) { return b.getWorld().isChunkLoaded(b.getX() >> 4, b.getZ() >> 4); }
            public boolean vanilla(Block b) { return true; }
            public void later(Player p, Runnable action) { later.add(action); }
            public void event(Event event) { Bukkit.getPluginManager().callEvent(event); }
            public void deliver(BlockDropItemEvent event) {
                if (!event.isCancelled() && telekinesis != null) Telekinesis.routeNativeDrops(event, telekinesis);
            }
        });
        var area = new AreaHarvestListener(new AreaHarvestListener.Access() {
            public String itemId(ItemStack stack) { return id(stack); }
            public AreaHarvestMechanic mechanic(String id) { return areaMechanic; }
            public Set<String> memberships(String id) { return Set.of(); }
            public Object identity(ItemStack stack) { return CraftItemStack.unwrap(stack); }
            public boolean owns(World w, int x, int z) { return w.isChunkLoaded(x >> 4, z >> 4); }
            public boolean vanilla(Block b) { return true; }
            public boolean mayBreak(Player p, Block b) { return true; }
            public Telekinesis telekinesis(ItemStack stack) { return telekinesis; }
            public void event(Event event) { Bukkit.getPluginManager().callEvent(event); }
            public long now() { return 1000; }
        });
        Bukkit.getPluginManager().registerEvents(single, this);
        Bukkit.getPluginManager().registerEvents(area, this);
        Bukkit.getPluginManager().registerEvents(replant, this);
        Bukkit.getPluginManager().registerEvents(this, this);
        reset();
    }
    private void configure(boolean inventory, boolean custom) {
        var y = new YamlConfiguration(); y.set("inventory_fallback", inventory);
        if (custom) y.set("crops.CARROTS", "nexo:golden_seed");
        mechanic = AutoReplantMechanic.fromSection(y, "golden_seed"::equals, Material::isItem);
    }
    private ItemStack custom(ItemStack original) {
        var stack = original.clone(); var meta = stack.getItemMeta(); meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, "golden_seed"); stack.setItemMeta(meta); return stack;
    }
    private void reset() {
        contexts.clear(); later.clear(); loot = worldItems = places = breaks = deferred = 0;
        deny = cancelPlace = cancelBreak = suppressDrops = customDrops = changePosition = changeSoil = changeInventory = recurse = denyCanBuild = denyAfterPlace = false;
        breakNativeToolInDrops = false;
        telekinesis = null; areaMechanic = null; configure(false, false);
        player.getInventory().clear(); var tool = new ItemStack(Material.IRON_HOE); var meta = tool.getItemMeta();
        meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, "sickle"); tool.setItemMeta(meta); player.getInventory().setItemInMainHand(tool);
    }
    private Block plant(int x, int z, Material material) {
        Block block = world.getBlockAt(x, 100, z); block.getRelative(BlockFace.DOWN).setType(material == Material.NETHER_WART ? Material.SOUL_SAND : Material.FARMLAND, false);
        block.setType(material, false); Ageable age = (Ageable) block.getBlockData(); age.setAge(age.getMaximumAge()); block.setBlockData(age, false); crop = block; return block;
    }
    private void single(Block block) { require(player.breakBlock(block), "native single break accepted"); flush(); }
    private void flush() { var tasks = List.copyOf(later); later.clear(); tasks.forEach(Runnable::run); }
    private void area(Block block) { Bukkit.getPluginManager().callEvent(new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK,
        player.getInventory().getItemInMainHand(), block, BlockFace.UP, EquipmentSlot.HAND)); flush(); }
    private boolean young(Block block) { return block.getBlockData() instanceof Ageable a && a.getAge() == 0; }
    private int count(Material material) { return Arrays.stream(player.getInventory().getStorageContents()).filter(Objects::nonNull).filter(s -> s.getType() == material).mapToInt(ItemStack::getAmount).sum(); }

    @EventHandler(priority = EventPriority.HIGHEST) public void attempt(BlockBreakEvent event) {
        breaks++; if (cancelBreak) event.setCancelled(true); if (suppressDrops) event.setDropItems(false);
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void modifyDrops(BlockDropItemEvent event) {
        if (breakNativeToolInDrops) player.getInventory().getItemInMainHand().damage(1, player);
        if (customDrops) for (Item entity : event.getItems()) if (entity.getItemStack().getType() == Material.CARROT) entity.setItemStack(custom(entity.getItemStack()));
        if (SingleHarvestListener.defers(event)) {
            deferred++; int before = event.getItems().stream().mapToInt(e -> e.getItemStack().getAmount()).sum();
            new Telekinesis.TelekinesisListener().onBlockDropItem(event);
            require(before == event.getItems().stream().mapToInt(e -> e.getItemStack().getAmount()).sum(), "telekinesis waits for native seed reservation");
        }
    }
    @EventHandler(priority = EventPriority.LOW) public void loot(AreaHarvestEvent event) {
        contexts.add(event.context()); loot += event.context().drops().stream().mapToInt(ItemStack::getAmount).sum();
    }
    @EventHandler(priority = EventPriority.HIGHEST) public void canBuild(BlockCanBuildEvent event) { if (denyCanBuild) event.setBuildable(false); }
    @EventHandler(priority = EventPriority.HIGHEST) public void place(BlockPlaceEvent event) {
        if (!(event instanceof AutoReplantListener.ReplantPlaceEvent)) return;
        places++; if (cancelPlace) event.setCancelled(true); if (denyAfterPlace) deny = true;
        if (changePosition) event.getBlock().setType(Material.DIAMOND_BLOCK, false);
        if (changeSoil) event.getBlockAgainst().setType(Material.STONE, false);
        if (changeInventory) player.getInventory().setItem(12, new ItemStack(Material.DIAMOND, 3));
        if (recurse) area(event.getBlock());
    }
    @EventHandler public void spawned(ItemSpawnEvent event) { worldItems += event.getEntity().getItemStack().getAmount(); }

    private void runProbe() {
        require(player.isOnline() && player.isValid(), "native player valid");
        for (Material material : AutoReplantMechanic.DEFAULT_SEEDS.keySet()) {
            reset(); Block block = plant(1, 1, material); single(block);
            require(young(block), "native " + material + " replanted at age zero"); require(contexts.size() == 1 && places == 1 && breaks == 1, "one single completion, break and planting");
            require(worldItems == loot - 1, "native loot loses exactly one reserved seed");
        }
        reset(); configure(true, false); suppressDrops = true; player.getInventory().setItem(2, new ItemStack(Material.WHEAT_SEEDS, 3));
        Block block = plant(1, 1, Material.WHEAT); single(block); require(young(block) && count(Material.WHEAT_SEEDS) == 2, "drop-less single harvest uses hotbar fallback");
        require(loot == 0 && worldItems == 0 && contexts.size() == 1, "no reroll for suppressed native loot");
        reset(); suppressDrops = true; block = plant(1, 1, Material.WHEAT); single(block);
        require(block.getType() == Material.AIR && places == 0, "no seed leaves successful harvest empty");

        reset(); configure(true, false); suppressDrops = true; cancelPlace = true; player.getInventory().setItem(12, new ItemStack(Material.WHEAT_SEEDS, 4));
        block = plant(1, 1, Material.WHEAT); single(block); require(block.getType() == Material.AIR && count(Material.WHEAT_SEEDS) == 4, "cancelled planting leaves inventory source intact");
        reset(); configure(true, false); suppressDrops = true; changeInventory = true; player.getInventory().setItem(12, new ItemStack(Material.WHEAT_SEEDS, 4));
        block = plant(1, 1, Material.WHEAT); single(block); require(block.getType() == Material.AIR && count(Material.DIAMOND) == 3, "changed source slot preserved and planting undone");

        for (int failure = 0; failure < 5; failure++) {
            reset(); deny = failure == 0; cancelPlace = failure == 1; denyCanBuild = failure == 2; denyAfterPlace = failure == 3; changeSoil = failure == 4;
            block = plant(1, 1, Material.CARROTS); single(block);
            require(block.getType() == Material.AIR, "failed planting remains empty " + failure);
            require(worldItems == loot, "failed planting returns all native seed drops " + failure);
        }
        reset(); changePosition = true; block = plant(1, 1, Material.CARROTS); single(block);
        require(block.getType() == Material.DIAMOND_BLOCK && worldItems == loot, "foreign replacement preserved with full seed return");
        reset(); cancelBreak = true; block = plant(1, 1, Material.CARROTS);
        require(!player.breakBlock(block), "cancelled native harvest rejected"); flush();
        require(contexts.isEmpty() && places == 0 && ((Ageable) block.getBlockData()).getAge() == 7, "cancelled harvest neither replants nor completes");

        reset(); customDrops = true; block = plant(1, 1, Material.CARROTS); single(block);
        require(block.getType() == Material.AIR && worldItems == loot, "custom same-base final drop is not Vanilla seed");
        reset(); customDrops = true; configure(false, true); block = plant(1, 1, Material.CARROTS); single(block);
        require(young(block) && worldItems == loot - 1, "explicit Nexo seed from modified final drops consumes exactly one");
        reset(); customDrops = true; configure(false, true); cancelPlace = true; block = plant(1, 1, Material.CARROTS); single(block);
        require(block.getType() == Material.AIR && worldItems == loot, "custom seed reservation fully returned after cancellation");
        reset(); configure(true, true); suppressDrops = true; player.getInventory().setItem(15, custom(new ItemStack(Material.CARROT, 3)));
        block = plant(1, 1, Material.CARROTS); single(block);
        require(young(block) && player.getInventory().getItem(15).getAmount() == 2 && "golden_seed".equals(id(player.getInventory().getItem(15))), "custom inventory fallback preserves exact metadata");

        reset(); telekinesis = new Telekinesis(true, List.of(), List.of(), null);
        for (int slot = 1; slot < 36; slot++) player.getInventory().setItem(slot, new ItemStack(Material.COBBLESTONE, 64));
        block = plant(1, 1, Material.CARROTS); single(block);
        require(young(block) && worldItems == loot - 1, "full native telekinesis inventory drops exact overflow after reservation");
        reset(); telekinesis = new Telekinesis(true, List.of(), List.of(), null); block = plant(1, 1, Material.CARROTS); single(block);
        require(young(block) && worldItems == 0 && count(Material.CARROT) == loot - 1, "native telekinesis inserts only remaining crop loot");

        reset(); areaMechanic = new AreaHarvestMechanic("mainhand", 1, 9, AreaHarvestMechanic.DEFAULT_CROPS, true, 0, MechanicLimits.NONE, List.of());
        for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) plant(x, z, Material.CARROTS);
        recurse = true; area(world.getBlockAt(1, 100, 1));
        require(contexts.size() == 9 && places == 9 && breaks == 9, "area replants nine crops with no recursive or duplicate harvests");
        require(worldItems == loot - 9, "area drop accounting exactly one seed per crop");
        for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) require(young(world.getBlockAt(x, 100, z)), "area age-zero crop");

        reset(); areaMechanic = new AreaHarvestMechanic("mainhand", 1, 9, AreaHarvestMechanic.DEFAULT_CROPS, true, 0, MechanicLimits.NONE, List.of());
        for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) plant(x, z, Material.CARROTS);
        ItemStack tool = player.getInventory().getItemInMainHand(); Damageable damaged = (Damageable) tool.getItemMeta(); damaged.setDamage(Material.IRON_HOE.getMaxDurability() - 1); tool.setItemMeta(damaged);
        area(world.getBlockAt(1, 100, 1));
        require(contexts.size() == 1 && young(world.getBlockAt(1, 100, 1)), "last area harvest replants after real tool break");
        require(player.getInventory().getItemInMainHand().isEmpty(), "broken area tool is never restored");
        reset(); ItemStack last = player.getInventory().getItemInMainHand(); Damageable finalMeta = (Damageable) last.getItemMeta(); finalMeta.setDamage(Material.IRON_HOE.getMaxDurability() - 1); last.setItemMeta(finalMeta);
        // Crops have zero hardness and vanilla hoes do not wear here. Model a durability plugin with native damage.
        breakNativeToolInDrops = true;
        block = plant(1, 1, Material.CARROTS); single(block);
        require(contexts.size() == 1 && young(block) && player.getInventory().getItemInMainHand().isEmpty(), "native single tool break still replants once");
    }
}
