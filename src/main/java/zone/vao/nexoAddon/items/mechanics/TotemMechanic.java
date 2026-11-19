package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Totem: fängt einen tödlichen Treffer ab, solange das Item im konfigurierten Slot liegt, und verbraucht
 * dabei eine Nutzung ({@link MechanicLimits}). Wirkt auch mehrfach, ohne dass das Item beim ersten Mal verschwindet.
 */
public record TotemMechanic(String slot, double healTo, int invulnerableTicks, int cooldownSeconds,
                            boolean preferOverVanilla, List<TotemEffect> effects, @Nullable Sound sound,
                            @Nullable Particle particle, MechanicLimits limits) {

    public static final String SLOT_OFFHAND = "offhand";
    public static final String SLOT_MAINHAND = "mainhand";
    public static final String SLOT_ANY = "any";
    public static final String SLOT_INVENTORY = "inventory";
    public static final Set<String> SLOTS = Set.of(SLOT_OFFHAND, SLOT_MAINHAND, SLOT_ANY, SLOT_INVENTORY);

    private static final int OFFHAND_INDEX = 40;
    private static final int STORAGE_SIZE = 36;

    public record TotemEffect(PotionEffectType type, int amplifier, int durationSeconds) {
    }

    /** Ob das Item im Inventar-Index {@code index} für diese Mechanic zählt. */
    private boolean accepts(int index, int heldIndex) {
        return switch (slot) {
            case SLOT_OFFHAND -> index == OFFHAND_INDEX;
            case SLOT_MAINHAND -> index == heldIndex;
            case SLOT_ANY -> index == heldIndex || index == OFFHAND_INDEX;
            default -> true; // inventory
        };
    }

    public static class TotemMechanicListener implements Listener {
        private final Function<ItemStack, String> itemId;
        private final Function<String, Mechanics> definitions;

        public TotemMechanicListener() {
            this(NexoItems::idFromItem, id -> NexoAddon.getInstance().getMechanics().get(id));
        }

        TotemMechanicListener(Function<ItemStack, String> itemId, Function<String, Mechanics> definitions) {
            this.itemId = itemId;
            this.definitions = definitions;
        }

        private static final Map<String, Long> cooldowns = new ConcurrentHashMap<>();
        // Player -> end of the post-trigger invulnerability window (epoch millis).
        private static final Map<UUID, Long> invulnerableUntil = new ConcurrentHashMap<>();

        // HIGHEST + ignoreCancelled: we see the final damage after other plugins changed it and respect plugins
        // that already cancelled the hit. Runs before vanilla's own totem check, which happens in die().
        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void onDamage(EntityDamageEvent event) {
            if (!(event.getEntity() instanceof Player player)) {
                return;
            }
            // Same exceptions as the vanilla totem (damage types that bypass resurrection).
            DamageCause cause = event.getCause();
            if (cause == DamageCause.VOID || cause == DamageCause.KILL) {
                return;
            }

            UUID playerId = player.getUniqueId();
            Long until = invulnerableUntil.get(playerId);
            if (until != null) {
                if (System.currentTimeMillis() < until) {
                    event.setCancelled(true);
                    return;
                }
                invulnerableUntil.remove(playerId);
            }

            if (event.getFinalDamage() < player.getHealth()) {
                return;
            }

            PlayerInventory inventory = player.getInventory();
            int held = inventory.getHeldItemSlot();
            boolean vanillaInHand = isVanillaTotem(inventory.getItemInMainHand())
                || isVanillaTotem(inventory.getItemInOffHand());

            // Candidate order: held slot, offhand, then the rest of the storage. First usable totem wins,
            // so exactly one totem is triggered per lethal hit.
            for (int index : candidateIndices(held)) {
                ItemStack stack = inventory.getItem(index);
                String id = stack == null ? null : itemId.apply(stack);
                if (id == null) {
                    continue;
                }
                Mechanics mechanics = definitions.apply(id);
                TotemMechanic mechanic = mechanics == null ? null : mechanics.getTotemMechanic();
                if (mechanic == null || !mechanic.accepts(index, held)) {
                    continue;
                }
                if (!mechanic.limits().isAllowedFor(player)) {
                    continue;
                }
                // Vanilla's check runs after this event, so without this yield ours would always win.
                if (vanillaInHand && !mechanic.preferOverVanilla()) {
                    continue;
                }

                String cooldownKey = playerId + ":" + id;
                long now = System.currentTimeMillis();
                Long last = cooldowns.get(cooldownKey);
                if (last != null && (now - last) < mechanic.cooldownSeconds() * 1000L) {
                    continue;
                }
                if (mechanic.limits().tryUse(stack) == MechanicLimits.UseResult.EMPTY) {
                    continue;
                }
                inventory.setItem(index, stack);

                event.setCancelled(true);
                if (mechanic.cooldownSeconds() > 0) {
                    cooldowns.put(cooldownKey, now);
                }
                activate(player, mechanic, now);
                return;
            }
        }

        /**
         * Schreibt volle Nutzungen samt Lore-Zeile auf Totem-Items, die noch keinen Stand haben (frisch
         * gegeben/gedroppt/aufgehoben), damit {@code 3/3} von Anfang an sichtbar ist. Fasst nur Items an,
         * die noch nie initialisiert wurden - danach ist der Check ein reiner PDC-Lookup.
         */
        public static void startLoreInitTask() {
            Bukkit.getScheduler().runTaskTimer(NexoAddon.getInstance(), () -> {
                // Early exit: nothing to initialize unless a totem with uses is configured (re-evaluated every
                // run, so it follows config reloads).
                boolean anyWithUses = NexoAddon.getInstance().getMechanics().values().stream()
                    .anyMatch(m -> m.getTotemMechanic() != null && m.getTotemMechanic().limits().hasUses());
                if (!anyWithUses) {
                    return;
                }
                for (Player player : Bukkit.getOnlinePlayers()) {
                    initLore(player.getInventory());
                }
            }, 20L, 20L);
        }

        private static void initLore(PlayerInventory inventory) {
            for (int index = 0; index <= OFFHAND_INDEX; index++) {
                ItemStack stack = inventory.getItem(index);
                String itemId = stack == null ? null : NexoItems.idFromItem(stack);
                if (itemId == null) {
                    continue;
                }
                Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(itemId);
                TotemMechanic mechanic = mechanics == null ? null : mechanics.getTotemMechanic();
                if (mechanic == null || mechanic.limits().isInitialized(stack)) {
                    continue;
                }
                mechanic.limits().init(stack);
                inventory.setItem(index, stack);
            }
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent event) {
            invulnerableUntil.remove(event.getPlayer().getUniqueId());
        }

        private static int[] candidateIndices(int held) {
            int[] indices = new int[STORAGE_SIZE + 1];
            int n = 0;
            indices[n++] = held;
            indices[n++] = OFFHAND_INDEX;
            for (int i = 0; i < STORAGE_SIZE; i++) {
                if (i != held) {
                    indices[n++] = i;
                }
            }
            return indices;
        }

        private static void activate(Player player, TotemMechanic mechanic, long now) {
            double max = 20.0;
            AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
            if (maxHealth != null && maxHealth.getValue() > 0) {
                max = maxHealth.getValue();
            }
            player.setHealth(Math.min(Math.max(mechanic.healTo(), 1.0), max));

            for (TotemEffect effect : mechanic.effects()) {
                player.addPotionEffect(new PotionEffect(
                    effect.type(), effect.durationSeconds() * 20, effect.amplifier()));
            }

            if (mechanic.invulnerableTicks() > 0) {
                invulnerableUntil.put(player.getUniqueId(), now + mechanic.invulnerableTicks() * 50L);
            }

            Location location = player.getLocation();
            if (mechanic.particle() != null) {
                player.getWorld().spawnParticle(mechanic.particle(), location.clone().add(0, 1, 0),
                    60, 0.4, 0.6, 0.4, 0.3);
            }
            if (mechanic.sound() != null) {
                player.getWorld().playSound(location, mechanic.sound(), 1.0f, 1.0f);
            }
        }

        /** A plain totem that vanilla would consume; Nexo items with a totem mechanic are handled by us. */
        private boolean isVanillaTotem(@Nullable ItemStack stack) {
            if (stack == null || stack.getType() != Material.TOTEM_OF_UNDYING) {
                return false;
            }
            String id = itemId.apply(stack);
            if (id == null) {
                return true;
            }
            Mechanics mechanics = definitions.apply(id);
            return mechanics == null || mechanics.getTotemMechanic() == null;
        }
    }
}
