package zone.vao.nexoAddon.utils.placement;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Fired once before a multi-block placement of NexoAddon tools (builder_wand, random_place, area_plant). Handlers
 * may cancel it or remove entries from {@link #getPlacements()}; added entries are ignored. The service validates
 * the remaining list again afterwards.
 */
public final class AddonMultiPlaceEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final String tool;
    private final List<Placement> placements;
    private boolean cancelled;

    AddonMultiPlaceEvent(Player player, String tool, List<Placement> placements) {
        this.player = player;
        this.tool = tool;
        this.placements = placements;
    }

    public Player getPlayer() { return player; }
    /** Mechanic key that triggered the placement, e.g. {@code builder_wand}. */
    public String getTool() { return tool; }
    /** Mutable: remove entries to veto single positions. */
    public List<Placement> getPlacements() { return placements; }
    @Override public boolean isCancelled() { return cancelled; }
    @Override public void setCancelled(boolean cancel) { this.cancelled = cancel; }
    @Override public @NotNull HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
