package zone.vao.nexoAddon.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MessagesTest {
    @Test void germanFallbackComesFromLanguagesSql() {
        assertEquals("<red>Keine Nutzungen mehr verfügbar.", Messages.fallback("mob_pull.empty"));
        assertEquals("Nordosten", Messages.fallback("block_locator.direction.north_east"));
    }

    @Test void unknownKeyHasNoFallback() {
        assertNull(Messages.fallback("does_not_exist.key"));
    }

    @Test void namesListsOnlyDirectMessagesOfASystem() {
        var names = Messages.names("container_sort");
        assertTrue(names.containsAll(java.util.List.of("success", "unchanged", "denied", "changed", "empty", "cooldown")));
        assertFalse(Messages.names("block_locator").contains("direction.north"));
    }
}
