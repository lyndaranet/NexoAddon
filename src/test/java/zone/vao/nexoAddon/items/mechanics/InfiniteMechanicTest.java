package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.InfiniteMechanic.Application;

class InfiniteMechanicTest {
    private final List<String> warnings = new ArrayList<>();

    private InfiniteMechanic parse(String yaml, String material, Application forced) throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(yaml);
        return InfiniteMechanic.parse("item", config, material, forced, warnings::add);
    }

    @Test void applicationIsDerivedFromMaterialAndValidated() throws Exception {
        assertEquals(Application.ROCKET, parse("{}", "FIREWORK_ROCKET", null).application());
        assertEquals(Application.BUCKET, parse("{}", "POWDER_SNOW_BUCKET", null).application());
        assertEquals(Application.BONE_MEAL, parse("{}", "BONE_MEAL", null).application());
        assertEquals(Application.THROWN, parse("{}", "ENDER_PEARL", null).application());
        assertEquals(Application.CONSUMABLE, parse("{}", "POTION", null).application());
        assertEquals(Application.CONSUMABLE, parse("application: consumable", "PAPER", null).application());
        assertNull(parse("{}", null, null));
        assertNull(parse("application: bucket", "TROPICAL_FISH_BUCKET", null)); // Entity-Eimer ausgeschlossen
        assertNull(parse("application: rocket", "BONE_MEAL", null));
        assertNull(parse("application: nonsense", "BONE_MEAL", null));
        assertEquals(4, warnings.size());
    }

    @Test void xpBottleNeedsExplicitApproval() throws Exception {
        assertNull(parse("{}", "EXPERIENCE_BOTTLE", null));
        assertEquals(Application.THROWN, parse("allow_xp_bottle: true", "EXPERIENCE_BOTTLE", null).application());
    }

    @Test void limitsCooldownAndLegacyShorthandAreRead() throws Exception {
        InfiniteMechanic full = parse("cooldown: 5s\nuses:\n  max: 3\n  on_empty: keep\nworlds:\n  deny: [event]",
            "FIREWORK_ROCKET", null);
        assertEquals(5, full.cooldownSeconds());
        assertEquals(3, full.limits().uses().max());
        InfiniteMechanic legacy = parse("enabled: true\nuses: 7", "WATER_BUCKET", Application.BUCKET);
        assertEquals(7, legacy.limits().uses().max());
        assertEquals(MechanicLimits.OnEmpty.DESTROY, legacy.limits().uses().onEmpty());
        assertFalse(parse("uses: -1", "WATER_BUCKET", null).limits().hasUses());
        assertNull(parse("enabled: false", "WATER_BUCKET", null));
    }

    @Test void legacyKeyCannotBeRedirectedToAnotherApplication() throws Exception {
        assertNull(parse("application: rocket", "FIREWORK_ROCKET", Application.CONSUMABLE));
    }

    @Test void acceptsMatrix() {
        assertTrue(InfiniteMechanic.accepts(Application.CONSUMABLE, Material.PAPER));
        assertFalse(InfiniteMechanic.accepts(Application.BUCKET, Material.MILK_BUCKET));
        assertFalse(InfiniteMechanic.accepts(Application.THROWN, Material.TRIDENT));
    }

    @Test void malformedLimitsCannotSilentlyBecomeUnlimited() throws Exception {
        for (String yaml : List.of("uses: 0", "uses: -2", "uses: 2.5", "uses: typo",
            "uses: {max: -1}", "uses: {max: 3, on_empty: typo}", "cooldown: typo", "cooldown: -1",
            "worlds: {allow: farmwelt}", "requires: graver", "enabled: typo")) {
            assertNull(parse(yaml, "BONE_MEAL", null), yaml);
        }
    }
}
