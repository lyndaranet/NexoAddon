package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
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
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Schaltet ein Item per Klick zwischen Modi um; jeder Modus setzt feste Verzauberungen. Angefasst werden nur
 * Verzauberungen, die in irgendeinem Modus vorkommen, alle anderen am Item bleiben unverändert. Der aktive Modus
 * (Name) liegt im PDC des Items, die zugehörige Lore-Zeile wird beim Wechsel ausgetauscht.
 */
public record ModeSwitchMechanic(String trigger, int cooldownSeconds, List<Mode> modes) {

    public static final String TRIGGER_RIGHT_CLICK = "right_click";
    public static final String TRIGGER_SHIFT_RIGHT_CLICK = "shift_right_click";

    private static final NamespacedKey MODE_KEY =
        new NamespacedKey(NexoAddon.getInstance(), "mode_switch_active");

    private static final MiniMessage MINI = MiniMessage.builder()
        .postProcessor(pro -> pro.decoration(TextDecoration.ITALIC, false)).build();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    public record Mode(String name, Map<Enchantment, Integer> enchantments, @Nullable String lore,
                       @Nullable Sound sound) {}

    /** Alle Verzauberungen, die irgendein Modus setzt (nur diese darf die Mechanic anfassen). */
    private Set<Enchantment> managedEnchantments() {
        Set<Enchantment> managed = new HashSet<>();
        for (Mode mode : modes) {
            managed.addAll(mode.enchantments().keySet());
        }
        return managed;
    }

    /** Index des im Item gespeicherten Modus, {@code -1} wenn noch keiner gesetzt (oder aus der Config entfernt). */
    private int activeIndex(ItemMeta meta) {
        String active = meta.getPersistentDataContainer().get(MODE_KEY, PersistentDataType.STRING);
        if (active == null) return -1;
        for (int i = 0; i < modes.size(); i++) {
            if (modes.get(i).name().equals(active)) return i;
        }
        return -1;
    }

    /** Wechselt zum nächsten Modus und gibt ihn zurück. */
    private Mode switchToNext(ItemMeta meta) {
        Mode mode = modes.get((activeIndex(meta) + 1) % modes.size());

        for (Enchantment enchantment : managedEnchantments()) {
            if (!mode.enchantments().containsKey(enchantment)) {
                meta.removeEnchant(enchantment);
            }
        }
        mode.enchantments().forEach((enchantment, level) -> meta.addEnchant(enchantment, level, true));

        meta.getPersistentDataContainer().set(MODE_KEY, PersistentDataType.STRING, mode.name());
        applyLore(meta, mode);
        return mode;
    }

    /** Ersetzt die Lore-Zeile eines beliebigen Modus durch die des neuen; ohne Treffer wird angehängt. */
    private void applyLore(ItemMeta meta, Mode mode) {
        Set<String> known = new HashSet<>();
        for (Mode m : modes) {
            if (m.lore() != null) known.add(PLAIN.serialize(MINI.deserialize(m.lore())));
        }
        if (known.isEmpty()) return;

        List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        int index = -1;
        for (int i = 0; i < lore.size(); i++) {
            if (known.contains(PLAIN.serialize(lore.get(i)))) {
                index = i;
                break;
            }
        }

        if (mode.lore() == null) {
            if (index >= 0) lore.remove(index);
        } else if (index >= 0) {
            lore.set(index, MINI.deserialize(mode.lore()));
        } else {
            lore.add(MINI.deserialize(mode.lore()));
        }
        meta.lore(lore.isEmpty() ? null : lore);
    }

    public static class ModeSwitchMechanicListener implements Listener {
        private static final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

        // HIGH: nach Mechanics, die den Block-Klick schon verbraucht haben (useInteractedBlock = DENY).
        @EventHandler(priority = EventPriority.HIGH)
        public void onInteract(PlayerInteractEvent event) {
            if (event.getHand() != EquipmentSlot.HAND) return;
            Action action = event.getAction();
            if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
            if (action == Action.RIGHT_CLICK_BLOCK && event.useInteractedBlock() == Event.Result.DENY) return;

            Player player = event.getPlayer();
            ItemStack item = player.getInventory().getItemInMainHand();
            ModeSwitchMechanic mechanic = resolve(item);
            if (mechanic == null) return;

            if (TRIGGER_SHIFT_RIGHT_CLICK.equals(mechanic.trigger()) && !player.isSneaking()) return;

            ItemMeta meta = item.getItemMeta();
            if (meta == null) return;

            // Ab hier ist der Klick unser: Platzieren/Block-Interaktion unterdrücken
            event.setCancelled(true);
            event.setUseItemInHand(Event.Result.DENY);

            UUID id = player.getUniqueId();
            long now = System.currentTimeMillis();
            long remaining = remainingCooldown(id, mechanic.cooldownSeconds(), now);
            if (remaining > 0) {
                player.sendActionBar(MiniMessage.miniMessage()
                    .deserialize("<red>Noch <bold>" + ((remaining + 999) / 1000) + "s</bold> Cooldown!"));
                return;
            }
            if (mechanic.cooldownSeconds() > 0) {
                cooldowns.put(id, now);
            }

            Mode mode = mechanic.switchToNext(meta);
            item.setItemMeta(meta);
            player.getInventory().setItemInMainHand(item);

            player.sendActionBar(MiniMessage.miniMessage().deserialize("<gray>Modus: " + mode.name()));
            if (mode.sound() != null) {
                player.getWorld().playSound(player.getLocation(), mode.sound(), 1.0f, 1.0f);
            }
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent event) {
            cooldowns.remove(event.getPlayer().getUniqueId());
        }

        private static long remainingCooldown(UUID id, int cooldownSeconds, long now) {
            if (cooldownSeconds <= 0) return 0;
            Long last = cooldowns.get(id);
            if (last == null) return 0;
            long total = cooldownSeconds * 1000L;
            long elapsed = now - last;
            return elapsed >= total ? 0 : total - elapsed;
        }

        @Nullable
        private static ModeSwitchMechanic resolve(@Nullable ItemStack item) {
            String id = NexoItems.idFromItem(item);
            if (id == null) return null;
            Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(id);
            if (mechanics == null) return null;
            return mechanics.getModeSwitchMechanic();
        }
    }
}
