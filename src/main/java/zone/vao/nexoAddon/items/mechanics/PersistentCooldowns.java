package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Absolute player deadlines survive equipment changes, reconnect and listener replacement. */
final class PersistentCooldowns {
    private PersistentCooldowns() {}

    static NamespacedKey key(String mechanic, String id) {
        return new NamespacedKey("nexoaddon", mechanic + "_cooldown/"
            + UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8)));
    }

    static boolean active(Player player, NamespacedKey key, long now) {
        var pdc = player.getPersistentDataContainer();
        Long until = pdc == null ? null : pdc.get(key, PersistentDataType.LONG);
        if (until != null && now < until) return true;
        if (until != null) pdc.remove(key);
        return false;
    }

    static void start(Player player, NamespacedKey key, long until) {
        player.getPersistentDataContainer().set(key, PersistentDataType.LONG, until);
    }
}
