package com.iqonli.ezbpm;
import org.junit.Test;
import static org.junit.Assert.*;

public class TapToleranceTest {
    private TapTempoEngine baseline() {
        TapTempoEngine e=new TapTempoEngine();e.tap(0);e.tap(500);e.tap(1000);return e;
    }
    @Test public void thresholdControlsOutlierDetection() {
        TapTempoEngine e=baseline();e.setChangeRatio(.1);
        assertTrue(e.tap(1600).tempoChangePending);
        e=baseline();e.setChangeRatio(.3);
        assertFalse(e.tap(1600).tempoChangePending);
    }
    @Test public void exactThresholdIsAccepted() {
        TapTempoEngine e=baseline();e.setChangeRatio(.2);
        assertFalse(e.tap(1600).tempoChangePending);
    }
    @Test public void changingThresholdClearsCandidateAndRetainsReadout() {
        TapTempoEngine e=baseline();e.tap(1800);
        assertTrue(e.tapChangePending());double bpm=e.getBpm();
        e.setChangeRatio(.3);
        assertFalse(e.tapChangePending());assertEquals(bpm,e.getBpm(),0);
        assertEquals(3,e.tap(2300).intervalCount);
    }
    @Test public void invalidThresholdsAreRejected() {
        for(double n:new double[]{0,-.1,1.01,Double.NaN,Double.POSITIVE_INFINITY}) {
            try { new TapTempoEngine().setChangeRatio(n);fail(); }
            catch(IllegalArgumentException expected) { }
        }
    }
}
