package zone.vao.nexoAddon.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.MobCaptureMechanic;

class CaptureProfileTest {
    @Test void allThreePublishedProfilesLoadWithTheRealParser() throws Exception {
        try(var input=getClass().getResourceAsStream("/examples/MOB_CAPTURE_CONFIG_EXAMPLE.yml")) {
            assertNotNull(input);
            YamlConfiguration y=YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(input,java.nio.charset.StandardCharsets.UTF_8));
            for(String id:y.getKeys(false)) {
                var p=MobCaptureMechanic.parse(id,y.getConfigurationSection(id+".Mechanics.mob_capture"));
                assertTrue(p.limits().hasUses());
            }
            assertEquals(8,MobCaptureMechanic.parse("master_ball",y.getConfigurationSection("master_ball.Mechanics.mob_capture")).limits().uses().max());
        }
    }
    @Test void denyWinsAndEveryModelBindingNeedsExplicitOptIn() {
        YamlConfiguration y=new YamlConfiguration();
        y.set("entities.allow",List.of("COW","PIG")); y.set("entities.deny",List.of("PIG"));
        y.set("models.allow",List.of("fox","saddle")); y.set("models.deny",List.of("saddle"));
        var p=MobCaptureMechanic.parse("test_ball",y);
        assertTrue(p.accepts(EntityType.COW,Set.of(),null));
        assertFalse(p.accepts(EntityType.PIG,Set.of(),null));
        assertTrue(p.accepts(EntityType.COW,Set.of("fox"),null));
        assertFalse(p.accepts(EntityType.COW,Set.of("fox","saddle"),null));
        assertFalse(p.accepts(EntityType.COW,Set.of("unknown"),null));
        assertFalse(p.accepts(EntityType.COW,Set.of(),"MythicCow"));
    }
    @Test void worldAndServerChecksAreIndependentAtCaptureAndRelease() {
        YamlConfiguration y=new YamlConfiguration();
        y.set("capture.worlds.allow",List.of("farm")); y.set("release.servers.allow",List.of("city1","city2"));
        y.set("release.servers.deny",List.of("city2"));
        var p=MobCaptureMechanic.parse("test_ball",y);
        assertTrue(p.at(true,"FARM","farm1")); assertFalse(p.at(true,"city","farm1"));
        assertTrue(p.at(false,"plots","CITY1")); assertFalse(p.at(false,"plots","city2"));
    }
    @Test void badConfigurationNamesItemFieldAndReason() {
        for (String field : List.of("range","chance","max_health_fraction","cooldown","uses.max","requires.min_level")) {
            YamlConfiguration y=new YamlConfiguration(); y.set(field,-1);
            IllegalArgumentException e=assertThrows(IllegalArgumentException.class,() -> MobCaptureMechanic.parse("broken_ball",y));
            assertTrue(e.getMessage().contains("broken_ball")); assertTrue(e.getMessage().contains("mob_capture."));
        }
        for (Object value : List.of("COW",List.of(3),List.of("UNKNOWN"),List.of("PLAYER"))) {
            YamlConfiguration y=new YamlConfiguration(); y.set("entities.allow",value);
            assertTrue(assertThrows(IllegalArgumentException.class,() -> MobCaptureMechanic.parse("bad",y)).getMessage().contains("entities.allow"));
        }
        YamlConfiguration y=new YamlConfiguration(); y.set("chance",Double.NaN);
        assertThrows(IllegalArgumentException.class,() -> MobCaptureMechanic.parse("bad",y));
        y.set("chance",1); y.set("bind_to_catcher","true");
        assertThrows(IllegalArgumentException.class,() -> MobCaptureMechanic.parse("bad",y));
        YamlConfiguration typo=new YamlConfiguration(); typo.set("entities.allowd",List.of("COW"));
        assertTrue(assertThrows(IllegalArgumentException.class,() -> MobCaptureMechanic.parse("bad",typo)).getMessage().contains("entities.allowd"));
        YamlConfiguration job=new YamlConfiguration(); job.set("requires.job",42);
        assertTrue(assertThrows(IllegalArgumentException.class,() -> MobCaptureMechanic.parse("bad",job)).getMessage().contains("requires.job"));
    }
    @Test void incompatibleSiblingMechanicsAreRejected() {
        YamlConfiguration y=new YamlConfiguration();
        var s=y.createSection("Mechanics.mob_capture"); y.createSection("Mechanics.mob_pull");
        assertTrue(assertThrows(IllegalArgumentException.class,() -> MobCaptureMechanic.parse("bad",s)).getMessage().contains("dedicated"));
    }
}
