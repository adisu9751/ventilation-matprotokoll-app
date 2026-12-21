package fi.nyja.ventapp.engine;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
public class ApprovedRowsTest {
    private ProtocolRow row(String room,Double flow) {
        return new ProtocolRow(room,"KSO","125",flow,"",null,null,false,"",1);
    }
    @Test public void exactTupleOnly() {
        Set<String> keys=Collections.singleton(ApprovedRows.key(row("101 Kök",12.5)));
        List<ProtocolRow> rows=Arrays.asList(row("KÖK 202",12.5),row("Kök",12.5),row("Kök",12.0),
                row("Specialsal",12.5),row("Kök",null),row("123",12.5),
                new ProtocolRow("Kök","","",null,"KSO","125",12.5,false,"",1),
                new ProtocolRow("Kök","KSO","125",12.5,"",null,null,true,"?",.5),
                row("Kök",12.5).review("Kök","-ok",1));
        assertEquals(2,ApprovedRows.apply(rows,keys));
        assertEquals("202",ApprovedRows.parts(rows.get(0).room)[0]);
        assertEquals(8,ReviewItems.split(ReviewItems.excel(rows)).size());
        assertEquals(0,ApprovedRows.apply(rows,Collections.emptySet()));
    }
    @Test public void languagesAndNumbers() {
        for(String word:new String[]{"SOV","MH","BR","Kök","Tekninen tila","Meeting room"})
            assertTrue(word,LatinScript.isKnownRoomName(word));
        assertEquals("MH",ApprovedRows.name("MH2"));
        assertEquals("WC",ApprovedRows.name("002WC"));
        assertEquals("Specialsal",ApprovedRows.name("203 Specialsal"));
    }
    @Test public void separatedWordsAndRemoteArea() {
        List<OcrToken> page=Arrays.asList(new OcrToken("207",20,10,1,16,10),
          new OcrToken("Meeting",51,10,1,36,10),new OcrToken("room",84,10,1,22,10),
          new OcrToken("m²",300,10,1,10,10));
        assertFalse(RoomFormats.isAreaPiece(page,page.get(0)));
        assertEquals("207 Meeting room",RoomScan.find(page,page,Collections.emptyMap()).get(0).label());
    }
}