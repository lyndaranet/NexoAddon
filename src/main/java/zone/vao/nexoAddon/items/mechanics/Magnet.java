package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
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

public record Magnet(boolean enabled, int radius, double pullSpeed,
                     String particleType, int particleAmount,
                     String soundType, float soundVolume, float soundPitch,
                     String activeLore, String inactiveLore,
                     boolean plotOnly, boolean trustedPlots, boolean wildernessOnly,
                     @Nullable DropFilter dropFilter, boolean items, boolean experience) {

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

            if (!hasMagnet(itemId)) {
                return;
            }

            Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(itemId);
            Magnet magnet = mechanics.getMagnet();

            boolean nowActive = !isActive(item);
            setActive(item, nowActive, magnet);
            // ItemStack-Referenz im Inventar aktualisieren
            player.getInventory().setItemInMainHand(item);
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
                        if (player.isDead()) {
                            continue;
                        }

                        // Ganzes Inventar nach aktivem Magnet-Item durchsuchen
                        for (ItemStack invItem : player.getInventory().getContents()) {
                            // Ein Nexo-Item trägt seine ID in der ItemMeta; Stacks ohne Meta scheiden sofort aus.
                            if (invItem == null || !invItem.hasItemMeta()) {
                                continue;
                            }

                            String itemId = NexoItems.idFromItem(invItem);
                            if (!hasMagnet(itemId)) {
                                continue;
                            }
                            if (!isActive(invItem)) {
                                continue;
                            }

                            Mechanics mechanics = NexoAddon.getInstance().getMechanics().get(itemId);
                            Magnet magnet = mechanics.getMagnet();

                            pullItemsToPlayer(player, magnet);
                            break; // Ein aktiver Magnet pro Spieler genügt
                        }
                    }
                }
            }.runTaskTimer(NexoAddon.getInstance(), 0L, 2L);
        }

        private static void pullItemsToPlayer(Player player, Magnet magnet) {

            if (magnet.plotOnly() && !isAllowedByPlot(player, magnet.trustedPlots())) {
                return;
            }
            if (magnet.wildernessOnly() && isOnAnyPlot(player)) {
                return;
            }

            Collection<Entity> nearby = player.getWorld().getNearbyEntities(
                player.getLocation(), magnet.radius(), magnet.radius(), magnet.radius()
            );

            boolean pulledAny = false;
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
                } else if (entity.getType() == EntityType.EXPERIENCE_ORB && magnet.experience()) {
                    item = entity; // XP-Orbs: kein Besitzer, kein Drop-Filter; nur Plot-Schutz und Radius
                    if (!entity.isValid() || ((org.bukkit.entity.ExperienceOrb) entity).getExperience() <= 0) {
                        continue;
                    }
                } else {
                    continue;
                }

                // Plot-Schutz an der Position der Entity (nicht des Spielers): fremde Plots bleiben unberührt
                if (!mayPullFromPlotAt(player, item.getLocation(), magnet.trustedPlots())) {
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

            if (pulledAny && magnet.soundType() != null && !magnet.soundType().isEmpty()) {
                try {
                    Sound sound = Sound.valueOf(magnet.soundType().toUpperCase());
                    player.getWorld().playSound(player.getLocation(), sound,
                        magnet.soundVolume(), magnet.soundPitch());
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        /** Darf der Spieler das Item an dieser Position anziehen? Ohne PlotSquared bzw. außerhalb von Plotwelten: ja. */
        private static boolean mayPullFromPlotAt(Player player, org.bukkit.Location at, boolean allowTrusted) {
            if (!org.bukkit.Bukkit.getPluginManager().isPluginEnabled("PlotSquared")) {
                return true;
            }
            try {
                com.plotsquared.core.location.Location psLoc = com.plotsquared.core.location.Location.at(
                    at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
                com.plotsquared.core.plot.PlotArea area = com.plotsquared.core.PlotSquared.get()
                    .getPlotAreaManager().getApplicablePlotArea(psLoc);
                if (area == null) {
                    return MagnetPlotRules.mayPull(MagnetPlotRules.Where.NOT_PLOT_WORLD, false, false, allowTrusted);
                }
                // getPlot liefert das Basis-Plot (zusammengeführte Plots inkl. zusammengeführter Straßen)
                com.plotsquared.core.plot.Plot plot = area.getPlot(psLoc);
                if (plot == null) {
                    return MagnetPlotRules.mayPull(MagnetPlotRules.Where.ROAD, false, false, allowTrusted);
                }
                if (!plot.hasOwner()) {
                    return MagnetPlotRules.mayPull(MagnetPlotRules.Where.UNCLAIMED, false, false, allowTrusted);
                }
                java.util.UUID uuid = player.getUniqueId();
                return MagnetPlotRules.mayPull(MagnetPlotRules.Where.CLAIMED, plot.isOwner(uuid),
                    plot.getTrusted().contains(uuid), allowTrusted);
            } catch (RuntimeException e) {
                return false; // unklare Plot-Lage: fail closed
            }
        }

        // Gibt true zurück wenn der Spieler auf irgendeinem beanspruchten Plot steht.
        private static boolean isOnAnyPlot(Player player) {
            if (!org.bukkit.Bukkit.getPluginManager().isPluginEnabled("PlotSquared")) {
                return false;
            }
            org.bukkit.Location bLoc = player.getLocation();
            com.plotsquared.core.location.Location psLoc = com.plotsquared.core.location.Location.at(
                bLoc.getWorld().getName(), bLoc.getBlockX(), bLoc.getBlockY(), bLoc.getBlockZ()
            );
            com.plotsquared.core.plot.PlotArea area = com.plotsquared.core.PlotSquared.get()
                .getPlotAreaManager().getApplicablePlotArea(psLoc);
            if (area == null) return false;
            return area.getPlotAbs(psLoc) != null;
        }

        private static boolean isAllowedByPlot(Player player, boolean allowTrusted) {
            if (!org.bukkit.Bukkit.getPluginManager().isPluginEnabled("PlotSquared")) {
                return true;
            }
            org.bukkit.Location bLoc = player.getLocation();
            com.plotsquared.core.location.Location psLoc = com.plotsquared.core.location.Location.at(
                bLoc.getWorld().getName(), bLoc.getBlockX(), bLoc.getBlockY(), bLoc.getBlockZ()
            );
            com.plotsquared.core.plot.PlotArea area = com.plotsquared.core.PlotSquared.get()
                .getPlotAreaManager().getApplicablePlotArea(psLoc);
            if (area == null) return false;

            com.plotsquared.core.plot.Plot plot = area.getPlotAbs(psLoc);
            if (plot == null) return false;

            java.util.UUID uuid = player.getUniqueId();
            if (plot.isOwner(uuid)) return true;
            if (allowTrusted && plot.getTrusted().contains(uuid)) return true;
            return false;
        }
    }
}
