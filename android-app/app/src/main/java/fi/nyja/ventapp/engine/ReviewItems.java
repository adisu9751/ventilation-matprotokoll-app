package fi.nyja.ventapp.engine;

import java.util.*;

public final class ReviewItems {
    private ReviewItems() {}
    public static final List<String> SIZES = Collections.unmodifiableList(
            Arrays.asList("60","80","100","125","160","200","250"));

    public static String size(String raw) {
        return SIZES.contains(raw) ? raw : null;
    }

    public static List<ProtocolRow> split(List<ProtocolRow> rows) {
        List<ProtocolRow> items = new ArrayList<>();
        String room = "";
        int page = -1;
        for (ProtocolRow r : rows) {
            if (r.page != page || !r.room.isEmpty()) room = r.room;
            page = r.page;
            if (!r.exhaustName.isEmpty()) items.add(single(r,room,false));
            if (!r.supplyName.isEmpty()) items.add(single(r,room,true));
        }
        RoomScan.sort(items);
        return items;
    }

    private static ProtocolRow single(ProtocolRow r, String room, boolean supply) {
        String diameter = size(supply ? r.supplySize : r.exhaustSize);
        return new ProtocolRow(room,supply?"":r.exhaustName,supply?null:diameter,supply?null:r.exhaustBehov,
                supply?r.supplyName:"",supply?diameter:null,supply?r.supplyBehov:null,
                r.unsure || diameter==null,diameter==null?"Kontrollera storlek":r.unsureReason,
                r.confidence,(supply?r.supplyMark:r.exhaustMark)==null?r.raw:
                        (supply?r.supplyMark:r.exhaustMark).text).review(room,r.decision,r.page)
                .marks(supply?null:r.exhaustMark,supply?r.supplyMark:null);
    }

    // Keep individual decisions in reviewRows and pair only for Excel.
    public static List<ProtocolRow> excel(List<ProtocolRow> items) {
        List<ProtocolRow> result = new ArrayList<>();
        Map<Integer,Map<String,List<ProtocolRow>>> pages = new LinkedHashMap<>();
        for (ProtocolRow r : items) {
            if (r.deleted()) continue;
            if (!pages.containsKey(r.page)) pages.put(r.page,new LinkedHashMap<>());
            Map<String,List<ProtocolRow>> rooms = pages.get(r.page);
            if (!rooms.containsKey(r.room)) rooms.put(r.room,new ArrayList<>());
            rooms.get(r.room).add(r);
        }
        List<List<ProtocolRow>> groups=new ArrayList<>();
        for (Map<String,List<ProtocolRow>> rooms:pages.values()) groups.addAll(rooms.values());
        Collections.sort(groups,(a,b)->RoomScan.compare(a.get(0).room,b.get(0).room));
        for (List<ProtocolRow> group : groups) {
                List<ProtocolRow> out = new ArrayList<>(), in = new ArrayList<>();
                for (ProtocolRow r : group) (r.supplyName.isEmpty()?out:in).add(r);
                for (int i=0;i<Math.max(out.size(),in.size());i++) {
                    ProtocolRow e=i<out.size()?out.get(i):null, s=i<in.size()?in.get(i):null;
                    ProtocolRow first=e==null?s:e;
                    String room=i==0?first.room:"";
                    boolean pending=(e!=null && e.decision.isEmpty()) || (s!=null && s.decision.isEmpty());
                    result.add(new ProtocolRow(room,e==null?"":e.exhaustName,e==null?null:e.exhaustSize,
                            e==null?null:e.exhaustBehov,s==null?"":s.supplyName,s==null?null:s.supplySize,
                            s==null?null:s.supplyBehov,first.unsure,first.unsureReason,first.confidence,first.raw)
                            .review(room,pending?"":first.decision,first.page));
                }
        }
        return result;
    }

    public static List<Room> withRemembered(List<Room> found, List<OcrToken> tokens, Map<String,String> names) {
        if (names.isEmpty()) return found;
        List<Room> rooms = new ArrayList<>(found);
        for (OcrToken t : tokens) {
            String label = names.get(t.text.trim().toUpperCase(Locale.ROOT));
            if (label==null || t.confidence<0.7) continue;
            boolean nearby=false;
            for (Room r : rooms) {
                if (Math.hypot(r.x-t.x,r.y-t.y)<24) { nearby=true; break; }
            }
            if (!nearby) rooms.add(new Room("",label,t.x,t.y,t.confidence));
        }
        return rooms;
    }
}
