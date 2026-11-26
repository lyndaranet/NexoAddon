package zone.vao.nexoAddon.items.mechanics;

import com.jeff_media.customblockdata.CustomBlockData;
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
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.SpongeAbsorbEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import zone.vao.nexoAddon.items.mechanics.SpongePlanner.Cell;
import zone.vao.nexoAddon.items.mechanics.SpongePlanner.Grid;
import zone.vao.nexoAddon.items.mechanics.SpongePlanner.Kind;
import zone.vao.nexoAddon.items.mechanics.TemporaryBlockRegistry.Entry;
import zone.vao.nexoAddon.items.mechanics.TemporaryBlockRegistry.Position;

/** Native world/damage/PDC contracts; injected IDs, protection and timer driver, no Nexo bootstrap. */
public final class PaperCombatFluidProbe extends JavaPlugin implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("combatfluidprobe", "id");
    private static final NamespacedKey JOURNAL = new NamespacedKey("combatfluidprobe", "journal");
    private World world; private Player owner, other; private Villager target;
    private BleedingMechanic bleedConfig; private DoubleStrikeMechanic strikeConfig;
    private ConfirmedMeleeHits hits; private BleedingListener bleeding; private DoubleStrikeListener doubleStrike;
    private LifeStealListener lifeSteal;
    private final List<Runnable> confirmations = new ArrayList<>(), bleeds = new ArrayList<>(), strikes = new ArrayList<>();
    private final Set<String> denied = new HashSet<>();
    private TemporaryBlockRegistry registry;
    private int assertions, secondaryEvents, spongeEvents, spongeMode, constructions;
    private boolean allowDamage = true, cancelDamage, cancelPrimary;
    private double secondaryBase, secondaryFinal;
    private Player attributed;

    private void require(boolean ok, String why) { assertions++; if (!ok) throw new IllegalStateException(why); }
    private void step(long delay, Runnable action) {
        Bukkit.getScheduler().runTaskLater(this, () -> { try { action.run(); } catch (Throwable error) { fail(error); } }, delay);
    }
    private void fail(Throwable error) {
        getLogger().log(java.util.logging.Level.SEVERE, "COMBAT FLUID PROBE FAILED", error);
        try { Files.writeString(Path.of("FAILED"), error.toString()); } catch (Exception ignored) {}
        Bukkit.shutdown();
    }
    @Override public void onEnable() { step(40, () -> {
        try { Files.deleteIfExists(Path.of("PASS")); Files.deleteIfExists(Path.of("FAILED")); }
        catch (Exception error) { throw new IllegalStateException(error); }
        setup(); step(5, this::combat);
    }); }
    @SuppressWarnings("unchecked") private Player connected(String name) throws Exception {
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        var profile = new GameProfile(UUID.randomUUID(), name);
        var result = new ServerPlayer(server, ((CraftWorld) world).getHandle(), profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND); connection.channel = new EmbeddedChannel();
        result.connection = new ServerGamePacketListenerImpl(server, connection, result, CommonListenerCookie.createInitial(profile, false));
        var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID"); byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(profile.id(), result);
        result.valid = true; result.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        result.setPos(4.5, 100, 4.5); return result.getBukkitEntity();
    }
    private String id(ItemStack item) { return item == null ? null : item.getPersistentDataContainer().get(ID, PersistentDataType.STRING); }
    private ItemStack item(Material material, String id) {
        var item = new ItemStack(material); var meta = item.getItemMeta(); meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, id); item.setItemMeta(meta); return item;
    }
    private YamlConfiguration yaml(String text) {
        var y = new YamlConfiguration(); try { y.loadFromString(text); } catch (Exception e) { throw new IllegalArgumentException(e); } return y;
    }
    private static Runnable watch(List<Runnable> list, Runnable action) { list.add(action); return () -> list.remove(action); }
    private static void advance(List<Runnable> list, int ticks) { for (int t = 0; t < ticks; t++) new ArrayList<>(list).forEach(Runnable::run); }
    private String key(Block block) { return block.getX() + "," + block.getY() + "," + block.getZ(); }
    private Block block(Position at) { return world.getBlockAt(at.x(), at.y(), at.z()); }
    private CustomBlockData data(Block block) { return new CustomBlockData(block, this); }
    private Position at(Block block) { return new Position(world.getUID(), block.getX(), block.getY(), block.getZ()); }
    private boolean temporary(Block block) { return registry.contains(at(block)) || data(block).has(JOURNAL); }

    private void setup() {
        try {
            world = Bukkit.getWorlds().getFirst(); world.setDifficulty(Difficulty.NORMAL); world.setTime(6000);
            world.getChunkAt(0, 0).setForceLoaded(true); owner = connected("CombatOwner"); other = connected("CombatOther");
            target = world.spawn(new Location(world, 4.5, 100, 6.5), Villager.class);
            target.setAI(false); target.setGravity(false); target.getAttribute(Attribute.MAX_HEALTH).setBaseValue(200); target.setHealth(200);
            owner.getInventory().setItem(EquipmentSlot.HAND, item(Material.DIAMOND_SWORD, "blade"));
            other.getInventory().setItem(EquipmentSlot.HAND, item(Material.DIAMOND_SWORD, "blade"));
            hits = new ConfirmedMeleeHits((e, r) -> watch(confirmations, r), e -> true, event -> {}, error -> { throw new IllegalStateException(error); });
            bleeding = new BleedingListener(this::id, id -> "blade".equals(id) ? bleedConfig : null, id -> Set.of(), CraftItemStack::unwrap,
                (e, r) -> watch(bleeds, r), e -> true, (p, t) -> allowDamage, BleedingListener::hurt,
                System::currentTimeMillis, () -> 0, error -> { throw new IllegalStateException(error); });
            doubleStrike = new DoubleStrikeListener(this::id, id -> "blade".equals(id) ? strikeConfig : null, id -> Set.of(), CraftItemStack::unwrap,
                (p, r) -> watch(strikes, r), e -> true, (p, t) -> allowDamage,
                (p, t) -> p.getLocation().distanceSquared(t.getLocation()), t -> t.getNoDamageTicks() <= t.getMaximumNoDamageTicks() / 2f,
                DoubleStrikeListener::hit, System::currentTimeMillis, () -> 0, error -> { throw new IllegalStateException(error); });
            hits.register(bleeding); hits.register(doubleStrike);
            var vampire = LifeSteal.fromSection(yaml("percentage: 10"));
            lifeSteal = new LifeStealListener(this::id, id -> "blade".equals(id) ? vampire : null, id -> Set.of(), CraftItemStack::unwrap,
                (p, t) -> true, RecoveryHealing::apply, System::currentTimeMillis, () -> 0, e -> {}, error -> { throw new IllegalStateException(error); });
            var manager = Bukkit.getPluginManager(); manager.registerEvents(hits, this); manager.registerEvents(bleeding, this);
            manager.registerEvents(doubleStrike, this); manager.registerEvents(lifeSteal, this); manager.registerEvents(this, this);
            registry = new TemporaryBlockRegistry(new TemporaryBlockRegistry.Access() {
                public String stored(Position at) { return data(block(at)).get(JOURNAL, PersistentDataType.STRING); }
                public void store(Entry e) { data(block(e.position())).set(JOURNAL, PersistentDataType.STRING, e.encode()); }
                public void clear(Entry e) { if (e.encode().equals(stored(e.position()))) data(block(e.position())).remove(JOURNAL); }
                public String current(Position at) { return block(at).getBlockData().getAsString(); }
                public void set(Position at, String value) { block(at).setBlockData(Bukkit.createBlockData(value), false); }
                public boolean vanilla(Position at) { return true; }
                public void restoreJobMark(Entry e) {}
            });
            if (Files.exists(Path.of("FLUID_RESTART"))) {
                Block block = world.getBlockAt(8, 99, 8); String stored = data(block).get(JOURNAL, PersistentDataType.STRING);
                require(block.getType() == Material.OBSIDIAN && stored != null, "platform/journal survive real restart");
                require(registry.recover(Entry.decode(stored), Long.MAX_VALUE), "expired platform recovery after restart");
                require(block.getType() == Material.LAVA && !temporary(block), "restart restored original lava data and released journal");
                Files.deleteIfExists(Path.of("FLUID_RESTART"));
            }
        } catch (Exception error) { throw new IllegalStateException(error); }
    }
    private void primary(Player player) {
        target.setNoDamageTicks(0); target.damage(4, player); advance(confirmations, 1); lifeSteal.flush();
    }
    private void reset() {
        hits.reload(); bleeding.reload(); doubleStrike.reload(); lifeSteal.reload();
        bleedConfig = null; strikeConfig = null; cancelDamage = false; cancelPrimary = false; allowDamage = true;
        target.setHealth(200); target.setNoDamageTicks(0); target.getEquipment().clear(); owner.setHealth(10);
        owner.getInventory().setItem(EquipmentSlot.HAND, item(Material.DIAMOND_SWORD, "blade"));
        secondaryEvents = 0;
    }
    private void combat() {
        require(target.isValid(), "real target active"); reset();
        bleedConfig = BleedingMechanic.fromSection(yaml("id: cut\nduration: 3\ninterval_ticks: 20\ndamage: 1\nmax_total_damage: 2"));
        cancelPrimary = true; primary(owner); require(bleeds.isEmpty(), "late-cancelled primary never bleeds");
        cancelPrimary = false; primary(owner); require(bleeds.size() == 1, "native health loss confirms bleeding");
        target.setNoDamageTicks(0); cancelDamage = true; advance(bleeds, 20);
        require(secondaryEvents == 1 && target.getHealth() == 196, "cancelled native bleed causes no health loss");
        cancelDamage = false; target.setNoDamageTicks(0); advance(bleeds, 20);
        require(target.getHealth() == 195 && attributed == owner, "native MAGIC tick attributed to owner");
        double healed = owner.getHealth(); primary(other); require(bleeds.size() == 1, "second attacker refreshes same state");
        target.setNoDamageTicks(0); advance(bleeds, 20); lifeSteal.flush();
        require(attributed == owner && bleeds.isEmpty(), "refresh keeps first owner and exhausted budget");
        require(owner.getHealth() == healed, "secondary bleed never grants lifesteal");
        primary(owner); allowDamage = false; advance(bleeds, 20); require(bleeds.isEmpty(), "protection change ends bleed");
        reset(); bleedConfig = BleedingMechanic.fromSection(yaml("id: cut"));
        strikeConfig = DoubleStrikeMechanic.fromSection(yaml("id: echo\ndelay_ticks: 12\ndamage_factor: 0.5\ncooldown: 5"));
        primary(owner); require(strikes.size() == 1, "confirmed primary plans delayed hit");
        bleeding.reload(); target.setVelocity(new org.bukkit.util.Vector()); target.getEquipment().setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
        advance(strikes, 11); require(secondaryEvents == 0, "no strike before delay");
        int frames = target.getNoDamageTicks(); advance(strikes, 1);
        require(secondaryEvents == 0 && target.getNoDamageTicks() == frames && frames > 10, "active native frames defer strike without reset");
        // Let actual Paper ticks expire the frames, then drive the pending timer once.
        step(13, this::afterFrames);
    }
    private void afterFrames() {
        double health = target.getHealth(), ownerHealth = owner.getHealth(); advance(strikes, 1); lifeSteal.flush();
        require(secondaryEvents == 1 && secondaryBase == 2, "delayed native player damage uses pre-armour basis; events=" + secondaryEvents + ", base=" + secondaryBase + ", frames=" + target.getNoDamageTicks() + ", distance=" + owner.getLocation().distance(target.getLocation()));
        require(secondaryFinal > 0 && secondaryFinal < 2 && target.getHealth() < health, "current armour applies again");
        require(owner.getHealth() == ownerHealth, "double strike grants no lifesteal");
        require(confirmations.isEmpty() && bleeds.isEmpty() && strikes.isEmpty(), "real secondary damage schedules no bleeding or extra strike");
        require(PersistentCooldowns.active(owner, PersistentCooldowns.key("double_strike", "echo"), System.currentTimeMillis()), "success cooldown only after native health loss");
        reset(); strikeConfig = DoubleStrikeMechanic.fromSection(yaml("id: cancel\ndelay_ticks: 12\ncooldown: 5")); primary(owner);
        target.setNoDamageTicks(0); cancelDamage = true; advance(strikes, 12);
        require(!PersistentCooldowns.active(owner, PersistentCooldowns.key("double_strike", "cancel"), System.currentTimeMillis()), "cancelled native extra strike starts no cooldown");
        reset(); strikeConfig = DoubleStrikeMechanic.fromSection(yaml("id: protection")); primary(owner); target.setNoDamageTicks(0); allowDamage = false; advance(strikes, 12);
        require(secondaryEvents == 0, "changed protection skips delayed strike");
        reset(); strikeConfig = DoubleStrikeMechanic.fromSection(yaml("id: equipment")); primary(owner); owner.getInventory().clear(); target.setNoDamageTicks(0); advance(strikes, 12);
        require(secondaryEvents == 0, "lost source skips delayed strike");
        reset(); blocks(); sponge();
        // A sealed two-cell basin: the emptied cell is the source's only possible flow path.
        for (int x = 1; x <= 3; x++) for (int z = 9; z <= 12; z++) {
            world.getBlockAt(x, 98, z).setType(Material.STONE, false);
            if (x != 2 || z == 9 || z == 12) world.getBlockAt(x, 99, z).setType(Material.STONE, false);
        }
        world.getBlockAt(2, 99, 10).setType(Material.AIR, false);
        world.getBlockAt(2, 99, 11).setType(Material.AIR, false);
        world.getBlockAt(2, 99, 11).setType(Material.WATER, true);
        step(12, this::afterRefill);
    }
    private void afterRefill() {
        require(world.getBlockAt(2, 99, 10).getType() == Material.WATER, "native fluid refills after one-shot absorption");
        // Leave an authoritative original/expected journal for an actual second server boot.
        Block restart = world.getBlockAt(8, 99, 8); restart.setType(Material.LAVA, false);
        var entry = entry(restart, Material.OBSIDIAN); require(registry.place(entry, () -> true), "persist restart platform");
        world.save();
        try { Files.writeString(Path.of("FLUID_RESTART"), "recover 8,99,8 on next boot");
            Files.writeString(Path.of("PASS"), "PASS " + assertions + " native combat/fluid assertions; " + Bukkit.getVersion()
                + "; real damage/armour/frames/lifesteal/world/Waterlogged/PDC/restart; synthetic players/interactions; manual timers, injected protection/IDs/placement access; no full Nexo bootstrap");
        } catch (Exception error) { throw new IllegalStateException(error); }
        bleeding.close(); doubleStrike.close(); hits.close(); lifeSteal.close(); Bukkit.shutdown();
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void damage(EntityDamageEvent event) {
        if (event.getEntity() != target) return;
        if (TriggerEvents.secondary(event)) {
            secondaryEvents++; secondaryBase = event.getDamage(); secondaryFinal = event.getFinalDamage();
            attributed = event.getDamageSource().getCausingEntity() instanceof Player player ? player : null;
            if (cancelDamage) event.setCancelled(true);
        } else if (cancelPrimary) event.setCancelled(true);
    }
    private Entry entry(Block block, Material expected) {
        return new Entry(UUID.randomUUID(), at(block), block.getBlockData().getAsString(), expected.createBlockData().getAsString(), System.currentTimeMillis() + 60000, -1);
    }
    private void blocks() {
        Block b = world.getBlockAt(9, 99, 9); b.setType(Material.LAVA, false);
        var first = entry(b, Material.OBSIDIAN); require(registry.place(first, () -> true), "native journaled lava replacement");
        require(!registry.place(entry(b, Material.STONE), () -> true), "overlapping operation cannot overwrite first journal");
        var guard = new TemporaryBlocksGuard(null, this::temporary);
        var broken = new BlockBreakEvent(b, owner); guard.onBreak(broken);
        require(broken.isCancelled() && !broken.isDropItems(), "platform cannot be mined/dropped");
        var piston = new BlockPistonExtendEvent(world.getBlockAt(10, 99, 9), List.of(b), BlockFace.WEST); guard.onExtend(piston);
        require(piston.isCancelled(), "platform cannot be piston moved");
        var destroy = new com.destroystokyo.paper.event.block.BlockDestroyEvent(b, b.getBlockData(), Material.AIR.createBlockData(), 0, true); guard.onDestroy(destroy);
        require(destroy.isCancelled() && !destroy.willDrop(), "native block destruction cannot farm platform");
        b.setType(Material.GOLD_BLOCK, false); registry.settle(first, Long.MAX_VALUE);
        require(b.getType() == Material.GOLD_BLOCK && !temporary(b), "foreign edit is never overwritten");
        b.setType(Material.LAVA, false); var expiring = entry(b, Material.OBSIDIAN); registry.place(expiring, () -> true);
        require(registry.settle(expiring, Long.MAX_VALUE) && b.getType() == Material.LAVA && !temporary(b), "expiry restores original blockdata");
        Block base = world.getBlockAt(10, 99, 4); base.setType(Material.LAVA, false);
        var golemBase = entry(base, Material.IRON_BLOCK); registry.place(golemBase, () -> true);
        world.getBlockAt(10, 100, 4).setType(Material.IRON_BLOCK, false);
        world.getBlockAt(9, 100, 4).setType(Material.IRON_BLOCK, false);
        world.getBlockAt(11, 100, 4).setType(Material.IRON_BLOCK, false);
        world.getBlockAt(10, 101, 4).setType(Material.CARVED_PUMPKIN, true);
        require(constructions == 1 && base.getType() == Material.IRON_BLOCK, "native golem construction cannot consume temporary resource blocks");
        for (int x = 9; x <= 11; x++) world.getBlockAt(x, 100, 4).setType(Material.AIR, false);
        world.getBlockAt(10, 101, 4).setType(Material.AIR, false); registry.settle(golemBase, Long.MAX_VALUE);
        owner.getInventory().setBoots(item(Material.LEATHER_BOOTS, "boots"));
        var config = LavaWalkMechanic.fromSection(yaml("radius: 1\nblock_limit: 4"));
        for (int x = 10; x < 14; x++) for (int z = 10; z < 14; z++) { world.getBlockAt(x, 99, z).setType(Material.LAVA, false); world.getBlockAt(x, 100, z).setType(Material.AIR, false); }
        denied.add("11,99,11"); int[] count = {0};
        var lava = new LavaWalkListener(new LavaWalkListener.Access() {
            public String id(ItemStack i) { return PaperCombatFluidProbe.this.id(i); }
            public LavaWalkMechanic mechanic(String id) { return "boots".equals(id) ? config : null; }
            public Set<String> memberships(String id) { return Set.of(); }
            public int tick() { return Bukkit.getCurrentTick(); } public long now() { return System.currentTimeMillis(); }
            public Block block(World w, int x, int y, int z) { return w.isChunkLoaded(x >> 4, z >> 4) ? w.getBlockAt(x, y, z) : null; }
            public boolean place(Player p, Block b, ItemStack item, TemporaryBlocksMechanic m, UUID op, long expiry) {
                if (denied.contains(key(b)) || temporary(b)) return false;
                var e = new Entry(op, at(b), b.getBlockData().getAsString(), m.material().createBlockData().getAsString(), expiry, -1);
                boolean ok = registry.place(e, () -> true); if (ok) count[0]++; return ok;
            }
        });
        lava.onMove(new PlayerMoveEvent(owner, new Location(world, 11.5, 100, 10.5), new Location(world, 11.5, 100, 11.5)));
        require(count[0] == 4 && world.getBlockAt(11, 99, 11).getType() == Material.LAVA, "lava movement honours hard limit and protection boundary");
        for (var e : registry.entries()) registry.settle(e, Long.MAX_VALUE); denied.clear();
    }
    private void sponge() {
        var config = SpecialSpongeMechanic.fromSection(yaml("fluids: both\nradius: 4\nmax_blocks: 8\ndrain_waterlogged: true\nmode: limited\nuses: {max: 2, on_empty: keep}"));
        Block origin = world.getBlockAt(2, 99, 10); Block logged = world.getBlockAt(3, 99, 10);
        origin.setType(Material.WATER, false); logged.setType(Material.OAK_STAIRS, false);
        var water = (Waterlogged) logged.getBlockData(); water.setWaterlogged(true); logged.setBlockData(water, false);
        world.getBlockAt(4, 99, 10).setType(Material.WATER, false);
        owner.getInventory().setItemInMainHand(item(Material.WET_SPONGE, "sponge"));
        var playerHandle = ((org.bukkit.craftbukkit.entity.CraftPlayer) owner).getHandle();
        playerHandle.setPos(2.5, 100, 10.5); playerHandle.setXRot(90);
        require(origin.equals(SpecialSpongeListener.aimedFluid(owner)), "real bounded fluid ray targets liquid surface");
        var sponge = new SpecialSpongeListener(new SpecialSpongeListener.Access() {
            public String id(ItemStack i) { return PaperCombatFluidProbe.this.id(i); }
            public SpecialSpongeMechanic mechanic(String id) { return "sponge".equals(id) ? config : null; }
            public Set<String> memberships(String id) { return Set.of(); }
            public Object identity(ItemStack item) { return CraftItemStack.unwrap(item); }
            public int tick() { return Bukkit.getCurrentTick() + spongeMode; } public long now() { return System.currentTimeMillis(); }
            public Block target(Player p) { return SpecialSpongeListener.aimedFluid(p); }
            public Grid grid(Player player, SpecialSpongeMechanic m) { return new Grid() {
                public Kind kind(int x, int y, int z) { return world.isChunkLoaded(x >> 4, z >> 4) ? SpecialSpongeListener.classify(world.getBlockAt(x, y, z)) : Kind.NONE; }
                public boolean allowed(int x, int y, int z) { var b = world.getBlockAt(x, y, z); return !denied.contains(key(b)) && !temporary(b); }
            }; }
            public List<Cell> absorbEvent(Block o, List<Cell> cells) { return SpecialSpongeListener.absorption(o, cells); }
            public boolean drain(World world, Cell c) { return SpecialSpongeListener.drainCell(world, c); }
            public void effects(Player p, Block b, SpecialSpongeMechanic m) {}
            public void message(Player p, String key, Object... args) {}
        });
        spongeMode = 1; sponge.onInteract(new PlayerInteractEvent(owner, Action.RIGHT_CLICK_AIR, owner.getInventory().getItemInMainHand(), null, BlockFace.SELF, EquipmentSlot.HAND));
        require(origin.getType() == Material.WATER && config.limits().getUses(owner.getInventory().getItemInMainHand()) == 2, "native SpongeAbsorbEvent cancellation costs nothing");
        spongeMode = 2; sponge.onInteract(new PlayerInteractEvent(owner, Action.RIGHT_CLICK_AIR, owner.getInventory().getItemInMainHand(), null, BlockFace.SELF, EquipmentSlot.HAND));
        require(origin.getType() == Material.AIR && logged.getType() == Material.OAK_STAIRS && !((Waterlogged) logged.getBlockData()).isWaterlogged(), "native waterlogging dries without destroying stairs");
        require(config.limits().getUses(owner.getInventory().getItemInMainHand()) == 1, "one native source debit per successful absorption");
        require(spongeEvents == 2, "native absorption event exactly once per attempt");
    }
    @EventHandler public void construct(CreatureSpawnEvent event) {
        if (registry != null && event.getSpawnReason().name().startsWith("BUILD_")) {
            constructions++; new TemporaryBlocksGuard(null, this::temporary).onConstruct(event);
        }
    }
    @EventHandler public void absorb(SpongeAbsorbEvent event) { spongeEvents++; if (spongeMode == 1) event.setCancelled(true); }
}
