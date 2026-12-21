package fi.nyja.ventapp.engine;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
public class DrawingMarksTest {
    @Test public void separateSourcesSurviveSortingAndEdit() {
        Vent a=new Vent("KSO","exhaust","125",12.0,1,18,20,"KSO-125",1);
        Vent b=new Vent("KTS","supply","100",10.0,1,34,52,"KTS-100",1);
        List<ProtocolRow> rows=ProtocolBuilder.pair(Collections.singletonList(new Room("107","WC",20,20,1)),Arrays.asList(a,b));
        List<ProtocolRow> items=ReviewItems.split(rows);
        assertEquals(2,items.size());
        for(ProtocolRow item:items) {
            Vent v=item.supplyName.isEmpty()?a:b;
            ProtocolRow edited=item.review("108 WC","edit",3);
            assertEquals(v.x,edited.mark().x,0);
            assertEquals(v.y,edited.mark().y,0);
            assertEquals(v.raw,edited.raw);
            assertEquals(3,edited.page);
        }
    }
    @Test public void keepNumberWhenChoosingRoom() {
        assertEquals("002",ApprovedRows.number("002 WC"));
        assertEquals("204",ApprovedRows.number("Kök 204"));
        assertEquals("203",ApprovedRows.number("203"));
        assertTrue(LatinScript.roomNames().contains("MH"));
    }
}