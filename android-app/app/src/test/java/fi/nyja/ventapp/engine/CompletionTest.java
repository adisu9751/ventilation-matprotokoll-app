package fi.nyja.ventapp.engine;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompletionTest {
    @Test public void tileDuplicatesAndAreasStaySeparate() {
        OcrToken a = new OcrToken("KSO 125", 10, 10, 1, 60, 12);
        OcrToken b = new OcrToken("kso 125", 12, 12, 1, 60, 12);
        OcrToken c = new OcrToken("KSO 125", 12, 90, 1, 60, 12);
        assertEquals(2, TokenCleanup.prepare(Arrays.asList(a,b,c)).size());
        List<OcrToken> tokens = Arrays.asList(a,b,c,
            new OcrToken("144", 0, 100, 1, 24, 10),
            new OcrToken("m²", 30, 101, 1, 20, 10),
            new OcrToken("145", 0, 245, 1, 24, 10));
        for (OcrToken token : tokens)
            assertEquals(RoomFormats.isAreaPiece(tokens, token),
                         RoomFormats.isAreaPiece(RoomFormats.areaLabels(tokens), token));
    }

    @Test public void confirmedRowsCanBeExportedWithReviewPending() throws Exception {
        List<Vent> vents = Arrays.asList(
            new Vent("kso", "exhaust", "125", 20.0, 1, 0, 0, "KSO 125 -20", 1),
            new Vent("kts", "supply", "", 15.0, 1, 10, 10, "KTS +15", 1));
        ProtocolBuilder.Prepared p = ProtocolBuilder.prepare(Collections.singletonList(
            new Room("E101", "Kontor", 0, 0, 1)), vents);
        assertEquals(1, p.pending.size());
        assertFalse(p.rows.isEmpty());
        byte[] file = ProtocolXlsx.build(Files.readAllBytes(Paths.get("../../templates/matprotokoll_grund.xlsx")),
                Collections.singletonList(new ProtocolXlsx.DrawingSheet("Plan", p.rows)), true);
        assertTrue(file.length > 1000);
        assertEquals('P', file[0]);
        assertEquals('K', file[1]);
    }

    @Test(expected = java.util.concurrent.CancellationException.class)
    public void cancellationInterruptsRoomSearch() {
        Thread.currentThread().interrupt();
        try {
            ProtocolBuilder.roomsFromTokens(Collections.singletonList(new OcrToken("E101", 0, 0, 1, 20, 10)));
        } finally {
            Thread.interrupted();
        }
    }
}
