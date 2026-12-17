package fi.nyja.ventapp.engine;

import java.util.*;

public final class PdfRoute {
    private PdfRoute() {}

    public static boolean direct(boolean force,boolean plain,List<OcrToken> page) {
        if (force || !plain || page.isEmpty()) return false;
        try {
            List<OcrToken> prepared=TokenCleanup.prepare(page);
            List<Vent> vents=ProtocolBuilder.ventsFromTokens(prepared);
            if (vents.isEmpty()) return false;
            for (Vent v:vents) {
                if (v.airflow==null || v.confidence<.7 || v.size==null || v.size.isEmpty()
                        || !LabelParser.current().active(v.name,"supply".equals(v.kind))) return false;
            }
            return !RoomScan.find(page,prepared,Collections.emptyMap()).isEmpty();
        } catch (java.util.concurrent.CancellationException e) {
            throw e;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
