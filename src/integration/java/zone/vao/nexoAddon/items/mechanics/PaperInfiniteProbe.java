package zone.vao.nexoAddon.items.mechanics;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.papermc.paper.datacomponent.DataComponentTypes;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/** Opt-in real Paper contract probe. Nexo/Addon bootstrap, clients and protection providers are not loaded. */
public final class PaperInfiniteProbe extends JavaPlugin implements Listener {
    private static final NamespacedKey ID = new NamespacedKey("infiniteprobe", "id");
    private static final NamespacedKey STATE = new NamespacedKey("foreignplugin", "state");
    private ServerPlayer handle;
    private InfiniteSupport support;
    private final Map<String, InfiniteMechanic> profiles = new HashMap<>();
    private final List<Runnable> completions = new ArrayList<>();
    private boolean cancelSpawn, cancelConsume, cancelPlacement, cancelPrime;
    private int assertions;
    private int consumed, spawned, poured, placed, cauldrons, boosts;

    private void require(boolean condition, String why) {
        assertions++;
        if (!condition) throw new IllegalStateException(why);
    }

    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                Files.deleteIfExists(Path.of("PASS"));
                Files.deleteIfExists(Path.of("FAILED"));
                setup(); runProbe();
                String result = "PASS " + assertions + " real Paper assertions; native consumption/spawn/placement/milk cancellation/full inventory/slot change/TNT mining/ignition/restart; synthetic ServerPlayer; no Nexo/protection bootstrap";
                Files.writeString(Path.of("PASS"), result);
                getLogger().info(result);
            } catch (Throwable error) {
                getLogger().log(java.util.logging.Level.SEVERE, "INFINITE PROBE FAILED", error);
                try { Files.writeString(Path.of("FAILED"), error.toString()); } catch (Exception ignored) {}
            } finally { Bukkit.shutdown(); }
        }, 40L);
    }

    @SuppressWarnings("unchecked")
    private void setup() throws Exception {
        var server = ((CraftServer) Bukkit.getServer()).getServer();
        var world = ((CraftWorld) Bukkit.getWorlds().getFirst()).getHandle();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "InfiniteProbe");
        handle = new ServerPlayer(server, world, profile, ClientInformation.createDefault());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        connection.channel = new EmbeddedChannel();
        handle.connection = new ServerGamePacketListenerImpl(server, connection, handle,
            CommonListenerCookie.createInitial(profile, false));
        var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");
        byId.setAccessible(true);
        ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(profile.id(), handle);
        handle.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        handle.setPos(0.5, 100, 0.5);
        world.getChunk(0, 0);
        support = new InfiniteSupport(item -> item.getPersistentDataContainer().get(ID, PersistentDataType.STRING),
            profiles::get, System::currentTimeMillis, (p, key, args) -> {},
            item -> item.getData(DataComponentTypes.USE_REMAINDER) != null,
            (player, blocks) -> true, () -> new ItemStack(Material.AIR), (p, action) -> completions.add(action));
        var manager = Bukkit.getPluginManager();
        manager.registerEvents(new InfiniteUseListener(support), this);
        manager.registerEvents(new InfiniteBucketListener(support), this);
        manager.registerEvents(new InfiniteDeferredListener(support, (p, action) -> completions.add(action), (p, hand) -> {
            int slot = hand == EquipmentSlot.OFF_HAND ? 40 : p.getInventory().getHeldItemSlot();
            var source = handle.getInventory().getItem(slot);
            return () -> handle.getInventory().getItem(slot) == source;
        }), this);
        manager.registerEvents(new InfiniteTntListener(item -> support.resolve(item, InfiniteMechanic.Application.PLACEABLE)), this);
        manager.registerEvents(this, this);
        var listeners = HandlerList.getRegisteredListeners(this).stream().map(l -> l.getListener().getClass()).collect(java.util.stream.Collectors.toSet());
        require(listeners.containsAll(Set.of(InfiniteUseListener.class, InfiniteBucketListener.class, InfiniteDeferredListener.class)),
            "all real Bukkit adapters registered (including scheduler lambda dependencies)");
    }

    private ItemStack item(Material material, int amount, InfiniteMechanic.Application app, MechanicLimits limits) {
        String id = UUID.randomUUID().toString();
        profiles.put(id, new InfiniteMechanic(app, 0, limits));
        ItemStack item = new ItemStack(material, amount);
        var meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, id);
        meta.getPersistentDataContainer().set(STATE, PersistentDataType.STRING, "unique-instance-state");
        meta.displayName(net.kyori.adventure.text.Component.text("Individual item"));
        item.setItemMeta(meta);
        return item;
    }

    private void tick() {
        var tasks = new ArrayList<>(completions);
        completions.clear(); tasks.forEach(Runnable::run);
    }

    private void hold(ItemStack item, EquipmentSlot slot) { handle.getBukkitEntity().getInventory().setItem(slot, item); }
    private ItemStack held(EquipmentSlot slot) { return handle.getBukkitEntity().getInventory().getItem(slot); }
    private void same(ItemStack expected, EquipmentSlot slot, String context) {
        ItemStack actual = held(slot);
        require(expected.getAmount() == actual.getAmount(), context + " amount " + actual);
        require(expected.isSimilar(actual), context + " components/PDC changed " + actual);
    }
    private void consume(EquipmentSlot slot) {
        int before = consumed;
        boolean permitted = held(slot).getAmount() == 1 || held(slot).getData(DataComponentTypes.USE_REMAINDER) == null;
        handle.getFoodData().setFoodLevel(5);
        InteractionHand hand = slot == EquipmentSlot.HAND ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        handle.startUsingItem(hand);
        handle.completeUsingItem();
        tick();
        require(consumed == before + (permitted ? 1 : 0), "consume event accepted exactly once");
    }
    private void useBlock(EquipmentSlot slot, Material target) {
        var world = handle.getBukkitEntity().getWorld();
        world.getBlockAt(0, 98, 0).setType(Material.DIRT);
        world.getBlockAt(0, 99, 0).setType(target);
        world.getBlockAt(0, 100, 0).setType(Material.AIR);
        InteractionHand hand = slot == EquipmentSlot.HAND ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        handle.setXRot(90);
        var outcome = handle.gameMode.useItemOn(handle, handle.level(), handle.getItemInHand(hand), hand,
            new BlockHitResult(new Vec3(0.5, 100, 0.5), Direction.UP, new BlockPos(0, 99, 0), false));
        if (!outcome.consumesAction()) handle.gameMode.useItem(handle, handle.level(), handle.getItemInHand(hand), hand);
        tick();
    }
    private void runProbe() throws Exception {
        if (Files.exists(Path.of("RESTART"))) {
            var persisted = handle.getBukkitEntity().getWorld().getBlockAt(6, 100, 6);
            require(persisted.getType() == Material.TNT && InfiniteTntOrigins.marked(persisted), "infinite TNT origin survives a real server restart");
        }
        require(handle.getBukkitEntity().isOnline(), "synthetic player binding");
        for (Material material : List.of(Material.COOKED_BEEF, Material.MILK_BUCKET, Material.HONEY_BOTTLE,
            Material.MUSHROOM_STEW, Material.POTION)) {
            ItemStack food = item(material, 1, InfiniteMechanic.Application.CONSUMABLE, MechanicLimits.NONE);
            if (material == Material.MILK_BUCKET) handle.getBukkitEntity().addPotionEffect(
                new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.POISON, 200, 0));
            hold(food, EquipmentSlot.OFF_HAND); consume(EquipmentSlot.OFF_HAND); same(food, EquipmentSlot.OFF_HAND, material.name());
            if (material == Material.MILK_BUCKET) require(!handle.getBukkitEntity().hasPotionEffect(org.bukkit.potion.PotionEffectType.POISON), "native milk clears effects");
        }
        ItemStack fullHungerFood = item(Material.COOKED_BEEF, 1, InfiniteMechanic.Application.CONSUMABLE, MechanicLimits.NONE);
        hold(fullHungerFood, EquipmentSlot.HAND);
        handle.getFoodData().setFoodLevel(20);
        int beforeFood = consumed;
        handle.gameMode.useItem(handle, handle.level(), handle.getItemInHand(InteractionHand.MAIN_HAND), InteractionHand.MAIN_HAND);
        require(!handle.isUsingItem() && consumed == beforeFood, "full hunger refuses ordinary food natively");
        same(fullHungerFood, EquipmentSlot.HAND, "full hunger food");
        ItemStack apple = item(Material.GOLDEN_APPLE, 1, InfiniteMechanic.Application.CONSUMABLE, MechanicLimits.NONE);
        hold(apple, EquipmentSlot.HAND);
        handle.gameMode.useItem(handle, handle.level(), handle.getItemInHand(InteractionHand.MAIN_HAND), InteractionHand.MAIN_HAND);
        require(handle.isUsingItem(), "native can_always_eat allows full hunger");
        handle.completeUsingItem(); tick();
        same(apple, EquipmentSlot.HAND, "always eat component");
        ItemStack stack = item(Material.COOKED_BEEF, 12, InfiniteMechanic.Application.CONSUMABLE, MechanicLimits.NONE);
        hold(stack, EquipmentSlot.HAND); consume(EquipmentSlot.HAND); same(stack, EquipmentSlot.HAND, "food stack");
        ItemStack soup = item(Material.MUSHROOM_STEW, 3, InfiniteMechanic.Application.CONSUMABLE, MechanicLimits.NONE);
        soup.setData(DataComponentTypes.MAX_STACK_SIZE, 16);
        hold(soup, EquipmentSlot.HAND); consume(EquipmentSlot.HAND); same(soup, EquipmentSlot.HAND, "stacked remainder refused");
        for (Material material : List.of(Material.WATER_BUCKET, Material.LAVA_BUCKET, Material.POWDER_SNOW_BUCKET)) {
            int before = material == Material.POWDER_SNOW_BUCKET ? placed : poured;
            ItemStack bucket = item(material, 1, InfiniteMechanic.Application.BUCKET, MechanicLimits.NONE);
            hold(bucket, EquipmentSlot.OFF_HAND); useBlock(EquipmentSlot.OFF_HAND, Material.STONE);
            same(bucket, EquipmentSlot.OFF_HAND, material.name());
            require((material == Material.POWDER_SNOW_BUCKET ? placed : poured) == before + 1, material + " native action");
        }
        ItemStack tap = item(Material.WATER_BUCKET, 1, InfiniteMechanic.Application.BUCKET, MechanicLimits.NONE);
        hold(tap, EquipmentSlot.HAND); useBlock(EquipmentSlot.HAND, Material.OAK_FENCE); same(tap, EquipmentSlot.HAND, "waterlogging");
        require(((org.bukkit.block.data.Waterlogged) handle.getBukkitEntity().getWorld().getBlockAt(0, 99, 0).getBlockData()).isWaterlogged(), "native waterlogging preserved");
        hold(tap, EquipmentSlot.HAND); useBlock(EquipmentSlot.HAND, Material.CAULDRON); same(tap, EquipmentSlot.HAND, "cauldron");
        require(cauldrons == 1, "one native cauldron fill");
        require(handle.getBukkitEntity().getWorld().getBlockAt(0, 99, 0).getType() == Material.WATER_CAULDRON, "filled cauldron");
        ItemStack meal = item(Material.BONE_MEAL, 1, InfiniteMechanic.Application.BONE_MEAL, MechanicLimits.NONE);
        hold(meal, EquipmentSlot.HAND);
        int beforeMeal = handle.getStats().getValue(net.minecraft.stats.Stats.ITEM_USED.get(net.minecraft.world.item.Items.BONE_MEAL));
        useBlock(EquipmentSlot.HAND, Material.OAK_SAPLING); same(meal, EquipmentSlot.HAND, "bone meal");
        require(handle.getStats().getValue(net.minecraft.stats.Stats.ITEM_USED.get(net.minecraft.world.item.Items.BONE_MEAL)) == beforeMeal + 1,
            "valid native bone meal attempt counted even without visible growth");
        ItemStack rocket = item(Material.FIREWORK_ROCKET, 8, InfiniteMechanic.Application.ROCKET, MechanicLimits.NONE);
        var fireworkMeta = (org.bukkit.inventory.meta.FireworkMeta) rocket.getItemMeta();
        fireworkMeta.setPower(3);
        fireworkMeta.addEffect(FireworkEffect.builder().withColor(Color.RED).withFade(Color.BLUE).trail(true).build());
        rocket.setItemMeta(fireworkMeta);
        int beforeRocket = spawned;
        hold(rocket, EquipmentSlot.HAND); useBlock(EquipmentSlot.HAND, Material.STONE); same(rocket, EquipmentSlot.HAND, "rocket start");
        require(spawned == beforeRocket + 1, "one native rocket start");
        handle.startFallFlying();
        handle.gameMode.useItem(handle, handle.level(), handle.getItemInHand(InteractionHand.MAIN_HAND), InteractionHand.MAIN_HAND);
        tick(); same(rocket, EquipmentSlot.HAND, "elytra boost");
        require(boosts == 1 && spawned == beforeRocket + 2, "one native boost");
        handle.stopFallFlying();
        for (Material material : InfiniteMechanic.THROWABLES) {
            int before = spawned;
            ItemStack thrown = item(material, 1, InfiniteMechanic.Application.THROWN, MechanicLimits.NONE);
            hold(thrown, EquipmentSlot.HAND);
            handle.gameMode.useItem(handle, handle.level(), handle.getItemInHand(InteractionHand.MAIN_HAND), InteractionHand.MAIN_HAND);
            tick(); same(thrown, EquipmentSlot.HAND, material.name());
            require(spawned == before + 1, material + " native throw accepted once");
        }
        YamlConfiguration limits = new YamlConfiguration();
        limits.loadFromString("uses: {max: 1, on_empty: destroy}");
        var one = MechanicLimits.fromSection(limits);
        ItemStack limited = item(Material.SNOWBALL, 1, InfiniteMechanic.Application.THROWN, one);
        hold(limited, EquipmentSlot.HAND);
        cancelSpawn = true;
        handle.gameMode.useItem(handle, handle.level(), handle.getItemInHand(InteractionHand.MAIN_HAND), InteractionHand.MAIN_HAND);
        tick(); require(held(EquipmentSlot.HAND).getAmount() == 1, "cancelled spawn keeps last unit");
        require(one.getUses(held(EquipmentSlot.HAND)) == 1, "cancelled spawn keeps last use");
        cancelSpawn = false;
        handle.gameMode.useItem(handle, handle.level(), handle.getItemInHand(InteractionHand.MAIN_HAND), InteractionHand.MAIN_HAND);
        tick(); require(held(EquipmentSlot.HAND).isEmpty(), "accepted last throw removes exemplar");
        for (ItemStack content : handle.getBukkitEntity().getInventory().getContents()) {
            if (content == null) continue;
            require(!Set.of(Material.BUCKET, Material.BOWL, Material.GLASS_BOTTLE).contains(content.getType()), "unexpected remainder " + content);
        }
        milkAndTnt();
    }

    private void milkAndTnt() throws Exception {
        var player = handle.getBukkitEntity(); var world = player.getWorld();
        player.getInventory().clear();
        for (EquipmentSlot hand : List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND)) {
            for (int i = 0; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Material.STONE, 64));
            ItemStack milk = item(Material.MILK_BUCKET, 1, InfiniteMechanic.Application.CONSUMABLE, MechanicLimits.NONE);
            hold(milk, hand);
            player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.POISON, 200, 0));
            cancelConsume = true; handle.startUsingItem(hand == EquipmentSlot.HAND ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND); handle.completeUsingItem(); tick(); same(milk, hand, "late cancelled milk/full inventory");
            require(player.hasPotionEffect(org.bukkit.potion.PotionEffectType.POISON), "cancelled milk preserves effects");
            cancelConsume = false; consume(hand); same(milk, hand, "native milk/full inventory");
            require(!player.hasPotionEffect(org.bukkit.potion.PotionEffectType.POISON), "successful milk clears effects");
            for (ItemStack content : player.getInventory().getContents()) require(content == null || content.getType() != Material.BUCKET, "milk never emits an empty bucket");
            // Switching a physical hotbar slot during drinking stops the native use before it can consume.
            if (hand == EquipmentSlot.HAND) {
                handle.startUsingItem(InteractionHand.MAIN_HAND);
                player.getInventory().setHeldItemSlot(1);
                var update = net.minecraft.world.entity.LivingEntity.class.getDeclaredMethod("updatingUsingItem"); update.setAccessible(true); update.invoke(handle);
                require(!handle.isUsingItem(), "slot change aborts native drinking");
                require(player.getInventory().getItem(0).isSimilar(milk), "slot change retains original milk");
                require(player.getInventory().getItem(1).getType() == Material.STONE, "slot change never overwrites new hand");
                player.getInventory().setHeldItemSlot(0);
            }
        }
        player.getInventory().clear();
        for (EquipmentSlot hand : List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND)) {
            ItemStack tnt = item(Material.TNT, 1, InfiniteMechanic.Application.PLACEABLE, MechanicLimits.NONE);
            hold(tnt, hand); cancelPlacement = true; useBlock(hand, Material.STONE);
            same(tnt, hand, "cancelled native TNT placement");
            require(world.getBlockAt(0, 100, 0).getType() == Material.AIR, "late cancellation rolls back TNT world write");
            cancelPlacement = false; useBlock(hand, Material.STONE); same(tnt, hand, "accepted native TNT placement");
            var placed = world.getBlockAt(0, 100, 0);
            require(placed.getType() == Material.TNT && InfiniteTntOrigins.marked(placed), "accepted TNT has persistent origin");
            require(!handle.gameMode.destroyBlock(new BlockPos(0, 100, 0)), "native survival TNT mining is refused");
            require(placed.getType() == Material.TNT, "mining leaves infinite TNT in world");
            // Native flint-and-steel use still creates a primed entity; no addon auto-ignition.
            int before = world.getEntitiesByClass(org.bukkit.entity.TNTPrimed.class).size();
            hold(new ItemStack(Material.FLINT_AND_STEEL), hand);
            InteractionHand nmsHand = hand == EquipmentSlot.HAND ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            handle.gameMode.useItemOn(handle, handle.level(), handle.getItemInHand(nmsHand), nmsHand,
                new BlockHitResult(new Vec3(.5, 101, .5), Direction.UP, new BlockPos(0, 100, 0), false));
            require(placed.getType() == Material.AIR && world.getEntitiesByClass(org.bukkit.entity.TNTPrimed.class).size() == before + 1, "native TNT ignition remains unchanged");
            world.getEntitiesByClass(org.bukkit.entity.TNTPrimed.class).forEach(org.bukkit.entity.Entity::remove);
        }
        var chain = world.getBlockAt(0, 100, 0); chain.setType(Material.TNT, false); InfiniteTntOrigins.mark(chain);
        cancelPrime = true;
        world.createExplosion(new Location(world, .5, 100.5, .5), 4, false, true);
        require(chain.getType() == Material.TNT && InfiniteTntOrigins.marked(chain), "late-cancelled explosion priming preserves TNT origin");
        cancelPrime = false;
        world.createExplosion(new Location(world, .5, 100.5, .5), 4, false, true);
        require(chain.getType() == Material.AIR && !world.getEntitiesByClass(org.bukkit.entity.TNTPrimed.class).isEmpty(), "native explosion chains prime infinite TNT normally");
        require(world.getEntitiesByClass(org.bukkit.entity.Item.class).stream().noneMatch(i -> i.getItemStack().getType() == Material.TNT), "native explosion never drops tradeable infinite TNT");
        world.getEntitiesByClass(org.bukkit.entity.TNTPrimed.class).forEach(org.bukkit.entity.Entity::remove);
        var persisted = world.getBlockAt(6, 100, 6); persisted.setType(Material.TNT); InfiniteTntOrigins.mark(persisted);
        world.save(); Files.writeString(Path.of("RESTART"), "verify chunk TNT origin at 6,100,6 on next boot");
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void latePrime(org.bukkit.event.block.TNTPrimeEvent event) { if (cancelPrime) event.setCancelled(true); }
    @EventHandler(priority = EventPriority.MONITOR)
    public void lateConsume(org.bukkit.event.player.PlayerItemConsumeEvent event) { if (cancelConsume) event.setCancelled(true); }
    @EventHandler(priority = EventPriority.MONITOR)
    public void latePlace(org.bukkit.event.block.BlockPlaceEvent event) { if (cancelPlacement) event.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void cancel(ProjectileLaunchEvent event) { if (cancelSpawn) event.setCancelled(true); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void countConsume(org.bukkit.event.player.PlayerItemConsumeEvent event) { consumed++; }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void countSpawn(ProjectileLaunchEvent event) { spawned++; }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void countPour(org.bukkit.event.player.PlayerBucketEmptyEvent event) { poured++; }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void countPlace(org.bukkit.event.block.BlockPlaceEvent event) { if (event.canBuild()) placed++; }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void countCauldron(org.bukkit.event.block.CauldronLevelChangeEvent event) { cauldrons++; }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void countBoost(com.destroystokyo.paper.event.player.PlayerElytraBoostEvent event) { boosts++; }

    @EventHandler(priority = EventPriority.MONITOR)
    public void trace(org.bukkit.event.player.PlayerInteractEvent event) {
        getLogger().info("INTERACT " + event.getHand() + " " + (event.getItem() == null ? null : event.getItem().getType())
            + " item=" + event.useItemInHand() + " block=" + event.useInteractedBlock());
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void tracePlace(org.bukkit.event.block.BlockPlaceEvent event) {
        getLogger().info("PLACE " + event.getHand() + " " + event.getItemInHand().getType()
            + " cancelled=" + event.isCancelled() + " build=" + event.canBuild());
    }
}
