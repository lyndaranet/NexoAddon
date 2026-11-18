package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.utils.hooks.JobSystemHook;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Job-Trigger: reagiert auf Ereignisse des Lyndara-JobSystems (Level-Up, Prestige, Tagesauftrag erledigt) mit
 * Befehlen, Nachricht und Sound, solange das Item im konfigurierten Slot liegt. Hängt an den Post-Events des
 * JobSystems (Soft-Dependency, siehe {@link JobSystemHook}).
 *
 * @param slot     mainhand | offhand | armor_head | armor_chest | armor_legs | armor_feet | any
 * @param triggers wird jeweils einzeln geprüft; passende Trigger laufen alle
 */
public record JobTriggerMechanic(String slot, List<Trigger> triggers, MechanicLimits limits) {

    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final String[] PHYSICAL_SLOTS =
        {"mainhand", "offhand", "armor_head", "armor_chest", "armor_legs", "armor_feet"};

    /**
     * @param jobs      normalisierte Job-Namen; leer = jeder Job
     * @param levels    nur bei diesen Leveln (nur {@code level_up}); leer = jedes Level
     * @param prestiges nur bei diesen Prestige-Stufen (nur {@code prestige}); leer = jede Stufe
     * @param commands  Konsolenbefehle mit {player}, {uuid}, {job}, {job_name}, {level}, {prestige}
     * @param message   MiniMessage-Nachricht an den Spieler, gleiche Platzhalter
     */
    public record Trigger(JobSystemHook.Kind on, Set<String> jobs, Set<Integer> levels, Set<Integer> prestiges,
                          List<String> commands, @Nullable String message, @Nullable Sound sound) {

        boolean matches(JobSystemHook.JobAction action) {
            if (on != action.kind()) {
                return false;
            }
            if (!jobs.isEmpty() && jobs.stream().noneMatch(action.jobKeys()::contains)) {
                return false;
            }
            return switch (on) {
                case LEVEL_UP -> levels.isEmpty() || levels.contains(action.level());
                case PRESTIGE -> prestiges.isEmpty() || prestiges.contains(action.prestige());
                case ORDER_COMPLETE -> true;
            };
        }
    }

    /** Hängt den Hook ans JobSystem, falls vorhanden. Ohne JobSystem passiert nichts. */
    public static void registerHook(NexoAddon plugin) {
        JobSystemHook.onJobAction(plugin, Handler::onAction);
    }

    private static final class Handler {

        static void onAction(JobSystemHook.JobAction action) {
            Player player = action.player();
            PlayerInventory inv = player.getInventory();
            Set<String> seen = new HashSet<>(4);

            for (String physical : PHYSICAL_SLOTS) {
                ItemStack item = switch (physical) {
                    case "mainhand" -> inv.getItemInMainHand();
                    case "offhand" -> inv.getItemInOffHand();
                    case "armor_head" -> inv.getHelmet();
                    case "armor_chest" -> inv.getChestplate();
                    case "armor_legs" -> inv.getLeggings();
                    default -> inv.getBoots();
                };
                if (item == null || item.getType().isAir()) {
                    continue;
                }
                String id = NexoItems.idFromItem(item);
                if (id == null || !seen.add(id)) { // gleiches Item in zwei Slots löst nur einmal aus
                    continue;
                }
                Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(id);
                JobTriggerMechanic mechanic = mechanics == null ? null : mechanics.getJobTriggerMechanic();
                if (mechanic == null || !(mechanic.slot().equals("any") || mechanic.slot().equals(physical))
                    || !mechanic.limits().isAllowedFor(player)) {
                    continue;
                }
                for (Trigger trigger : mechanic.triggers()) {
                    if (trigger.matches(action)) {
                        run(trigger, action);
                    }
                }
            }
        }

        private static void run(Trigger trigger, JobSystemHook.JobAction action) {
            Player player = action.player();
            if (trigger.sound() != null) {
                player.playSound(player.getLocation(), trigger.sound(), 1.0f, 1.0f);
            }
            if (trigger.message() != null && !trigger.message().isBlank()) {
                player.sendMessage(MINI.deserialize(trigger.message(),
                    Placeholder.unparsed("player", player.getName()),
                    Placeholder.unparsed("job", action.jobDisplayName()),
                    Placeholder.unparsed("level", Integer.toString(action.level())),
                    Placeholder.unparsed("prestige", Integer.toString(action.prestige()))));
            }
            if (!trigger.commands().isEmpty()) {
                List<String> commands = trigger.commands().stream().map(raw -> raw
                    .replace("{player}", player.getName())
                    .replace("{uuid}", player.getUniqueId().toString())
                    .replace("{job}", action.jobName())
                    .replace("{job_name}", action.jobDisplayName())
                    .replace("{level}", Integer.toString(action.level()))
                    .replace("{prestige}", Integer.toString(action.prestige()))).toList();
                // Next tick: commands must not re-enter the JobSystem while it is still updating the player.
                NexoAddon.getInstance().getFoliaLib().getScheduler().runNextTick(t -> {
                    for (String command : commands) {
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
                    }
                });
            }
        }
    }
}
