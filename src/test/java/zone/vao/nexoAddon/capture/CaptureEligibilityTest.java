package zone.vao.nexoAddon.capture;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wolf;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.MobCaptureMechanic;

class CaptureEligibilityTest {
    @Test void ownersNamesAndYoungAnimalsArePreservedButForeignPetsRequireExplicitPermission() {
        Wolf mob=mock(Wolf.class); Player player=mock(Player.class);
        UUID id=UUID.randomUUID(); when(player.getUniqueId()).thenReturn(id);
        when(mob.isValid()).thenReturn(true); when(mob.getHealth()).thenReturn(10.0);
        when(mob.getType()).thenReturn(EntityType.WOLF);
        when(mob.isTamed()).thenReturn(true);
        OfflinePlayer owner=mock(OfflinePlayer.class); when(mob.getOwner()).thenReturn(owner);
        when(owner.getUniqueId()).thenReturn(id);
        assertTrue(MobCaptureListener.eligible(mob,player,profile("self")));
        when(owner.getUniqueId()).thenReturn(UUID.randomUUID());
        assertFalse(MobCaptureListener.eligible(mob,player,profile("self")));
        assertTrue(MobCaptureListener.eligible(mob,player,profile("any")));
        assertFalse(MobCaptureListener.eligible(mob,player,profile("untamed")));
    }
    @Test void protectedNpcsPassengersAndLeashesNeverBecomeCaptureSnapshots() {
        Mob mob=mock(Mob.class); Player player=mock(Player.class);
        when(mob.isValid()).thenReturn(true); when(mob.getHealth()).thenReturn(10.0); when(mob.getType()).thenReturn(EntityType.COW);
        var p=profile("self"); assertTrue(MobCaptureListener.eligible(mob,player,p));
        when(mob.hasMetadata("NPC")).thenReturn(true); assertFalse(MobCaptureListener.eligible(mob,player,p));
        when(mob.hasMetadata("NPC")).thenReturn(false); when(mob.getPassengers()).thenReturn(List.of(player));
        assertFalse(MobCaptureListener.eligible(mob,player,p));
        when(mob.getPassengers()).thenReturn(List.of()); when(mob.isLeashed()).thenReturn(true);
        assertFalse(MobCaptureListener.eligible(mob,player,p));
        when(mob.isLeashed()).thenReturn(false); when(mob.getScoreboardTags()).thenReturn(Set.of("protected"));
        assertFalse(MobCaptureListener.eligible(mob,player,p));
    }
    private static MobCaptureMechanic profile(String owners) {
        YamlConfiguration y=new YamlConfiguration(); y.set("owners",owners); return MobCaptureMechanic.parse("ball",y);
    }
}
