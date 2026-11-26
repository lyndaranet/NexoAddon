package zone.vao.nexoAddon.utils.placement;

import com.nexomc.nexo.api.NexoBlocks;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Which blocks a tool may place. {@code allow} (empty = everything) and {@code deny}; if the config has no
 * {@code deny} key, the default denylist applies: containers/tile-state blocks, multi-part blocks (beds, doors, tall
 * plants), spawners, command blocks, bedrock and barriers. A present {@code deny} (even an empty list) replaces it.
 * Nexo blocks need {@code allowNexo}.
 */
public final class BlockFilter {
    public static final BlockFilter DEFAULT = new BlockFilter(Set.of(), Set.of(), true, true);
    /** No denylist at all (the caller restricts what it places itself, e.g. crops of a plant table). */
    public static final BlockFilter PERMISSIVE = new BlockFilter(Set.of(), Set.of(), false, true);
    private static final Map<Material, Boolean> DEFAULT_DENIED = new ConcurrentHashMap<>();
    private static final Set<Material> DENIED = EnumSet.of(Material.BEDROCK, Material.BARRIER, Material.LIGHT, Material.SPAWNER,
        Material.TRIAL_SPAWNER, Material.VAULT, Material.STRUCTURE_BLOCK, Material.STRUCTURE_VOID, Material.JIGSAW,
        Material.COMMAND_BLOCK, Material.CHAIN_COMMAND_BLOCK, Material.REPEATING_COMMAND_BLOCK, Material.PISTON_HEAD,
        Material.MOVING_PISTON, Material.TALL_GRASS, Material.LARGE_FERN, Material.TALL_SEAGRASS, Material.SUNFLOWER,
        Material.LILAC, Material.ROSE_BUSH, Material.PEONY, Material.PITCHER_PLANT, Material.TORCHFLOWER_CROP, Material.PITCHER_CROP,
        Material.END_PORTAL, Material.END_PORTAL_FRAME, Material.NETHER_PORTAL, Material.END_GATEWAY, Material.REINFORCED_DEEPSLATE);

    private final Set<BlockRef> allow, deny;
    private final boolean useDefaultDeny, allowNexo;

    public BlockFilter(Set<BlockRef> allow, Set<BlockRef> deny, boolean useDefaultDeny, boolean allowNexo) {
        this.allow = Set.copyOf(allow); this.deny = Set.copyOf(deny);
        this.useDefaultDeny = useDefaultDeny; this.allowNexo = allowNexo;
    }

    /**
     * Reads {@code blocks.allow}/{@code blocks.deny} from the mechanic section; errors name the exact path
     * (e.g. {@code blocks.deny[1]: unknown material}).
     */
    public static BlockFilter parse(ConfigurationSection mechanic, boolean allowNexo, Predicate<String> knownNexoBlock) {
        ConfigurationSection blocks = mechanic.getConfigurationSection("blocks");
        if (mechanic.contains("blocks") && blocks == null) throw new IllegalArgumentException("blocks: expected a section");
        if (blocks == null) return new BlockFilter(Set.of(), Set.of(), true, allowNexo);
        for (String key : blocks.getKeys(false)) if (!Set.of("allow", "deny").contains(key)) throw new IllegalArgumentException("blocks." + key + ": unknown field");
        return new BlockFilter(refs(blocks, "allow", knownNexoBlock), refs(blocks, "deny", knownNexoBlock), !blocks.contains("deny"), allowNexo);
    }

    private static Set<BlockRef> refs(ConfigurationSection blocks, String key, Predicate<String> known) {
        Set<BlockRef> result = new LinkedHashSet<>();
        if (!blocks.contains(key)) return result;
        if (!(blocks.get(key) instanceof List<?> list)) throw new IllegalArgumentException("blocks." + key + ": expected a list");
        for (int i = 0; i < list.size(); i++) {
            BlockRef ref = list.get(i) instanceof String text ? BlockRef.parse(text, known) : null;
            if (ref == null) throw new IllegalArgumentException("blocks." + key + "[" + i + "]: expected a Vanilla block item or nexo:<exact id>, got " + list.get(i));
            result.add(ref);
        }
        return result;
    }

    public static Predicate<String> nexoBlockExists() { return NexoBlocks::isCustomBlock; }

    /** Whether a block of this kind may be placed ({@code ref} = what is placed, not what is paid). */
    public boolean accepts(BlockRef ref) {
        if (ref.isNexo()) {
            if (!allowNexo || deny.contains(ref)) return false;
        } else {
            if (deny.contains(ref) || (useDefaultDeny && defaultDenied(ref.material()))) return false;
        }
        return allow.isEmpty() || allow.contains(ref);
    }

    public static boolean defaultDenied(Material material) {
        return DEFAULT_DENIED.computeIfAbsent(material, BlockFilter::computeDenied);
    }

    private static boolean computeDenied(Material m) {
        String name = m.name();
        if (DENIED.contains(m) || name.endsWith("_BED") || name.endsWith("_DOOR") || name.endsWith("_COMMAND_BLOCK")) return true;
        try {
            return m.isBlock() && m.createBlockData().createBlockState() instanceof TileState;
        } catch (RuntimeException | LinkageError error) {
            return true; // cannot tell: fail closed
        }
    }

    /** Whether the block in the world can serve as template (is placeable by this filter). */
    public boolean acceptsBlock(Block block) {
        BlockRef ref = BlockRef.of(block);
        return ref != null && accepts(ref);
    }
}
