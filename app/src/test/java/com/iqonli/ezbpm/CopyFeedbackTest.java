package com.iqonli.ezbpm;

import org.junit.Test;
import static org.junit.Assert.*;

public class CopyFeedbackTest {
    @Test public void holdsForThreeSecondsThenFadesForTwo() {
        CopyFeedback feedback = new CopyFeedback(); feedback.mark(1, 2, 100);
        assertEquals(CopyFeedback.SOURCE, feedback.color(1, 3099));
        assertEquals(CopyFeedback.COPY, feedback.color(2, 3100));
        int midpoint = feedback.color(2, 4100);
        assertNotEquals(CopyFeedback.COPY, midpoint); assertNotEquals(-1, midpoint);
        assertEquals(-1, feedback.color(1, 5100));
        assertFalse(feedback.active(5100));
    }
    @Test public void independentCopiesAndRecycledIdsKeepTheirOwnTimeline() {
        CopyFeedback feedback = new CopyFeedback();
        feedback.mark(1, 2, 0); feedback.mark(3, 4, 2000);
        assertEquals(-1, feedback.color(999, 3000));
        assertTrue(feedback.active(5000));
        assertEquals(-1, feedback.color(1, 5000));
        assertEquals(CopyFeedback.COPY, feedback.color(4, 5000));
        assertFalse(feedback.active(7000));
    }
    @Test public void copyingAnEarlierCopyStartsNewSourceFeedback() {
        CopyFeedback feedback = new CopyFeedback();
        feedback.mark(1, 2, 0); feedback.mark(2, 3, 2500);
        assertEquals(CopyFeedback.SOURCE, feedback.color(2, 3000));
        assertEquals(CopyFeedback.COPY, feedback.color(3, 3000));
    }
    @Test public void additionsDoNotRestartEarlierTimersAndHistoryClearsOnlyBlue() {
        CopyFeedback feedback = new CopyFeedback(); feedback.mark(1, 2, 0);
        feedback.added(3, 2500);
        assertEquals(-1, feedback.color(2, 5000));
        assertEquals(CopyFeedback.COPY, feedback.color(3, 5000));
        feedback.restored(4, 5000); feedback.clearHistory(); feedback.restored(5, 5500);
        assertEquals(-1, feedback.color(4, 5500));
        assertEquals(CopyFeedback.HISTORY, feedback.color(5, 5500));
        assertNotEquals(-1, feedback.color(3, 5500));
    }
}
