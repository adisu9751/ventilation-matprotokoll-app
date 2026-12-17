package fi.nyja.ventapp.engine;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class DynamicReviewTest {
    @Test public void remembersNewNamesAndSides() {
        VentCatalog c=VentCatalog.defaults().remember("zeta",true).remember("KSO",true);
        c=VentCatalog.fromJson(c.toJson());
        assertTrue(c.active("ZETA",true));
        assertFalse(c.active("ZETA",false));
        assertTrue(c.active("KSO",true));
        assertFalse(c.setEnabled("KSO",false,false).active("kso",false));
        VentCatalog old=LabelParser.current();
        try {
            LabelParser.use(c);
            for (String size:ReviewItems.SIZES) {
                Vent v=LabelParser.parse("ZETA-"+size+" +12",0,0,1);
                assertNotNull(v);
                assertEquals(size,v.size);
            }
        } finally { LabelParser.use(old); }
    }

    @Test public void splitAndRejoin() {
        List<ProtocolRow> rows=Arrays.asList(
            new ProtocolRow("A","KSO","60",12.5,"KTS","125",20.0,false,"",1),
            new ProtocolRow("B","",null,null,"",null,null,true,"",0));
        List<ProtocolRow> items=ReviewItems.split(rows);
        assertEquals(2,items.size());
        assertEquals(1,ReviewItems.excel(items).size());
        items.set(0,items.get(0).review("A","-",0));
        ProtocolRow r=ReviewItems.excel(items).get(0);
        assertEquals("KTS",r.supplyName);
        assertEquals("",r.exhaustName);
        assertEquals("A",r.room);
        assertNull(ReviewItems.size("315"));
    }

    @Test public void exactRoomHistoryOnly() {
        List<Room> rooms=ReviewItems.withRemembered(Collections.emptyList(),
                Arrays.asList(new OcrToken("LOBBY",1,1,1),new OcrToken("Lobby2",100,100,1)),
                Collections.singletonMap("LOBBY","Lobby"));
        assertEquals(1,rooms.size());
        assertEquals("Lobby",rooms.get(0).label());
    }
}
