package zone.vao.nexoAddon.items.biomes;

import java.util.Locale;
import org.bukkit.Material;

/** Symbol eines Bioms im Menü; grob nach Namensbestandteilen, damit Datapack-Biome ebenfalls eines bekommen. */
final class BiomeIcons {

    private BiomeIcons() {}

    static Material of(final String biomeKey) {
        final String key = biomeKey.substring(biomeKey.indexOf(':') + 1).toLowerCase(Locale.ROOT);
        if (key.contains("ocean")) return key.contains("frozen") ? Material.BLUE_ICE : Material.WATER_BUCKET;
        if (key.contains("river")) return Material.WATER_BUCKET;
        if (key.contains("mushroom")) return Material.RED_MUSHROOM_BLOCK;
        if (key.contains("cherry")) return Material.CHERRY_SAPLING;
        if (key.contains("pale")) return Material.PALE_OAK_SAPLING;
        if (key.contains("mangrove")) return Material.MANGROVE_PROPAGULE;
        if (key.contains("jungle") || key.contains("bamboo")) return Material.JUNGLE_SAPLING;
        if (key.contains("birch")) return Material.BIRCH_SAPLING;
        if (key.contains("dark_forest")) return Material.DARK_OAK_SAPLING;
        if (key.contains("taiga") || key.contains("grove")) return Material.SPRUCE_SAPLING;
        if (key.contains("forest") && !key.contains("crimson") && !key.contains("warped")) return Material.OAK_SAPLING;
        if (key.contains("crimson")) return Material.CRIMSON_FUNGUS;
        if (key.contains("warped")) return Material.WARPED_FUNGUS;
        if (key.contains("soul_sand")) return Material.SOUL_SAND;
        if (key.contains("basalt")) return Material.BASALT;
        if (key.contains("nether")) return Material.NETHERRACK;
        if (key.contains("end") || key.contains("void")) return Material.END_STONE;
        if (key.contains("ice") || key.contains("frozen") || key.contains("snowy")) return Material.SNOW_BLOCK;
        if (key.contains("badlands")) return Material.TERRACOTTA;
        if (key.contains("desert") || key.contains("beach")) return Material.SAND;
        if (key.contains("savanna")) return Material.ACACIA_SAPLING;
        if (key.contains("swamp")) return Material.LILY_PAD;
        if (key.contains("lush")) return Material.GLOW_BERRIES;
        if (key.contains("dripstone")) return Material.POINTED_DRIPSTONE;
        if (key.contains("deep_dark")) return Material.SCULK;
        if (key.contains("peaks") || key.contains("windswept") || key.contains("hills") || key.contains("slopes")
            || key.contains("stony")) return Material.STONE;
        if (key.contains("meadow") || key.contains("flower")) return Material.POPPY;
        if (key.contains("sunflower")) return Material.SUNFLOWER;
        return Material.GRASS_BLOCK;
    }
}
