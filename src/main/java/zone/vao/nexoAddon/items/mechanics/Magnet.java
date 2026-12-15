package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.storage.ItemStorage;
import zone.vao.nexoAddon.items.storage.ItemStorageMechanic;

public record Magnet(boolean enabled, int radius, double pullSpeed,
                     String particleType, int particleAmount,
                     String soundType, float soundVolume, float soundPitch,
                     String activeLore, String inactiveLore,
                     boolean plotOnly, boolean trustedPlots, boolean wildernessOnly,
                     @Nullable DropFilter dropFilter, boolean items, boolean experience, WorldFilter worlds,
                     Collect collect) {

    /** Wie aufgesammelte Items zum Spieler kommen. */
    public enum Collect {
        /** Das Item fliegt zum Spieler und wird vanilla aufgenommen (bisheriges Verhalten). */
        PULL,
        /** Das Item geht sofort ins Inventar; was nicht passt, bleibt liegen. */
        DIRECT,
        /** Das Item geht in das erste passende Speicher-Item; der Rest wird normal herangezogen. */
        STORAGE;

        /** @throws IllegalArgumentException wenn der Wert unbekannt ist ({@code null} = Standard {@link #PULL}) */
        public static Collect parse(@Nullable final Object raw) {
            if (raw == null) {
                return PULL;
            }
            try {
                return valueOf(raw.toString().trim().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("collect: invalid value '" + raw + "' (expected pull, direct or storage)");
            }
        }
    }

    public Magnet(final boolean enabled, final int radius, final double pullSpeed,
                  final String particleType, final int particleAmount, final String soundType,
                  final float soundVolume, final float soundPitch, final String activeLore, final String inactiveLore,
                  final boolean plotOnly, final boolean trustedPlots, final boolean wildernessOnly,
                  @Nullable final DropFilter dropFilter, final boolean items, final boolean experience,
                  final WorldFilter worlds) {
        this(enabled, radius, pullSpeed, particleType, particleAmount, soundType, soundVolume, soundPitch,
            activeLore, inactiveLore, plotOnly, trustedPlots, wildernessOnly, dropFilter, items, experience, worlds,
            Collect.PULL);
    }

    public Magnet(final boolean enabled, final int radius, final double pullSpeed,
                  final String particleType, final int particleAmount, final String soundType,
                  final float soundVolume, final float soundPitch, final String activeLore, final String inactiveLore,
                  final boolean plotOnly, final boolean trustedPlots, final boolean wildernessOnly,
                  @Nullable final DropFilter dropFilter, final boolean items, final boolean experience) {
        this(enabled, radius, pullSpeed, particleType, particleAmount, soundType, soundVolume, soundPitch,
            activeLore, inactiveLore, plotOnly, trustedPlots, wildernessOnly, dropFilter, items, experience,
            WorldFilter.NONE);
    }

    private static final NamespacedKey ACTIVE_KEY = new NamespacedKey(NexoAddon.getInstance(), "magnet_active");
    private static final MiniMessage MINI = MiniMessage.builder()
        .postProcessor(pro -> pro.decoration(TextDecoration.ITALIC, false)).build();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    public static boolean hasMagnet(String itemId) {
        if (itemId == null) {
            return false;
        }
        Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(itemId);
        return mechanics != null && mechanics.getMagnet() != null && mechanics.getMagnet().enabled();
    }

    /**
     * Gibt zurück ob der Magnet für dieses Item-Stack aktiv ist (Standard: true).
     */
    public static boolean isActive(ItemStack item) {
        if (item == null || item.getItemMeta() == null) {
            return true;
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        if (!pdc.has(ACTIVE_KEY, PersistentDataType.BOOLEAN)) {
            return true;
        }
        return Boolean.TRUE.equals(pdc.get(ACTIVE_KEY, PersistentDataType.BOOLEAN));
    }

    /**
     * Setzt den Aktiv-Status und aktualisiert die Lore des Items.
     */
    public static void setActive(ItemStack item, boolean active, Magnet magnet) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }

        meta.getPersistentDataContainer().set(ACTIVE_KEY, PersistentDataType.BOOLEAN, active);

        Component newLine = MINI.deserialize(active ? magnet.activeLore() : magnet.inactiveLore());
        String newLinePlain = PLAIN.serialize(newLine);

        // Lore-Zeile des anderen Zustands zum Suchen
        Component oldLine = MINI.deserialize(active ? magnet.inactiveLore() : magnet.activeLore());
        String oldLinePlain = PLAIN.serialize(oldLine);

        List<Component> lore = meta.lore();
        if (lore == null) {
            lore = new ArrayList<>();
        }

        boolean replaced = false;
        for (int i = 0; i < lore.size(); i++) {
            String linePlain = PLAIN.serialize(lore.get(i));
            if (linePlain.equals(oldLinePlain) || linePlain.equals(newLinePlain)) {
                lore.set(i, newLine);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            lore.add(newLine);
        }

        meta.lore(lore);
        item.setItemMeta(meta);
    }

    public static class MagnetListener implements Listener {

        @EventHandler
        public void onRightClick(PlayerInteractEvent event) {
            if (event.getHand() != EquipmentSlot.HAND) {
                return;
            }
            if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
                return;
            }

            Player player = event.getPlayer();
            ItemStack item = player.getInventory().getItemInMainHand();
            String itemId = NexoItems.idFromItem(item);

            if (!hasMagnet(itemId) || opensStorageInstead(player, item)) {
                return;
            }

            Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(itemId);
            Magnet magnet = mechanics.getMagnet();

            boolean nowActive = !isActive(item);
            setActive(item, nowActive, magnet);
            // ItemStack-Referenz im Inventar aktualisieren
            player.getInventory().setItemInMainHand(item);
        }

        /** Shift + Rechtsklick öffnet das Lager desselben Items (item_storage) und schaltet den Magneten nicht um. */
        static boolean opensStorageInstead(final Player player, final ItemStack item) {
            final ItemStorageMechanic storage = ItemStorage.mechanicOf(item);
            return player.isSneaking() && storage != null
                && storage.openTrigger() == ItemStorageMechanic.Trigger.SHIFT_RIGHT_CLICK;
        }

        public static void startMagnetTask() {
            new BukkitRunnable() {
                @Override
                public void run() {
                    // Ohne geladenes Magnet-Item gibt es nichts zu suchen.
                    if (NexoAddon.getInstance().getMechanics().values().stream().noneMatch(m -> m.getMagnet() != null)) {
                        return;
                    }
                    for (Player player : NexoAddon.getInstance().getServer().getOnlinePlayers()) {
                        pullForPlayer(player, NexoItems::idFromItem, Magnet::isActive);
                    }
                }
            }.runTaskTimer(NexoAddon.getInstance(), 0L, 2L);
        }

        /** Wählt den ersten eingeschalteten Magneten, der am aktuellen Standort tatsächlich erlaubt ist. */
        static void pullForPlayer(final Player player, final Function<ItemStack, String> itemId,
                                  final Predicate<ItemStack> active) {
            if (player.isDead()) return;
            for (final ItemStack candidate : player.getInventory().getContents()) {
                if (candidate == null || !candidate.hasItemMeta()) continue;
                final String id = itemId.apply(candidate);
                if (id == null) continue;
                final Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(id);
                if (mechanics == null || mechanics.getMagnet() == null || !active.test(candidate)) continue;
                final Magnet magnet = mechanics.getMagnet();
                if (!mayUse(player, magnet)) continue;
                pullItemsToPlayer(player, magnet);
                break;
            }
        }

        private static void pullItemsToPlayer(Player player, Magnet magnet) {

            if (!mayUse(player, magnet)) return;

            Collection<Entity> nearby = player.getWorld().getNearbyEntities(
                player.getLocation(), magnet.radius(), magnet.radius(), magnet.radius()
            );

            boolean pulledAny = false;
            ItemStorage.Targets storage = null;
            for (Entity entity : nearby) {
                Entity item;
                if (entity.getType() == EntityType.ITEM && magnet.items()) {
                    Item dropped = (Item) entity;
                    item = dropped;

                    // Item-Owner (Paper): nur der Berechtigte darf es aufnehmen; unendliche Pickup-Verzögerung = nie aufnehmbar
                    java.util.UUID owner = dropped.getOwner();
                    if ((owner != null && !owner.equals(player.getUniqueId())) || dropped.getPickupDelay() == Short.MAX_VALUE) {
                        continue;
                    }

                    // Drop-Filter: abgewiesene Items bleiben unberührt am Boden (kein Zug, keine Effekte)
                    if (!DropFilter.allows(magnet.dropFilter(), dropped.getItemStack())) {
                        continue;
                    }
                    // Items still in their pickup delay are only pulled (vanilla takes them afterwards).
                    if (magnet.collect() != Collect.PULL && dropped.getPickupDelay() <= 0
                        && MagnetPlotAccess.mayPull(player, dropped.getLocation(), player.getLocation(),
                            magnet.plotOnly(), magnet.trustedPlots(), magnet.wildernessOnly(), magnet.worlds())) {
                        if (storage == null) storage = NexoAddon.getInstance().getItemStorage().targets(player);
                        final CollectResult result = collect(player, dropped, magnet.collect(), storage);
                        if (result != CollectResult.PULL) {
                            pulledAny |= result == CollectResult.TAKEN;
                            continue;
                        }
                    }
                } else if (entity.getType() == EntityType.EXPERIENCE_ORB && magnet.experience()) {
                    item = entity; // XP-Orbs: kein Besitzer, kein Drop-Filter; nur Plot-Schutz und Radius
                    if (!entity.isValid() || ((org.bukkit.entity.ExperienceOrb) entity).getExperience() <= 0) {
                        continue;
                    }
                } else {
                    continue;
                }

                // Entity, Spieler und Zugstrecke prüfen: fremde Plots bleiben unberührt
                if (!MagnetPlotAccess.mayPull(player, item.getLocation(), player.getLocation(),
                    magnet.plotOnly(), magnet.trustedPlots(), magnet.wildernessOnly(), magnet.worlds())) {
                    continue;
                }

                Vector direction = player.getLocation().toVector()
                    .subtract(item.getLocation().toVector());

                double distance = direction.length();
                if (distance < 0.5) {
                    continue;
                }

                direction.normalize().multiply(magnet.pullSpeed());
                item.setVelocity(direction);

                if (magnet.particleType() != null && !magnet.particleType().isEmpty()) {
                    try {
                        Particle particle = Particle.valueOf(magnet.particleType().toUpperCase());
                        item.getWorld().spawnParticle(particle, item.getLocation(),
                            magnet.particleAmount(), 0.1, 0.1, 0.1, 0.0);
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                pulledAny = true;
            }

            if (storage != null) storage.flush();

            if (pulledAny && magnet.soundType() != null && !magnet.soundType().isEmpty()) {
                try {
                    Sound sound = Sound.valueOf(magnet.soundType().toUpperCase());
                    player.getWorld().playSound(player.getLocation(), sound,
                        magnet.soundVolume(), magnet.soundPitch());
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        private enum CollectResult { TAKEN, LEFT, PULL }

        /**
         * Nimmt das Item (teilweise) direkt auf. {@code TAKEN}: etwas wurde aufgenommen und der Rest liegt wieder
         * an Ort und Stelle; {@code LEFT}: nichts passte oder ein anderes Plugin hat die Aufnahme abgelehnt;
         * {@code PULL}: der Rest soll wie bei {@code collect: pull} herangezogen werden (nur Speicher-Modus).
         */
        private static CollectResult collect(final Player player, final Item dropped, final Collect mode,
                                             final ItemStorage.Targets storage) {
            if (!dropped.isValid()) {
                return CollectResult.LEFT;
            }
            if (mode == Collect.STORAGE && !storage.available()) {
                return CollectResult.PULL;
            }
            final ItemStack stack = dropped.getItemStack();
            final int before = stack.getAmount();
            if (!new org.bukkit.event.entity.EntityPickupItemEvent(player, dropped, 0).callEvent()) {
                return CollectResult.LEFT;
            }
            final ItemStack rest;
            if (mode == Collect.DIRECT) {
                final var left = player.getInventory().addItem(stack);
                rest = left.isEmpty() ? null : left.get(0);
            } else {
                rest = storage.insert(stack);
            }
            final int taken = before - (rest == null ? 0 : rest.getAmount());
            if (taken <= 0) {
                return mode == Collect.STORAGE ? CollectResult.PULL : CollectResult.LEFT;
            }
            player.playPickupItemAnimation(dropped, taken);
            if (rest == null) {
                dropped.remove();
            } else {
                dropped.setItemStack(rest);
            }
            return rest == null || mode == Collect.DIRECT ? CollectResult.TAKEN : CollectResult.PULL;
        }

        private static boolean mayUse(final Player player, final Magnet magnet) {
            return magnet.enabled() && MagnetPlotAccess.mayUse(player, player.getLocation(), magnet.plotOnly(),
                    magnet.trustedPlots(), magnet.wildernessOnly(), magnet.worlds());
        }
    }
}
