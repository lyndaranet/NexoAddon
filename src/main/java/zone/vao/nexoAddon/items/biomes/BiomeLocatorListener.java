package zone.vao.nexoAddon.items.biomes;

import com.nexomc.nexo.api.NexoItems;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.jspecify.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.biomes.BiomeLocatorMechanic.Mode;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;
import zone.vao.nexoAddon.utils.LocatorMessages;
import zone.vao.nexoAddon.utils.Messages;

/**
 * Biom-Locator: Menü zur Auswahl, zeitgeteilte Suche und Ergebnisanzeige. Es wird nie ein Chunk geladen: Das Biom
 * kommt aus dem Weltgenerator bzw. aus bereits geladenen Daten, die Suche läuft in Scheiben auf dem Scheduler des
 * Spielers (maximal {@code positions_per_tick} Punkte und {@code max_ms_per_tick} Millisekunden je Tick).
 */
public final class BiomeLocatorListener implements Listener {

    private static final NamespacedKey MODE_KEY = new NamespacedKey("nexoaddon", "biome_locator_mode");
    private static final NamespacedKey SCAN_ITEM = new NamespacedKey("nexoaddon", "biome_locator_item");

    /** Alles, was einen Server oder Scheduler braucht; in Tests ersetzbar. */
    interface Access {
        void playerLater(Player player, Runnable action, Runnable retired);

        /** Biom-Abtastung auf Höhe {@code y}; ohne Chunk-Laden. */
        BiomeScan.Sampler sampler(World world, int y);

        /** Biome, die diese Welt überhaupt erzeugen kann (Registry-Keys). */
        List<String> worldBiomes(World world);

        boolean message(Player player, String key, Object... args);

        boolean chat(Player player, String key, Object... args);

        long nanoTime();

        long now();

        void compass(Player player, int x, int z);

        /** Anzeigename eines Bioms (Language-DB, sonst Registry-Key). */
        String biomeName(Player player, String biomeKey);

        /** Himmelsrichtung als Text für den Vektor vom Spieler zum Ziel. */
        String direction(Player player, double dx, double dz);

        String modeName(Player player, Mode mode);

        /** Öffnet ein Menü; {@code true} nur, wenn es wirklich angezeigt wird. */
        boolean openGui(Player player, BiomeGui.Kind kind, List<BiomeGui.Entry> entries);
    }

    private final Access access;
    private record CooldownKey(UUID player, String item) {}
    private final Map<UUID, Search> active = new ConcurrentHashMap<>();
    private final Map<CooldownKey, Long> cooldowns = new ConcurrentHashMap<>();

    public BiomeLocatorListener() {
        this(new Access() {
            public void playerLater(Player player, Runnable action, Runnable retired) {
                NexoAddon.getInstance().getFoliaLib().getScheduler().runAtEntityLater(player, action, retired, 1L);
            }

            public BiomeScan.Sampler sampler(World world, int y) {
                // Folia: only the generator-driven query may be used from another region's thread.
                final boolean computed = NexoAddon.getInstance().getFoliaLib().isFolia();
                final Map<Biome, String> keys = new IdentityHashMap<>();
                return (x, z) -> {
                    final Biome biome = computed ? world.getComputedBiome(x, y, z) : world.getBiome(x, y, z);
                    return keys.computeIfAbsent(biome, b -> b.getKey().asString());
                };
            }

            public List<String> worldBiomes(World world) {
                final List<String> keys = new ArrayList<>();
                try {
                    for (final Biome biome : world.vanillaBiomeProvider().getBiomes(world)) keys.add(biome.getKey().asString());
                } catch (RuntimeException ignored) {
                    // No provider list: the picker then falls back to every registered biome.
                    org.bukkit.Registry.BIOME.forEach(biome -> keys.add(biome.getKey().asString()));
                }
                return keys;
            }

            public boolean message(Player player, String key, Object... args) {
                return Messages.send(player, "biome_locator." + key, args);
            }

            public boolean chat(Player player, String key, Object... args) {
                return Messages.chat(player, "biome_locator." + key, args);
            }

            public long nanoTime() { return System.nanoTime(); }

            public long now() { return System.currentTimeMillis(); }

            public void compass(Player player, int x, int z) {
                player.setCompassTarget(new Location(player.getWorld(), x + 0.5, player.getLocation().getY(), z + 0.5));
            }

            public String biomeName(Player player, String biomeKey) { return BiomeGui.name(player, biomeKey); }

            public String direction(Player player, double dx, double dz) {
                return Messages.text(player, "block_locator.direction." + LocatorMessages.directionKey(dx, dz));
            }

            public String modeName(Player player, Mode mode) {
                return Messages.text(player, "biome_locator.mode_" + mode.name().toLowerCase(Locale.ROOT));
            }

            public boolean openGui(Player player, BiomeGui.Kind kind, List<BiomeGui.Entry> entries) {
                final BiomeGui gui = new BiomeGui(player, kind, entries);
                gui.render(player);
                return player.openInventory(gui.getInventory()) != null;
            }
        });
    }

    BiomeLocatorListener(final Access access) {
        this.access = access;
    }

    private static final class Search {
        final Player player;
        final UUID uuid;
        final World world;
        final int slot;
        final ItemStack original;
        final BiomeLocatorMechanic mechanic;
        final Mode mode;
        final @Nullable String target;
        final BiomeScan scan;
        final BiomeScan.Sampler sampler;

        Search(final Player player, final ItemStack original, final BiomeLocatorMechanic mechanic, final Mode mode,
               final @Nullable String target, final BiomeScan.Sampler sampler) {
            this.player = player;
            uuid = player.getUniqueId();
            world = player.getWorld();
            slot = player.getInventory().getHeldItemSlot();
            this.original = original;
            this.mechanic = mechanic;
            this.mode = mode;
            this.target = target;
            this.sampler = sampler;
            final Location origin = player.getLocation();
            scan = new BiomeScan(origin.getBlockX(), origin.getBlockZ(), mechanic.radius(), mechanic.step());
        }

        Set<String> targets() {
            return target == null ? Set.of() : Set.of(target);
        }
    }

    // --------------------------------------------------------------- Auslöser

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(final PlayerInteractEvent event) {
        // RIGHT_CLICK_AIR is often pre-cancelled by Bukkit: only an explicit item-use denial counts.
        if (event.getHand() != EquipmentSlot.HAND
            || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)
            || event.useItemInHand() == Event.Result.DENY
            || (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.useInteractedBlock() == Event.Result.DENY)) return;
        final Player player = event.getPlayer();
        final String id = NexoItems.idFromItem(player.getInventory().getItemInMainHand());
        final var mechanics = id == null ? null : NexoAddon.getInstance().getMechanics().get(id);
        final BiomeLocatorMechanic mechanic = mechanics == null ? null : mechanics.getBiomeLocatorMechanic();
        if (mechanic == null) return;
        event.setCancelled(true);
        if (player.isSneaking()) toggleMode(player, mechanic);
        else activate(player, id, mechanic);
    }

    private void toggleMode(final Player player, final BiomeLocatorMechanic mechanic) {
        if (mechanic.modes().size() < 2 || active.containsKey(player.getUniqueId())) return;
        final ItemStack held = player.getInventory().getItemInMainHand();
        final Mode next = mechanic.next(modeOf(held, mechanic));
        final var meta = held.getItemMeta();
        if (meta == null) return;
        meta.getPersistentDataContainer().set(MODE_KEY, PersistentDataType.STRING, next.name().toLowerCase(Locale.ROOT));
        if (held.setItemMeta(meta)) {
            player.getInventory().setItemInMainHand(held);
            access.message(player, "mode_changed", access.modeName(player, next));
        }
    }

    static Mode modeOf(final ItemStack item, final BiomeLocatorMechanic mechanic) {
        final var meta = item.getItemMeta();
        final String stored = meta == null ? null : meta.getPersistentDataContainer().get(MODE_KEY, PersistentDataType.STRING);
        if (stored != null) {
            for (final Mode mode : mechanic.modes()) {
                if (mode.name().equalsIgnoreCase(stored)) return mode;
            }
        }
        return mechanic.defaultMode();
    }

    enum Start { STARTED, BUSY, DENIED, EMPTY, COOLDOWN, NOTHING }

    private void activate(final Player player, final String itemId, final BiomeLocatorMechanic mechanic) {
        if (active.containsKey(player.getUniqueId())) return;
        if (!mechanic.limits().isAllowedFor(player)) {
            access.message(player, "denied");
            return;
        }
        final ItemStack held = player.getInventory().getItemInMainHand();
        if (mechanic.limits().hasUses() && mechanic.limits().getUses(held) <= 0) {
            access.message(player, "empty");
            return;
        }
        if (modeOf(held, mechanic) == Mode.SCAN) {
            start(player, itemId, mechanic, Mode.SCAN, null);
        } else {
            openPicker(player, mechanic);
        }
    }

    private void openPicker(final Player player, final BiomeLocatorMechanic mechanic) {
        final List<String> keys = access.worldBiomes(player.getWorld()).stream().filter(mechanic::allows).distinct()
            .sorted(Comparator.comparing((String key) -> access.biomeName(player, key))).toList();
        if (keys.isEmpty()) {
            access.message(player, "no_biomes");
            return;
        }
        access.openGui(player, BiomeGui.Kind.PICKER, keys.stream().map(k -> new BiomeGui.Entry(k, null)).toList());
    }

    // ------------------------------------------------------------------ Menü

    @EventHandler(priority = EventPriority.HIGH)
    public void onGuiClick(final InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof BiomeGui gui)
            || !(event.getWhoClicked() instanceof Player player)) return;
        event.setCancelled(true); // read-only, in every slot and for every click type
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;
        final BiomeGui.Entry entry = gui.click(player, event.getSlot());
        if (entry == null) return;
        if (gui.kind() == BiomeGui.Kind.PICKER) {
            // Closing inside the click event is unsafe: finish on the next tick, then start.
            access.playerLater(player, () -> {
                player.closeInventory();
                final String id = NexoItems.idFromItem(player.getInventory().getItemInMainHand());
                final var mechanics = id == null ? null : NexoAddon.getInstance().getMechanics().get(id);
                final BiomeLocatorMechanic mechanic = mechanics == null ? null : mechanics.getBiomeLocatorMechanic();
                if (mechanic != null && mechanic.allows(entry.biome())) start(player, id, mechanic, Mode.SEARCH, entry.biome());
            }, () -> { });
        } else if (entry.hit() != null) {
            final var mechanics = NexoAddon.getInstance().getMechanics()
                .get(String.valueOf(NexoItems.idFromItem(player.getInventory().getItemInMainHand())));
            final BiomeLocatorMechanic mechanic = mechanics == null ? null : mechanics.getBiomeLocatorMechanic();
            if (mechanic != null) announce(player, mechanic, entry.hit());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onGuiDrag(final InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof BiomeGui) event.setCancelled(true);
    }

    // ----------------------------------------------------------------- Suche

    Start start(final Player player, final String itemId, final BiomeLocatorMechanic mechanic, final Mode mode,
                final @Nullable String target) {
        final UUID uuid = player.getUniqueId();
        if (active.containsKey(uuid)) return Start.BUSY;
        if (!player.isOnline() || !mechanic.limits().isAllowedFor(player)) return Start.DENIED;
        final ItemStack held = player.getInventory().getItemInMainHand();
        if (mechanic.limits().hasUses() && mechanic.limits().getUses(held) <= 0) {
            access.message(player, "empty");
            return Start.EMPTY;
        }
        final long now = access.now();
        cooldowns.entrySet().removeIf(entry -> entry.getValue() <= now);
        final CooldownKey key = new CooldownKey(uuid, itemId);
        final long remaining = cooldowns.getOrDefault(key, 0L) - now;
        if (remaining > 0) {
            access.message(player, "cooldown", (remaining + 999) / 1000);
            return Start.COOLDOWN;
        }
        // Per-start marker tells two otherwise identical exemplars in the same slot apart.
        final var meta = held.getItemMeta();
        if (meta == null) return Start.DENIED;
        meta.getPersistentDataContainer().set(SCAN_ITEM, PersistentDataType.STRING, UUID.randomUUID().toString());
        if (!held.setItemMeta(meta)) return Start.DENIED;
        player.getInventory().setItemInMainHand(held);
        final int y = Math.max(player.getWorld().getMinHeight(), Math.min(player.getWorld().getMaxHeight() - 1,
            player.getLocation().getBlockY()));
        final Search search = new Search(player, held.clone(), mechanic, mode, target,
            access.sampler(player.getWorld(), y));
        if (active.putIfAbsent(uuid, search) != null) return Start.BUSY;
        // The cooldown starts with the search, so a cancelled search cannot be restarted for free.
        cooldowns.put(key, now + mechanic.cooldownSeconds() * 1000L);
        if (mode == Mode.SEARCH && target != null) {
            access.message(player, "searching", access.biomeName(player, target), mechanic.radius());
        } else {
            access.message(player, "scanning", mechanic.radius());
        }
        queue(search);
        return Start.STARTED;
    }

    private boolean active(final Search search) {
        return active.get(search.uuid) == search;
    }

    /** Auf dem Scheduler des Spielers: Suche noch gültig (Spieler, Welt, Slot, Item, Limits)? */
    private boolean valid(final Search search) {
        if (!active(search)) return false;
        final Player player = search.player;
        if (!player.isOnline() || player.getWorld() != search.world
            || player.getInventory().getHeldItemSlot() != search.slot
            || !search.original.equals(player.getInventory().getItemInMainHand())
            || !search.mechanic.limits().isAllowedFor(player)
            || (search.mechanic.limits().hasUses()
                && search.mechanic.limits().getUses(player.getInventory().getItemInMainHand()) <= 0)) {
            if (player.isOnline()) access.message(player, "cancelled");
            finish(search);
            return false;
        }
        return true;
    }

    private void queue(final Search search) {
        access.playerLater(search.player, () -> {
            if (!valid(search)) return;
            slice(search);
        }, () -> finish(search));
    }

    /** Eine Scheibe: höchstens {@code positions_per_tick} Punkte und {@code max_ms_per_tick} Millisekunden. */
    private void slice(final Search search) {
        final BiomeLocatorMechanic mechanic = search.mechanic;
        final long deadline = access.nanoTime() + mechanic.maxMsPerTick() * 1_000_000L;
        search.scan.advance(search.sampler, search.mode == Mode.SEARCH ? biome -> biome.equals(search.target)
            : mechanic::allows, mechanic.positionsPerTick(), deadline, access::nanoTime);
        if (!search.scan.finished(search.targets())) {
            queue(search);
            return;
        }
        if (search.mode == Mode.SEARCH) {
            final BiomeScan.Hit hit = search.target == null ? null : search.scan.nearest().get(search.target);
            if (hit == null) access.message(search.player, "not_found", mechanic.radius());
            else announce(search.player, mechanic, hit, true);
        } else {
            showResults(search);
        }
        finish(search);
    }

    private void showResults(final Search search) {
        final List<BiomeGui.Entry> entries = search.scan.nearest().values().stream()
            .sorted(Comparator.comparingDouble(BiomeScan.Hit::distance))
            .map(hit -> new BiomeGui.Entry(hit.biome(), hit)).toList();
        if (entries.isEmpty()) {
            access.message(search.player, "not_found", search.mechanic.radius());
            return;
        }
        final ItemStack used = search.player.getInventory().getItemInMainHand().clone();
        if (search.mechanic.limits().tryUse(used) == MechanicLimits.UseResult.EMPTY) return;
        // Deducted only when the list is really shown.
        if (access.openGui(search.player, BiomeGui.Kind.RESULTS, entries) && search.mechanic.limits().hasUses()) {
            search.player.getInventory().setItemInMainHand(used);
        }
    }

    private void announce(final Player player, final BiomeLocatorMechanic mechanic, final BiomeScan.Hit hit) {
        announce(player, mechanic, hit, false);
    }

    /** Zeigt Richtung und Entfernung im Chat (bleibt nachlesbar); die Nutzung wird nur beim Suchergebnis abgezogen. */
    private void announce(final Player player, final BiomeLocatorMechanic mechanic, final BiomeScan.Hit hit,
                          final boolean charge) {
        ItemStack used = null;
        if (charge) {
            used = player.getInventory().getItemInMainHand().clone();
            if (mechanic.limits().tryUse(used) == MechanicLimits.UseResult.EMPTY) return;
        }
        final Location current = player.getLocation();
        final double dx = hit.x() + 0.5 - current.getX();
        final double dz = hit.z() + 0.5 - current.getZ();
        final String direction = access.direction(player, dx, dz);
        final boolean shown = access.chat(player, "found", access.biomeName(player, hit.biome()), direction,
            String.format(Locale.ROOT, "%.0f", Math.sqrt(dx * dx + dz * dz)), hit.x() + " " + hit.z());
        if (shown && used != null && mechanic.limits().hasUses()) {
            player.getInventory().setItemInMainHand(used);
        }
        if (shown && mechanic.compass()) access.compass(player, hit.x(), hit.z());
    }

    // ---------------------------------------------------------------- Abbruch

    private void finish(final Search search) {
        active.remove(search.uuid, search);
    }

    private void cancel(final UUID uuid) {
        active.remove(uuid);
    }

    @EventHandler public void onQuit(final PlayerQuitEvent event) { cancel(event.getPlayer().getUniqueId()); }

    @EventHandler public void onWorldChange(final PlayerChangedWorldEvent event) { cancel(event.getPlayer().getUniqueId()); }

    @EventHandler public void onDeath(final PlayerDeathEvent event) { cancel(event.getEntity().getUniqueId()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeld(final PlayerItemHeldEvent event) { cancel(event.getPlayer().getUniqueId()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwap(final PlayerSwapHandItemsEvent event) { cancel(event.getPlayer().getUniqueId()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(final PlayerDropItemEvent event) { cancel(event.getPlayer().getUniqueId()); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSlotChange(final PlayerInventorySlotChangeEvent event) {
        final Search search = active.get(event.getPlayer().getUniqueId());
        if (search != null && event.getSlot() == search.slot && !search.original.equals(event.getNewItemStack())) {
            finish(search);
        }
    }

    // Inventory moves can swap a same-ID exemplar and even move it back within one tick: cancel conservatively.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(final InventoryClickEvent event) { cancel(event.getWhoClicked().getUniqueId()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryDrag(final InventoryDragEvent event) { cancel(event.getWhoClicked().getUniqueId()); }

    @EventHandler
    public void onDisable(final PluginDisableEvent event) {
        if (event.getPlugin() == NexoAddon.getInstance()) {
            active.clear();
            cooldowns.clear();
        }
    }
}
