package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** Shared area/native-single completion receipt. Fired once after removal, before seed reservation/delivery closes. */
public final class AreaHarvestEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    private final HarvestContext context;
    public AreaHarvestEvent(HarvestContext context) { this.context = context; }
    public HarvestContext context() { return context; }
    @Override public @NotNull HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
