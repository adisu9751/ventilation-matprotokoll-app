package fi.nyja.ventapp.engine;

import java.util.*;

public final class PdfRoute {
    private PdfRoute() {}

    // On mixed pages keep additional OCR rooms, but protect readable pairs
    // of native numbers and names from competing rotated OCR guesses.
    public static List<Room> rooms(List<OcrToken> page,List<OcrToken> prepared,
            Map<String,String> memory,int nativeCount,boolean force) {
        List<Room> combined=RoomScan.find(page,prepared,memory);
        if (force || nativeCount<=0 || nativeCount>=page.size()) return combined;
        List<OcrToken> layer=page.subList(0,nativeCount);
        List<Room> trusted=RoomScan.find(layer,TokenCleanup.prepare(layer),memory);
        List<Room> result=new ArrayList<>();
        for (Room r:trusted) {
            if (!r.number.isEmpty() && !r.name.isEmpty() && r.confidence>=.9) result.add(r);
        }
        if (result.isEmpty()) return combined;
        int anchors=result.size();
        for (Room r:combined) {
            boolean duplicate=false;
            for (int i=0;i<anchors;i++) {
                Room anchor=result.get(i);
                if (Math.hypot(anchor.x-r.x,anchor.y-r.y)<=25) { duplicate=true; break; }
            }
            if (!duplicate) result.add(r);
        }
        return result;
    }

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
