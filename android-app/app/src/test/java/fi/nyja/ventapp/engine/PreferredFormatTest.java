package fi.nyja.ventapp.engine;

import java.util.Arrays;
import java.util.List;
import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

public class PreferredFormatTest {
    @After public void reset() { VentFormats.use(""); }

    @Test public void freeTextNeverBlocksStandardNames() {
        for (String text : new String[]{"", "vad som helst []", "?\na\nb", ".*(+", "Eagle fg 125-ro\n+27"}) {
            VentFormats.use(text);
            assertEquals("kso", LabelParser.parse("KSO 125", 0, 0, 1).canonicalName());
        }
    }

    @Test public void nameOnlyAndUnrelatedStandardLabel() {
        VentFormats.use("ZETA");
        assertEquals("zeta", LabelParser.parse("ZETA-125 +23", 0, 0, 1).name);
        assertEquals("exhaust", LabelParser.parse("KSO 125 +23", 0, 0, 1).kind);
    }

    @Test public void mixedDrawing() {
        VentFormats.use("ZETA 125 +27");
        List<Vent> vents = ProtocolBuilder.ventsFromTokens(Arrays.asList(
                new OcrToken("ZETA 160 -18", 10, 10, 1, 60, 12),
                new OcrToken("KSO 125", 200, 200, 1, 60, 12)));
        assertEquals(2, vents.size());
        Vent z = vents.get(0);
        assertEquals("zeta", z.name);
        assertEquals("exhaust", z.kind);
        assertEquals("160", z.size);
        assertEquals(18, z.airflow, 0.001);
    }

    @Test public void splitFlowCanChangeSign() {
        VentFormats.use("ZETA 125\n+27");
        List<Vent> vents = ProtocolBuilder.ventsFromTokens(Arrays.asList(
                new OcrToken("ZETA 160", 10, 10, 1, 60, 12),
                new OcrToken("-19", 10, 25, 1, 20, 12)));
        assertEquals("exhaust", vents.get(0).kind);
    }
}
