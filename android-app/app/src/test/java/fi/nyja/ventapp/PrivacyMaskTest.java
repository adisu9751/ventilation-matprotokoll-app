package fi.nyja.ventapp;

import fi.nyja.ventapp.engine.*;
import java.util.*;
import java.nio.file.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PrivacyMaskTest {
    @Test public void twoCornersAndMiddle() {
        PrivacyMask m=new PrivacyMask(PrivacyMask.DEFAULT);
        List<OcrToken> text=Arrays.asList(new OcrToken("Client",910,50,1,100,10),
                new OcrToken("KSO",910,500,1,50,10),new OcrToken("Signer",720,800,1,80,10),
                new OcrToken("E102",120,820,1,50,10));
        List<OcrToken> visible=m.visible(text,1000,1000);
        assertEquals(2,visible.size());
        assertEquals("KSO",visible.get(0).text);
        assertEquals("E102",visible.get(1).text);
        assertEquals(4,new PrivacyMask(0).visible(text,1000,1000).size());
    }

    @Test public void tileBoundaries() {
        PrivacyMask m=new PrivacyMask(PrivacyMask.encode(25,20,30));
        assertTrue(m.coversTile(750,0,250,200,1000,1000));
        assertTrue(m.coversTile(750,700,250,300,1000,1000));
        assertFalse(m.coversTile(749,700,250,300,1000,1000));
        assertFalse(m.coversTile(750,670,250,300,1000,1000));
        assertTrue(new PrivacyMask(PrivacyMask.encode(50,50,50)).coversTile(500,0,500,1000,1000,1000));
    }

    @Test public void maskAppliesBeforePdfParsingResultsAreUsed() throws Exception {
        byte[] pdf=Files.readAllBytes(Paths.get("../../tests/fixtures/mini_ritning.pdf"));
        PdfTextLayer.Result r=PdfTextLayer.read(null,pdf,new int[]{PrivacyMask.encode(40,40,0)});
        assertNull(r.error);
        assertTrue(PdfTextLayer.read(pdf).tokens.stream().anyMatch(t->t.text.contains("KTS")));
        assertFalse(r.tokens.stream().anyMatch(t->t.text.contains("KTS")));
        assertFalse(r.pages.get(0).stream().anyMatch(t->t.text.contains("KTS")));
        assertTrue(r.tokens.stream().anyMatch(t->t.text.contains("KSO")));
        assertTrue(r.tokens.stream().anyMatch(t->t.text.contains("E125")));
    }
    @Test(expected=IllegalArgumentException.class) public void unconfirmedIsNotOff() {
        new PrivacyMask(-1);
    }
}
