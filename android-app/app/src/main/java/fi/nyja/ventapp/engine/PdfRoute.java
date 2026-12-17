package fi.nyja.ventapp.engine;

import java.util.*;

public final class PdfRoute {
    private PdfRoute() {}

    // On mixed pages keep additional OCR rooms, but protect readable pairs
    // of native numbers and names from competing rotated OCR guesses.
    public static List<Room> rooms(List<OcrToken> page,List<OcrToken> prepared,
            Map<String,String> memory,int nativeCount,boolean force) {
        if (force || nativeCount<=0 || nativeCount>=page.size()) return RoomScan.find(page,prepared,memory);
        List<OcrToken> layer=page.subList(0,nativeCount);
        Map<Integer,List<OcrToken>> bands=new HashMap<>();
        for (OcrToken n:layer) {
            if (n.w<=0 || n.h<=0 || n.text.trim().isEmpty() || n.text.indexOf('\uFFFD')>=0) continue;
            int lo=(int)Math.floor((n.y-n.h*1.6-3)/16);
            int hi=(int)Math.floor((n.y+n.h*.6+3)/16);
            if ((long)hi-lo>64 || hi==Integer.MAX_VALUE) continue;
            for (int b=lo;b<=hi;b++) {
                if (!bands.containsKey(b)) bands.put(b,new ArrayList<>());
                bands.get(b).add(n);
            }
        }
        List<OcrToken> unique=new ArrayList<>(layer);
        for (int i=nativeCount;i<page.size();i++) {
            OcrToken t=page.get(i);
            List<OcrToken> line=bands.get((int)Math.floor(t.y/16));
            boolean duplicate=false;
            if (line!=null) for (OcrToken n:line) {
                if (Math.abs(t.x-n.x)<=n.w*.5+3 && t.y>=n.y-n.h*1.6-3 && t.y<=n.y+n.h*.6+3) {
                    duplicate=true;
                    break;
                }
            }
            if (!duplicate) unique.add(t);
        }
        List<Room> combined=RoomScan.find(unique,TokenCleanup.prepare(unique),memory);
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
