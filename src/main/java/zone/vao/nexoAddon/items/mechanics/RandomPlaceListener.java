package zone.vao.nexoAddon.items.mechanics;

import com.nexomc.nexo.api.NexoItems;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import zone.vao.nexoAddon.NexoAddon;
import zone.vao.nexoAddon.items.Mechanics;
import zone.vao.nexoAddon.items.conditions.EquipmentConditions;
import zone.vao.nexoAddon.items.conditions.EquipmentSetEvaluator;
import zone.vao.nexoAddon.items.mechanics.PaletteSource.Candidate;
import zone.vao.nexoAddon.utils.PlacementSupport;
import zone.vao.nexoAddon.utils.placement.*;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Dice block: a right click on a face rolls one block of the palette, places it where a normal block would go and
 * debits it through the {@link PlacementService}. The dice itself is never placed.
 */
public final class RandomPlaceListener implements Listener {
    private final Map<UUID, BlockRef> last = new ConcurrentHashMap<>();

    static RandomPlaceMechanic mechanic(ItemStack item) {
        String id = item == null || item.getType().isAir() ? null : NexoItems.idFromItem(item);
        Mechanics m = id == null ? null : NexoAddon.getInstance().getMechanics().get(id);
        return m == null ? null : m.getRandomPlaceMechanic();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent event) {
        if (mechanic(event.getItemInHand()) == null) return;
        event.setBuild(false);
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK
            || event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
        Player player = event.getPlayer();
        ItemStack tool = player.getInventory().getItemInMainHand();
        RandomPlaceMechanic cfg = mechanic(tool);
        Block clicked = event.getClickedBlock();
        if (cfg == null || clicked == null || !allowed(player, cfg)) return;
        event.setUseItemInHand(Event.Result.DENY); // the dice is a tool, never a block
        if (clicked.getType().isInteractable() && !player.isSneaking()) return; // like a normal block: open it instead
        String id = NexoItems.idFromItem(tool);
        NamespacedKey cooldown = PersistentCooldowns.key("random_place", id);
        if (PersistentCooldowns.active(player, cooldown, System.currentTimeMillis())) { cfg.messages().send(player, "cooldown", "random_place.cooldown"); return; }
        if (cfg.limits().hasUses() && cfg.limits().getUses(tool) <= 0) { cfg.messages().send(player, "empty", "random_place.empty"); return; }

        List<Candidate> candidates = new ArrayList<>(PaletteSources.get(cfg.palette().source())
            .candidates(player, player.getInventory().getHeldItemSlot(), cfg.palette()));
        candidates.removeIf(candidate -> !cfg.blocks().accepts(candidate.ref()));
        if (candidates.isEmpty()) { cfg.messages().send(player, "empty_palette", "random_place.empty_palette"); return; }
        BlockRef previous = last.get(player.getUniqueId());
        if (cfg.avoidRepeat() && candidates.size() > 1) candidates.removeIf(candidate -> candidate.ref().equals(previous));
        BlockRef ref = roll(candidates);

        boolean inside = clicked.isReplaceable() && !PlacementSupport.isFluid(clicked.getType());
        Block target = inside ? clicked : clicked.getRelative(event.getBlockFace());
        double hitY = event.getClickedPosition() == null ? .5 : event.getClickedPosition().getY();
        Placement placement = ref.isNexo() ? Placement.nexo(target, ref.nexoId())
            : Placement.of(target, ref, BlockOrientation.create(ref.material(), player, event.getBlockFace(), hitY,
                cfg.orientPlayer(), cfg.randomRotation(), ThreadLocalRandom.current()));
        var options = new PlacementOptions(PlacementOptions.Replace.REPLACEABLE, false, PlacementOptions.SlotScope.STORAGE, true, cfg.blocks());
        ItemStack before = tool.clone();
        PlacementResult result = PlacementService.place(player, "random_place", List.of(placement), options);
        if (result.isEmpty()) { cfg.messages().send(player, "nothing_placed", "random_place.nothing_placed"); return; }

        event.setUseInteractedBlock(Event.Result.DENY);
        last.put(player.getUniqueId(), ref);
        charge(player, before, cfg);
        if (cfg.cooldownSeconds() > 0) PersistentCooldowns.start(player, cooldown, System.currentTimeMillis() + cfg.cooldownSeconds() * 1000L);
        player.swingMainHand();
        sound(cfg, target, ref);
        cfg.messages().send(player, "chosen", "random_place.chosen", display(ref));
    }

    private static BlockRef roll(List<Candidate> candidates) {
        int total = candidates.stream().mapToInt(Candidate::weight).sum();
        int pick = ThreadLocalRandom.current().nextInt(Math.max(1, total));
        for (Candidate candidate : candidates) {
            pick -= candidate.weight();
            if (pick < 0) return candidate.ref();
        }
        return candidates.get(candidates.size() - 1).ref();
    }

    private static void charge(Player player, ItemStack before, RandomPlaceMechanic cfg) {
        if (!cfg.limits().hasUses()) return;
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!hand.isSimilar(before)) return; // never write over a tool replaced by a callback
        ItemStack charged = hand.clone();
        cfg.limits().tryUse(charged);
        player.getInventory().setItemInMainHand(charged.getAmount() <= 0 ? null : charged);
    }

    private static void sound(RandomPlaceMechanic cfg, Block target, BlockRef ref) {
        Location at = target.getLocation().add(.5, .5, .5);
        if (cfg.sound() != null) target.getWorld().playSound(at, cfg.sound(), 1f, 1f);
        else if (!ref.isNexo()) target.getWorld().playSound(at, target.getBlockData().getSoundGroup().getPlaceSound(), 1f, .8f);
    }

    /** MiniMessage text for the chosen block: a client-side translatable name for Vanilla, the ID for Nexo. */
    static String display(BlockRef ref) {
        return ref.isNexo() ? ref.nexoId() : "<lang:" + ref.material().translationKey() + ">";
    }

    private boolean allowed(Player player, RandomPlaceMechanic cfg) {
        return EquipmentConditions.matches(player, "mainhand", EquipmentSlot.HAND, cfg.limits(), cfg.sets(),
            EquipmentSetEvaluator.snapshot(player, NexoItems::idFromItem), id -> {
                Mechanics m = NexoAddon.getInstance().getMechanics().get(id);
                return m == null ? Set.of() : m.getEquipmentSets();
            });
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) { last.remove(event.getPlayer().getUniqueId()); }
}
