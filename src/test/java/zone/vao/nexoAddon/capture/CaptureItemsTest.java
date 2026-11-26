package zone.vao.nexoAddon.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.Test;
import zone.vao.nexoAddon.items.mechanics.MechanicLimits;

/** Item metadata doubles; actual Paper ItemStack byte serialization is tested by PaperCaptureProbe. */
class CaptureItemsTest {
    private static final NamespacedKey USES=new NamespacedKey("nexoaddon","limits_uses");
    @Test void staleFilledAndEmptyCopiesConvergeToSameDatabaseGenerationAndUses() {
        Fake original=new Fake(); original.values.put(CaptureItems.CAPTURE,"old-capture"); original.values.put(USES,99);
        var ball=new CaptureStore.Ball("ball","profile",4,2,8,"KEEP",null,null,0);
        ItemStack result=CaptureItems.reconcile(original.item,ball,limits("keep"));
        assertEquals("old-capture",CaptureItems.capture(original.item));
        assertNull(CaptureItems.capture(result)); assertEquals("ball",CaptureItems.ball(result));
        assertEquals(4,CaptureItems.generation(result)); assertEquals(2,limits("keep").getUses(result));
        verify(result.getItemMeta()).setMaxStackSize(1);
    }
    @Test void filledBallIsRetainedEvenAtZeroAndEveryEmptyPolicyAppliesOnlyAfterRelease() {
        for(String mode:List.of("DESTROY","KEEP","CONSUME")) {
            var full=new CaptureStore.Ball("ball","profile",1,0,1,mode,null,"capture",0);
            var empty=new CaptureStore.Ball("ball","profile",2,0,1,mode,null,null,0);
            assertEquals(1,CaptureItems.reconcile(new Fake().item,full,limits(mode)).getAmount());
            assertEquals(mode.equals("KEEP")?1:0,CaptureItems.reconcile(new Fake().item,empty,limits(mode)).getAmount());
        }
    }
    @Test void stagedMechanicLimitsDebitChecksActualRemainingUses() {
        Fake original=new Fake(); original.values.put(USES,3);
        ItemStack clone=original.item.clone(); var limits=limits("keep");
        var result=limits.tryUse(clone);
        assertTrue(limits.isPreparedUse(original.item,clone,result));
        assertEquals(3,limits.getUses(original.item)); assertEquals(2,limits.getUses(clone));
        Fake uncharged=new Fake(); uncharged.values.put(USES,3);
        assertFalse(limits.isPreparedUse(original.item,uncharged.item,result));
    }
    private static MechanicLimits limits(String mode) {
        YamlConfiguration y=new YamlConfiguration(); y.set("uses.max",8); y.set("uses.on_empty",mode.toLowerCase(Locale.ROOT));
        return MechanicLimits.fromSection(y);
    }
    private static final class Fake {
        final Map<NamespacedKey,Object> values=new HashMap<>();
        final ItemStack item=mock(ItemStack.class);
        int amount=1;
        Fake() {
            ItemMeta meta=mock(ItemMeta.class);
            PersistentDataContainer pdc=mock(PersistentDataContainer.class,call -> switch(call.getMethod().getName()) {
                case "get" -> values.get(call.getArgument(0));
                case "getOrDefault" -> values.getOrDefault(call.getArgument(0),call.getArgument(2));
                case "set" -> { values.put(call.getArgument(0),call.getArgument(2)); yield null; }
                case "remove" -> { values.remove(call.getArgument(0)); yield null; }
                default -> RETURNS_DEFAULTS.answer(call);
            });
            when(meta.getPersistentDataContainer()).thenReturn(pdc);
            when(item.getItemMeta()).thenReturn(meta); when(item.hasItemMeta()).thenReturn(true);
            when(item.getType()).thenReturn(Material.SNOWBALL); when(item.getAmount()).thenAnswer(c -> amount);
            doAnswer(c -> { amount=c.getArgument(0); return null; }).when(item).setAmount(anyInt());
            when(item.clone()).thenAnswer(c -> { Fake copy=new Fake(); copy.values.putAll(values); copy.amount=amount; return copy.item; });
        }
    }
}
