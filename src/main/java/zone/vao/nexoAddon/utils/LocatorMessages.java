package zone.vao.nexoAddon.utils;

import org.bukkit.entity.Player;

/** Block-Locator-Nachrichten (Chat): übersetzt die Himmelsrichtung und delegiert an {@link Messages}. */
public final class LocatorMessages {
    private static final String[] DIRECTIONS =
        {"south", "south_west", "west", "north_west", "north", "north_east", "east", "south_east"};

    private LocatorMessages() {}

    public static String directionKey(double dx, double dz) {
        if (Math.abs(dx) < 0.0001 && Math.abs(dz) < 0.0001) return "here";
        return DIRECTIONS[Math.floorMod((int) Math.round(Math.atan2(-dx, dz) / (Math.PI / 4)), 8)];
    }

    /** Returns true only after a non-blank result was successfully sent. Billing depends on this. */
    public static boolean send(Player player, String name, Object... args) {
        if (name.equals("found")) {
            args = args.clone();
            args[0] = Messages.text(player, "block_locator.direction." + args[0]);
        }
        return Messages.chat(player, "block_locator." + name, args);
    }
}
