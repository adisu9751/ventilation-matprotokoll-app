package fi.nyja.ventapp.engine;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class ScanLabelTest {
    @Test public void twoSidesAndAccessories() {
        List<OcrToken> t = Arrays.asList(new OcrToken("2xL/OCKZONE Ca 200-600-RO+ALSc 160-200",110,90,1,160,9),
            new OcrToken("+80",120,102,1),new OcrToken("3xEXCa 160-4V",75,125,1),
            new OcrToken("-90",75,136,1));
        List<Vent> vents=ProtocolBuilder.ventsFromTokens(t);
        assertEquals(2,vents.size());
        ProtocolBuilder.Prepared result=ProtocolBuilder.prepare(Collections.singletonList(new Room("7","Kontor",90,100,1)),vents);
        assertEquals(0,result.pending.size());
        assertEquals(3,result.rows.size());
        ProtocolRow r=result.rows.get(0);
        assertEquals("200",r.supplySize);
        assertEquals("160",r.exhaustSize);
        assertEquals(40,r.supplyBehov,0);
        assertEquals(30,r.exhaustBehov,0);
        assertEquals("",result.rows.get(2).supplyName);
    }
    @Test public void shortNumberRequiresName() {
        assertTrue(ProtocolBuilder.roomsFromTokens(Arrays.asList(new OcrToken("7",30,10,1))).isEmpty());
        assertEquals(1,ProtocolBuilder.roomsFromTokens(Arrays.asList(new OcrToken("7",30,10,1),
                new OcrToken("HALL",30,20,1))).size());
    }
}
