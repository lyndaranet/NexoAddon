package zone.vao.nexoAddon.items.storage;

import com.nexomc.nexo.api.NexoItems;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.jspecify.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.ContainerSortMechanic;
import zone.vao.nexoAddon.items.mechanics.DropFilter;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;
import zone.vao.nexoAddon.items.mechanics.UniqueId;
import zone.vao.nexoAddon.items.storage.ItemStorageCodec.Read;

/**
 * Item-Speicher: die Einfüge-API für andere Mechanics ({@link #insert}, {@link #targets}) und das Öffnen der
 * Ansicht ({@link #open}). Alles läuft auf dem Thread, dem das Spielerinventar gehört.
 *
 * <p>Der Inhalt eines Speichers lebt im PDC seines Items. Im Arbeitsspeicher steht ein Zustand pro Spieler und
 * Item-UUID nur zwischen einer Änderung und dem Zurückschreiben (höchstens ein Schreibvorgang pro Tick und
 * Spieler, nicht pro aufgesammeltem Item) und solange die Ansicht offen ist. Danach wird er verworfen und beim
 * nächsten Zugriff frisch aus dem Item gelesen, sodass ein verschobenes oder von jemand anderem geänderten Item nie
 * mit einem veralteten Zustand überschrieben wird. Pro Item-UUID gibt es höchstens eine offene Ansicht.
 */
public final class ItemStorage {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    /** Plant Arbeit für den nächsten Tick im Bereich des Spielers (in Produktion FoliaLib). */
    public interface Scheduling {
        void nextTick(Player player, Runnable task);
    }

    /** Ergebnis von {@link #open}. */
    public enum OpenResult { OPENED, BUSY, DENIED, EMPTY, INVALID, UNREADABLE }

    /** Identifiziert die Ansicht über das Inventar-Holder-Objekt, nie über den Titel. */
    public static final class View implements InventoryHolder {
        private final UUID itemId;
        private @Nullable Inventory inventory;

        View(final UUID itemId) {
            this.itemId = itemId;
        }

        public UUID itemId() {
            return itemId;
        }

        @Override
        public Inventory getInventory() {
            return java.util.Objects.requireNonNull(inventory);
        }
    }

    private static final class State {
        final UUID itemId;
        final Inventory inventory;
        final ItemStorageMechanic mechanic;
        boolean dirty;
        boolean viewing;

        State(final UUID itemId, final Inventory inventory, final ItemStorageMechanic mechanic) {
            this.itemId = itemId;
            this.inventory = inventory;
            this.mechanic = mechanic;
        }
    }

    private record Located(int slot, ItemStack stack) {}

    private final Scheduling scheduling;
    private final Map<UUID, Map<UUID, State>> states = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> viewers = new ConcurrentHashMap<>();
    private final Set<UUID> dirtyPlayers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> flushScheduled = ConcurrentHashMap.newKeySet();
    private final Set<UUID> reportedUnreadable = ConcurrentHashMap.newKeySet();

    public ItemStorage(final Scheduling scheduling) {
        this.scheduling = scheduling;
    }

    // ------------------------------------------------------------- Erkennung

    /** Nexo-ID eines Items; in Tests ersetzbar, weil Nexo ohne Server nicht initialisierbar ist. */
    static java.util.function.Function<ItemStack, @Nullable String> ids = NexoItems::idFromItem;

    public static @Nullable ItemStorageMechanic mechanicOf(final @Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        final String id = ids.apply(stack);
        final Mechanics mechanics = id == null ? null : NexoAddon.getInstance().getMechanics().get(id);
        return mechanics == null ? null : mechanics.getItemStorageMechanic();
    }

    public static boolean isStorageItem(final @Nullable ItemStack stack) {
        return mechanicOf(stack) != null;
    }

    /** Ein Speicher-Item selbst oder ein Shulker/Bündel, das eines enthält (kein Verschachteln). */
    public static boolean holdsStorageItem(final @Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (isStorageItem(stack)) {
            return true;
        }
        final ItemMeta meta = stack.getItemMeta();
        if (meta instanceof BlockStateMeta block && block.hasBlockState()
            && block.getBlockState() instanceof org.bukkit.block.Container container) {
            for (final ItemStack inner : container.getInventory().getContents()) {
                if (isStorageItem(inner)) return true;
            }
        }
        if (meta instanceof BundleMeta bundle) {
            for (final ItemStack inner : bundle.getItems()) {
                if (isStorageItem(inner)) return true;
            }
        }
        return false;
    }

    /** Darf der Stack in diesen Speicher: kein Speicher-Item (auch nicht verpackt) und der Filter erlaubt ihn. */
    public static boolean acceptable(final @Nullable ItemStorageMechanic mechanic, final @Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return true;
        }
        return !holdsStorageItem(stack) && (mechanic == null || DropFilter.allows(mechanic.filter(), stack));
    }

    // -------------------------------------------------------------- Einfügen

    /** Fügt in das erste passende Speicher-Item des Spielers ein; der Rest ({@code null} = alles) bleibt beim Aufrufer. */
    public @Nullable ItemStack insert(final Player player, final ItemStack stack) {
        final Targets targets = targets(player);
        final ItemStack rest = targets.insert(stack);
        targets.flush();
        return rest;
    }

    /** Sucht die Speicher-Items erst beim ersten Einfügen, damit ein Magnet-Durchlauf ohne Drops nichts kostet. */
    public Targets targets(final Player player) {
        return new Targets(player);
    }

    public final class Targets {
        private final Player player;
        private @Nullable List<State> candidates;

        private Targets(final Player player) {
            this.player = player;
        }

        /** Schreibt alles Eingefügte sofort in die Items zurück; am Ende jedes Durchlaufs aufrufen. */
        public void flush() {
            if (candidates != null) ItemStorage.this.flush(player);
        }

        /** Gibt es überhaupt ein Speicher-Item, das einsammeln darf. */
        public boolean available() {
            return !candidates().isEmpty();
        }

        /** @return der Rest, der nicht (mehr) passte, oder {@code null}, wenn alles aufgenommen wurde */
        public @Nullable ItemStack insert(final ItemStack stack) {
            if (stack.isEmpty() || stack.getAmount() <= 0) {
                return null;
            }
            if (holdsStorageItem(stack)) {
                return stack;
            }
            ItemStack rest = stack;
            for (final State state : candidates()) {
                if (!DropFilter.allows(state.mechanic.filter(), rest)) {
                    continue;
                }
                final ItemStack left = StorageSlots.insert(slots(state.inventory), ContainerSortMechanic.STACKS, rest);
                if (left == null || left.getAmount() != rest.getAmount()) {
                    markDirty(player, state);
                }
                if (left == null) {
                    return null;
                }
                rest = left;
            }
            return rest;
        }

        private List<State> candidates() {
            if (candidates == null) {
                candidates = new ArrayList<>();
                final ItemStack[] contents = player.getInventory().getContents();
                for (final ItemStack stack : contents) {
                    final ItemStorageMechanic mechanic = mechanicOf(stack);
                    if (mechanic == null || stack.getAmount() != 1 || !mayInsert(player, mechanic)
                        || occurrences(contents, player.getItemOnCursor(), UniqueId.of(stack)) != 1) {
                        continue; // a duplicated id could be written back into the wrong item
                    }
                    final State state = stateFor(player, stack, mechanic);
                    if (state != null) candidates.add(state);
                }
            }
            return candidates;
        }
    }

    private static int occurrences(final ItemStack[] contents, final ItemStack cursor, final @Nullable UUID id) {
        if (id == null) {
            return 0;
        }
        int count = id.equals(UniqueId.of(cursor)) ? 1 : 0;
        for (final ItemStack stack : contents) {
            if (stack != null && id.equals(UniqueId.of(stack))) count++;
        }
        return count;
    }

    /** Welt und Recht gelten auch für das stille Einfügen; {@code requires} und Meldungen bleiben dem Öffnen. */
    private static boolean mayInsert(final Player player, final ItemStorageMechanic mechanic) {
        return mechanic.limits().isAllowedAt(player, player.getLocation())
            && (mechanic.permission() == null || player.hasPermission(mechanic.permission()));
    }

    private static StorageSlots.Slots<ItemStack> slots(final Inventory inventory) {
        return new StorageSlots.Slots<>() {
            public int size() { return inventory.getSize(); }
            public @Nullable ItemStack get(final int slot) { return inventory.getItem(slot); }
            public void set(final int slot, final @Nullable ItemStack stack) { inventory.setItem(slot, stack); }
        };
    }

    // ---------------------------------------------------------------- Öffnen

    public OpenResult open(final Player player, final ItemStack held, final ItemStorageMechanic mechanic) {
        if (held.getAmount() != 1) {
            return OpenResult.INVALID;
        }
        final UUID itemId = UniqueId.ensure(held);
        if (itemId == null || locate(player, itemId) == null) {
            return OpenResult.INVALID;
        }
        if (!mechanic.limits().isAllowedFor(player)
            || (mechanic.permission() != null && !player.hasPermission(mechanic.permission()))) {
            return OpenResult.DENIED;
        }
        if (viewers.containsKey(itemId)) {
            return OpenResult.BUSY;
        }
        final ItemStack used = held.clone();
        if (mechanic.limits().tryUse(used) == MechanicLimits.UseResult.EMPTY) {
            return OpenResult.EMPTY;
        }
        final State state = stateFor(player, held, mechanic);
        if (state == null) {
            return OpenResult.UNREADABLE;
        }
        if (viewers.putIfAbsent(itemId, player.getUniqueId()) != null) {
            return OpenResult.BUSY;
        }
        state.viewing = true;
        if (player.openInventory(state.inventory) == null) {
            state.viewing = false;
            viewers.remove(itemId, player.getUniqueId());
            retire(player, state);
            return OpenResult.DENIED;
        }
        if (mechanic.limits().hasUses()) {
            player.getInventory().setItemInMainHand(used);
        }
        return OpenResult.OPENED;
    }

    /** Die Ansicht wurde geschlossen (vom Spieler, vom Server oder durch einen Wechsel): Inhalt zurückschreiben. */
    public void closed(final Player player, final Inventory inventory) {
        if (!(inventory.getHolder() instanceof View view)) {
            return;
        }
        viewers.remove(view.itemId, player.getUniqueId());
        final State state = state(player, view.itemId);
        if (state != null) {
            state.viewing = false;
            state.dirty = true;
            flush(player);
        }
    }

    // ------------------------------------------------------- Zustand/Schreiben

    /** Merkt die Änderung vor und schreibt höchstens einmal im nächsten Tick zurück. */
    private void markDirty(final Player player, final State state) {
        state.dirty = true;
        dirtyPlayers.add(player.getUniqueId());
        scheduleFlush(player);
    }

    /** Auch ein nur gelesener Zustand wird im nächsten Tick verworfen, damit er nie veraltet übrig bleibt. */
    private void scheduleFlush(final Player player) {
        final UUID uuid = player.getUniqueId();
        if (flushScheduled.add(uuid)) {
            scheduling.nextTick(player, () -> {
                flushScheduled.remove(uuid);
                flush(player);
            });
        }
    }

    /** Für den Listener: die Ansicht wurde bedient, der Inhalt muss nachgezogen werden. */
    public void viewTouched(final Player player, final View view) {
        final State state = state(player, view.itemId);
        if (state != null) markDirty(player, state);
    }

    /** Schreibt alle ausstehenden Zustände des Spielers in ihre Items und verwirft die, deren Ansicht zu ist. */
    public void flush(final Player player) {
        final UUID uuid = player.getUniqueId();
        final Map<UUID, State> mine = states.get(uuid);
        dirtyPlayers.remove(uuid);
        if (mine == null) {
            return;
        }
        for (final Iterator<State> it = mine.values().iterator(); it.hasNext(); ) {
            final State state = it.next();
            if (state.dirty) {
                final Located located = locate(player, state.itemId);
                if (located != null && writeInto(located.stack(), state)) {
                    if (located.slot() >= 0) player.getInventory().setItem(located.slot(), located.stack());
                    else player.setItemOnCursor(located.stack());
                    state.dirty = false;
                } else if (state.viewing) {
                    // The item is not (yet) here, e.g. mid-move: keep the view's content and retry on the next change.
                    dirtyPlayers.add(uuid);
                    continue;
                } else {
                    NexoAddon.getInstance().getLogger().warning("item_storage: storage item " + state.itemId
                        + " of " + player.getName() + " is gone, its pending content could not be written back");
                }
            }
            if (!state.viewing) it.remove();
        }
        if (mine.isEmpty()) states.remove(uuid);
    }

    /** Beim Verlassen des Servers: alles zurückschreiben und alle Sperren des Spielers lösen. */
    public void release(final Player player) {
        final Map<UUID, State> mine = states.get(player.getUniqueId());
        if (mine != null) {
            mine.values().forEach(state -> {
                state.viewing = false;
                state.dirty = true;
            });
            flush(player);
        }
        viewers.values().removeIf(player.getUniqueId()::equals);
        flushScheduled.remove(player.getUniqueId());
        reportedUnreadable.clear();
    }

    /** Beim Tod: Der Inhalt muss auch in die bereits kopierten Drops, sonst überlebt der alte Stand. */
    public void died(final Player player, final List<ItemStack> drops) {
        final Map<UUID, State> mine = states.get(player.getUniqueId());
        if (mine == null) {
            return;
        }
        for (final ItemStack drop : drops) {
            final UUID id = UniqueId.of(drop);
            final State state = id == null ? null : mine.get(id);
            if (state != null) writeInto(drop, state);
        }
        release(player);
    }

    /** Beim Wegwerfen: Der Inhalt wandert in den Drop, der Zustand und eine offene Ansicht enden. */
    public void dropped(final Player player, final org.bukkit.entity.Item entity) {
        final ItemStack stack = entity.getItemStack();
        final UUID id = UniqueId.of(stack);
        final State state = id == null ? null : state(player, id);
        if (state == null) {
            return;
        }
        if (writeInto(stack, state)) entity.setItemStack(stack);
        state.dirty = false;
        if (state.viewing) {
            state.viewing = false;
            viewers.remove(id, player.getUniqueId());
            scheduling.nextTick(player, player::closeInventory);
        }
        retire(player, state);
    }

    /** Das Speicher-Item der offenen Ansicht hat den Slot verlassen: Ansicht schließen. */
    public void itemLeft(final Player player, final UUID itemId) {
        final State state = state(player, itemId);
        if (state != null && state.viewing) {
            // Next tick: a legitimate move within the inventory has put the item back by then.
            scheduling.nextTick(player, () -> {
                if (locate(player, itemId) == null) player.closeInventory();
            });
        }
    }

    /** Die Regeln des Speichers hinter der Ansicht; {@code null}, wenn der Zustand fehlt (dann Ansicht schließen). */
    public @Nullable ItemStorageMechanic mechanic(final Player player, final View view) {
        final State state = state(player, view.itemId);
        return state == null ? null : state.mechanic;
    }

    /** Für {@code onDisable}: alles zurückschreiben und offene Ansichten schließen. */
    public void close() {
        for (final UUID uuid : new ArrayList<>(states.keySet())) {
            final Player player = Bukkit.getPlayer(uuid);
            if (player == null) continue;
            final boolean viewing = viewers.containsValue(uuid);
            release(player);
            if (viewing) player.closeInventory();
        }
        states.clear();
        viewers.clear();
        dirtyPlayers.clear();
        flushScheduled.clear();
    }

    /** Das Item, das die Ansicht gerade trägt, im Inventar oder am Cursor; {@code null}, wenn es weg ist. */
    public @Nullable ItemStack locateStack(final Player player, final UUID itemId) {
        final Located located = locate(player, itemId);
        return located == null ? null : located.stack();
    }

    private @Nullable Located locate(final Player player, final UUID itemId) {
        // Ambiguous (the id exists twice, e.g. a split stack or a creative clone): never guess which one to write.
        final ItemStack[] contents = player.getInventory().getContents();
        Located found = null;
        for (int slot = 0; slot < contents.length; slot++) {
            if (contents[slot] != null && itemId.equals(UniqueId.of(contents[slot])) && isStorageItem(contents[slot])) {
                if (found != null) return null;
                found = new Located(slot, contents[slot]);
            }
        }
        final ItemStack cursor = player.getItemOnCursor();
        if (itemId.equals(UniqueId.of(cursor)) && isStorageItem(cursor)) {
            return found != null ? null : new Located(-1, cursor);
        }
        return found;
    }

    private boolean writeInto(final ItemStack stack, final State state) {
        final ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return false;
        }
        ItemStorageCodec.write(meta.getPersistentDataContainer(), state.inventory.getContents(), ItemStorageCodec.PAPER);
        return stack.setItemMeta(meta);
    }

    private @Nullable State state(final Player player, final UUID itemId) {
        final Map<UUID, State> mine = states.get(player.getUniqueId());
        return mine == null ? null : mine.get(itemId);
    }

    private void retire(final Player player, final State state) {
        final Map<UUID, State> mine = states.get(player.getUniqueId());
        if (mine != null && !state.viewing) {
            mine.remove(state.itemId);
            if (mine.isEmpty()) states.remove(player.getUniqueId());
        }
    }

    /** Vorhandener Zustand oder frisch aus dem Item gelesen; {@code null}, wenn das Item nicht lesbar ist. */
    private @Nullable State stateFor(final Player player, final ItemStack stack, final ItemStorageMechanic mechanic) {
        final UUID itemId = UniqueId.ensure(stack);
        if (itemId == null) {
            return null;
        }
        final State present = state(player, itemId);
        if (present != null) {
            return present;
        }
        final ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return null;
        }
        final Read read = ItemStorageCodec.read(meta.getPersistentDataContainer(), ItemStorageCodec.PAPER,
            ItemStorageMechanic.MAX_SLOTS);
        if (read instanceof Read.Unreadable unreadable) {
            if (reportedUnreadable.add(itemId)) {
                NexoAddon.getInstance().getLogger().warning("item_storage: " + itemId + " of " + player.getName()
                    + " cannot be read (" + unreadable.reason() + "); the item is left untouched");
            }
            return null;
        }
        final ItemStack[] items = read instanceof Read.Contents contents ? contents.items() : new ItemStack[0];
        final int size = Math.min(ItemStorageMechanic.MAX_SLOTS, Math.max(mechanic.slots(), (items.length + 8) / 9 * 9));
        final View view = new View(itemId);
        final Inventory inventory = Bukkit.createInventory(view, size, MINI.deserialize(mechanic.title()));
        view.inventory = inventory;
        for (int i = 0; i < items.length; i++) {
            if (items[i] != null && !items[i].isEmpty()) inventory.setItem(i, items[i]);
        }
        final State state = new State(itemId, inventory, mechanic);
        states.computeIfAbsent(player.getUniqueId(), id -> new ConcurrentHashMap<>()).put(itemId, state);
        scheduleFlush(player);
        return state;
    }
}
