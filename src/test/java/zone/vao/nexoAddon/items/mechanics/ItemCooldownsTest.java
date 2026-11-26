package zone.vao.nexoAddon.items.mechanics;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ItemCooldownsTest {

    private static final UUID PLAYER = UUID.randomUUID();

    @Test
    void itemsOfTheSameMechanicDoNotShareCooldowns() {
        final ItemCooldowns cooldowns = new ItemCooldowns();
        cooldowns.start(PLAYER, "sword_a", 1_000L);

        assertEquals(4_000L, cooldowns.remainingMillisFor(PLAYER, "sword_a", 5, 2_000L));
        assertEquals(0L, cooldowns.remainingMillisFor(PLAYER, "sword_b", 5, 2_000L));
    }

    @Test
    void cooldownExpiresAndIsRemoved() {
        final ItemCooldowns cooldowns = new ItemCooldowns();
        cooldowns.start(PLAYER, "sword_a", 0L);

        assertEquals(0L, cooldowns.remainingMillisFor(PLAYER, "sword_a", 5, 5_000L));
        assertEquals(0L, cooldowns.remainingMillisFor(PLAYER, "sword_a", 5, 1_000L));
    }

    @Test
    void zeroCooldownNeverBlocksAndClearResetsPlayer() {
        final ItemCooldowns cooldowns = new ItemCooldowns();
        cooldowns.start(PLAYER, "sword_a", 1_000L);

        assertEquals(0L, cooldowns.remainingMillisFor(PLAYER, "sword_a", 0, 1_001L));
        cooldowns.clear(PLAYER);
        assertEquals(0L, cooldowns.remainingMillisFor(PLAYER, "sword_a", 5, 1_001L));
    }

    @Test
    void purgeRemovesOldEntries() {
        final ItemCooldowns cooldowns = new ItemCooldowns();
        cooldowns.start(PLAYER, "sword_a", 0L);
        cooldowns.purgeOlderThan(10_000L, 5_000L);

        assertEquals(0L, cooldowns.remainingMillis(PLAYER, "sword_a", 60_000L, 10_000L));
    }
}
