package zone.vao.nexoAddon.utils;

import com.nexomc.protectionlib.ProtectionCompatibility;
import com.nexomc.protectionlib.ProtectionLib;
import com.plotsquared.bukkit.util.BukkitUtil;
import com.plotsquared.core.PlotSquared;
import com.plotsquared.core.listener.PlayerBlockEventType;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import zone.vao.nexoAddon.NexoAddon;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.HashSet;

/** Container-specific authorization. Every applicable provider must succeed, including on both chest halves. */
public final class ContainerAccess {
    private ContainerAccess() {}

    private static long lastWarning;
    private static final Set<String> LIB_PROVIDERS = Set.of("CrashClaim", "HuskTowns", "HuskClaims", "Towny",
        "Factions", "Lands", "Residence", "BentoBox", "NoBuildPlus", "GriefPrevention");

    public static boolean mayModify(Player player, List<Block> blocks) {
        try {
            for (Block block : blocks) {
                if (!(block.getState() instanceof Container container)) return false;
                // No emulation of vanilla lock keys: locked containers are deliberately never modified.
                if (container.isLocked()) return false;
                if (!strictProtectionLib(player, block.getLocation())) return false;
                if (enabled("PlotSquared") && !Plots.allowed(player, block)) return false;
                if (enabled("WorldGuard") && !WorldGuard.allowed(player, block.getLocation())) return false;
                if (!quickShop(player, block.getLocation())) return false;
                if (!lwc(player, block)) return false;
                if (!lockette(player, block)) return false;
            }
            return !blocks.isEmpty();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            warn(error);
            return false;
        }
    }

    /**
     * ProtectionLib 1.0.7/1.0.8 swallow provider exceptions and return true. Invoke the very same registered
     * adapters directly so errors reach our fail-closed boundary. A changed internal API also denies access.
     * PlotSquared/WorldGuard adapters are replaced below with actual container checks.
     */
    private static boolean strictProtectionLib(Player player, Location at) throws ReflectiveOperationException {
        Field field = ProtectionLib.class.getDeclaredField("compatibilities");
        field.setAccessible(true);
        Object value = field.get(null);
        if (!(value instanceof Collection<?> providers)) throw new IllegalStateException("ProtectionLib adapters unavailable");
        Set<String> registered = new HashSet<>();
        for (Object object : providers) {
            if (!(object instanceof ProtectionCompatibility<?> provider)) {
                throw new IllegalStateException("Unknown ProtectionLib adapter");
            }
            String name = provider.getPlugin().getName();
            registered.add(name);
            if (name.equals("PlotSquared") || name.equals("WorldGuard")) continue;
            if (!provider.getPlugin().isEnabled() || !provider.canInteract(player, at) || !provider.canUse(player, at)) {
                return false;
            }
        }
        for (String name : LIB_PROVIDERS) {
            if (enabled(name) && !registered.contains(name)) {
                throw new IllegalStateException("Missing ProtectionLib adapter for " + name);
            }
        }
        return true;
    }

    private static final class Plots {
        static boolean allowed(Player player, Block block) {
            var at = BukkitUtil.adapt(block.getLocation());
            var plot = at.getPlot();
            if (plot != null && plot.isDenied(player.getUniqueId())) return false;
            // Native interaction rules include members/trusted (with online-owner rules), roads, unowned plots,
            // merged plots, public use flags and the PlotSquared admin interaction permissions.
            return PlotSquared.get().getEventDispatcher().checkPlayerBlockEvent(BukkitUtil.adapt(player),
                PlayerBlockEventType.INTERACT_BLOCK, at, BukkitAdapter.asBlockType(block.getType()), false);
        }
    }

    private static final class WorldGuard {
        static boolean allowed(Player player, Location at) {
            var local = com.sk89q.worldguard.bukkit.WorldGuardPlugin.inst().wrapPlayer(player);
            var platform = com.sk89q.worldguard.WorldGuard.getInstance().getPlatform();
            if (platform.getSessionManager().hasBypass(local, local.getWorld())) return true;
            return platform.getRegionContainer().createQuery().testBuild(BukkitAdapter.adapt(at), local,
                com.sk89q.worldguard.protection.flags.Flags.CHEST_ACCESS);
        }
    }

    /** Optional Hikari API, shared with quickshop-lyndara; exact ACCESS_INVENTORY permission, not purchase. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean quickShop(Player player, Location at) throws ReflectiveOperationException {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("QuickShop-Hikari");
        if (plugin == null) plugin = Bukkit.getPluginManager().getPlugin("QuickShop");
        if (plugin == null || !plugin.isEnabled()) return true;
        ClassLoader loader = plugin.getClass().getClassLoader();
        Class<?> apiType = Class.forName("com.ghostchu.quickshop.api.QuickShopAPI", true, loader);
        Object api = apiType.getMethod("getInstance").invoke(null);
        Object manager = apiType.getMethod("getShopManager").invoke(api);
        Class<?> managerType = Class.forName("com.ghostchu.quickshop.api.shop.ShopManager", true, loader);
        // true skips material/shopability filters, so a protected half cannot disappear from the query.
        Object shop = managerType.getMethod("getShop", Location.class, boolean.class).invoke(manager, at, true);
        if (shop == null) return true;
        Class permissionType = Class.forName("com.ghostchu.quickshop.api.shop.permission.BuiltInShopPermission", true, loader);
        Object permission = Enum.valueOf(permissionType, "ACCESS_INVENTORY");
        Class<?> shopType = Class.forName("com.ghostchu.quickshop.api.shop.permission.ShopPermission", true, loader);
        boolean authorized = (boolean) shopType.getMethod("playerAuthorize", java.util.UUID.class, permissionType)
            .invoke(shop, player.getUniqueId(), permission);
        return authorized || player.hasPermission("quickshop.other.open");
    }

    private static boolean lwc(Player player, Block block) throws ReflectiveOperationException {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("LWC");
        if (plugin == null || !plugin.isEnabled()) return true;
        ClassLoader loader = plugin.getClass().getClassLoader();
        Class<?> type = Class.forName("com.griefcraft.lwc.LWC", true, loader);
        Object api = type.getMethod("getInstance").invoke(null);
        Object protection = type.getMethod("findProtection", Block.class).invoke(api, block);
        if (protection == null) return true;
        Class<?> protectionType = Class.forName("com.griefcraft.model.Protection", true, loader);
        return (boolean) type.getMethod("canAccessProtection", Player.class, protectionType).invoke(api, player, protection);
    }

    private static boolean lockette(Player player, Block block) throws ReflectiveOperationException {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("LockettePro");
        if (plugin == null || !plugin.isEnabled()) return true;
        Class<?> api = Class.forName("me.crafter.mc.lockettepro.LocketteProAPI", true, plugin.getClass().getClassLoader());
        return !(boolean) api.getMethod("isLocked", Block.class).invoke(null, block)
            || (boolean) api.getMethod("isOwner", Block.class, Player.class).invoke(null, block, player)
            || (boolean) api.getMethod("isUser", Block.class, Player.class).invoke(null, block, player);
    }

    private static boolean enabled(String name) {
        return Bukkit.getPluginManager().isPluginEnabled(name);
    }

    private static void warn(Throwable error) {
        long now = System.currentTimeMillis();
        if (now - lastWarning < 30_000) return;
        lastWarning = now;
        NexoAddon.getInstance().getLogger().warning("container_sort: access query failed, refusing modification: " + error);
    }
}
