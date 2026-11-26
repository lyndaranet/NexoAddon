package zone.vao.nexoAddon.capture;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.nexomc.nexo.api.NexoItems;
import io.lumine.mythic.bukkit.MythicBukkit;
import io.papermc.paper.event.entity.EntityMoveEvent;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityDropItemEvent;
import org.bukkit.event.entity.EntityEnterBlockEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.inventory.FurnaceBurnEvent;
import org.bukkit.event.inventory.FurnaceSmeltEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.database.NexoDatabase;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;
import zone.vao.nexoAddon.items.mechanics.MobCaptureMechanic;
import zone.vao.nexoAddon.utils.LyndaraCaptureLimits;
import zone.vao.nexoAddon.utils.Messages;
import zone.vao.nexoAddon.utils.MobPullAccess;

/** Paper-only coordinator. SQL/world boundaries are synchronous so no inventory operation can overtake them. */
public final class MobCaptureListener implements Listener, AutoCloseable {
    private final NexoAddon plugin;
    private final ModelEngineCapture models = new ModelEngineCapture();
    private final Map<UUID,Integer> ticks = new HashMap<>();
    private final Set<UUID> frozen = new HashSet<>();
    private CaptureStore store;
    private CaptureDataSource database;
    private CaptureService service;
    private CaptureNetwork network;
    private String server;
    private final boolean enabled;
    private long lastWarning;
    private Throwable failure;

    public MobCaptureListener(NexoAddon plugin) {
        this.plugin = plugin;
        plugin.setMobCapture(this);
        enabled = plugin.getConfig().getBoolean("mob_capture.enabled",false) && !Bukkit.getName().equalsIgnoreCase("Folia");
        if (!enabled) return;
        initialize();
        Bukkit.getScheduler().runTaskTimer(plugin,() -> {
            if (store == null) initialize();
            for (UUID uuid : List.copyOf(frozen)) {
                Entity e = Bukkit.getEntity(uuid);
                if (e instanceof Mob mob) guard(mob); else frozen.remove(uuid);
            }
        },20L,100L);
        Bukkit.getWorlds().forEach(w -> w.getLivingEntities().forEach(e -> {
            if (e instanceof Mob mob) guard(mob);
        }));
        registerModelEvent();
    }

    private void initialize() {
        CaptureDataSource candidate=null;
        try {
            CaptureNetwork n = new CaptureNetwork();
            String id = n.server();
            candidate=new CaptureDataSource(NexoDatabase.connect(plugin));
            CaptureStore s = new CaptureStore(candidate,plugin.getLogger());
            s.verify();
            database=candidate;
            network = n; server = id; service = new CaptureService(s); store = s;
            plugin.getLogger().info("mob_capture journal ready on " + server);
        } catch (Exception | LinkageError e) { if(candidate!=null) candidate.close(); failure=e; warn(e); }
    }
    @Override public void close() { if(database!=null) database.close(); }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void interact(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) {
            if (isBall(e.getPlayer().getInventory().getItemInOffHand())) e.setCancelled(true);
            return;
        }
        if (frozen(e.getRightClicked())) { e.setCancelled(true); return; }
        handle(e.getPlayer(),e.getRightClicked(),null,() -> e.setCancelled(true));
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void interactAt(PlayerInteractAtEntityEvent e) { interact(e); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void interact(PlayerInteractEvent e) {
        if (e.getAction()!=Action.RIGHT_CLICK_BLOCK && e.getAction()!=Action.RIGHT_CLICK_AIR) return;
        if (e.getHand() != EquipmentSlot.HAND) { if (isBall(e.getItem())) e.setCancelled(true); return; }
        if (e.useItemInHand()==Event.Result.DENY || (e.getAction()==Action.RIGHT_CLICK_BLOCK && e.useInteractedBlock()==Event.Result.DENY)) return;
        Location at = e.getBlockFace()==org.bukkit.block.BlockFace.UP && e.getClickedBlock()!=null
            ? e.getClickedBlock().getRelative(e.getBlockFace()).getLocation().add(.5,0,.5) : null;
        handle(e.getPlayer(),null,at,() -> e.setCancelled(true));
    }

    private void handle(Player player,Entity clicked,Location at,Runnable cancel) {
        ItemStack item = player.getInventory().getItemInMainHand();
        String id = NexoItems.idFromItem(item);
        Mechanics m = id==null ? null : plugin.getMechanics().get(id);
        MobCaptureMechanic profile = m==null ? null : m.getMobCaptureMechanic();
        // A reference remains protected if a profile was removed or renamed.
        if (profile == null && CaptureItems.ball(item)==null) return;
        cancel.run();
        if (!enabled) { Messages.send(player,"mob_capture.disabled"); return; }
        if (profile==null || store==null) {
            Messages.send(player,"mob_capture.unavailable");
            if (store==null) warn(failure!=null ? failure : new IllegalStateException("journal not initialized"));
            return;
        }
        int tick = Bukkit.getCurrentTick();
        Integer last = ticks.put(player.getUniqueId(),tick);
        if (last!=null && last==tick) return;
        try {
            if (!network.ready(player) || !profile.limits().isAllowedFor(player) || item.getAmount()!=1)
                throw new IllegalStateException("Player/inventory/requirements unavailable");
            CaptureStore.Ball ball = getBall(player,id,item,profile);
            if (!id.equals(ball.profile()) || (ball.boundOwner()!=null && !ball.boundOwner().equals(player.getUniqueId().toString())))
                throw new IllegalStateException("Ball profile or owner mismatch");
            ItemStack synced = CaptureItems.reconcile(item,ball,profile.limits());
            player.getInventory().setItemInMainHand(synced);
            if (synced.getAmount()==0) return;
            if (System.currentTimeMillis()<ball.nextUse()) {
                Messages.send(player,"mob_capture.cooldown"); return;
            }
            if (ball.capture()==null) {
                if (clicked==null) return;
                if (ball.remaining()==0 || (profile.limits().hasUses() && profile.limits().getUses(synced)<=0))
                    throw new Denied("mob_capture.empty");
                capture(player,id,synced,ball,profile,clicked);
            } else {
                if (at==null) { Messages.send(player,"mob_capture.target"); return; }
                release(player,synced,ball,profile,at);
            }
        } catch (Denied denied) {
            Messages.send(player,denied.key);
        } catch (Exception | LinkageError failure) {
            // Player-triggered failures are always logged with the cause chain; only background noise is throttled.
            plugin.getLogger().log(java.util.logging.Level.WARNING,"mob_capture action failed for " + player.getName(),failure);
            Messages.send(player,"mob_capture.failed");
        }
    }

    private CaptureStore.Ball getBall(Player player,String id,ItemStack item,MobCaptureMechanic profile) throws Exception {
        String key = CaptureItems.ball(item);
        if (key!=null) {
            CaptureStore.Ball ball = store.ball(key);
            if (ball==null) throw new IllegalStateException("Unknown ball reference");
            return ball;
        }
        int uses = profile.limits().hasUses() ? profile.limits().getUses(item) : -1;
        String empty = profile.limits().hasUses() ? profile.limits().uses().onEmpty().name() : "KEEP";
        int maximum = profile.limits().hasUses() ? profile.limits().getMax(item) : -1;
        CaptureStore.Ball ball = store.createBall(id,uses,maximum,empty,null);
        player.getInventory().setItemInMainHand(CaptureItems.reconcile(item,ball,profile.limits()));
        return ball;
    }

    private void capture(Player p,String id,ItemStack item,CaptureStore.Ball ball,MobCaptureMechanic profile,Entity clicked) throws Exception {
        Entity base = models.base(clicked);
        if (!(base instanceof Mob mob) || !eligible(mob,p,profile) || frozen.contains(mob.getUniqueId()))
            throw new Denied("mob_capture.ineligible");
        if (!profile.at(true,mob.getWorld().getName(),server)) throw new Denied("mob_capture.world");
        if (!near(p,mob.getLocation(),profile.range()) || !p.hasLineOfSight(clicked)) throw new Denied("mob_capture.range");
        if (!MobPullAccess.mayCapture(p,mob) || !LyndaraCaptureLimits.allowed(p,mob,mob.getLocation(),false))
            throw new Denied("mob_capture.protected");
        for (NamespacedKey key : mob.getPersistentDataContainer().getKeys()) {
            if (!Set.of("minecraft","bukkit","paper","spigot","modelengine","nexoaddon","plotgui","jobsystem").contains(key.getNamespace())) {
                plugin.getLogger().warning("mob_capture: unsupported plugin entity data " + key + " on " + mob.getType());
                throw new Denied("mob_capture.unsupported");
            }
        }
        String mythic = mythic(mob);
        CapturePayload data = CapturePayload.save(mob,models);
        if (!profile.accepts(mob.getType(),data.models().ids(),mythic)) throw new Denied("mob_capture.rejected");
        // Mythic save() writes a local persistence file; it cannot transfer active skill/lifecycle state.
        if (mythic!=null) throw new IllegalStateException("Mythic-managed lifecycle is not portable: " + mythic);
        double max = Objects.requireNonNull(mob.getAttribute(Attribute.MAX_HEALTH)).getValue();
        if (mob.getHealth()/max>profile.health()) throw new Denied("mob_capture.health");
        if (!store.cooldown(ball,profile.cooldown(),System.currentTimeMillis())) {
            Messages.send(p,"mob_capture.cooldown"); return;
        }
        if (Math.random()>=profile.chance()) { Messages.send(p,"mob_capture.miss"); return; }
        Location source = mob.getLocation();
        String capture = UUID.randomUUID().toString();
        CaptureStore.Capture row = new CaptureStore.Capture(capture,mob.getUniqueId().toString(),ball.id(),ball.generation(),
            p.getUniqueId().toString(),server,source.getWorld().getName(),source.getBlockX()>>4,source.getBlockZ()>>4,
            CaptureStore.State.PREPARED,null,data.encode());
        try {
            service.capture(row,new CaptureService.WorldActions() {
                public void removeSource() throws Exception {
                    verifyHeld(p,item,ball.id());
                    // Link the ball before removal; durable SQL also retains this link if inventory save is interrupted.
                    p.getInventory().setItemInMainHand(CaptureItems.reconcile(item,store.ball(ball.id()),profile.limits(),mob.getType().translationKey()));
                    mob.getPersistentDataContainer().set(CaptureItems.OPERATION,PersistentDataType.STRING,capture);
                    freeze(mob);
                    models.destroy(mob); mob.remove();
                    if (mob.isValid()) throw new IllegalStateException("Original removal rejected");
                    frozen.remove(mob.getUniqueId());
                }
                public void save() { source.getWorld().save(); p.saveData(); }
                public void spawn() { throw new UnsupportedOperationException(); }
                public void attach() { throw new UnsupportedOperationException(); }
                public void cleanup() { throw new UnsupportedOperationException(); }
                public void activate() { }
            },profile.bind());
        } catch (Exception | LinkageError failure) {
            plugin.getLogger().warning("mob_capture unresolved capture="+capture+" ball="+ball.id()+" source="+row.source());
            // Even a failed prepare may have committed. Retain source and query the authoritative journal before thawing.
            if (mob.isValid()) { freeze(mob); }
            throw failure;
        }
        Messages.send(p,"mob_capture.captured");
    }

    private void release(Player p,ItemStack item,CaptureStore.Ball ball,MobCaptureMechanic profile,Location at) throws Exception {
        CaptureStore.Capture capture = store.capture(ball.capture());
        if (capture==null || capture.state()!=CaptureStore.State.CAPTURED) throw new IllegalStateException("Capture unresolved or already released");
        if (!profile.at(false,at.getWorld().getName(),server)) throw new Denied("mob_capture.world");
        if (!near(p,at,profile.range())) throw new Denied("mob_capture.range");
        CapturePayload data = CapturePayload.decode(capture.payload());
        Mob detached = data.detached(at.getWorld(),models);
        if (!profile.accepts(detached.getType(),data.models().ids(),null) || !eligible(detached,p,profile,false))
            throw new IllegalStateException("Destination profile rejects stored mob");
        if (!suitable(detached,at)) throw new Denied("mob_capture.no_space");
        if (!MobPullAccess.mayRelease(p,detached,at) || !LyndaraCaptureLimits.allowed(p,detached,at,true))
            throw new Denied("mob_capture.protected_release");
        // MechanicLimits is the debit implementation; stage and validate it before any spawn.
        ItemStack charged = item.clone();
        MechanicLimits.UseResult debit = profile.limits().tryUse(charged);
        if (debit==MechanicLimits.UseResult.EMPTY || !profile.limits().isPreparedUse(item,charged,debit))
            throw new IllegalStateException("Use debit could not be prepared");
        if (!store.cooldown(ball,profile.cooldown(),System.currentTimeMillis())) {
            Messages.send(p,"mob_capture.cooldown"); return;
        }
        String op = UUID.randomUUID().toString();
        CaptureStore.Attempt attempt = new CaptureStore.Attempt(op,capture.id(),detached.getUniqueId().toString(),server,
            at.getWorld().getName(),at.getBlockX()>>4,at.getBlockZ()>>4,"RELEASING");
        detached.getPersistentDataContainer().set(CaptureItems.OPERATION,PersistentDataType.STRING,op);
        freeze(detached);
        boolean success = service.release(attempt,CaptureService.releaseWorld(detached,at,data,models,() -> {
            try {
                verifyHeld(p,item,ball.id());
                if (!suitable(detached,at) || !MobPullAccess.mayRelease(p,detached,at) || !LyndaraCaptureLimits.allowed(p,detached,at,true))
                    throw new IllegalStateException("Target changed");
                // The destination's real spawn listener assigns a new home/count. Never transport a source plot home.
                detached.getPersistentDataContainer().remove(LyndaraCaptureLimits.HOME);
            } catch (Exception e) { throw new IllegalStateException(e); }
        }));
        if (!success) { frozen.remove(detached.getUniqueId()); throw new IllegalStateException("Release already reserved"); }
        // Journal commits the debit first. Any old filled/empty copy reconciles to this same generation and count.
        thaw(detached,data);
        p.getInventory().setItemInMainHand(CaptureItems.reconcile(item,store.ball(ball.id()),profile.limits()));
        p.saveData();
        Messages.send(p,"mob_capture.released");
    }

    /** Expected refusal with a player-facing message; not a journal error. */
    private static final class Denied extends IllegalStateException {
        final String key;
        Denied(String key) { super(key,null); this.key=key; }
    }

    private void verifyHeld(Player p,ItemStack expected,String ball) throws Exception {
        if (!network.ready(p) || !expected.equals(p.getInventory().getItemInMainHand())
            || !ball.equals(CaptureItems.ball(p.getInventory().getItemInMainHand()))) throw new IllegalStateException("Inventory/session changed");
    }
    private static boolean near(Player p,Location at,double range) {
        return p.getWorld().equals(at.getWorld()) && p.getEyeLocation().distanceSquared(at)<=range*range;
    }
    private boolean isBall(ItemStack item) {
        if (item==null || item.getType().isAir()) return false;
        if (CaptureItems.ball(item)!=null) return true;
        String id=NexoItems.idFromItem(item);
        Mechanics m=id==null ? null : plugin.getMechanics().get(id);
        return m!=null && m.getMobCaptureMechanic()!=null;
    }
    private boolean containsBall(org.bukkit.inventory.Inventory inventory) {
        return Arrays.stream(inventory.getContents()).anyMatch(this::isBall);
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void consume(PlayerItemConsumeEvent e) { if (isBall(e.getItem())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void damageItem(PlayerItemDamageEvent e) { if (isBall(e.getItem())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void dispense(BlockDispenseEvent e) { if (isBall(e.getItem())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void craft(PrepareItemCraftEvent e) { if (containsBall(e.getInventory())) e.getInventory().setResult(null); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void anvil(PrepareAnvilEvent e) { if (containsBall(e.getInventory())) e.setResult(null); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void grindstone(PrepareGrindstoneEvent e) { if (containsBall(e.getInventory())) e.setResult(null); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void smithing(PrepareSmithingEvent e) { if (containsBall(e.getInventory())) e.setResult(null); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void burn(FurnaceBurnEvent e) { if (isBall(e.getFuel())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void smelt(FurnaceSmeltEvent e) { if (isBall(e.getSource())) e.setCancelled(true); }
    static boolean eligible(Mob mob,Player player,MobCaptureMechanic profile) { return eligible(mob,player,profile,true); }
    private static boolean eligible(Mob mob,Player player,MobCaptureMechanic profile,boolean live) {
        if ((live && (!mob.isValid() || mob.isDead())) || mob.getHealth()<=0 || mob.isInvulnerable()
            || mob.hasMetadata("NPC") || mob.hasMetadata("protected") || mob.getScoreboardTags().contains("protected")
            || mob.getScoreboardTags().contains("stacked") || mob.isLeashed() || mob.isInsideVehicle() || !mob.getPassengers().isEmpty()
            || Set.of(EntityType.WITHER,EntityType.ENDER_DRAGON,EntityType.WARDEN).contains(mob.getType())) return false;
        if (mob instanceof Tameable tame && tame.isTamed()) {
            if (profile.owners().equals("untamed")) return false;
            if (profile.owners().equals("self") && (tame.getOwner()==null || !tame.getOwner().getUniqueId().equals(player.getUniqueId()))) return false;
        }
        return true;
    }
    private static String mythic(Mob mob) {
        Plugin p = Bukkit.getPluginManager().getPlugin("MythicMobs");
        if (p==null) {
            if (mob.getPersistentDataContainer().getKeys().stream().anyMatch(k -> k.getNamespace().contains("mythic")))
                throw new IllegalStateException("Mythic data without plugin");
            return null;
        }
        if (!p.isEnabled()) throw new IllegalStateException("MythicMobs disabled");
        String id=MythicBukkit.inst().getMobManager().getActiveMob(mob.getUniqueId()).map(a -> a.getType().getInternalName()).orElse(null);
        if (id==null && (mob.hasMetadata("MythicMob") || mob.getPersistentDataContainer().getKeys().stream().anyMatch(k -> k.getNamespace().contains("mythic"))))
            throw new IllegalStateException("Unresolved Mythic lifecycle data");
        return id;
    }
    private static boolean suitable(Mob mob,Location at) {
        World w = at.getWorld();
        if (w==null || !w.getWorldBorder().isInside(at) || at.getY()<w.getMinHeight()+1 || at.getY()+mob.getHeight()>=w.getMaxHeight()
            || !w.isChunkLoaded(at.getBlockX()>>4,at.getBlockZ()>>4)) return false;
        double half = Math.max(.3,mob.getWidth()/2);
        if (half>8 || mob.getHeight()>16) return false;
        for (int x=(int)Math.floor(at.getX()-half);x<=Math.floor(at.getX()+half);x++) {
            for (int z=(int)Math.floor(at.getZ()-half);z<=Math.floor(at.getZ()+half);z++) {
                var floor = w.getBlockAt(x,at.getBlockY()-1,z);
                if (!w.isChunkLoaded(x>>4,z>>4) || floor.isPassable() || floor.isLiquid()
                    || Set.of(Material.MAGMA_BLOCK,Material.CACTUS,Material.CAMPFIRE,Material.SOUL_CAMPFIRE).contains(floor.getType())) return false;
                for (int y=at.getBlockY();y<=Math.floor(at.getY()+mob.getHeight());y++) {
                    var block = w.getBlockAt(x,y,z);
                    if (!block.isPassable() || block.isLiquid() || Set.of(Material.FIRE,Material.SOUL_FIRE,Material.WITHER_ROSE,
                        Material.SWEET_BERRY_BUSH,Material.POWDER_SNOW).contains(block.getType())) return false;
                }
            }
        }
        return true;
    }

    @EventHandler(priority=EventPriority.LOWEST)
    public void added(EntityAddToWorldEvent e) { if (enabled && e.getEntity() instanceof Mob mob) guard(mob); }
    private void guard(Mob mob) {
        try {
            if (store==null) throw new IllegalStateException("Journal unavailable");
            CaptureStore.Capture source = store.source(mob.getUniqueId().toString());
            if (source!=null) {
                freeze(mob); models.destroy(mob); mob.remove();
                if (mob.isValid()) throw new IllegalStateException("Stale source removal rejected");
                // EntityAddToWorld can run inside chunk loading: flush only after the load callbacks finish.
                Bukkit.getScheduler().runTask(plugin,() -> {
                    try {
                        models.destroy(mob); // also cleans attachments another load listener created after our removal
                        mob.getWorld().save();
                        if (source.state()==CaptureStore.State.PREPARED) store.captured(source.id());
                    } catch (Exception | LinkageError failure) { warn(failure); }
                });
                frozen.remove(mob.getUniqueId()); return;
            }
            CaptureStore.Attempt a = store.target(mob.getUniqueId().toString());
            if (a==null) { thawFlags(mob); return; }
            switch (a.state()) {
                case "FAILED" -> { models.destroy(mob); mob.remove(); frozen.remove(mob.getUniqueId()); }
                case "RELEASED" -> {
                    if (!server.equals(a.server())) { freeze(mob); return; }
                    // Existing entities keep their current health/name/etc.; only quarantine flags are restored.
                    if (mob.getPersistentDataContainer().has(CaptureItems.FROZEN))
                        thaw(mob,CapturePayload.decode(Objects.requireNonNull(store.capture(a.capture())).payload()));
                }
                default -> freeze(mob);
            }
        } catch (Exception | LinkageError e) { freeze(mob); warn(e); }
    }
    private void freeze(Mob mob) {
        var pdc = mob.getPersistentDataContainer();
        if (!pdc.has(CaptureItems.FROZEN)) {
            int flags = (mob.hasAI()?1:0) | (mob.isInvulnerable()?2:0) | (mob.isSilent()?4:0) | (mob.hasGravity()?8:0)
                | (mob.isPersistent()?16:0) | (mob.getRemoveWhenFarAway()?32:0);
            pdc.set(CaptureItems.FROZEN,PersistentDataType.INTEGER,flags);
        }
        frozen.add(mob.getUniqueId()); CapturePayload.quarantine(mob);
    }
    private void thawFlags(Mob mob) {
        Integer flags = mob.getPersistentDataContainer().get(CaptureItems.FROZEN,PersistentDataType.INTEGER);
        if (flags!=null) {
            mob.setAI((flags&1)!=0); mob.setInvulnerable((flags&2)!=0); mob.setSilent((flags&4)!=0); mob.setGravity((flags&8)!=0);
            mob.setPersistent((flags&16)!=0); mob.setRemoveWhenFarAway((flags&32)!=0);
            mob.getPersistentDataContainer().remove(CaptureItems.FROZEN);
        }
        frozen.remove(mob.getUniqueId());
    }
    private void thaw(Mob mob,CapturePayload data) { thawFlags(mob); data.activate(mob); }
    private boolean frozen(Entity e) { return enabled && (frozen.contains(e.getUniqueId()) || e.getPersistentDataContainer().has(CaptureItems.FROZEN)); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void damage(EntityDamageEvent e) { if (frozen(e.getEntity())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void damageBy(EntityDamageByEntityEvent e) { if (frozen(e.getDamager())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void breed(EntityBreedEvent e) { if (frozen(e.getMother()) || frozen(e.getFather())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void move(EntityMoveEvent e) { if (frozen(e.getEntity())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void teleport(EntityTeleportEvent e) { if (frozen(e.getEntity())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void drops(EntityDropItemEvent e) { if (frozen(e.getEntity())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void pickup(EntityPickupItemEvent e) { if (frozen(e.getEntity())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void transform(EntityTransformEvent e) { if (frozen(e.getEntity())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void enter(EntityEnterBlockEvent e) { if (frozen(e.getEntity())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.LOWEST)
    public void death(EntityDeathEvent e) {
        if (!frozen(e.getEntity())) return;
        e.setCancelled(true); e.getDrops().clear(); e.setDroppedExp(0);
    }
    @EventHandler
    public void quit(PlayerQuitEvent e) { ticks.remove(e.getPlayer().getUniqueId()); }

    /** ME's packet-only hitboxes may bypass Bukkit's entity interaction event. */
    @SuppressWarnings("unchecked")
    private void registerModelEvent() {
        Plugin me = Bukkit.getPluginManager().getPlugin("ModelEngine");
        if (me==null || !me.isEnabled()) return;
        try {
            Class<? extends Event> type = (Class<? extends Event>)Class.forName("com.ticxo.modelengine.api.events.BaseEntityInteractEvent",true,me.getClass().getClassLoader());
            Bukkit.getPluginManager().registerEvent(type,this,EventPriority.HIGHEST,(listener,event) -> {
                if (event instanceof Cancellable c && c.isCancelled()) return;
                try {
                    Object action = type.getMethod("getAction").invoke(event);
                    if (!action.toString().equals("INTERACT") && !action.toString().equals("INTERACT_ON")) return;
                    if (type.getMethod("getSlot").invoke(event)!=EquipmentSlot.HAND) return;
                    Object base = type.getMethod("getBaseEntity").invoke(event);
                    Entity entity = (Entity)base.getClass().getMethod("getOriginal").invoke(base);
                    if (frozen(entity)) return;
                    Player player = (Player)type.getMethod("getPlayer").invoke(event);
                    handle(player,entity,null,() -> { if (event instanceof Cancellable c) c.setCancelled(true); });
                } catch (Exception | LinkageError failure) { warn(failure); }
            },plugin,true);
        } catch (Exception | LinkageError failure) { warn(failure); }
    }

    private void warn(Throwable e) {
        if (System.currentTimeMillis()-lastWarning>10000) {
            lastWarning=System.currentTimeMillis(); plugin.getLogger().warning("mob_capture: " + e);
        }
    }

    /** Console recovery never confirms an uncertain spawn; it removes it before retry. */
    public void recover(String id) throws Exception {
        if (!enabled || store==null) throw new IllegalStateException("Journal unavailable");
        CaptureStore.Capture row = Objects.requireNonNull(store.capture(id),"Unknown capture");
        if (row.state()==CaptureStore.State.PREPARED) {
            if (!server.equals(row.server())) throw new IllegalStateException("Run on source server " + row.server());
            World world = Objects.requireNonNull(Bukkit.getWorld(row.world()),"Source world unavailable");
            world.getChunkAt(row.x(),row.z()).load();
            Entity entity = Bukkit.getEntity(UUID.fromString(row.source()));
            if (entity!=null) {
                if (!(entity instanceof Mob mob)) throw new IllegalStateException("Source UUID is not a Mob");
                World actual=mob.getWorld();
                freeze(mob); models.destroy(mob); mob.remove();
                if (mob.isValid()) throw new IllegalStateException("Source cleanup rejected");
                if (!actual.equals(world)) actual.save();
                frozen.remove(mob.getUniqueId());
            }
            world.save(); store.captured(id);
        } else if (row.state()==CaptureStore.State.RELEASING) {
            CaptureStore.Attempt a = Objects.requireNonNull(store.operation(row.operation()),"Attempt missing");
            if (!server.equals(a.server())) throw new IllegalStateException("Run on target server " + a.server());
            World world = Objects.requireNonNull(Bukkit.getWorld(a.world()),"Target world unavailable");
            world.getChunkAt(a.x(),a.z()).load();
            Entity entity = Bukkit.getEntity(UUID.fromString(a.target()));
            if (entity!=null) {
                if (!(entity instanceof Mob mob)) throw new IllegalStateException("Target UUID is not a Mob");
                World actual=mob.getWorld();
                freeze(mob); models.destroy(mob); mob.remove();
                if (mob.isValid()) throw new IllegalStateException("Target cleanup rejected");
                if (!actual.equals(world)) actual.save();
                frozen.remove(mob.getUniqueId());
            }
            world.save(); store.failed(id,a.id());
        }
    }

    public String status(String id) throws Exception {
        if (store==null) throw new IllegalStateException("Journal unavailable");
        CaptureStore.Capture c = Objects.requireNonNull(store.capture(id),"Unknown capture");
        CaptureStore.Attempt a = c.operation()==null ? null : store.operation(c.operation());
        return c.id()+" state="+c.state()+" ball="+c.ball()+" owner="+c.owner()+" source="+c.server()+"/"+c.world()
            +" chunk="+c.x()+","+c.z()+ (a==null ? "" : " target="+a.server()+"/"+a.world()+" uuid="+a.target()+" operation="+a.id());
    }

    /** Restore a lost reference; copies share the same SQL generation and cannot duplicate a spawn. */
    public void returnBall(String captureId,Player recipient) throws Exception {
        if (store==null || !network.ready(recipient)) throw new IllegalStateException("Journal/session unavailable");
        CaptureStore.Capture c = Objects.requireNonNull(store.capture(captureId),"Unknown capture");
        CaptureStore.Ball b = Objects.requireNonNull(store.ball(c.ball()),"Ball missing");
        if (!c.owner().equals(recipient.getUniqueId().toString())) throw new IllegalStateException("Recipient must be original catcher");
        Mechanics mechanics = plugin.getMechanics().get(b.profile());
        if (mechanics==null || mechanics.getMobCaptureMechanic()==null || NexoItems.itemFromId(b.profile())==null)
            throw new IllegalStateException("Ball profile unavailable");
        int slot = recipient.getInventory().firstEmpty();
        if (slot<0) throw new IllegalStateException("Inventory full");
        ItemStack item = NexoItems.itemFromId(b.profile()).build(); item.setAmount(1);
        recipient.getInventory().setItem(slot,CaptureItems.reconcile(item,b,mechanics.getMobCaptureMechanic().limits()));
        recipient.saveData();
    }
}
