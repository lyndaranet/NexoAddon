package zone.vao.nexoAddon.utils.config;

import com.nexomc.nexo.api.NexoItems;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.mechanics.JobBoostMechanic;
import zone.vao.nexoAddon.items.mechanics.JobTriggerMechanic;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;
import zone.vao.nexoAddon.utils.hooks.JobSystemHook;

import static zone.vao.nexoAddon.utils.config.ConfigParsers.resolveSound;

/** Config-Loader für die Jobs-Anbindung. */
public final class JobLoaders {
    private JobLoaders() {}

    public static void loadJobBoostMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.job_boost")) {
            return;
        }
        var log = NexoAddon.getInstance().getLogger();
        String base = "Mechanics.job_boost.";

        String slot = section.getString(base + "slot", "mainhand").toLowerCase();
        if (!JobBoostMechanic.SLOTS.contains(slot)) {
            log.warning("Invalid job_boost slot '" + slot
                + "' (mainhand|offhand|armor_head|armor_chest|armor_legs|armor_feet|any) - mechanic not loaded");
            return;
        }

        Set<String> jobs = parseJobKeys(section, base + "job", "job_boost");
        if (jobs == null) {
            return;
        }

        double xpMultiplier = section.getDouble(base + "xp_multiplier", 1.0);
        double moneyMultiplier = section.getDouble(base + "money_multiplier", 1.0);
        double perkChanceMultiplier = section.getDouble(base + "perk_chance_multiplier", 1.0);
        if (!Double.isFinite(xpMultiplier) || !Double.isFinite(moneyMultiplier)
            || !Double.isFinite(perkChanceMultiplier)
            || xpMultiplier < 1.0 || moneyMultiplier < 1.0 || perkChanceMultiplier < 1.0) {
            log.warning("job_boost xp_multiplier/money_multiplier/perk_chance_multiplier must be >= 1.0 - mechanic not loaded");
            return;
        }
        if (xpMultiplier == 1.0 && moneyMultiplier == 1.0 && perkChanceMultiplier == 1.0) {
            log.warning("job_boost has no multiplier above 1.0 - mechanic not loaded");
            return;
        }
        int minLevel = Math.max(1, section.getInt(base + "min_level", 1));
        int minPrestige = Math.max(0, section.getInt(base + "min_prestige", 0));

        JobBoostMechanic.StackMode stackMode = JobBoostMechanic.StackMode.parse(
            section.getString(base + "stack_mode", "highest"));
        if (stackMode == null) {
            log.warning("Invalid job_boost stack_mode (highest|sum) - mechanic not loaded");
            return;
        }
        double cap = section.getDouble(base + "cap", JobBoostMechanic.DEFAULT_CAP);
        cap = Double.isFinite(cap) ? Math.max(1.0, cap) : JobBoostMechanic.DEFAULT_CAP;

        List<String> rawBlocks = section.getStringList(base + "block_filter");
        JobBoostMechanic.BlockFilter blockFilter = parseJobBoostBlockFilter(rawBlocks);
        if (blockFilter == null) {
            log.warning("job_boost block_filter has no valid entry - mechanic not loaded");
            return;
        }

        Set<String> actionFilter = new HashSet<>();
        for (String action : section.getStringList(base + "action_filter")) {
            if (!action.isBlank()) {
                actionFilter.add(action.trim().toUpperCase());
            }
        }

        MechanicLimits limits = MechanicLimits.fromSection(section.getConfigurationSection("Mechanics.job_boost"));
        mechanic.setJobBoostMechanic(slot, jobs, xpMultiplier, moneyMultiplier, perkChanceMultiplier, minLevel,
            minPrestige, blockFilter, Set.copyOf(actionFilter), stackMode, cap, limits);
    }

    /**
     * Liest einen oder mehrere Jobnamen (String oder Liste). {@code any}/{@code all} oder fehlender Key = jeder Job
     * (leere Menge). {@code null} = es wurden Jobs angegeben, aber keiner ist gültig (Mechanic soll nicht laden).
     */
    static Set<String> parseJobKeys(ConfigurationSection section, String path, String mechanicName) {
        var log = NexoAddon.getInstance().getLogger();
        List<String> rawJobs = section.isList(path)
            ? section.getStringList(path) : List.of(section.getString(path, "any"));
        boolean anyJob = false;
        Set<String> jobs = new HashSet<>();
        for (String raw : rawJobs) {
            String key = JobSystemHook.normalize(raw);
            if (key.isEmpty()) {
                continue;
            }
            if (key.equals("any") || key.equals("all")) {
                anyJob = true;
            } else if (Boolean.FALSE.equals(JobSystemHook.isKnownJob(key))) {
                log.warning("Unknown job '" + raw + "' in " + mechanicName + " - ignored");
            } else {
                jobs.add(key);
            }
        }
        if (!anyJob && jobs.isEmpty()) {
            log.warning(mechanicName + " has no valid 'job' (use a job id or 'any') - not loaded");
            return null;
        }
        return anyJob ? Set.of() : Set.copyOf(jobs);
    }

    public static void loadJobTriggerMechanic(ConfigurationSection section, Mechanics mechanic) {
        if (!section.contains("Mechanics.job_trigger")) {
            return;
        }
        var log = NexoAddon.getInstance().getLogger();
        String base = "Mechanics.job_trigger.";
        String slot = section.getString(base + "slot", "any").toLowerCase();
        if (!JobBoostMechanic.SLOTS.contains(slot)) {
            log.warning("Invalid job_trigger slot '" + slot
                + "' (mainhand|offhand|armor_head|armor_chest|armor_legs|armor_feet|any) - mechanic not loaded");
            return;
        }

        List<JobTriggerMechanic.Trigger> triggers = new ArrayList<>();
        int index = 0;
        for (Map<?, ?> entry : section.getMapList(base + "triggers")) {
            index++;
            String where = "job_trigger trigger #" + index;
            JobSystemHook.Kind kind = JobSystemHook.Kind.parse(String.valueOf(entry.get("on")));
            if (kind == null) {
                log.warning(where + ": 'on' must be level_up, prestige or order_complete - skipped");
                continue;
            }
            // Job: eigene Section-Kopie, damit dieselbe Parser-Logik wie bei job_boost gilt
            org.bukkit.configuration.MemoryConfiguration holder = new org.bukkit.configuration.MemoryConfiguration();
            holder.set("job", entry.get("job"));
            Set<String> jobs = parseJobKeys(holder, "job", where);
            if (jobs == null) {
                continue;
            }
            List<String> commands = new ArrayList<>();
            if (entry.get("commands") instanceof List<?> rawCommands) {
                for (Object command : rawCommands) {
                    if (command != null && !command.toString().isBlank()) {
                        commands.add(command.toString().trim());
                    }
                }
            }
            String message = entry.get("message") == null ? null : entry.get("message").toString();
            Sound sound = entry.get("sound") == null ? null : resolveSound(entry.get("sound").toString(), "job_trigger");
            if (commands.isEmpty() && (message == null || message.isBlank()) && sound == null) {
                log.warning(where + " has no commands, message or sound - skipped");
                continue;
            }
            triggers.add(new JobTriggerMechanic.Trigger(kind, jobs, parseIntSet(entry.get("levels")),
                parseIntSet(entry.get("prestiges")), List.copyOf(commands), message, sound));
        }
        if (triggers.isEmpty()) {
            log.warning("job_trigger has no valid trigger - mechanic not loaded");
            return;
        }
        MechanicLimits limits = MechanicLimits.fromSection(section.getConfigurationSection("Mechanics.job_trigger"));
        mechanic.setJobTriggerMechanic(slot, List.copyOf(triggers), limits);
    }

    static Set<Integer> parseIntSet(Object raw) {
        Set<Integer> values = new HashSet<>();
        if (raw instanceof List<?> list) {
            for (Object value : list) {
                if (value instanceof Number number) {
                    values.add(number.intValue());
                }
            }
        } else if (raw instanceof Number number) {
            values.add(number.intValue());
        }
        return Set.copyOf(values);
    }

    /** Vanilla-Block hat Vorrang, sonst Nexo-ID; {@code nexo:<id>} erzwingt Nexo. {@code null} = Liste ohne gültigen Eintrag. */
    static JobBoostMechanic.BlockFilter parseJobBoostBlockFilter(List<String> raw) {
        if (raw.isEmpty()) {
            return JobBoostMechanic.BlockFilter.EMPTY;
        }
        Set<Material> materials = new HashSet<>();
        Set<String> nexoIds = new HashSet<>();
        for (String entry : raw) {
            String text = entry.trim();
            if (text.toLowerCase().startsWith("nexo:")) {
                text = text.substring(5);
            } else {
                Material material = Material.matchMaterial(text);
                if (material != null && material.isBlock()) {
                    materials.add(material);
                    continue;
                }
            }
            if (NexoItems.exists(text)) {
                nexoIds.add(text);
            } else {
                NexoAddon.getInstance().getLogger()
                    .warning("Unknown block '" + entry + "' in job_boost block_filter - ignored");
            }
        }
        if (materials.isEmpty() && nexoIds.isEmpty()) {
            return null;
        }
        return new JobBoostMechanic.BlockFilter(Set.copyOf(materials), Set.copyOf(nexoIds));
    }
}
