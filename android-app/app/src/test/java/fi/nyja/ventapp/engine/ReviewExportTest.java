package fi.nyja.ventapp.engine;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ReviewExportTest {
    private ProtocolRow row(String room, String status, int page) {
        return new ProtocolRow(room,"KSO","125",12.5,"",null,null,false,"",1,"KSO-125")
                .review(room,status,page);
    }

    @Test public void deletedHeaderMovesToFirstSurvivingVent() {
        List<ProtocolRow> source = Arrays.asList(row("E12","-ok",1),row("","-",1),
                row("","edit",1),row("","ok",1));
        List<ProtocolRow> out = ProtocolRow.exported(source);
        assertEquals(2,out.size());
        assertEquals("E12",out.get(0).room);
        assertEquals("edit",out.get(0).decision);
        assertEquals("",out.get(1).room);
        assertEquals("",source.get(2).room);
    }

    @Test public void deletedRoomCannotLeakToNextPageOrRoom() {
        List<ProtocolRow> out = ProtocolRow.exported(Arrays.asList(row("A","-",1),
                row("","",2),row("B","-edit",2),row("C","ok",2)));
        assertEquals("",out.get(0).room);
        assertEquals("C",out.get(1).room);
        assertTrue(ProtocolRow.exported(Collections.singletonList(row("A","-",1))).isEmpty());
    }
}
