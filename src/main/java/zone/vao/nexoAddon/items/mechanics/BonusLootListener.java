package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoItems;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;

/**
 * Gibt {@code bonus_loot} beim bestätigten Abbau des Hauptblocks aus ({@link BlockDropItemEvent}); Zusatzblöcke von
 * Mehrblock-Mechanics lösen dieses Ereignis nicht aus. Die gültige Quelle mit der höchsten Chance gewinnt.
 */
public final class BonusLootListener implements Listener {

    private static final long WINDOW_MILLIS = 60_000L;
    /** Telekinesis ohne Filter: stellt für {@code drop_mode: inventory} alles ins Inventar zu, Rest fällt. */
    private static final Telekinesis INTO_INVENTORY = new Telekinesis(true, List.of(), List.of(), null);

    private final PlacedBlockTracker placed;
    private final Function<ItemStack, String> ids;
    private final Function<String, BonusLootMechanic> mechanics;
    private final Function<String, Set<String>> memberships;
    private final Predicate<BlockDropItemEvent> excluded;
    private final BiFunction<Player, Block, Telekinesis> telekinesis;
    private final Function<InventoryTransformMechanic.ItemRef, ItemStack> build;
    private final RandomGenerator random;
    private final LongSupplier clock;
    private final Map<UUID, ArrayDeque<Long>> grants = new HashMap<>();
    /** Vereinigung aller Blocklisten, damit gewöhnliche Abbauten die Ausrüstung nie lesen. */
    private volatile Set<Material> blocks = Set.of();

    public BonusLootListener(final PlacedBlockTracker placed) {
        this(placed, NexoItems::idFromItem, id -> {
                final var item = NexoAddon.getInstance().getMechanics().get(id);
                return item == null ? null : item.getBonusLootMechanic();
            }, ItemMechanics::memberships,
            event -> TemporaryBlocks.isTemporary(event.getBlock())
                || NexoBlocks.customBlockMechanic(event.getBlockState().getBlockData()) != null,
            Telekinesis::pending, InventoryTransformMechanic.ItemRef::build,
            // Bei jedem Ziehen neu aufgelöst: ThreadLocalRandom darf nicht in einem Feld leben.
            () -> ThreadLocalRandom.current().nextLong(), System::currentTimeMillis);
    }

    BonusLootListener(final PlacedBlockTracker placed, final Function<ItemStack, String> ids,
        final Function<String, BonusLootMechanic> mechanics, final Function<String, Set<String>> memberships,
        final Predicate<BlockDropItemEvent> excluded, final BiFunction<Player, Block, Telekinesis> telekinesis,
        final Function<InventoryTransformMechanic.ItemRef, ItemStack> build, final RandomGenerator random,
        final LongSupplier clock) {
        this.placed = placed;
        this.ids = ids;
        this.mechanics = mechanics;
        this.memberships = memberships;
        this.excluded = excluded;
        this.telekinesis = telekinesis;
        this.build = build;
        this.random = random;
        this.clock = clock;
    }

    public void reload(final Collection<Mechanics> sources) {
        reloadDefinitions(sources.stream().map(Mechanics::getBonusLootMechanic).filter(m -> m != null).toList());
    }

    void reloadDefinitions(final Collection<BonusLootMechanic> definitions) {
        final Set<Material> union = EnumSet.noneOf(Material.class);
        final Set<Material> tracked = EnumSet.noneOf(Material.class);
        definitions.forEach(definition -> {
            union.addAll(definition.blocks());
            if (definition.ignorePlacedBlocks()) {
                tracked.addAll(definition.blocks());
            }
        });
        blocks = union;
        placed.track(tracked);
    }

    /** HIGH, damit Telekinesis (HIGHEST) seine Vormerkung für diesen Abbau noch nicht eingelöst hat. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrops(final BlockDropItemEvent event) {
        final Material type = event.getBlockState().getType();
        if (!blocks.contains(type)) {
            return;
        }
        final Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE || excluded.test(event)) {
            return;
        }
        final Block block = event.getBlock();
        final BonusLootMechanic mechanic = strongest(player, type, block);
        if (mechanic == null || random.nextDouble() >= mechanic.chance()
            || !claim(player.getUniqueId(), mechanic.maxPerMinute())) {
            return;
        }
        Telekinesis.deliverDrops(player, block, roll(mechanic),
            mechanic.dropMode() == BonusLootMechanic.DropMode.INVENTORY
                ? INTO_INVENTORY : telekinesis.apply(player, block));
    }

    private BonusLootMechanic strongest(final Player player, final Material type, final Block block) {
        final var equipment = EquipmentSetEvaluator.snapshot(player, ids);
        BonusLootMechanic best = null;
        for (final EquipmentSlot slot : EquipmentSetEvaluator.SLOTS) {
            final String itemId = equipment.get(slot);
            final BonusLootMechanic mechanic = itemId == null ? null : mechanics.apply(itemId);
            if (mechanic == null || best != null && mechanic.chance() <= best.chance()
                || !mechanic.blocks().contains(type) || !toolAllowed(player, mechanic.toolTypes())
                || mechanic.ignorePlacedBlocks() && placed.isPlaced(block)) {
                continue;
            }
            if (EquipmentConditions.matches(player, mechanic.slot(), slot, mechanic.limits(), mechanic.sets(),
                equipment, memberships)) {
                best = mechanic;
            }
        }
        return best;
    }

    private static boolean toolAllowed(final Player player, final List<String> toolTypes) {
        if (toolTypes.isEmpty()) {
            return true;
        }
        final String tool = player.getInventory().getItemInMainHand().getType().name();
        return toolTypes.stream().anyMatch(tool::contains);
    }

    /** Gleitendes Fenster; zählt nur tatsächlich vergebene Boni. */
    private boolean claim(final UUID player, final int maximum) {
        final long now = clock.getAsLong();
        final ArrayDeque<Long> times = grants.computeIfAbsent(player, ignored -> new ArrayDeque<>());
        while (!times.isEmpty() && now - times.peekFirst() >= WINDOW_MILLIS) {
            times.pollFirst();
        }
        if (times.size() >= maximum) {
            return false;
        }
        times.addLast(now);
        return true;
    }

    private List<ItemStack> roll(final BonusLootMechanic mechanic) {
        final List<ItemStack> loot = new ArrayList<>();
        for (int i = 0; i < mechanic.rolls(); i++) {
            final BonusLootMechanic.Loot entry = mechanic.pool().pick(random.nextInt(mechanic.pool().totalWeight()));
            int left = entry.min() == entry.max() ? entry.min() : random.nextInt(entry.min(), entry.max() + 1);
            final ItemStack item = build.apply(entry.item());
            while (item != null && left > 0) {
                final ItemStack stack = item.clone();
                stack.setAmount(Math.min(left, Math.max(1, item.getMaxStackSize())));
                left -= stack.getAmount();
                loot.add(stack);
            }
        }
        return loot;
    }

    /** Laufende Fenster überleben den Relog, sonst wäre das Limit damit umgehbar; abgelaufene werden verworfen. */
    @EventHandler
    public void onQuit(final PlayerQuitEvent event) {
        final long now = clock.getAsLong();
        grants.values().removeIf(times -> times.isEmpty() || now - times.peekLast() >= WINDOW_MILLIS);
    }
}
