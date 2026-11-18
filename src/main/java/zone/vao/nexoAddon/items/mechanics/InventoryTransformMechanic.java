package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import com.nexomc.nexo.items.ItemBuilder;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.InventoryTransformPlanner.Cell;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Wandelt beim Rechtsklick Zutaten im Inventar des Spielers anhand konfigurierter Rezepte um
 * (z. B. 9 Kohle -> 1 Kohleblock). Pro Klick läuft höchstens ein Rezept einmal; es gilt das erste vollständig
 * ausführbare Rezept in YAML-Reihenfolge. Die Planung passiert auf einer Kopie der Slots
 * ({@link InventoryTransformPlanner}), übernommen wird sie erst, wenn Zutaten und Ausgabeplatz vollständig
 * stimmen. Nutzung, Cooldown und Erfolgsfeedback werden nur bei erfolgreicher Umwandlung gebucht.
 */
public record InventoryTransformMechanic(int cooldownSeconds, List<Recipe> recipes, @Nullable Sound sound,
                                         @Nullable String successMessage, @Nullable String missingMessage,
                                         @Nullable String noSpaceMessage, MechanicLimits limits) {

    public static final String DEFAULT_SUCCESS = "<green>Umgewandelt: <white><recipe>";
    public static final String DEFAULT_MISSING = "<red>Dir fehlen Zutaten.";
    public static final String DEFAULT_NO_SPACE = "<red>Nicht genug Platz im Inventar.";

    /** Item-Referenz: Vanilla-Material oder exakte Nexo-ID. */
    public record ItemRef(@Nullable Material material, @Nullable String nexoId) {

        /**
         * Vanilla-Material (auch mit {@code mc:}- oder {@code minecraft:}-Präfix) hat Vorrang, sonst Nexo-ID; {@code nexo:<id>} erzwingt
         * Nexo (gleiche Konvention wie bei {@code block_transform}).
         *
         * @throws IllegalArgumentException mit dem Grund, warum die Referenz ungültig ist
         */
        public static ItemRef parse(@Nullable Object raw) {
            if (raw == null || raw.toString().isBlank()) {
                throw new IllegalArgumentException("'item' is missing");
            }
            String text = raw.toString().trim();
            if (text.toLowerCase(Locale.ROOT).startsWith("nexo:")) {
                String id = text.substring(5);
                if (id.isEmpty() || !NexoItems.exists(id)) {
                    throw new IllegalArgumentException("unknown Nexo item '" + id + "'");
                }
                return new ItemRef(null, id);
            }
            String materialName = text.toLowerCase(Locale.ROOT).startsWith("mc:") ? text.substring(3) : text;
            Material material = Material.matchMaterial(materialName);
            if (material != null) {
                if (material.isAir() || !material.isItem()) {
                    throw new IllegalArgumentException("'" + text + "' is not an item material");
                }
                return new ItemRef(material, null);
            }
            if (NexoItems.exists(text)) {
                return new ItemRef(null, text);
            }
            throw new IllegalArgumentException("unknown item '" + text + "' (neither a Vanilla material nor a Nexo ID)");
        }

        String kind() {
            return InventoryTransformPlanner.kindOf(nexoId, material != null ? material.name() : "");
        }

        /** Frisches Item zum Ausgeben; {@code null}, wenn Nexo es nicht (mehr) bauen kann. */
        @Nullable
        ItemStack build() {
            if (material != null) {
                return new ItemStack(material);
            }
            ItemBuilder builder = NexoItems.itemFromId(nexoId);
            return builder != null ? builder.build() : null;
        }

        @Override
        public String toString() {
            return nexoId != null ? "nexo:" + nexoId : String.valueOf(material);
        }
    }

    public record Entry(ItemRef item, int amount) {}

    public record Recipe(String name, List<Entry> inputs, List<Entry> outputs) {}

    public static class InventoryTransformMechanicListener implements Listener {
        private record CooldownKey(UUID player, String itemId) {}

        private static final Map<CooldownKey, Long> cooldowns = new ConcurrentHashMap<>();
        private static final Map<UUID, Integer> lastHandledTick = new ConcurrentHashMap<>();
        private static final MiniMessage MINI = MiniMessage.miniMessage();

        // HIGH wie block_transform: bereits abgebrochene Block-Interaktionen werden übersprungen.
        @EventHandler(priority = EventPriority.HIGH)
        public void onInteract(PlayerInteractEvent event) {
            if (event.getHand() != EquipmentSlot.HAND) return;
            Action action = event.getAction();
            if (action != Action.RIGHT_CLICK_BLOCK && action != Action.RIGHT_CLICK_AIR) return;
            if (action == Action.RIGHT_CLICK_BLOCK && event.useInteractedBlock() == Event.Result.DENY) return;

            Player player = event.getPlayer();
            PlayerInventory inventory = player.getInventory();
            ItemStack held = inventory.getItemInMainHand();
            String itemId = NexoItems.idFromItem(held);
            if (itemId == null) return;
            Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(itemId);
            InventoryTransformMechanic mechanic = mechanics != null ? mechanics.getInventoryTransformMechanic() : null;
            if (mechanic == null) return;
            if (!mechanic.limits().isAllowed(player.getWorld())) return;

            // Ein Klick kann als RIGHT_CLICK_AIR und RIGHT_CLICK_BLOCK im selben Tick ankommen -> nur einmal auswerten
            UUID id = player.getUniqueId();
            int tick = Bukkit.getCurrentTick();
            Integer lastTick = lastHandledTick.get(id);
            if (lastTick != null && lastTick == tick) return;
            lastHandledTick.put(id, tick);

            if (!mechanic.limits().isAllowedFor(player)) return;

            CooldownKey key = new CooldownKey(id, itemId);
            long now = System.currentTimeMillis();
            long remaining = remainingCooldown(key, mechanic.cooldownSeconds(), now);
            if (remaining > 0) {
                player.sendActionBar(MINI.deserialize("<red>Noch <bold>" + ((remaining + 999) / 1000)
                    + "s</bold> Cooldown!"));
                return;
            }

            // Aufgebrauchtes Item (on_empty: keep): nichts umwandeln
            if (mechanic.limits().hasUses() && mechanic.limits().getUses(held) <= 0) return;

            // --- Alles Folgende läuft synchron in diesem Handler: zwischen Planung und Übernahme kann sich nichts ändern.
            int heldSlot = inventory.getHeldItemSlot();
            ItemStack[] contents = inventory.getStorageContents(); // reguläre Slots 0..35, ohne Rüstung/Nebenhand
            if (heldSlot < 0 || heldSlot >= contents.length) return;

            // Nutzung auf einer Kopie des auslösenden Items berechnen: Ist es die letzte Nutzung und das Item
            // verschwindet, steht sein Slot für die Ausgabe zur Verfügung. Gebucht wird erst bei Erfolg.
            ItemStack usedHeld = held.clone();
            mechanic.limits().tryUse(usedHeld);
            boolean heldGone = usedHeld.getType().isAir() || usedHeld.getAmount() <= 0;

            VariantIndex variants = new VariantIndex();
            List<Cell> cells = new ArrayList<>(contents.length);
            boolean[] locked = new boolean[contents.length];
            for (int i = 0; i < contents.length; i++) {
                if (i == heldSlot) {
                    // Das auslösende Item ist nie Zutat; nur wenn es verbraucht wird, ist der Slot frei
                    locked[i] = !heldGone;
                    cells.add(Cell.empty());
                } else {
                    cells.add(cellOf(contents[i], variants));
                }
            }

            // Ausgaben werden pro Rezept erst bei Bedarf gebaut; ein nicht baubares Rezept gilt als nicht ausführbar
            ItemStack[][] templates = new ItemStack[mechanic.recipes().size()][];
            InventoryTransformPlanner.Result result = InventoryTransformPlanner.choose(cells, locked,
                mechanic.recipes().size(), index -> toPlannerRecipe(mechanic.recipes().get(index), variants,
                    templates, index, itemId));

            if (!result.success()) {
                String message = result.failure() == InventoryTransformPlanner.Failure.NO_SPACE
                    ? mechanic.noSpaceMessage() : mechanic.missingMessage();
                if (message != null) {
                    player.sendActionBar(MINI.deserialize(message));
                }
                return;
            }

            InventoryTransformMechanic.Recipe recipe = mechanic.recipes().get(result.recipeIndex());
            ItemStack[] outputs = templates[result.recipeIndex()];
            InventoryTransformPlanner.Plan plan = result.plan();

            // Plan vollständig übernehmen
            for (int i = 0; i < contents.length; i++) {
                boolean heldUseChanged = i == heldSlot && mechanic.limits().hasUses();
                if (!plan.changed()[i] && !heldUseChanged) continue;
                Cell after = plan.after().get(i);
                ItemStack target;
                if (i == heldSlot && plan.source()[i] < 0) {
                    target = heldGone ? null : usedHeld;
                } else if (after.amount() <= 0) {
                    target = null;
                } else if (plan.source()[i] >= 0) {
                    target = outputs[plan.source()[i]].clone();
                    target.setAmount(after.amount());
                } else {
                    target = contents[i].clone();
                    target.setAmount(after.amount());
                }
                inventory.setItem(i, target);
            }

            // Erst jetzt buchen: Cooldown, Erfolgsfeedback (Nutzung steckt bereits in usedHeld)
            if (mechanic.cooldownSeconds() > 0) {
                cooldowns.put(key, now);
            }
            event.setCancelled(true);
            event.setUseItemInHand(Event.Result.DENY);
            if (mechanic.sound() != null) {
                player.getWorld().playSound(player.getLocation(), mechanic.sound(), 1.0f, 1.0f);
            }
            if (mechanic.successMessage() != null) {
                player.sendActionBar(MINI.deserialize(mechanic.successMessage(),
                    Placeholder.unparsed("recipe", recipe.name())));
            }
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent event) {
            UUID id = event.getPlayer().getUniqueId();
            lastHandledTick.remove(id);
            cooldowns.keySet().removeIf(key -> key.player().equals(id));
        }

        /** Baut aus der Config-Rezeptdefinition die Planer-Sicht; {@code templates} merkt sich die gebauten Ausgaben. */
        private static InventoryTransformPlanner.Recipe toPlannerRecipe(InventoryTransformMechanic.Recipe recipe,
            VariantIndex variants, ItemStack[][] templates, int index, String itemId) {
            List<InventoryTransformPlanner.Input> inputs = new ArrayList<>();
            for (Entry entry : recipe.inputs()) {
                inputs.add(new InventoryTransformPlanner.Input(entry.item().kind(), entry.amount()));
            }
            List<InventoryTransformPlanner.Output> outputs = new ArrayList<>();
            ItemStack[] built = new ItemStack[recipe.outputs().size()];
            for (int i = 0; i < built.length; i++) {
                Entry entry = recipe.outputs().get(i);
                ItemStack template = entry.item().build();
                if (template == null || template.getType().isAir()) {
                    NexoAddon.getInstance().getLogger().warning("inventory_transform of '" + itemId + "', recipe '"
                        + recipe.name() + "': cannot build output " + entry.item() + " - recipe not executable");
                    // Stacklimit 0: die Ausgabe passt nie, das Rezept scheitert sauber ohne Inventaränderung
                    outputs.add(new InventoryTransformPlanner.Output("invalid", "invalid", entry.amount(), 0));
                    continue;
                }
                built[i] = template;
                outputs.add(new InventoryTransformPlanner.Output(entry.item().kind(), variants.of(template),
                    entry.amount(), template.getMaxStackSize()));
            }
            templates[index] = built;
            return new InventoryTransformPlanner.Recipe(recipe.name(), inputs, outputs);
        }

        private static Cell cellOf(@Nullable ItemStack stack, VariantIndex variants) {
            if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) {
                return Cell.empty();
            }
            String nexoId = NexoItems.idFromItem(stack);
            // Vanilla-Zutat nur, wenn der Stack bis auf die Menge einem frischen Stack des Materials entspricht
            boolean pristine = nexoId == null && stack.isSimilar(new ItemStack(stack.getType()));
            String kind = InventoryTransformPlanner.kindOf(nexoId, stack.getType().name(), pristine);
            return new Cell(kind, variants.of(stack), stack.getAmount(), stack.getMaxStackSize());
        }

        private static long remainingCooldown(CooldownKey key, int cooldownSeconds, long now) {
            if (cooldownSeconds <= 0) return 0;
            Long last = cooldowns.get(key);
            if (last == null) return 0;
            long total = cooldownSeconds * 1000L;
            long elapsed = now - last;
            return elapsed >= total ? 0 : total - elapsed;
        }
    }

    /** Vergibt gleiche Kennungen für Stacks, die {@link ItemStack#isSimilar} (Typ und Metadaten) gleich sind. */
    private static final class VariantIndex {
        private final List<ItemStack> representatives = new ArrayList<>();

        String of(ItemStack stack) {
            for (int i = 0; i < representatives.size(); i++) {
                if (representatives.get(i).isSimilar(stack)) {
                    return Integer.toString(i);
                }
            }
            representatives.add(stack);
            return Integer.toString(representatives.size() - 1);
        }
    }
}
