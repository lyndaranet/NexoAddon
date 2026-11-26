package zone.vao.nexoAddon.utils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class LocatorMessagesTest {
    @Test void fallbackChatContainsTranslatedDirectionAndValues() {
        Player player = mock(Player.class);
        PluginManager manager = mock(PluginManager.class);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(manager);
            assertTrue(LocatorMessages.send(player, "found", "north_east", "12.3", "+4.0", "1 2 3"));
            var message = ArgumentCaptor.forClass(Component.class);
            verify(player).sendMessage(message.capture());
            String plain = PlainTextComponentSerializer.plainText().serialize(message.getValue());
            assertTrue(plain.contains("Nordosten"));
            assertTrue(plain.contains("12.3 m"));
            assertTrue(plain.contains("+4.0 m"));
        }
    }

    @Test void failedSendDoesNotClaimThatAResultWasDisplayed() {
        Player player = mock(Player.class);
        PluginManager manager = mock(PluginManager.class);
        doThrow(new IllegalStateException("player disconnected")).when(player).sendMessage(any(Component.class));
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(manager);
            assertFalse(LocatorMessages.send(player, "found", "east", "1.0", "-1.0", "1 2 3"));
        }
    }
}
