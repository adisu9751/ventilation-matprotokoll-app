package fi.nyja.ventapp.engine;

public final class ProtocolRow {
    public final String room;
    public final String exhaustName;
    public final String exhaustSize;
    public final Double exhaustBehov;
    public final String supplyName;
    public final String supplySize;
    public final Double supplyBehov;
    public final boolean unsure;
    public final String unsureReason;
    public final double confidence;
    public final String raw;
    public final String decision;
    public final int page;

    public static final class Mark {
        public final double x,y;
        public final String text;
        public Mark(double x,double y,String text){ this.x=x; this.y=y; this.text=text; }
    }
    public Mark exhaustMark,supplyMark;
    public ProtocolRow marks(Mark out,Mark in) {
        exhaustMark=out;
        supplyMark=in;
        return this;
    }
    public Mark mark(){ return supplyName.isEmpty()?exhaustMark:supplyMark; }

    public ProtocolRow review(String label, String status, int sourcePage) {
        return new ProtocolRow(label, exhaustName, exhaustSize, exhaustBehov, supplyName, supplySize,
                supplyBehov, unsure, unsureReason, confidence, raw, status, sourcePage).marks(exhaustMark,supplyMark);
    }

    public boolean deleted() { return decision.startsWith("-"); }

    // Retain a deleted heading for its surviving continuation rows.
    public static java.util.List<ProtocolRow> exported(java.util.List<ProtocolRow> source) {
        java.util.List<ProtocolRow> result = new java.util.ArrayList<>();
        String heading = "";
        int page = -1;
        for (ProtocolRow row : source) {
            if (row.page != page || !row.room.isEmpty()) heading = row.room;
            page = row.page;
            if (row.deleted()) continue;
            result.add(heading.isEmpty() ? row : row.review(heading,row.decision,row.page));
            heading = "";
        }
        return result;
    }

    public ProtocolRow(String room, String exhaustName, String exhaustSize, Double exhaustBehov,
                       String supplyName, String supplySize, Double supplyBehov,
                       boolean unsure, String unsureReason, double confidence) {
        this(room, exhaustName, exhaustSize, exhaustBehov, supplyName, supplySize, supplyBehov,
                unsure, unsureReason, confidence, "");
    }

    public ProtocolRow(String room, String exhaustName, String exhaustSize, Double exhaustBehov,
                       String supplyName, String supplySize, Double supplyBehov,
                       boolean unsure, String unsureReason, double confidence, String raw) {
        this(room,exhaustName,exhaustSize,exhaustBehov,supplyName,supplySize,supplyBehov,
                unsure,unsureReason,confidence,raw,"",0);
    }

    private ProtocolRow(String room, String exhaustName, String exhaustSize, Double exhaustBehov,
                       String supplyName, String supplySize, Double supplyBehov,
                       boolean unsure, String unsureReason, double confidence, String raw, String status, int sourcePage) {
        decision = status;
        page = sourcePage;
        this.room = room == null ? "" : room;
        this.exhaustName = exhaustName == null ? "" : exhaustName;
        this.exhaustSize = exhaustSize;
        this.exhaustBehov = exhaustBehov;
        this.supplyName = supplyName == null ? "" : supplyName;
        this.supplySize = supplySize;
        this.supplyBehov = supplyBehov;
        this.unsure = unsure;
        this.unsureReason = unsureReason == null ? "" : unsureReason;
        this.confidence = confidence;
        this.raw = raw == null ? "" : raw;
    }
}
