package zone.vao.nexoAddon.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;

class LoreBlockTest {
    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final String USES = "<gray>Nutzungen: <white>{uses}/{max}";
    private static final String EMPTY = "<gray>Inhalt: <dark_gray>Leer";
    private static final String FILLED = "<gray>Inhalt: <aqua>{0}";

    @Test void repeatedUpdatesSurviveFormattingChangesAndInsertedDescriptionLines() {
        Fake fake = new Fake("Beschreibung");
        for (int remaining = 30; remaining >= 0; remaining--) {
            // Paper or another plugin may add explicit defaults or restructure components on storage.
            fake.lore = fake.lore.stream().<Component>map(line -> Component.empty()
                .decoration(TextDecoration.ITALIC, false).append(line)).toList();
            LoreBlock.set(fake.meta, LoreBlock.USES, uses(remaining), USES);
            if (remaining == 15) {
                fake.lore = new ArrayList<>(fake.lore);
                fake.lore.add(0, Component.text("Weitere Beschreibung"));
            }
            assertEquals(1, fake.text().stream().filter(line -> line.startsWith("Nutzungen:")).count());
        }
        assertEquals(List.of("Weitere Beschreibung", "Beschreibung", "", "Nutzungen: 0/3", ""), fake.text());
    }

    @Test void oldDuplicateCaptureBlocksAreReplacedWithOneCurrentBlock() {
        Fake fake = new Fake("Beschreibung", "", "Inhalt: Leer", "Nutzungen: 3/3", "",
            "Inhalt: Leer", "Nutzungen: 3/3", "", "Inhalt: entity.minecraft.fox", "Nutzungen: 3/3", "",
            "Inhalt: entity.minecraft.fox", "Nutzungen: 3/3", "", "Inhalt: Leer", "Nutzungen: 2/3", "");
        fake.values.put(LoreBlock.CONTENT, MINI.serialize(MINI.deserialize(EMPTY)));
        fake.values.put(LoreBlock.USES, MINI.serialize(uses(2)));

        LoreBlock.set(fake.meta, LoreBlock.CONTENT, MINI.deserialize(EMPTY), EMPTY, FILLED);
        LoreBlock.set(fake.meta, LoreBlock.USES, uses(1), USES);

        assertEquals(List.of("Beschreibung", "", "Inhalt: Leer", "Nutzungen: 1/3", ""), fake.text());
    }

    @Test void changingTranslatedMobAndReleasingDoesNotGrowLore() {
        Fake fake = new Fake("Beschreibung");
        for (String mob : List.of("fox", "wolf", "cat", "rabbit", "fox")) {
            Component full = MINI.deserialize(FILLED.replace("{0}", "<lang:entity.minecraft." + mob + ">"));
            LoreBlock.set(fake.meta, LoreBlock.CONTENT, full, EMPTY, FILLED);
            LoreBlock.set(fake.meta, LoreBlock.USES, uses(3), USES);
            assertEquals(5, fake.lore.size());
            assertEquals(PLAIN.serialize(full), fake.text().get(2));
            LoreBlock.set(fake.meta, LoreBlock.CONTENT, MINI.deserialize(EMPTY), EMPTY, FILLED);
            LoreBlock.set(fake.meta, LoreBlock.USES, uses(2), USES);
            assertEquals(List.of("Beschreibung", "", "Inhalt: Leer", "Nutzungen: 2/3", ""), fake.text());
        }
    }

    @Test void templatesRepairDuplicatesEvenWhenPreviousMetadataIsMissing() {
        Fake fake = new Fake("Limit: 3 Nutzungen", "Nutzungen: unbegrenzt", "", "Nutzungen: 3/3", "", "Nutzungen: 2/3", "");
        LoreBlock.set(fake.meta, LoreBlock.USES, uses(1), USES);
        assertEquals(List.of("Limit: 3 Nutzungen", "Nutzungen: unbegrenzt", "", "Nutzungen: 1/3", ""), fake.text());
    }

    @Test void legacyPlainMetadataAndChangedTemplateAreSupported() {
        Fake fake = new Fake("Beschreibung", "Verwendungen: 2");
        fake.values.put(LoreBlock.USES, "Verwendungen: 2");
        LoreBlock.set(fake.meta, LoreBlock.USES, uses(1), USES);
        assertEquals(List.of("Beschreibung", "Nutzungen: 1/3", ""), fake.text());
    }

    @Test void addingContentAfterUsesKeepsContentBeforeUses() {
        Fake fake = new Fake("Beschreibung");
        LoreBlock.set(fake.meta, LoreBlock.USES, uses(3), USES);
        LoreBlock.set(fake.meta, LoreBlock.CONTENT, MINI.deserialize(EMPTY), EMPTY, FILLED);
        assertEquals(List.of("Beschreibung", "", "Inhalt: Leer", "Nutzungen: 3/3", ""), fake.text());
    }

    @Test void removingALineAlsoRemovesItsDuplicatesAndRetainsOtherStatus() {
        Fake fake = new Fake("Beschreibung", "", "Inhalt: Leer", "Nutzungen: 3/3", "", "Nutzungen: 3/3", "");
        fake.values.put(LoreBlock.USES, MINI.serialize(uses(3)));
        LoreBlock.set(fake.meta, LoreBlock.USES, null);
        assertEquals(List.of("Beschreibung", "", "Inhalt: Leer", ""), fake.text());
        assertFalse(fake.values.containsKey(LoreBlock.USES));
    }

    private static Component uses(int remaining) {
        return MINI.deserialize(USES.replace("{uses}", String.valueOf(remaining)).replace("{max}", "3"));
    }

    private static final class Fake {
        final ItemMeta meta = mock(ItemMeta.class);
        final Map<NamespacedKey, String> values = new HashMap<>();
        List<Component> lore;

        Fake(String... lines) {
            lore = new ArrayList<>();
            for (String line : lines) lore.add(Component.text(line));
            PersistentDataContainer pdc = mock(PersistentDataContainer.class);
            when(meta.getPersistentDataContainer()).thenReturn(pdc);
            when(pdc.get(any(NamespacedKey.class), eq(PersistentDataType.STRING)))
                .thenAnswer(call -> values.get(call.getArgument(0)));
            doAnswer(call -> { values.put(call.getArgument(0), call.getArgument(2)); return null; })
                .when(pdc).set(any(NamespacedKey.class), eq(PersistentDataType.STRING), anyString());
            doAnswer(call -> { values.remove(call.getArgument(0)); return null; }).when(pdc).remove(any());
            when(meta.lore()).thenAnswer(call -> lore == null ? null : new ArrayList<>(lore));
            doAnswer(call -> { lore = call.getArgument(0); return null; }).when(meta).lore(any());
        }

        List<String> text() {
            return lore.stream().map(PLAIN::serialize).toList();
        }
    }
}
