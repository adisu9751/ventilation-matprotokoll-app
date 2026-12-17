package fi.nyja.ventapp.engine;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class RoomScanTest {
    @Test public void shortNumbersAndLeftToRight() {
        List<OcrToken> page=Arrays.asList(new OcrToken("2",140,9,1),new OcrToken("WC",140,21,1),
                new OcrToken("9",20,10,1),new OcrToken("Kök",20,22,1));
        List<Room> r=RoomScan.find(page,TokenCleanup.prepare(page),Collections.emptyMap());
        assertEquals(2,r.size());
        assertEquals("9",r.get(0).number);
        assertEquals("2",r.get(1).number);
    }

    @Test public void naturalAcrossPages() {
        List<ProtocolRow> rows=new ArrayList<>();
        int p=0;
        for (String id:new String[]{"Hall","E100 WC","12","E2","E10.2","E10.1","Kök"}) {
            rows.add(new ProtocolRow(id,"KSO","125",10.0,"",null,null,false,"",1).review(id,"",++p));
        }
        List<String> labels=new ArrayList<>();
        for (ProtocolRow row:ReviewItems.excel(rows)) labels.add(row.room);
        assertEquals(Arrays.asList("E2","E10.1","E10.2","12","E100 WC","Hall","Kök"),labels);
    }

    @Test public void ambiguousAndRemote() {
        List<Room> rooms=Arrays.asList(new Room("10","",0,0,1),new Room("11","",100,0,1));
        List<Vent> vents=Arrays.asList(new Vent("kso","exhaust","125",10.0,1,49,0,"KSO-125",1),
                new Vent("kso","exhaust","125",10.0,1,405,0,"KSO-125",1));
        List<ProtocolRow> rows=ProtocolBuilder.pair(rooms,vents);
        assertTrue(rows.get(0).unsure);
        assertEquals("okänt utrymme",rows.get(rows.size()-1).room);
    }
}
