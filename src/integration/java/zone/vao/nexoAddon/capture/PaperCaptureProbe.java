package zone.vao.nexoAddon.capture;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Sheep;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.h2.jdbcx.JdbcDataSource;

/** Opt-in, isolated REAL Paper probe. It does not load NexoAddon, DBM or HuskSync, nor production config. */
public final class PaperCaptureProbe extends JavaPlugin implements Listener {
    private CaptureStore store;
    private org.h2.tools.Server database;
    private final ModelEngineCapture models=new ModelEngineCapture();
    private final String role=System.getProperty("probe.role","a");
    private final Path shared=Path.of(System.getProperty("probe.shared"));
    private final String model=System.getProperty("probe.model","");
    private boolean prepared,ran,summary;
    private static final NamespacedKey TEST=new NamespacedKey("captureprobe","test");
    private CaptureStore.Attempt ownAttempt;
    private static void require(boolean ok,String why) { if(!ok) throw new IllegalStateException(why); }
    private static String uuid() { return UUID.randomUUID().toString(); }

    @Override public void onEnable() {
        getServer().getPluginManager().registerEvents(this,this);
        Bukkit.getScheduler().runTaskTimer(this,() -> {
            try { tick(); }
            catch(Throwable failure) {
                getLogger().log(java.util.logging.Level.SEVERE,"PROBE FAILED",failure);
                try { Files.writeString(shared.resolve(role+".failed"),failure.toString()); } catch(Exception ignored) { }
                Bukkit.getScheduler().cancelTasks(this);
            }
        },80L,1L);
    }
    private void connect() throws Exception {
        if(role.equals("a")) database=org.h2.tools.Server.createTcpServer("-tcpPort","19192","-ifNotExists").start();
        JdbcDataSource ds=new JdbcDataSource();
        ds.setURL("jdbc:h2:tcp://127.0.0.1:19192/mem:captureprobe;MODE=MySQL;DB_CLOSE_DELAY=-1");
        zone.vao.nexoAddon.database.NexoDatabase.init(java.util.logging.Logger.getLogger("probe"),getClass().getClassLoader(),ds); store=new CaptureStore(ds); store.verify();
    }
    private void tick() throws Exception {
        if(Files.exists(shared.resolve("STOP"))) { Bukkit.shutdown(); return; }
        if(!prepared) {
            if(role.equals("b") && !Files.exists(shared.resolve("capture"))) return;
            connect();
            if(role.equals("a")) prepare();
            Files.writeString(shared.resolve(role+".ready"),"ready"); prepared=true;
        }
        Path start=shared.resolve("start");
        if(role.equals("a") && !Files.exists(start) && Files.exists(shared.resolve("b.ready")))
            Files.writeString(start,Long.toString(System.currentTimeMillis()+3000));
        if(!ran && Files.exists(start) && System.currentTimeMillis()>=Long.parseLong(Files.readString(start))) {
            ran=true; race();
        }
        if(role.equals("a") && !summary && Files.exists(shared.resolve("a.result")) && Files.exists(shared.resolve("b.result"))) {
            summary=true;
            String first=Files.readString(shared.resolve("a.result")),second=Files.readString(shared.resolve("b.result"));
            require(!first.equals(second),"Exactly one backend must win");
            var c=store.capture(Files.readString(shared.resolve("capture")));
            require(c.state()==CaptureStore.State.RELEASED,"Not released");
            require(store.ball(c.ball()).remaining()==0,"Last use not debited exactly once");
            actualAbortAndRecovery(c.payload());
            getLogger().info("PROBE PASS two real Paper processes; one spawn; last use; PDC/NBT; spawn cancellation; interrupted release recovery; model="+model);
            Files.writeString(shared.resolve("PASS"),"a="+first+" b="+second+" model="+model);
        }
    }
    private World world() { return Bukkit.getWorlds().getFirst(); }
    private Location target(double x) {
        Location at=new Location(world(),x+.5,100,.5);
        world().getChunkAt(at).load();
        world().getBlockAt(at.getBlockX(),99,0).setType(Material.STONE);
        return at;
    }
    private void prepare() throws Exception {
        Sheep original=world().spawn(target(0),Sheep.class);
        original.setAI(false); original.setColor(DyeColor.RED); original.setBaby(); original.setAgeLock(true);
        original.customName(Component.text("Capture probe")); original.setHealth(5);
        original.getEquipment().setHelmet(new ItemStack(Material.DIAMOND_HELMET));
        original.getPersistentDataContainer().set(TEST,PersistentDataType.STRING,"payload-state");
        if(!model.isEmpty()) {
            Class<?> api=Class.forName("com.ticxo.modelengine.api.ModelEngineAPI");
            Object entity=api.getMethod("createModeledEntity",org.bukkit.entity.Entity.class).invoke(null,original);
            Object binding=api.getMethod("createActiveModel",String.class).invoke(null,model);
            require(binding!=null,"Blueprint not loaded: "+model);
            binding.getClass().getMethod("setScale",double.class).invoke(binding,1.75);
            binding.getClass().getMethod("setDefaultTint",Color.class).invoke(binding,Color.fromRGB(12345));
            binding.getClass().getMethod("setShadowVisible",boolean.class).invoke(binding,false);
            entity.getClass().getMethod("addModel",Class.forName("com.ticxo.modelengine.api.model.ActiveModel"),boolean.class).invoke(entity,binding,true);
            entity.getClass().getMethod("setBaseEntityVisible",boolean.class).invoke(entity,false);
        }
        CapturePayload data=CapturePayload.save(original,models);
        var ball=store.createBall("probe",1,"DESTROY",null);
        var c=new CaptureStore.Capture(uuid(),original.getUniqueId().toString(),ball.id(),0,uuid(),role,"world",0,0,CaptureStore.State.PREPARED,null,data.encode());
        store.prepare(c); models.destroy(original); original.remove(); world().save(); store.captured(c.id());
        Files.writeString(shared.resolve("capture"),c.id());
        // Real ItemStack serialization, including stable foreign PDC and non-stackable component.
        ItemStack item=new ItemStack(Material.SNOWBALL);
        var meta=item.getItemMeta(); meta.setMaxStackSize(1);
        meta.getPersistentDataContainer().set(new NamespacedKey("nexoaddon","capture_id"),PersistentDataType.STRING,c.id());
        meta.getPersistentDataContainer().set(new NamespacedKey("nexoaddon","limits_uses"),PersistentDataType.INTEGER,1);
        item.setItemMeta(meta);
        Files.write(shared.resolve("item"),item.serializeAsBytes());
        getLogger().info("PROBE source snapshot and removal confirmed");
    }
    private void race() throws Exception {
        var c=store.capture(Files.readString(shared.resolve("capture")));
        CapturePayload data=CapturePayload.decode(c.payload());
        Mob detached=data.detached(world(),models);
        checkState((Sheep)detached);
        ItemStack item=ItemStack.deserializeBytes(Files.readAllBytes(shared.resolve("item")));
        require(item.getMaxStackSize()==1,"PDC max stack lost");
        require(c.id().equals(item.getItemMeta().getPersistentDataContainer().get(new NamespacedKey("nexoaddon","capture_id"),PersistentDataType.STRING)),"Cross-process item reference lost");
        Location at=target(role.equals("a")?4:8);
        ownAttempt=new CaptureStore.Attempt(uuid(),c.id(),detached.getUniqueId().toString(),role,"world",0,0,"RELEASING");
        var world=CaptureService.releaseWorld(detached,at,data,models,() -> {});
        boolean won=new CaptureService(store).release(ownAttempt,world);
        require(!new CaptureService(store).release(ownAttempt,world),"Repeated request spawned");
        if(won) {
            checkState((Sheep)detached);
            if(!model.isEmpty()) checkModel(detached);
        }
        Files.writeString(shared.resolve(role+".result"),Boolean.toString(won));
        getLogger().info("PROBE backend="+role+" won="+won+" uuid="+detached.getUniqueId());
    }
    private void checkState(Sheep sheep) {
        require(sheep.getColor()==DyeColor.RED && !sheep.isAdult() && sheep.getAgeLock(),"Variant/age lost");
        require(sheep.getHealth()==5 && Component.text("Capture probe").equals(sheep.customName()),"Name/health lost");
        require(sheep.getEquipment().getHelmet().getType()==Material.DIAMOND_HELMET,"Equipment lost");
        require("payload-state".equals(sheep.getPersistentDataContainer().get(TEST,PersistentDataType.STRING)),"Entity PDC lost");
    }
    private void checkModel(Mob mob) throws Exception {
        Class<?> api=Class.forName("com.ticxo.modelengine.api.ModelEngineAPI");
        Object entity=api.getMethod("getModeledEntity",UUID.class).invoke(null,mob.getUniqueId());
        Map<?,?> bindings=(Map<?,?>)entity.getClass().getMethod("getModels").invoke(entity);
        Object binding=bindings.get(model);
        require(binding!=null,"Binding lost");
        Object scale=binding.getClass().getMethod("getScale").invoke(binding);
        require(Math.abs(((Number)scale.getClass().getMethod("x").invoke(scale)).doubleValue()-1.75)<.001,"Scale lost");
        require(Color.fromRGB(12345).equals(binding.getClass().getMethod("getDefaultTint").invoke(binding)),"Tint lost");
        require(Boolean.FALSE.equals(binding.getClass().getMethod("isShadowVisible").invoke(binding)),"Shadow setting lost");
        require(Boolean.FALSE.equals(entity.getClass().getMethod("isBaseEntityVisible").invoke(entity)),"Base visibility lost");
        getLogger().info("PROBE native ModelEngine binding/scale/tint/shadow/base visibility restored");
    }
    @EventHandler public void cancelProbe(CreatureSpawnEvent e) {
        if("abort".equals(e.getEntity().getPersistentDataContainer().get(TEST,PersistentDataType.STRING))) e.setCancelled(true);
    }
    private void actualAbortAndRecovery(byte[] bytes) throws Exception {
        CapturePayload data=CapturePayload.decode(bytes);
        if(!data.models().ids().isEmpty()) {
            boolean rejected=false;
            try { models.preflight(new ModelEngineCapture.Saved(data.models().version(),Set.of("__missing_capture_model__"),data.models().json())); }
            catch(IllegalStateException missing) { rejected=missing.getMessage().contains("Missing model"); }
            require(rejected,"Missing model was not rejected before spawn");
            getLogger().info("PROBE missing ModelEngine blueprint rejected before spawn");
        }
        var ball=store.createBall("probe",2,"KEEP",null);
        var c=new CaptureStore.Capture(uuid(),uuid(),ball.id(),0,uuid(),role,"world",0,0,CaptureStore.State.PREPARED,null,bytes);
        store.prepare(c); store.captured(c.id());
        Mob aborted=data.detached(world(),models); aborted.getPersistentDataContainer().set(TEST,PersistentDataType.STRING,"abort");
        var op=new CaptureStore.Attempt(uuid(),c.id(),aborted.getUniqueId().toString(),role,"world",0,0,"RELEASING");
        try { new CaptureService(store).release(op,CaptureService.releaseWorld(aborted,target(12),data,models,() -> {})); throw new IllegalStateException("Spawn should abort"); }
        catch(IllegalStateException expected) { require(!aborted.isValid(),"Aborted entity survived"); }
        require(store.capture(c.id()).state()==CaptureStore.State.CAPTURED && store.ball(ball.id()).remaining()==2,"Abort lost capture/uses");
        Mob pending=data.detached(world(),models);
        op=new CaptureStore.Attempt(uuid(),c.id(),pending.getUniqueId().toString(),role,"world",0,0,"RELEASING");
        require(store.reserve(op),"Cannot reserve recovery fixture");
        var actions=CaptureService.releaseWorld(pending,target(16),data,models,() -> {});
        actions.spawn(); actions.attach(); actions.save(); // interruption before terminal SQL commit
        var other=new CaptureStore.Attempt(uuid(),c.id(),uuid(),"other","world",0,0,"RELEASING");
        require(!store.reserve(other),"Uncertain spawn was taken over");
        actions.cleanup(); actions.save(); store.failed(c.id(),op.id());
        require(!pending.isValid() && store.capture(c.id()).state()==CaptureStore.State.CAPTURED,"Recovery failed");
        getLogger().info("PROBE actual spawn cancellation and interrupted release cleanup passed");
    }
    @Override public void onDisable() { if(database!=null) database.stop(); }
}
