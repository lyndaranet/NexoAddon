package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.mechanics.InfiniteMechanic.Application;
import zone.vao.nexoAddon.utils.BlockStateAccess;
import zone.vao.nexoAddon.utils.Messages;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.BooleanSupplier;
import java.util.ArrayList;

/**
 * Gemeinsame Basis aller Infinite-Adapter: Nexo-Erkennung am tatsächlich verwendeten Exemplar, Gate (Welt, requires,
 * uses, Stack, Cooldown), Abrechnung auf einer Kopie und Cooldown-Buchung. Die Adapter entscheiden nur, <em>wann</em>
 * gebucht wird (immer genau einmal, am Ereignis, das die Anwendung tatsächlich annimmt) und wie das Ergebnisitem
 * zurückgegeben wird.
 */
final class InfiniteSupport {

    enum Denial { NONE, WORLD, REQUIREMENT, STACK, EMPTY, COOLDOWN, BUSY }

    /** Nexo-ID und Konfiguration eines Items, aufgelöst aus genau dem übergebenen Exemplar. */
    record Resolved(String id, InfiniteMechanic mechanic) {}

    /** Ergebnis einer Abrechnung: {@code exhausted} = es bleibt nichts übrig, sonst das zurückzugebende Exemplar. */
    record Charged(boolean exhausted, ItemStack stack) {}

    interface Messenger { void send(Player player, String key, Object... args); }

    private static volatile InfiniteSupport shared;

    private final Function<ItemStack, String> ids;
    private final Function<String, InfiniteMechanic> mechanics;
    private final LongSupplier clock;
    private final Messenger messenger;
    private final Predicate<ItemStack> hasUseRemainder;
    private final BiPredicate<Player, List<Block>> protection;
    private final Supplier<ItemStack> air;
    private final Map<String, Long> lastUse = new ConcurrentHashMap<>();
    private final Set<String> reserved = ConcurrentHashMap.newKeySet();
    private final Map<Object, String> holds = java.util.Collections.synchronizedMap(new java.util.IdentityHashMap<>());
    private record Completion(Player player, Resolved resolved, long started, BooleanSupplier accepted, Runnable action) {}
    private final Map<UUID, List<Completion>> completions = new ConcurrentHashMap<>();
    private final BiConsumer<Player, Runnable> scheduler;

    InfiniteSupport(Function<ItemStack, String> ids, Function<String, InfiniteMechanic> mechanics, LongSupplier clock,
                    Messenger messenger, Predicate<ItemStack> hasUseRemainder,
                    BiPredicate<Player, List<Block>> protection, Supplier<ItemStack> air) {
        this(ids, mechanics, clock, messenger, hasUseRemainder, protection, air, (player, action) -> action.run());
    }

    InfiniteSupport(Function<ItemStack, String> ids, Function<String, InfiniteMechanic> mechanics, LongSupplier clock,
                    Messenger messenger, Predicate<ItemStack> hasUseRemainder,
                    BiPredicate<Player, List<Block>> protection, Supplier<ItemStack> air,
                    BiConsumer<Player, Runnable> scheduler) {
        this.scheduler = scheduler;
        this.air = air;
        this.ids = ids;
        this.mechanics = mechanics;
        this.clock = clock;
        this.messenger = messenger;
        this.hasUseRemainder = hasUseRemainder;
        this.protection = protection;
    }

    /** Eine Instanz für alle Adapter, damit der Cooldown pfadübergreifend gilt. */
    static InfiniteSupport shared() {
        InfiniteSupport support = shared;
        if (support == null) {
            synchronized (InfiniteSupport.class) {
                support = shared;
                if (support == null) {
                    shared = support = new InfiniteSupport(NexoItems::idFromItem, id -> {
                        var mechanic = NexoAddon.getInstance().getMechanics().get(id);
                        return mechanic == null ? null : mechanic.getInfiniteMechanic();
                    }, System::currentTimeMillis, Messages::send,
                        item -> item.getData(DataComponentTypes.USE_REMAINDER) != null, BlockStateAccess::mayModify,
                        () -> new ItemStack(Material.AIR), (player, action) -> NexoAddon.getInstance().getFoliaLib()
                            .getScheduler().runAtEntityLater(player, task -> action.run(), 1L));
                }
            }
        }
        return support;
    }

    // ------------------------------------------------------------- Erkennung

    /** Mechanic des Exemplars, wenn es ein Nexo-Item mit einem der gewünschten Pfade ist und das Material passt. */
    @Nullable
    Resolved resolve(@Nullable ItemStack stack, Application... wanted) {
        if (stack == null || InfiniteMechanic.isAir(stack.getType())) return null;
        String id = ids.apply(stack);
        if (id == null) return null;
        InfiniteMechanic mechanic = mechanics.apply(id);
        if (mechanic == null) return null;
        Set<Application> accepted = EnumSet.noneOf(Application.class);
        accepted.addAll(List.of(wanted));
        if (!accepted.contains(mechanic.application())
            || !InfiniteMechanic.accepts(mechanic.application(), stack.getType())) return null;
        return new Resolved(id, mechanic);
    }

    static boolean creative(Player player) {
        return player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR;
    }

    boolean mayModify(Player player, Block block) {
        return protection.test(player, List.of(block));
    }

    void send(Player player, String key, Object... args) {
        messenger.send(player, key, args);
    }

    // ------------------------------------------------------------------ Gate

    /**
     * Prüft Welt, Voraussetzung, Stack, Nutzungen und Cooldown und meldet die Ablehnung dem Spieler. Ändert nichts
     * am Item; ein abgelehnter Versuch kostet weder Nutzung noch Cooldown und darf das Item nicht verbrauchen.
     */
    Denial check(Player player, ItemStack stack, Resolved resolved) {
        InfiniteMechanic mechanic = resolved.mechanic();
        MechanicLimits limits = mechanic.limits();
        if (!limits.isAllowed(player.getWorld())) {
            messenger.send(player, "infinite.world");
            return Denial.WORLD;
        }
        if (!limits.isAllowedFor(player)) {
            messenger.send(player, "infinite.requirement");
            return Denial.REQUIREMENT;
        }
        boolean remainder = mechanic.application() == Application.CONSUMABLE && stack.getAmount() > 1
            && hasUseRemainder.test(stack);
        if (stack.getAmount() != 1 && (limits.hasUses() || remainder || mechanic.application() == Application.BUCKET)) {
            messenger.send(player, "infinite.stack");
            return Denial.STACK;
        }
        if (limits.hasUses() && remainingUses(stack, resolved) <= 0) {
            messenger.send(player, "infinite.empty");
            return Denial.EMPTY;
        }
        if (reserved.contains(key(player, resolved))) {
            messenger.send(player, "infinite.busy");
            return Denial.BUSY;
        }
        long remaining = remainingMillis(player, resolved);
        if (remaining > 0) {
            messenger.send(player, "infinite.cooldown", (remaining + 999) / 1000);
            return Denial.COOLDOWN;
        }
        return Denial.NONE;
    }

    // ------------------------------------------------------------ Abrechnung

    /** Zieht auf einer Kopie eine Nutzung ab. Das Original bleibt unverändert, bis der Adapter das Ergebnis anwendet. */
    Charged charge(Resolved resolved, ItemStack original) {
        ItemStack copy = original.clone();
        migrateLegacy(copy, resolved);
        resolved.mechanic().limits().tryUse(copy);
        return new Charged(copy.getAmount() <= 0, copy);
    }

    /** Bucht den Cooldown; genau einmal je angenommener Anwendung aufzurufen. */
    void book(Player player, Resolved resolved) {
        bookAt(player, resolved, clock.getAsLong());
    }

    private void bookAt(Player player, Resolved resolved, long started) {
        if (resolved.mechanic().cooldownSeconds() > 0) lastUse.put(key(player, resolved),
            started + resolved.mechanic().cooldownSeconds() * 1000L);
    }

    boolean reserve(Player player, Resolved resolved) { return reserved.add(key(player, resolved)); }
    void release(Player player, Resolved resolved) { reserved.remove(key(player, resolved)); }

    /** Reserve before other listeners can recursively dispatch another application of the last use. */
    void hold(Player player, Resolved resolved, Object event) {
        reserve(player, resolved);
        holds.put(event, key(player, resolved));
        scheduler.accept(player, () -> {
            String reservation = holds.remove(event);
            if (reservation != null) reserved.remove(reservation);
        });
    }

    void transferHold(Object event) { holds.remove(event); }

    /** Only accounting is deferred here; consumption was already suppressed by the native event contract. */
    void defer(Player player, Resolved resolved, BooleanSupplier accepted, Runnable action) {
        reserve(player, resolved);
        completions.computeIfAbsent(player.getUniqueId(), id -> new ArrayList<>())
            .add(new Completion(player, resolved, clock.getAsLong(), accepted, action));
        scheduler.accept(player, () -> settle(player));
    }

    void settle(Player player) {
        List<Completion> entries = completions.remove(player.getUniqueId());
        if (entries == null) return;
        for (Completion entry : entries) {
            try {
                if (entry.accepted().getAsBoolean()) {
                    entry.action().run();
                    bookAt(player, entry.resolved(), entry.started());
                }
            } finally { release(player, entry.resolved()); }
        }
    }

    /**
     * Sends the real inventory next tick. The client predicts bucket emptying; when the server-side slot ends up
     * unchanged, Vanilla sends no correction and the player keeps seeing an empty/plain bucket.
     */
    void resync(Player player) { scheduler.accept(player, player::updateInventory); }

    boolean hasPending(Player player) { return completions.containsKey(player.getUniqueId()); }

    void forget(Player player) {
        settle(player); // logout is not a cooldown bypass
        String prefix = player.getUniqueId() + ":";
        synchronized (holds) { holds.entrySet().removeIf(entry -> entry.getValue().startsWith(prefix)); }
        reserved.removeIf(key -> key.startsWith(prefix)); // a retired entity scheduler need not run cancelled holds
        lastUse.entrySet().removeIf(entry -> entry.getValue() <= clock.getAsLong());
    }

    private int remainingUses(ItemStack item, Resolved resolved) {
        ItemStack copy = item.clone();
        migrateLegacy(copy, resolved);
        return resolved.mechanic().limits().getUses(copy);
    }

    private static void migrateLegacy(ItemStack item, Resolved resolved) {
        MechanicLimits limits = resolved.mechanic().limits();
        if (!limits.hasUses() || limits.isInitialized(item)) return;
        String old = switch (resolved.mechanic().application()) {
            case CONSUMABLE -> "infinite_food_uses";
            case BUCKET -> "infinite_bucket_uses";
            default -> null;
        };
        if (old == null || item.getItemMeta() == null) return;
        var meta = item.getItemMeta();
        Integer value = meta.getPersistentDataContainer().get(new org.bukkit.NamespacedKey("nexoaddon", old),
            org.bukkit.persistence.PersistentDataType.INTEGER);
        if (value == null) return;
        meta.getPersistentDataContainer().set(new org.bukkit.NamespacedKey("nexoaddon", "limits_uses"),
            org.bukkit.persistence.PersistentDataType.INTEGER, Math.max(0, value));
        Integer index = meta.getPersistentDataContainer().get(new org.bukkit.NamespacedKey("nexoaddon", old.replace("_uses", "_lore_index")),
            org.bukkit.persistence.PersistentDataType.INTEGER);
        var lore = meta.lore();
        if (index != null && lore != null && index >= 0 && index < lore.size()) {
            String line = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(lore.get(index));
            if (line.equals("Verwendungen: " + value)) meta.getPersistentDataContainer().set(
                new org.bukkit.NamespacedKey("nexoaddon", "limits_lore"), org.bukkit.persistence.PersistentDataType.STRING, line);
        }
        item.setItemMeta(meta);
    }

    private long remainingMillis(Player player, Resolved resolved) {
        int seconds = resolved.mechanic().cooldownSeconds();
        if (seconds <= 0) return 0;
        Long last = lastUse.get(key(player, resolved));
        if (last == null) return 0;
        long remaining = last - clock.getAsLong();
        if (remaining <= 0) lastUse.remove(key(player, resolved), last);
        return Math.max(0, remaining);
    }

    private static String key(Player player, Resolved resolved) {
        UUID id = player.getUniqueId();
        return id + ":" + resolved.id();
    }

    /** Tauscht ein Ergebnis gegen Luft, wenn nichts übrig bleibt. */
    ItemStack resultOrAir(Charged charged) {
        return charged.exhausted() ? air.get() : charged.stack();
    }

    /** Schreibt die Zeile „Verwendungen“ in die Lore; ihr Index steht unter {@code indexKey} im Item-PDC. */
    static void applyUsesLore(final org.bukkit.inventory.meta.ItemMeta meta, final org.bukkit.NamespacedKey indexKey,
        final int remaining) {
        final java.util.List<net.kyori.adventure.text.Component> lore =
            meta.lore() != null ? new java.util.ArrayList<>(meta.lore()) : new java.util.ArrayList<>();
        final var pdc = meta.getPersistentDataContainer();
        final var line = net.kyori.adventure.text.minimessage.MiniMessage.miniMessage()
            .deserialize("<!italic><gray>Verwendungen: <white>" + remaining + "</white></gray>");
        final Integer index = pdc.get(indexKey, org.bukkit.persistence.PersistentDataType.INTEGER);
        if (index != null && index >= 0 && index < lore.size()) {
            lore.set(index, line);
        } else {
            lore.add(line);
            pdc.set(indexKey, org.bukkit.persistence.PersistentDataType.INTEGER, lore.size() - 1);
        }
        meta.lore(lore);
    }
}
