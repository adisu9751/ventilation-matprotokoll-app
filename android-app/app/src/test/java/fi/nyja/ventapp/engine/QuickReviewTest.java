package fi.nyja.ventapp.engine;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
public class QuickReviewTest {
    private boolean ready(String room,String vent,String size,Double flow,boolean unsure) {
        ProtocolRow row=new ProtocolRow(room,vent,size,flow,"",null,null,unsure,"",1);
        return QuickReview.ready(row,Collections.singleton("Specialsal"),VentCatalog.defaults());
    }
    @Test public void knownAndComplete() {
        assertTrue(ready("101 Kök","KSO","125",12.5,false));
        assertTrue(ready("302 Specialsal","KSO","125",12.5,false));
        assertFalse(ready("Okänd","KSO","125",12.5,false));
        assertFalse(ready("WC","XYZXYZ","125",12.5,false));
        assertFalse(ready("WC","KSO","110",12.5,false));
        assertFalse(ready("WC","KSO","125",null,false));
        assertFalse(ready("WC","KSO","125",12.5,true));
    }
}