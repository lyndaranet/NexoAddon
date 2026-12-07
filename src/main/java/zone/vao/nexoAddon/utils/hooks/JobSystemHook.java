package zone.vao.nexoAddon.utils.hooks;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;

/**
 * Soft-Anbindung an das Lyndara-JobSystem (Plugin {@code JobSystem}). Das JobSystem ist privat und wird bewusst
 * nicht als Compile-Dependency eingebunden: Events und die {@code JobsApi} werden per Reflection gelesen. Fehlt das
 * Plugin oder ist es zu alt, passiert nichts und NexoAddon läuft normal weiter.
 * <p>
 * Vertrag (JobSystem, Paket {@code net.lyndara.jobsystem.api}): {@code JobRewardEvent} (XP/Coins skalieren),
 * {@code JobPerkRollEvent} (Perk-Chance skalieren), {@code JobLevelUpEvent}, {@code JobPrestigeEvent},
 * {@code JobOrderCompleteEvent} (nur lesen) und {@code JobsApi} (Level/Prestige abfragen, über den ServicesManager).
 * Alle Aufrufe laufen auf dem Main-Thread.
 */
public final class JobSystemHook {

    private static final String PLUGIN_NAME = "JobSystem";
    private static final String API_PACKAGE = "net.lyndara.jobsystem.api.";

    private static boolean initialized;
    private static boolean available;
    private static boolean reportedMissing;
    private static ClassLoader loader;
    private static Class<?> jobClass;
    private static Class<?> apiClass;
    private static Method apiMeets;
    private static Method apiLevel;
    private static Method apiPrestige;
    private static Method jobDisplayNameDe;

    private static final ConcurrentHashMap<String, Method> METHODS = new ConcurrentHashMap<>();
    /** Job-Konstante → normalisierte Namen (Enum-Name und deutscher Anzeigename), einmal berechnet. */
    private static final ConcurrentHashMap<Object, Set<String>> JOB_KEYS = new ConcurrentHashMap<>();

    private JobSystemHook() {
    }

    // ------------------------------------------------------------------ Datentypen

    /** Ein Job-Reward, bevor er ausgezahlt wird. Faktoren wirken auf Aktions-XP bzw. Aktions-Coins. */
    public static final class Reward {
        private final Object event;
        private final Player player;
        private final Object job;
        private final String actionKey;
        private final Block block;

        private Reward(Object event, Player player, Object job, String actionKey, Block block) {
            this.event = event;
            this.player = player;
            this.job = job;
            this.actionKey = actionKey;
            this.block = block;
        }

        public Player player() {
            return player;
        }

        /** Normalisierte Namen des Jobs, z. B. {@code digger} und {@code graeber}. */
        public Set<String> jobKeys() {
            return keysOf(job);
        }

        /** Aktions-Key des JobSystems in Großschreibung, z. B. {@code BREAK_DIRT} (leer, wenn keiner). */
        public String actionKey() {
            return actionKey;
        }

        /** Der abgebaute Block bei Block-Aktionen, sonst {@code null}. */
        public @Nullable Block block() {
            return block;
        }

        /** Hat der Spieler in diesem Job mindestens dieses Prestige und (bei genau diesem Prestige) Level? */
        public boolean meets(int minPrestige, int minLevel) {
            return meetsJob(player, job, minPrestige, minLevel);
        }

        /** Multipliziert die Faktoren des Events (mehrere Plugins kombinieren sich). Werte {@code <= 1} tun nichts. */
        public void boost(double xpFactor, double moneyFactor) {
            try {
                if (xpFactor > 1.0) {
                    method(event, "multiplyXp", double.class).invoke(event, xpFactor);
                }
                if (moneyFactor > 1.0) {
                    method(event, "multiplyMoney", double.class).invoke(event, moneyFactor);
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                warn("JobSystem boost failed: " + e);
            }
        }
    }

    /** Ein bevorstehender Wurf des Start-Perks eines Jobs. */
    public static final class PerkRoll {
        private final Object event;
        private final Player player;
        private final Object job;
        private final String actionKey;

        private PerkRoll(Object event, Player player, Object job, String actionKey) {
            this.event = event;
            this.player = player;
            this.job = job;
            this.actionKey = actionKey;
        }

        public Player player() {
            return player;
        }

        public Set<String> jobKeys() {
            return keysOf(job);
        }

        public String actionKey() {
            return actionKey;
        }

        public boolean meets(int minPrestige, int minLevel) {
            return meetsJob(player, job, minPrestige, minLevel);
        }

        /** Multipliziert die Perk-Chance. Werte {@code <= 1} tun nichts. */
        public void boost(double chanceFactor) {
            try {
                if (chanceFactor > 1.0) {
                    method(event, "multiplyChance", double.class).invoke(event, chanceFactor);
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                warn("JobSystem perk boost failed: " + e);
            }
        }
    }

    public enum Kind {
        LEVEL_UP("JobLevelUpEvent"), PRESTIGE("JobPrestigeEvent"), ORDER_COMPLETE("JobOrderCompleteEvent");

        private final String eventClass;

        Kind(String eventClass) {
            this.eventClass = eventClass;
        }

        public static @Nullable Kind parse(String raw) {
            for (Kind kind : values()) {
                if (kind.name().equalsIgnoreCase(raw.trim())) {
                    return kind;
                }
            }
            return null;
        }
    }

    /** Ein abgeschlossenes Job-Ereignis (Level-Up, Prestige, Tagesauftrag). Nur lesen. */
    public record JobAction(Kind kind, Player player, String jobName, String jobDisplayName, Set<String> jobKeys,
                            int level, int prestige) {
    }

    // ------------------------------------------------------------------ Start

    public static boolean isAvailable() {
        return available;
    }

    /**
     * Verbindet sich mit dem JobSystem, falls installiert und kompatibel. Mehrfacher Aufruf ist harmlos.
     *
     * @return {@code true}, wenn JobSystem samt {@code JobsApi} nutzbar ist
     */
    public static synchronized boolean init(NexoAddon plugin) {
        if (initialized) {
            return available;
        }
        Plugin jobSystem = Bukkit.getPluginManager().getPlugin(PLUGIN_NAME);
        if (jobSystem == null || !jobSystem.isEnabled()) {
            if (!reportedMissing) {
                reportedMissing = true;
                plugin.getLogger().info("JobSystem not found - job mechanics (job_boost, job_trigger, requires) stay inactive.");
            }
            return false; // nicht als initialisiert merken: JobSystem könnte später laden
        }
        initialized = true;
        try {
            loader = jobSystem.getClass().getClassLoader();
            jobClass = Class.forName("net.lyndara.jobsystem.job.Job", true, loader);
            apiClass = Class.forName(API_PACKAGE + "JobsApi", true, loader);
            apiMeets = apiClass.getMethod("meets", java.util.UUID.class, jobClass, int.class, int.class);
            apiLevel = apiClass.getMethod("getLevel", java.util.UUID.class, jobClass);
            apiPrestige = apiClass.getMethod("getPrestige", java.util.UUID.class, jobClass);
            jobDisplayNameDe = jobClass.getMethod("displayNameDe");
            available = true;
            plugin.getLogger().info("JobSystem found - job mechanics are active.");
        } catch (ReflectiveOperationException | LinkageError e) {
            plugin.getLogger().warning("JobSystem found but its API is not compatible (" + e
                + ") - job mechanics stay inactive. Update JobSystem.");
        }
        return available;
    }

    /** Hört auf das {@code JobRewardEvent} (XP/Coins vor der Vergabe). */
    public static boolean onReward(NexoAddon plugin, Consumer<Reward> handler) {
        return listen(plugin, "JobRewardEvent", event -> {
            Player player = (Player) call(event, "getPlayer");
            Object job = call(event, "getJob");
            String actionKey = (String) call(event, "getActionKey");
            Block block = (Block) call(event, "getBlock");
            handler.accept(new Reward(event, player, job, upper(actionKey), block));
        });
    }

    /** Hört auf das {@code JobPerkRollEvent} (Chance des Start-Perks vor dem Wurf). */
    public static boolean onPerkRoll(NexoAddon plugin, Consumer<PerkRoll> handler) {
        return listen(plugin, "JobPerkRollEvent", event -> {
            Player player = (Player) call(event, "getPlayer");
            Object job = call(event, "getJob");
            String actionKey = (String) call(event, "getActionKey");
            handler.accept(new PerkRoll(event, player, job, upper(actionKey)));
        });
    }

    /** Hört auf Level-Up, Prestige und Tagesauftrag (nach der Vergabe). */
    public static boolean onJobAction(NexoAddon plugin, Consumer<JobAction> handler) {
        boolean any = false;
        for (Kind kind : Kind.values()) {
            any |= listen(plugin, kind.eventClass, event -> {
                Player player = (Player) call(event, "getPlayer");
                Object job = call(event, "getJob");
                int level;
                int prestige;
                switch (kind) {
                    case LEVEL_UP -> {
                        level = (int) call(event, "getNewLevel");
                        prestige = (int) call(event, "getPrestige");
                    }
                    case PRESTIGE -> {
                        level = 1;
                        prestige = (int) call(event, "getNewPrestige");
                    }
                    default -> {
                        level = readInt(apiLevel, player, job);
                        prestige = readInt(apiPrestige, player, job);
                    }
                }
                handler.accept(new JobAction(kind, player, ((Enum<?>) job).name(), displayName(job), keysOf(job),
                    level, prestige));
            });
        }
        return any;
    }

    private static boolean listen(NexoAddon plugin, String eventSimpleName, ThrowingConsumer handler) {
        if (!init(plugin)) {
            return false;
        }
        try {
            Class<?> eventClass = Class.forName(API_PACKAGE + eventSimpleName, true, loader);
            Bukkit.getPluginManager().registerEvent(eventClass.asSubclass(Event.class), new Listener() {
            }, EventPriority.NORMAL, (listener, event) -> {
                if (!eventClass.isInstance(event)) {
                    return;
                }
                try {
                    handler.accept(event);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    plugin.getLogger().warning(eventSimpleName + " handling failed: " + e);
                }
            }, plugin, false);
            return true;
        } catch (ReflectiveOperationException | LinkageError e) {
            plugin.getLogger().warning("JobSystem has no compatible " + eventSimpleName + " (" + e
                + ") - the mechanic using it stays inactive. Update JobSystem.");
            return false;
        }
    }

    @FunctionalInterface
    private interface ThrowingConsumer {
        void accept(Object event) throws ReflectiveOperationException;
    }

    // ------------------------------------------------------------------ Abfragen

    /**
     * Anforderung an einen Job. {@code false}, wenn das JobSystem fehlt, der Job unbekannt ist oder die Daten des
     * Spielers noch nicht geladen sind (fail-closed).
     */
    public static boolean meets(Player player, String normalizedJob, int minPrestige, int minLevel) {
        if (!available) {
            return false;
        }
        Object job = jobByKey(normalizedJob);
        return job != null && meetsJob(player, job, minPrestige, minLevel);
    }

    private static boolean meetsJob(Player player, Object job, int minPrestige, int minLevel) {
        if (!available) {
            return false;
        }
        try {
            Object api = Bukkit.getServicesManager().load(apiClass);
            return api != null && (boolean) apiMeets.invoke(api, player.getUniqueId(), job, minPrestige, minLevel);
        } catch (ReflectiveOperationException | RuntimeException e) {
            warn("JobsApi call failed: " + e);
            return false;
        }
    }

    private static int readInt(Method getter, Player player, Object job) {
        try {
            Object api = Bukkit.getServicesManager().load(apiClass);
            return api == null ? 0 : ((OptionalInt) getter.invoke(api, player.getUniqueId(), job)).orElse(0);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0;
        }
    }

    /**
     * Prüft einen Job-Namen aus der Config gegen die Jobs des installierten JobSystems.
     *
     * @return {@code null}, wenn der Hook nicht aktiv ist (nicht prüfbar), sonst ob der Job existiert
     */
    public static @Nullable Boolean isKnownJob(String normalizedName) {
        return available ? jobByKey(normalizedName) != null : null;
    }

    private static @Nullable Object jobByKey(String normalizedName) {
        try {
            for (Object job : jobClass.getEnumConstants()) {
                if (keysOf(job).contains(normalizedName)) {
                    return job;
                }
            }
        } catch (RuntimeException ignored) {
            // fällt auf "unbekannt" zurück
        }
        return null;
    }

    // ------------------------------------------------------------------ Helfer

    private static Set<String> keysOf(Object job) {
        return JOB_KEYS.computeIfAbsent(job, j -> Set.copyOf(new java.util.HashSet<>(
                java.util.List.of(normalize(((Enum<?>) j).name()), normalize(displayName(j))))));
    }

    private static String displayName(Object job) {
        try {
            return (String) jobDisplayNameDe.invoke(job);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return String.valueOf(job);
        }
    }

    private static Object call(Object target, String name) throws ReflectiveOperationException {
        return method(target, name).invoke(target);
    }

    private static Method method(Object target, String name, Class<?>... params) throws NoSuchMethodException {
        String key = target.getClass().getName() + "#" + name;
        Method cached = METHODS.get(key);
        if (cached != null) {
            return cached;
        }
        Method found = target.getClass().getMethod(name, params);
        METHODS.put(key, found);
        return found;
    }

    private static String upper(@Nullable String text) {
        return text == null ? "" : text.toUpperCase(Locale.ROOT);
    }

    private static void warn(String message) {
        NexoAddon.getInstance().getLogger().warning(message);
    }

    /**
     * Job-Namen aus der Config tolerant vergleichbar machen: klein, Umlaute aufgelöst, nur Buchstaben/Ziffern
     * ({@code Gräber} → {@code graeber}, {@code FURNITURE_MAKER} → {@code furnituremaker}).
     */
    public static String normalize(String raw) {
        String s = raw.toLowerCase(Locale.ROOT)
            .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                out.append(c);
            }
        }
        return out.toString();
    }
}
