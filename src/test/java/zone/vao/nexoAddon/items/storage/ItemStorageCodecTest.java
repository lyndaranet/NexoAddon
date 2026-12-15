package zone.vao.nexoAddon.items.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.storage.ItemStorageCodec.ItemBytes;
import zone.vao.nexoAddon.items.storage.ItemStorageCodec.Read;

/** Format guard: version key, empty content, unreadable data is never replaced. */
class ItemStorageCodecTest {

    private final Map<NamespacedKey, Object> data = new HashMap<>();
    private final PersistentDataContainer pdc = mock(PersistentDataContainer.class);

    ItemStorageCodecTest() {
        when(pdc.get(any(NamespacedKey.class), any())).thenAnswer(call -> data.get(call.<NamespacedKey>getArgument(0)));
        org.mockito.Mockito.doAnswer(call -> data.put(call.getArgument(0), call.getArgument(2)))
            .when(pdc).set(any(NamespacedKey.class), any(), any());
        org.mockito.Mockito.doAnswer(call -> data.remove(call.<NamespacedKey>getArgument(0)))
            .when(pdc).remove(any(NamespacedKey.class));
    }

    private static ItemStack stack(final boolean empty) {
        final ItemStack stack = mock(ItemStack.class);
        when(stack.isEmpty()).thenReturn(empty);
        return stack;
    }

    /** Hands the same stack objects back, so the round trip is observable without a server. */
    private static final class Fake implements ItemBytes {
        ItemStack[] stored = new ItemStack[0];
        boolean failRead;

        public byte[] write(final ItemStack[] items) {
            stored = items.clone();
            return new byte[] {1, 2, 3};
        }

        public ItemStack[] read(final byte[] bytes) {
            if (failRead) throw new IllegalStateException("boom");
            return stored;
        }
    }

    @Test
    void writesVersionAndBytesAndReadsThemBack() {
        final Fake fake = new Fake();
        final ItemStack a = stack(false);
        ItemStorageCodec.write(pdc, new ItemStack[] {a, null, stack(true)}, fake);

        assertEquals(ItemStorageCodec.VERSION, data.get(new NamespacedKey("nexoaddon", "storage_v")));
        assertArrayEquals(new byte[] {1, 2, 3}, (byte[]) data.get(new NamespacedKey("nexoaddon", "storage")));
        final Read read = ItemStorageCodec.read(pdc, fake, 54);
        assertEquals(3, assertInstanceOf(Read.Contents.class, read).items().length);
    }

    @Test
    void completelyEmptyContentRemovesBothKeys() {
        final Fake fake = new Fake();
        ItemStorageCodec.write(pdc, new ItemStack[] {stack(false)}, fake);
        ItemStorageCodec.write(pdc, new ItemStack[] {null, stack(true)}, fake);
        assertTrue(data.isEmpty());
        assertInstanceOf(Read.Empty.class, ItemStorageCodec.read(pdc, fake, 54));
    }

    @Test
    void contentWithoutAVersionIsUnreadableNotEmpty() {
        data.put(new NamespacedKey("nexoaddon", "storage"), new byte[] {9});
        assertInstanceOf(Read.Unreadable.class, ItemStorageCodec.read(pdc, new Fake(), 54));
    }

    @Test
    void unknownFutureVersionIsUnreadable() {
        data.put(new NamespacedKey("nexoaddon", "storage"), new byte[] {9});
        data.put(new NamespacedKey("nexoaddon", "storage_v"), ItemStorageCodec.VERSION + 1);
        final Read read = ItemStorageCodec.read(pdc, new Fake(), 54);
        assertTrue(assertInstanceOf(Read.Unreadable.class, read).reason().contains("not supported"));
    }

    @Test
    void corruptBytesAndTooManySlotsAreUnreadable() {
        final Fake fake = new Fake();
        ItemStorageCodec.write(pdc, new ItemStack[] {stack(false), stack(false), stack(false)}, fake);
        assertInstanceOf(Read.Unreadable.class, ItemStorageCodec.read(pdc, fake, 2));
        fake.failRead = true;
        assertInstanceOf(Read.Unreadable.class, ItemStorageCodec.read(pdc, fake, 54));
    }

    @Test
    void versionWithoutDataIsEmpty() {
        data.put(new NamespacedKey("nexoaddon", "storage_v"), 1);
        assertFalse(ItemStorageCodec.read(pdc, new Fake(), 54) instanceof Read.Contents);
    }
}
