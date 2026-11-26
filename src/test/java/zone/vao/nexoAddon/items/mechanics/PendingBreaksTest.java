package zone.vao.nexoAddon.items.mechanics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class PendingBreaksTest {

    @Test
    void cancelledAttemptLeavesNothingForTheNextBreakOfSamePosition() {
        PendingBreaks<String, String> pending = new PendingBreaks<>(16);
        pending.begin("pos", "attempt1");
        pending.discard("pos"); // MONITOR: Versuch 1 wurde spät abgebrochen
        assertNull(pending.claim("pos"));

        Object second = pending.begin("pos", "attempt2");
        assertNotNull(second);
        assertEquals("attempt2", pending.claim("pos"));
    }

    @Test
    void laterAttemptNeverInheritsStaleEntry() {
        PendingBreaks<String, String> pending = new PendingBreaks<>(16);
        pending.begin("pos", "attempt1"); // Entfernung scheiterte: kein Drop-Event, nichts wurde geclaimt
        // Versuch 2 ist nicht berechtigt (z. B. Block nicht in der Whitelist) -> alte Vormerkung ist weg
        assertNull(pending.begin("pos", null));
        assertNull(pending.claim("pos"));
    }

    @Test
    void releaseOfOldAttemptDoesNotRemoveNewerEntry() {
        PendingBreaks<String, String> pending = new PendingBreaks<>(16);
        Object ticket1 = pending.begin("pos", "attempt1");
        Object ticket2 = pending.begin("pos", "attempt2");
        pending.release("pos", ticket1); // Tickende von Versuch 1 kommt nach dem Beginn von Versuch 2
        assertEquals("attempt2", pending.peek("pos"));
        pending.release("pos", ticket2);
        assertNull(pending.peek("pos"));
    }

    @Test
    void releaseCleansOwnAttemptAtTickEnd() {
        PendingBreaks<String, String> pending = new PendingBreaks<>(16);
        Object ticket = pending.begin("pos", "attempt");
        pending.release("pos", ticket);
        assertEquals(0, pending.size());
    }

    @Test
    void nestedExtraBreaksNeitherOverwriteNorConsumeTheMainEntry() {
        PendingBreaks<String, String> pending = new PendingBreaks<>(16);
        pending.begin("main", "mainAttempt");
        // verschachtelte Zusatzabbauten im selben Tick, davon einer spät abgebrochen
        pending.begin("extra1", "extra1Attempt");
        pending.discard("extra1"); // completeExtraBreak
        pending.begin("extra2", "extra2Attempt");
        pending.discard("extra2"); // MONITOR nach Abbruch
        pending.begin("extra3", null);

        assertEquals("mainAttempt", pending.peek("main"));
        assertEquals("mainAttempt", pending.claim("main")); // BlockDropItemEvent des Hauptblocks
        assertNull(pending.claim("main")); // genau einmal
    }

    @Test
    void claimIsExactlyOnce() {
        PendingBreaks<String, String> pending = new PendingBreaks<>(16);
        pending.begin("pos", "a");
        assertEquals("a", pending.claim("pos"));
        assertNull(pending.claim("pos"));
    }

    @Test
    void failedBlockRemovalCreditsNothing() {
        AtomicInteger credited = new AtomicInteger();
        assertFalse(BreakCompletion.removeThenCredit(() -> false, credited::incrementAndGet));
        assertEquals(0, credited.get());
    }

    @Test
    void successfulRemovalCreditsExactlyOnceAfterRemoval() {
        StringBuilder order = new StringBuilder();
        assertTrue(BreakCompletion.removeThenCredit(() -> {
            order.append("remove,");
            return true;
        }, () -> order.append("credit")));
        assertEquals("remove,credit", order.toString());
    }
}
