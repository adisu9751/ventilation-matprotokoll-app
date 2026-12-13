package fi.nyja.ventapp;

import org.junit.Test;
import static org.junit.Assert.*;

public class ExtractionStateTest {
    @Test public void changingDrawingDetachesPreviousReviewAndProgress() {
        ExtractionService.State previous = ExtractionService.state();
        previous.done = true;
        previous.needsSize = true;
        previous.fraction = 1f;
        previous.error = "old";
        ExtractionService.reset(null);
        ExtractionService.State next = ExtractionService.state();
        assertNotSame(previous, next);
        previous.xlsx = new byte[] {1};
        assertNull(next.xlsx);
        assertNull(next.error);
        assertFalse(next.running);
        assertFalse(next.done);
        assertFalse(next.needsSize);
        assertEquals(0f, next.fraction, 0f);
    }

    @Test public void blankWorkbookNameGetsDefault() {
        assertEquals("matprotokoll.xlsx", fi.nyja.ventapp.engine.SheetNames.workbookFileName("  "));
    }
}
