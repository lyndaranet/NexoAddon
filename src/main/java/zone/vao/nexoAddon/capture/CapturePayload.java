package zone.vao.nexoAddon.capture;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;

/** Envelope v1. Raw Paper NBT bytes plus native ME SavedData JSON. No Java object deserialization. */
public record CapturePayload(String minecraft, int dataVersion, byte[] entity, ModelEngineCapture.Saved models,
                             boolean ai, boolean invulnerable, boolean silent, boolean gravity) {
    private static final int MAGIC = 0x4C4D4301;
    public static final int MAX_SIZE = 8 * 1024 * 1024;

    @SuppressWarnings("deprecation")
    public static CapturePayload save(Mob mob,ModelEngineCapture models) throws ReflectiveOperationException {
        return new CapturePayload(Bukkit.getMinecraftVersion(), Bukkit.getUnsafe().getDataVersion(),
            Bukkit.getUnsafe().serializeEntity(mob),models.save(mob),mob.hasAI(),mob.isInvulnerable(),mob.isSilent(),mob.hasGravity());
    }

    public void preflight(ModelEngineCapture engine) throws ReflectiveOperationException {
        if (!minecraft.equals(Bukkit.getMinecraftVersion()) || dataVersion != Bukkit.getUnsafe().getDataVersion())
            throw new IllegalStateException("Capture requires the same Minecraft data version");
        engine.preflight(models);
    }

    @SuppressWarnings("deprecation")
    public Mob detached(World world,ModelEngineCapture engine) throws ReflectiveOperationException {
        preflight(engine);
        Entity e = Bukkit.getUnsafe().deserializeEntity(entity,world,false,false);
        if (!(e instanceof Mob mob)) throw new IllegalStateException("Payload is not a Mob");
        engine.detachAutomaticData(e,models);
        return mob;
    }

    public void activate(Mob mob) {
        mob.setAI(ai); mob.setInvulnerable(invulnerable); mob.setSilent(silent); mob.setGravity(gravity);
    }
    public static void quarantine(Mob mob) {
        mob.setAI(false); mob.setInvulnerable(true); mob.setSilent(true); mob.setGravity(false);
        mob.setVelocity(new org.bukkit.util.Vector()); mob.setPersistent(true); mob.setRemoveWhenFarAway(false);
    }

    public byte[] encode() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(MAGIC); out.writeUTF(minecraft); out.writeInt(dataVersion);
            out.writeInt(entity.length); out.write(entity);
            out.writeUTF(models.version()); out.writeInt(models.ids().size());
            for (String id : new java.util.TreeSet<>(models.ids())) out.writeUTF(id);
            byte[] json = models.json().getBytes(StandardCharsets.UTF_8);
            out.writeInt(json.length); out.write(json);
            out.writeBoolean(ai); out.writeBoolean(invulnerable); out.writeBoolean(silent); out.writeBoolean(gravity);
        }
        if (bytes.size() > MAX_SIZE) throw new IOException("Capture exceeds 8 MiB");
        return bytes.toByteArray();
    }

    public static CapturePayload decode(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length > MAX_SIZE) throw new IOException("Invalid capture size");
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (in.readInt() != MAGIC) throw new IOException("Unsupported capture format");
            String minecraft = in.readUTF(); int version = in.readInt();
            byte[] entity = block(in);
            String me = in.readUTF(); int count = in.readInt();
            if (count < 0 || count > 128) throw new IOException("Invalid model count");
            Set<String> ids = new HashSet<>();
            for (int i=0;i<count;i++) if (!ids.add(in.readUTF())) throw new IOException("Duplicate model");
            String json = new String(block(in),StandardCharsets.UTF_8);
            CapturePayload result = new CapturePayload(minecraft,version,entity,new ModelEngineCapture.Saved(me,Set.copyOf(ids),json),
                in.readBoolean(),in.readBoolean(),in.readBoolean(),in.readBoolean());
            if (in.available() != 0) throw new IOException("Trailing capture data");
            return result;
        }
    }
    private static byte[] block(DataInputStream in) throws IOException {
        int size = in.readInt();
        if (size < 0 || size > MAX_SIZE || size > in.available()) throw new IOException("Invalid payload length");
        return in.readNBytes(size);
    }
}
