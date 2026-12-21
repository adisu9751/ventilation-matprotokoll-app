package fi.nyja.ventapp.engine;

import java.util.*;
import java.util.regex.*;

/** Only a whole, explicitly approved single-vent tuple can skip review. */
public final class ApprovedRows {
    private ApprovedRows() {}
    private static final Pattern FRONT=Pattern.compile("(?iu)^([a-z]{0,2}-?\\d{1,5}(?:\\.\\d{1,3})?[a-z]?)\\s*[:–-]?\\s+(.+)$");
    private static final Pattern END=Pattern.compile("(?iu)^([a-zåäöé][a-zåäöé . /-]*?)\\s*[-:]?\\s*(\\d{1,5})$");
    private static final Pattern JOINED=Pattern.compile("(?iu)^(\\d{1,5})[-:]?([a-zåäöé][a-zåäöé ./-]+)$");

    static String[] parts(String label) {
        String s=label.trim().replaceAll("\\s+"," ");
        Matcher m=FRONT.matcher(s);
        if (m.matches()) return new String[]{m.group(1),m.group(2)};
        m=JOINED.matcher(s);
        if (m.matches()) return new String[]{m.group(1),m.group(2)};
        m=END.matcher(s);
        if (m.matches()) return new String[]{m.group(2),m.group(1)};
        return new String[]{"",s};
    }

    public static String number(String label) {
        if(label.trim().matches("(?iu)[a-z]{0,2}-?\\d{1,5}(?:\\.\\d{1,3})?[a-z]?")
                && !LatinScript.isKnownRoomName(parts(label)[1])) return label.trim();
        return parts(label)[0];
    }

    public static String name(String label) {
        String s=parts(label)[1].trim().replaceFirst("\\.$","");
        if (!s.matches("(?iu)[a-zåäöé][a-zåäöé ./-]*") || s.equalsIgnoreCase("okänt utrymme")) return "";
        return LatinScript.correctRoomName(s);
    }

    public static String key(ProtocolRow r) {
        boolean supply=!r.supplyName.trim().isEmpty();
        if (supply==!r.exhaustName.trim().isEmpty()) return null;
        String room=name(r.room);
        String vent=(supply?r.supplyName:r.exhaustName).trim();
        String size=ReviewItems.size(supply?r.supplySize:r.exhaustSize);
        Double flow=supply?r.supplyBehov:r.exhaustBehov;
        if (room.isEmpty() || size==null || flow==null || !(flow>0) || flow.isInfinite()) return null;
        return room.toUpperCase(Locale.ROOT)+"|"+(supply?"T":"F")+"|"+vent.toUpperCase(Locale.ROOT)+"|"+size+"|"+flow;
    }

    public static int apply(List<ProtocolRow> rows,Set<String> keys) {
        int count=0;
        for(int i=0;i<rows.size();i++) {
            ProtocolRow row=rows.get(i);
            if (!row.decision.isEmpty() && !"auto".equals(row.decision)) continue;
            String k=key(row);
            boolean match=k!=null && !row.unsure && row.confidence>=.8 && keys.contains(k);
            rows.set(i,row.review(row.room,match?"auto":"",row.page));
            if(match) count++;
        }
        return count;
    }
}