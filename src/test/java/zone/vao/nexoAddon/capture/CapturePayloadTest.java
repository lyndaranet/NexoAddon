package zone.vao.nexoAddon.capture;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.Arrays;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CapturePayloadTest {
    @Test void versionedEnvelopeRetainsNativeEntityAndIndividualModelData() throws Exception {
        String json="{\"models\":[{\"id\":\"fox\",\"scale\":2.5,\"tint\":123,\"bones\":{\"head\":{\"visible\":false}}}],\"base_visible\":false}";
        CapturePayload source=new CapturePayload("26.1.2",123,new byte[]{0,1,4,8},
            new ModelEngineCapture.Saved("R4.2.0",Set.of("fox","saddle"),json),true,false,false,true);
        CapturePayload restored=CapturePayload.decode(source.encode());
        assertEquals(source.minecraft(),restored.minecraft()); assertEquals(source.dataVersion(),restored.dataVersion());
        assertArrayEquals(source.entity(),restored.entity()); assertEquals(source.models(),restored.models());
        assertTrue(restored.ai()); assertFalse(restored.invulnerable()); assertFalse(restored.silent()); assertTrue(restored.gravity());
    }
    @Test void incompatibleCorruptTruncatedAndOversizedEnvelopesAreRejected() throws Exception {
        CapturePayload p=new CapturePayload("26",1,new byte[]{1},ModelEngineCapture.Saved.NONE,true,false,false,true);
        byte[] data=p.encode();
        byte[] version=data.clone(); version[3]=2;
        assertThrows(IOException.class,() -> CapturePayload.decode(version));
        for(int size=0;size<data.length;size++) {
            byte[] truncated=Arrays.copyOf(data,size);
            assertThrows(IOException.class,() -> CapturePayload.decode(truncated));
        }
        assertThrows(IOException.class,() -> CapturePayload.decode(Arrays.copyOf(data,data.length+1)));
        assertThrows(IOException.class,() -> CapturePayload.decode(new byte[CapturePayload.MAX_SIZE+1]));
    }
}
