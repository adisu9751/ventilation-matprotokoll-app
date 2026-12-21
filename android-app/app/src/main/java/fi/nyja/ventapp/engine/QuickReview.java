package fi.nyja.ventapp.engine;

import java.util.Set;

public final class QuickReview {
    private QuickReview() {}

    public static boolean ready(ProtocolRow row, Set<String> rooms, VentCatalog catalog) {
        if (!row.decision.isEmpty() || row.unsure || !(row.confidence>=.8)
                || ApprovedRows.key(row)==null) return false;
        String room=ApprovedRows.name(row.room);
        boolean supply=!row.supplyName.isEmpty();
        return (LatinScript.isKnownRoomName(room) || rooms.contains(room))
                && catalog.active(supply?row.supplyName:row.exhaustName,supply);
    }
}