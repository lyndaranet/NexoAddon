package zone.vao.nexoAddon.items.mechanics;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;

/**
 * Gemeinsames Test-Gerüst der Infinite-Adapter: ein Fake-Spieler mit Slots, Fake-ItemStacks (Typ, Menge, Nexo-ID,
 * Exemplar-Tag, PDC) und eine {@link InfiniteSupport}-Instanz mit steuerbarer Uhr. Das sind Mockito-Fakes ohne
 * Bukkit-Server; die Adapter werden also über echte Event-Objekte, aber nicht in einem laufenden Server geprüft.
 */
final class InfiniteTestKit {

    /** Fake-Item. {@code tag} unterscheidet zwei Exemplare derselben Nexo-ID (wie eine eigene UUID im PDC). */
    static final class Fake {
        final ItemStack item = mock(ItemStack.class);
        Material type;
        int amount;
        String id;
        String tag;
        Map<NamespacedKey, Object> values = new HashMap<>();
        ItemMeta meta = metadata(values);

        Fake(Material type, int amount, String id, String tag) {
            this.type = type;
            this.amount = amount;
            this.id = id;
            this.tag = tag;
            when(item.getType()).thenAnswer(call -> this.type);
            when(item.getAmount()).thenAnswer(call -> this.amount);
            doAnswer(call -> { this.amount = call.getArgument(0); return null; }).when(item).setAmount(anyInt());
            when(item.getItemMeta()).thenAnswer(call -> meta.clone());
            when(item.hasItemMeta()).thenReturn(true);
            when(item.setItemMeta(any())).thenAnswer(call -> { meta = call.getArgument(0); return true; });
            when(item.clone()).thenAnswer(call -> {
                Fake copy = new Fake(this.type, this.amount, this.id, this.tag);
                copy.meta = this.meta.clone();
                return copy.item;
            });
            when(item.isSimilar(any())).thenAnswer(call -> {
                Fake other = FAKES.get((ItemStack) call.getArgument(0));
                return other != null && other.type == this.type && Objects.equals(other.tag, this.tag)
                    && Objects.equals(other.id, this.id) && Objects.equals(uses(other.meta), uses(this.meta));
            });
            FAKES.put(item, this);
        }

        private static Object uses(ItemMeta meta) {
            return meta.getPersistentDataContainer().get(new NamespacedKey("nexoaddon", "limits_uses"),
                org.bukkit.persistence.PersistentDataType.INTEGER);
        }
    }

    static final Map<ItemStack, Fake> FAKES = new IdentityHashMap<>();

    static ItemMeta metadata(Map<NamespacedKey, Object> values) {
        ItemMeta meta = mock(ItemMeta.class);
        PersistentDataContainer pdc = mock(PersistentDataContainer.class, call -> switch (call.getMethod().getName()) {
            case "getOrDefault" -> values.getOrDefault(call.getArgument(0), call.getArgument(2));
            case "get" -> values.get(call.getArgument(0));
            case "has" -> values.containsKey(call.getArgument(0));
            case "set" -> { values.put(call.getArgument(0), call.getArgument(2)); yield null; }
            default -> RETURNS_DEFAULTS.answer(call);
        });
        when(meta.getPersistentDataContainer()).thenReturn(pdc);
        when(meta.clone()).thenAnswer(call -> metadata(new HashMap<>(values)));
        return meta;
    }

    final Player player = mock(Player.class);
    final Map<EquipmentSlot, ItemStack> slots = new EnumMap<>(EquipmentSlot.class);
    final List<String> messages = new ArrayList<>();
    final Set<String> remainders = new HashSet<>();
    final List<Runnable> completions = new ArrayList<>();
    long now = 100_000;
    boolean protectionAllows = true;
    String worldName = "farmwelt";
    final Map<String, InfiniteMechanic> mechanics = new HashMap<>();
    final InfiniteSupport support;

    InfiniteTestKit() {
        FAKES.clear();
        World world = mock(World.class);
        when(world.getName()).thenAnswer(call -> worldName);
        when(player.getWorld()).thenReturn(world);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(player.isOnline()).thenReturn(true);
        PlayerInventory inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getItem(any(EquipmentSlot.class))).thenAnswer(call -> slots.get(call.getArgument(0)));
        when(inventory.getItem(anyInt())).thenAnswer(call -> slots.get((int) call.getArgument(0) == 40 ? EquipmentSlot.OFF_HAND : EquipmentSlot.HAND));
        doAnswer(call -> { slots.put(call.getArgument(0), call.getArgument(1)); return null; })
            .when(inventory).setItem(any(EquipmentSlot.class), any());
        support = new InfiniteSupport(stack -> {
            Fake fake = FAKES.get(stack);
            return fake == null ? null : fake.id;
        }, mechanics::get, () -> now, (target, key, args) -> messages.add(key + (args.length > 0 ? ":" + args[0] : "")),
            stack -> remainders.contains(FAKES.get(stack).id), (who, blocks) -> protectionAllows,
            () -> stack(Material.AIR, 0, null, "air").item, (who, action) -> completions.add(action));
    }

    void tick() {
        var tasks = new ArrayList<>(completions);
        completions.clear();
        tasks.forEach(Runnable::run);
    }

    Fake stack(Material type, int amount, String id, String tag) {
        return new Fake(type, amount, id, tag);
    }

    Fake hold(EquipmentSlot slot, Material type, int amount, String id, String tag) {
        Fake fake = stack(type, amount, id, tag);
        slots.put(slot, fake.item);
        return fake;
    }

    static MechanicLimits limits(String yaml) {
        try {
            YamlConfiguration config = new YamlConfiguration();
            config.loadFromString(yaml);
            return MechanicLimits.fromSection(config);
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
    }

    static MechanicLimits uses(int max, String onEmpty) {
        return limits("uses:\n  max: " + max + "\n  on_empty: " + onEmpty);
    }

    InfiniteMechanic configure(String id, InfiniteMechanic.Application application, int cooldown, MechanicLimits limits) {
        InfiniteMechanic mechanic = new InfiniteMechanic(application, cooldown, limits);
        mechanics.put(id, mechanic);
        return mechanic;
    }

    Block block(Material type) {
        Block block = mock(Block.class);
        when(block.getType()).thenReturn(type);
        return block;
    }

    int uses(Fake fake, MechanicLimits limits) {
        return limits.getUses(fake.item);
    }
}
