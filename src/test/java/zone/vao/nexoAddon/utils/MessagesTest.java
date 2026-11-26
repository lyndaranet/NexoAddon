package zone.vao.nexoAddon.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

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
