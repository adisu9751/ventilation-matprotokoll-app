package fi.nyja.ventapp.engine;

import java.util.*;
import java.util.regex.*;

/** Work on page-local labels before vent-specific fragment joining. */
public final class RoomScan {
    private RoomScan() {}
    private static final Pattern CODE=Pattern.compile(
            "(?iu)^([a-zåäöé]{0,2}[- ]?\\d{1,5}(?:[.]\\d{1,3})?[a-z]?)(?:\\s*[:–-]?\\s+([a-zåäöé][a-zåäöé ./-]{1,39}))?$");
    private static final Pattern NUMBER=Pattern.compile("^(?:[A-Za-zÅÄÖåäö]{0,3}[- ]?)?(\\d+)(?:[.](\\d+))?");
    private static final Pattern WORD=Pattern.compile("(?iu)[a-zåäöé][a-zåäöé ./-]{1,39}");

    private static String key(String s) { return s.trim().toUpperCase(Locale.ROOT); }
    private static boolean name(String s, Map<String,String> memory) {
        return WORD.matcher(s).matches() && (memory.containsKey(key(s)) || LatinScript.isKnownRoomName(s)
                || s.matches("(?iu).+(rum|huone|tila|sali|varasto)|WC|MH|OH|KPH|TK|ET|SOV|VARD|KÖK|AULA|KÄYTÄVÄ"));
    }

    public static List<Room> find(List<OcrToken> raw, List<OcrToken> prepared, Map<String,String> memory) {
        List<OcrToken> labels=new ArrayList<>(prepared);
        for (OcrToken t:raw) {
            String s=t.text.trim();
            if ((CODE.matcher(s).matches() || name(s,memory)
                    || (s.matches(".*[0-9].*") && name(ApprovedRows.parts(s)[1],memory))) && !labels.contains(t)) labels.add(t);
        }
        // Join only dictionary phrases with a small physical gap on one baseline.
        List<OcrToken> byX=new ArrayList<>(raw);
        Collections.sort(byX,(a,b)->Double.compare(a.x,b.x));
        for(int i=0;i<byX.size();i++) {
            OcrToken a=byX.get(i);
            if(a.w<=0 || a.h<=0 || !WORD.matcher(a.text.trim()).matches()) continue;
            for(int j=i+1;j<byX.size();j++) {
                OcrToken b=byX.get(j);
                if(b.x-a.x>a.w/2+12*a.h) break;
                double gap=b.x-a.x-(a.w+b.w)/2;
                if(b.w<=0 || Math.abs(a.y-b.y)>.45*a.h || gap<-.2*a.h || gap>1.3*a.h) continue;
                String phrase=a.text.trim()+" "+b.text.trim();
                if(!LatinScript.isKnownRoomName(phrase) && !memory.containsKey(key(phrase))) continue;
                labels.remove(a);
                labels.remove(b);
                labels.add(0,new OcrToken(phrase,(a.x-a.w/2+b.x+b.w/2)/2,a.y,
                        Math.min(a.confidence,b.confidence),a.w+b.w+gap,a.h));
                break;
            }
        }
        List<OcrToken> areas=RoomFormats.areaLabels(labels);
        List<OcrToken> words=new ArrayList<>(), numbers=new ArrayList<>();
        for (OcrToken t:labels) {
            if (t.confidence<.45 || RoomFormats.isAreaPiece(areas,t)) continue;
            String s=t.text.trim();
            String[] parts=ApprovedRows.parts(s);
            if (!parts[0].isEmpty() && name(parts[1],memory)) {
                numbers.add(new OcrToken(parts[0]+" "+parts[1],t.x,t.y,t.confidence,t.w,t.h));
            } else if (name(s,memory)) words.add(t);
            else if (!s.startsWith("-") && CODE.matcher(s).matches()) numbers.add(t);
        }
        Collections.sort(numbers,(a,b)->Double.compare(a.x,b.x));
        List<Room> found=new ArrayList<>();
        Set<OcrToken> used=Collections.newSetFromMap(new IdentityHashMap<>());
        for (OcrToken t:numbers) {
            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
            Matcher m=CODE.matcher(t.text.trim());
            if (!m.matches()) continue;
            String code=key(m.group(1)).replace(" ","");
            double certainty=t.confidence;
            String title=m.group(2);
            if (title==null) {
                OcrToken best=null;
                double score=Double.MAX_VALUE;
                for (OcrToken w:words) {
                    if (used.contains(w)) continue;
                    double dx=Math.abs(w.x-t.x),dy=Math.abs(w.y-t.y);
                    double height=Math.min(16,Math.max(6,Math.max(t.h,w.h)));
                    boolean line=dy<=height*.7 && dx<=Math.min(90,Math.max(45,(t.w+w.w)/2+15));
                    boolean stack=dy<=height*3.2 && dx<=Math.min(55,Math.max(16,w.w/2+5));
                    double d=line?dx*.65+dy:dy+dx*.6;
                    if ((line || stack) && d<score) { score=d; best=w; }
                }
                if (best!=null) { title=best.text.trim(); used.add(best); certainty=Math.min(certainty,best.confidence); }
            }
            if (title==null && !memory.containsKey(key(t.text))) continue;
            if (title!=null && LabelParser.parse(title,0,0,1)!=null && !name(title,memory)) continue;
            if (code.matches("\\d+\\.\\d+") && title==null) continue;
            add(found,new Room(code,title==null?"":LatinScript.correctRoomName(title),t.x,t.y,certainty));
        }
        // Keep the established recognizer for joined OCR words and unusual layouts.
        for (Room r:ProtocolBuilder.roomsFromTokens(prepared)) add(found,r);
        for (OcrToken w:words) {
            if (used.contains(w) || w.confidence<.7) continue;
            String s=w.text.trim();
            if (LabelParser.parse(s,0,0,1)!=null) continue;
            boolean close=false;
            for (Room r:found) if (Math.hypot(w.x-r.x,w.y-r.y)<32) { close=true; break; }
            if (!close) {
                String saved=memory.get(key(s));
                add(found,new Room("",saved==null?LatinScript.correctRoomName(s):saved,w.x,w.y,(saved!=null || LatinScript.isKnownRoomName(s))?w.confidence:.55));
            }
        }
        // A fixed band avoids a non-transitive "almost the same Y" comparator.
        Collections.sort(found,(a,b)->Double.compare(a.y,b.y));
        for (int i=0;i<found.size();) {
            int end=i+1;
            while (end<found.size() && found.get(end).y-found.get(i).y<=24) end++;
            Collections.sort(found.subList(i,end),(a,b)->Double.compare(a.x,b.x));
            i=end;
        }
        return found;
    }

    private static void add(List<Room> rooms,Room r) {
        for (int i=0;i<rooms.size();i++) {
            Room old=rooms.get(i);
            if (Math.hypot(old.x-r.x,old.y-r.y)>22) continue;
            if (old.number.equalsIgnoreCase(r.number) || Math.hypot(old.x-r.x,old.y-r.y)<5) {
                if (old.name.isEmpty() && !r.name.isEmpty()) rooms.set(i,r);
                return;
            }
        }
        rooms.add(r);
    }

    private static int digits(String a,String b) {
        if (a==null || b==null) return a==b?0:a==null?-1:1;
        a=a.replaceFirst("^0+(?!$)","");
        b=b.replaceFirst("^0+(?!$)","");
        return a.length()==b.length()?a.compareTo(b):Integer.compare(a.length(),b.length());
    }

    public static int compare(String a,String b) {
        Matcher x=NUMBER.matcher(a.trim()),y=NUMBER.matcher(b.trim());
        boolean left=x.find(),right=y.find();
        if (left!=right) return left?-1:1;
        if (!left) return Boolean.compare(a.equals("okänt utrymme"),b.equals("okänt utrymme"));
        int n=digits(x.group(1),y.group(1));
        if (n==0) n=digits(x.group(2),y.group(2));
        return n==0?a.compareToIgnoreCase(b):n;
    }

    public static void sort(List<ProtocolRow> items) {
        Collections.sort(items,(a,b)->compare(a.room,b.room));
    }
}
