package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.items.ItemBuilder;
import zone.vao.nexoAddon.utils.LoreBlock;
import zone.vao.nexoAddon.utils.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.utils.hooks.JobSystemHook;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gemeinsamer Helper für Nutzungslimit ({@code uses}) und Weltbeschränkung ({@code worlds}).
 * Jede Mechanic liest ihn unverändert aus ihrem eigenen Abschnitt:
 *
 * <pre>
 * uses:
 *   max: 25
 *   on_empty: destroy   # destroy | keep | consume
 *   lore: "&lt;gray&gt;Nutzungen: &lt;white&gt;{uses}/{max}"
 * worlds:
 *   allow: [farmwelt]
 *   deny: []
 * requires:                # optional, Lyndara-JobSystem
 *   job: graeber
 *   min_level: 20
 *   min_prestige: 0
 *   message: "&lt;red&gt;Gräber Level &lt;level&gt; nötig"
 * </pre>
 *
 * Beispiel-Loader:
 * <pre>
 * MechanicLimits limits = MechanicLimits.fromSection(itemSection.getConfigurationSection("Mechanics.mein_key"));
 * // im Listener:
 * if (!limits.isAllowed(player.getWorld())) return;
 * switch (limits.tryUse(item)) {
 *     case EMPTY -&gt; { return; }                          // keep-Modus, Item ist leer
 *     case LAST_USE, USED, UNLIMITED -&gt; { / * Aktion ausführen * / }
 * }
 * player.getInventory().setItemInMainHand(item);          // geänderten Stack zurückschreiben
 * </pre>
 *
 * <b>Persistenz:</b> Der gesamte Zustand (aktuell, Maximum, zuletzt gerenderte Lore-Zeile) liegt
 * ausschließlich im PersistentDataContainer des Items. Es gibt keinen In-Memory-Zustand, daher
 * gehen Nutzungen bei Welt-/Servertausch, Relog oder Neustart nicht verloren - solange der Stack
 * samt NBT übertragen wird. Wegen des gemeinsamen Zustands sollten Items mit {@code uses}
 * nicht stapelbar sein.
 */
public final class MechanicLimits {

    /** Kein Limit, keine Weltbeschränkung. */
    public static final MechanicLimits NONE = new MechanicLimits(null, Set.of(), Set.of(), null);

    // Feste Namespace-Zeichenkette (nicht von der Plugin-Instanz abhängig) -> auf allen Servern identisch.
    private static final NamespacedKey USES_KEY = new NamespacedKey("nexoaddon", "limits_uses");
    private static final NamespacedKey MAX_KEY = new NamespacedKey("nexoaddon", "limits_max");

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    public enum OnEmpty {
        /** Der komplette Stack wird entfernt, sobald die letzte Nutzung verbraucht ist. */
        DESTROY,
        /** Das Item bleibt mit 0 Nutzungen erhalten, weitere Nutzung wird verweigert. */
        KEEP,
        /** Ein Item des Stacks wird entfernt; verbleibende Items starten mit vollen Nutzungen. */
        CONSUME
    }

    public enum UseResult {
        /** Kein Limit konfiguriert (oder kein Item) - Aktion erlaubt, nichts verändert. */
        UNLIMITED,
        /** Eine Nutzung abgezogen, es sind noch welche übrig. */
        USED,
        /** Letzte Nutzung verbraucht, {@link OnEmpty} wurde angewendet - Aktion erlaubt. */
        LAST_USE,
        /** Item hat 0 Nutzungen (nur im keep-Modus möglich) - Aktion verweigern. */
        EMPTY
    }

    public record Uses(int max, OnEmpty onEmpty, @Nullable String lore) {}

    /**
     * Voraussetzung an einen Job des Lyndara-JobSystems ({@code requires}).
     *
     * @param job      normalisierter Jobname (wird gegen das JobSystem geprüft)
     * @param minLevel Mindestlevel (bei genau {@code minPrestige}; höheres Prestige erfüllt jedes Level)
     * @param message  optionale MiniMessage-Nachricht, wenn die Voraussetzung fehlt
     */
    public record Requirement(String job, int minLevel, int minPrestige, @Nullable String message) {
    }

    /** Sekunden-Drossel der Voraussetzungs-Nachricht pro Spieler. */
    private static final long MESSAGE_THROTTLE_MS = 3000L;
    private static final Map<UUID, Long> LAST_MESSAGE = new ConcurrentHashMap<>();

    @Nullable
    private final Uses uses;
    private final Set<String> allow;
    private final Set<String> deny;
    @Nullable
    private final Requirement requirement;

    private MechanicLimits(@Nullable Uses uses, Set<String> allow, Set<String> deny,
                           @Nullable Requirement requirement) {
        this.uses = uses;
        this.allow = allow;
        this.deny = deny;
        this.requirement = requirement;
    }

    /** Liest {@code uses} und {@code worlds} aus dem Abschnitt der Mechanic. {@code null} ergibt {@link #NONE}. */
    public static MechanicLimits fromSection(@Nullable ConfigurationSection section) {
        if (section == null) {
            return NONE;
        }

        Uses uses = null;
        ConfigurationSection usesSection = section.getConfigurationSection("uses");
        if (usesSection != null) {
            int max = usesSection.getInt("max", -1);
            if (max > 0) {
                uses = new Uses(max, parseOnEmpty(usesSection.getString("on_empty")), usesSection.getString("lore"));
            }
        }

        Set<String> allow = lowerCaseSet(section.getStringList("worlds.allow"));
        Set<String> deny = lowerCaseSet(section.getStringList("worlds.deny"));

        Requirement requirement = parseRequirement(section.getConfigurationSection("requires"));

        if (uses == null && allow.isEmpty() && deny.isEmpty() && requirement == null) {
            return NONE;
        }
        return new MechanicLimits(uses, allow, deny, requirement);
    }

    /**
     * Liest {@code requires}. Ein vorhandener, aber unvollständiger Abschnitt (kein/unbekannter Job) wird mit
     * Warnung zu einer Voraussetzung, die nie erfüllt ist (fail-closed), damit ein Tippfehler nichts freischaltet.
     */
    @Nullable
    private static Requirement parseRequirement(@Nullable ConfigurationSection section) {
        if (section == null) {
            return null;
        }
        String job = JobSystemHook.normalize(section.getString("job", ""));
        int minLevel = Math.max(1, section.getInt("min_level", 1));
        int minPrestige = Math.max(0, section.getInt("min_prestige", 0));
        if (job.isEmpty()) {
            NexoAddon.getInstance().getLogger()
                .warning("requires needs a 'job' - the item can never be used until it is fixed");
        } else if (Boolean.FALSE.equals(JobSystemHook.isKnownJob(job))) {
            NexoAddon.getInstance().getLogger()
                .warning("Unknown job '" + section.getString("job") + "' in requires - the item can never be used");
        }
        return new Requirement(job, minLevel, minPrestige, section.getString("message"));
    }

    private static OnEmpty parseOnEmpty(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return OnEmpty.DESTROY;
        }
        try {
            return OnEmpty.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            NexoAddon.getInstance().getLogger()
                .warning("Invalid uses.on_empty '" + raw + "' (destroy|keep|consume), using destroy");
            return OnEmpty.DESTROY;
        }
    }

    private static Set<String> lowerCaseSet(List<String> values) {
        Set<String> set = new HashSet<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                set.add(value.trim().toLowerCase(Locale.ROOT));
            }
        }
        return Set.copyOf(set);
    }

    // ---------------------------------------------------------------- worlds

    /** Leere Listen bedeuten überall erlaubt. {@code deny} hat Vorrang vor {@code allow}. */
    public boolean isAllowed(@Nullable World world) {
        if (world == null) {
            return allow.isEmpty();
        }
        String name = world.getName().toLowerCase(Locale.ROOT);
        if (deny.contains(name)) {
            return false;
        }
        return allow.isEmpty() || allow.contains(name);
    }

    // -------------------------------------------------------------- requires

    /**
     * Welt erlaubt und Job-Voraussetzung ({@code requires}) erfüllt. Ohne {@code requires} gilt nur die Welt.
     * Fehlt das JobSystem oder sind die Daten des Spielers nicht geladen, ist die Voraussetzung nicht erfüllt.
     * Ist eine {@code message} konfiguriert, bekommt der Spieler sie (höchstens alle 3 Sekunden).
     */
    public boolean isAllowedFor(Player player) {
        if (!isAllowed(player.getWorld())) {
            return false;
        }
        if (requirement == null) {
            return true;
        }
        if (JobSystemHook.meets(player, requirement.job(), requirement.minPrestige(), requirement.minLevel())) {
            return true;
        }
        notifyMissing(player);
        return false;
    }

    private void notifyMissing(Player player) {
        if (requirement.message() == null || requirement.message().isBlank()) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = LAST_MESSAGE.get(player.getUniqueId());
        if (last != null && now - last < MESSAGE_THROTTLE_MS) {
            return;
        }
        LAST_MESSAGE.put(player.getUniqueId(), now);
        player.sendMessage(MINI.deserialize(requirement.message(),
            Placeholder.unparsed("level", Integer.toString(requirement.minLevel())),
            Placeholder.unparsed("prestige", Integer.toString(requirement.minPrestige()))));
    }

    public boolean hasRequirement() {
        return requirement != null;
    }

    // ------------------------------------------------------------------ uses

    public boolean hasUses() {
        return uses != null;
    }

    @Nullable
    public Uses uses() {
        return uses;
    }

    /** Aktuelle Nutzungen des Items; ohne gespeicherten Wert das konfigurierte Maximum, ohne Limit {@code -1}. */
    public int getUses(@Nullable ItemStack item) {
        if (uses == null) {
            return -1;
        }
        ItemMeta meta = metaOf(item);
        if (meta == null) {
            return uses.max();
        }
        return meta.getPersistentDataContainer().getOrDefault(USES_KEY, PersistentDataType.INTEGER, uses.max());
    }

    /** Auf dem Item gespeichertes Maximum; ohne gespeicherten Wert das konfigurierte, ohne Limit {@code -1}. */
    public int getMax(@Nullable ItemStack item) {
        if (uses == null) {
            return -1;
        }
        ItemMeta meta = metaOf(item);
        if (meta == null) {
            return uses.max();
        }
        return meta.getPersistentDataContainer().getOrDefault(MAX_KEY, PersistentDataType.INTEGER, uses.max());
    }

    /** {@code true}, wenn kein Limit konfiguriert ist oder das Item schon einen gespeicherten Nutzungsstand hat. */
    public boolean isInitialized(@Nullable ItemStack item) {
        if (uses == null) {
            return true;
        }
        ItemMeta meta = metaOf(item);
        return meta == null || meta.getPersistentDataContainer().has(USES_KEY, PersistentDataType.INTEGER);
    }

    /** Schreibt volle Nutzungen samt Lore-Zeile aufs Item (z. B. beim Erstellen/Geben). Idempotent. */
    public void init(ItemStack item) {
        if (uses == null) {
            return;
        }
        ItemMeta meta = metaOf(item);
        if (meta == null) {
            return;
        }
        write(meta, uses.max(), uses.max());
        item.setItemMeta(meta);
    }

    /**
     * Schreibt volle Nutzungen samt Lore-Zeile in die Nexo-Vorlage, damit jedes erzeugte Item (Crate, Give, Shop)
     * die Anzeige sofort trägt und nicht erst nach der ersten Nutzung. Idempotent.
     */
    public void applyDefaults(ItemBuilder builder) {
        if (uses == null) {
            return;
        }
        ItemStack template = builder.build().clone();
        init(template);
        ItemMeta meta = template.getItemMeta();
        if (meta == null) {
            return;
        }
        String line = meta.getPersistentDataContainer().get(LoreBlock.USES, PersistentDataType.STRING);
        if (line == null) {
            return; // lore: "" -> bewusst keine Zeile, Zustand bleibt lazy
        }
        List<Component> lore = meta.lore();
        builder.lore(lore == null ? List.of() : lore);
        builder.customTag(USES_KEY, PersistentDataType.INTEGER, uses.max());
        builder.customTag(MAX_KEY, PersistentDataType.INTEGER, uses.max());
        builder.customTag(LoreBlock.USES, PersistentDataType.STRING, line);
        builder.regenerateItem();
    }

    /**
     * Zeichnet die Lore-Zeile aus dem gespeicherten Zustand neu - nötig, wenn Nexo das Item aus der Config
     * neu aufbaut (Lore weg, PDC bleibt). Initialisiert fehlende Werte lazy mit dem Maximum.
     */
    public void refreshLore(ItemStack item) {
        if (uses == null) {
            return;
        }
        ItemMeta meta = metaOf(item);
        if (meta == null) {
            return;
        }
        write(meta, getUses(item), getMax(item));
        item.setItemMeta(meta);
    }

    /**
     * Zieht eine Nutzung ab. Verändert den übergebenen Stack (Meta bzw. Menge) - der Aufrufer muss ihn
     * danach ins Inventar zurückschreiben. Ohne gespeicherten Wert wird lazy mit dem Maximum gestartet.
     */
    public UseResult tryUse(@Nullable ItemStack item) {
        if (uses == null) {
            return UseResult.UNLIMITED;
        }
        ItemMeta meta = metaOf(item);
        if (meta == null) {
            return UseResult.UNLIMITED;
        }

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        int max = pdc.getOrDefault(MAX_KEY, PersistentDataType.INTEGER, uses.max());
        int current = pdc.getOrDefault(USES_KEY, PersistentDataType.INTEGER, max);
        if (current <= 0) {
            return UseResult.EMPTY;
        }

        int remaining = current - 1;
        if (remaining > 0) {
            write(meta, remaining, max);
            item.setItemMeta(meta);
            return UseResult.USED;
        }

        switch (uses.onEmpty()) {
            case KEEP -> {
                write(meta, 0, max);
                item.setItemMeta(meta);
            }
            case CONSUME -> {
                if (item.getAmount() > 1) {
                    item.setAmount(item.getAmount() - 1);
                    write(meta, max, max);
                    item.setItemMeta(meta);
                } else {
                    item.setAmount(0);
                }
            }
            case DESTROY -> item.setAmount(0);
        }
        return UseResult.LAST_USE;
    }

    /** Verify a staged debit on a detached clone before committing its associated world change. */
    public boolean isPreparedUse(ItemStack original, ItemStack charged, UseResult result) {
        if (!hasUses()) return true;
        if (result == UseResult.USED || (result == UseResult.LAST_USE && uses.onEmpty() == OnEmpty.KEEP)) {
            return charged.getAmount() == original.getAmount() && getUses(charged) == getUses(original) - 1;
        }
        if (result != UseResult.LAST_USE) return false;
        if (uses.onEmpty() == OnEmpty.CONSUME && original.getAmount() > 1) {
            return charged.getAmount() == original.getAmount() - 1 && getUses(charged) == getMax(original);
        }
        return charged.getAmount() == 0;
    }

    // -------------------------------------------------------------- internal

    @Nullable
    private static ItemMeta metaOf(@Nullable ItemStack item) {
        if (item == null || item.getType() == Material.AIR) {
            return null;
        }
        return item.getItemMeta();
    }

    private void write(ItemMeta meta, int current, int max) {
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(USES_KEY, PersistentDataType.INTEGER, current);
        pdc.set(MAX_KEY, PersistentDataType.INTEGER, max);
        applyLore(meta, pdc, current, max);
    }

    /**
     * LoreBlock ersetzt die Statuszeile unabhängig von Formatierungsänderungen und entfernt alte Duplikate.
     */
    private void applyLore(ItemMeta meta, PersistentDataContainer pdc, int current, int max) {
        // lore: not set -> shared default line; lore: "" -> explicitly no line.
        String template = uses == null ? null : uses.lore() != null ? uses.lore() : Messages.fallback("limits.uses");
        if (template == null || template.isBlank()) {
            LoreBlock.set(meta, LoreBlock.USES, null);
            return;
        }

        Component line = MINI.deserialize("<!italic>" + template
            .replace("{uses}", String.valueOf(current))
            .replace("{max}", String.valueOf(max)));
        LoreBlock.set(meta, LoreBlock.USES, line, template);
    }
}
