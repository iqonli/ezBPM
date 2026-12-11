package com.iqonli.ezbpm;

import org.junit.Test;
import static org.junit.Assert.*;

public class TapTempoEngineTest {
    @Test public void normalMeasuresStableQuarterNoteTempo() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.tap(0);
        engine.tap(500);
        TapTempoEngine.Result result = engine.tap(1000);
        assertTrue(result.isStable());
        assertEquals(120.0, result.bpm, 0.001);
        assertEquals(120.0, engine.tap(1500).bpm, 0.001);
    }

    @Test public void normalUsesArithmeticMeanAndToleratesSmallJitter() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.tap(0);
        engine.tap(480);
        engine.tap(990);
        engine.tap(1485);
        TapTempoEngine.Result result = engine.tap(1990);
        assertTrue(result.isStable());
        assertEquals(120.0, result.bpm, 2.0);
    }

    @Test public void normalUsesArithmeticMeanRatherThanMedian() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.tap(0); engine.tap(500); engine.tap(1000); engine.tap(1500);
        TapTempoEngine.Result result = engine.tap(2100);
        assertEquals(60000.0 / 525.0, result.bpm, 0.001);
    }

    @Test public void normalRetainsSixteenValidIntervals() {
        TapTempoEngine engine = new TapTempoEngine();
        long time = 0;
        engine.tap(time);
        for (int i = 0; i < 8; i++) { time += 500; engine.tap(time); }
        TapTempoEngine.Result result = null;
        for (int i = 0; i < 8; i++) { time += 600; result = engine.tap(time); }
        assertNotNull(result);
        assertEquals(16, result.intervalCount);
        assertEquals(60000.0 / 550.0, result.bpm, 0.001);
    }

    @Test public void swingUsesArithmeticMeanOfCompleteBeatLengths() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.setMode(TapTempoEngine.Mode.SWING);
        long[] intervals = {375,125,375,125,375,125,450,150};
        long time = 0; engine.tap(time);
        for (long interval : intervals) { time += interval; engine.tap(time); }
        assertEquals(60000.0 / 525.0, engine.getBpm(), 0.001);
    }

    @Test public void swingRetainsSixteenCompleteBeatPoints() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.setMode(TapTempoEngine.Mode.SWING);
        long time = 0;
        engine.tap(time);
        for (int beat = 0; beat < 16; beat++) {
            long subdivision = beat < 8 ? 250 : 300;
            time += subdivision; engine.tap(time);
            time += subdivision; engine.tap(time);
        }
        TapTempoEngine.Result result = engine.tap(time);
        assertEquals(32, result.intervalCount);
        assertEquals(60000.0 / 550.0, result.bpm, 0.001);
    }

    @Test public void normalTempoChangeDiscardsOldWindow() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.tap(0);
        engine.tap(500);
        engine.tap(1000);
        assertEquals(120.0, engine.tap(1500).bpm, 0.001);

        TapTempoEngine.Result reset = engine.tap(1850);
        assertFalse(reset.tempoReset);
        assertEquals(120,reset.bpm,.001);
        TapTempoEngine.Result stable = engine.tap(2200);
        assertTrue(stable.tempoReset);
        assertTrue(stable.isStable());
        assertEquals(60000.0 / 350.0, stable.bpm, 0.001);
        assertEquals(60000.0 / 350.0, engine.tap(2550).bpm, 0.001);
    }

    @Test public void doubleTapDoesNotPolluteIntervalWindow() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.tap(0);
        engine.tap(500);
        engine.tap(550); // ignored
        engine.tap(1000);
        TapTempoEngine.Result result = engine.tap(1500);
        assertTrue(result.isStable());
        assertEquals(120.0, result.bpm, 0.001);
    }

    @Test public void minuteLongIntervalsRemainMeasurableWithoutTimeoutReset() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.tap(0); engine.tap(60000);
        assertEquals(1.0, engine.tap(120000).bpm, .001);
        assertEquals(120000, engine.getLastTapTimestampMs());
        engine.setMode(TapTempoEngine.Mode.SWING);
        assertEquals(1.0, engine.getBpm(), .001);
    }

    @Test public void slowTempoHasNoThreeSecondIntervalLimit() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.tap(0); engine.tap(4000);
        assertEquals(15, engine.tap(8000).bpm, .001);
        assertEquals(15, engine.getBpm(), .001);
        assertEquals(15, engine.tap(12000).bpm, .001);
    }

    @Test public void modeSwitchRetainsOnlyTheUnscaledReadoutUntilNextTap() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.tap(0); engine.tap(500); engine.tap(1000);
        assertEquals(120.0, engine.getBpm(), 0.001);
        engine.setMode(TapTempoEngine.Mode.SWING);
        assertEquals(120.0, engine.getBpm(), 0.001);
        engine.setMode(TapTempoEngine.Mode.NORMAL);
        assertEquals(120.0, engine.getBpm(), 0.001);
        assertEquals(0, engine.tap(500000).intervalCount);
        assertFalse(Double.isFinite(engine.getBpm()));
        engine.tap(500500);
        assertEquals(120.0, engine.tap(501000).bpm, 0.001);
    }

    @Test public void restoredReadoutRemainsUnscaledAndExplicitResetClearsIt() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.restoreReadout(123.45);
        assertEquals(123.45, engine.getBpm(), 0.001);
        engine.setMode(TapTempoEngine.Mode.SWING);
        assertEquals(123.45, engine.getBpm(), 0.001);
        engine.reset();
        assertFalse(Double.isFinite(engine.getBpm()));
    }

    @Test public void swingCombinesLongAndShortSubdivisionsAsOneBeat() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.setMode(TapTempoEngine.Mode.SWING);
        engine.tap(0);
        engine.tap(375);
        engine.tap(500);
        engine.tap(875);
        TapTempoEngine.Result result = engine.tap(1000);
        assertTrue(result.isStable());
        assertEquals(120.0, result.bpm, 0.001);
    }

    @Test public void swingTempoChangeResetsOldBeatPairs() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.setMode(TapTempoEngine.Mode.SWING);
        engine.tap(0);
        engine.tap(375);
        engine.tap(500);
        engine.tap(875);
        engine.tap(1000);
        assertEquals(120.0, engine.tap(1375).bpm, 0.001);

        engine.tap(1500); // complete the previous 500 ms pair
        engine.tap(2025); // 525 ms subdivision
        TapTempoEngine.Result reset = engine.tap(2200); // 175 ms; new pair is 700 ms
        assertFalse(reset.tempoReset);
        assertEquals(120,reset.bpm,.001);
        engine.tap(2725);
        TapTempoEngine.Result stable = engine.tap(2900);
        assertTrue(stable.tempoReset);
        assertTrue(stable.isStable());
        assertEquals(60000.0 / 700.0, stable.bpm, 0.001);
    }

    @Test public void fastSwingShortIntervalsAreNotMistakenForDoubleTaps() {
        TapTempoEngine e=new TapTempoEngine();e.setMode(TapTempoEngine.Mode.SWING);
        e.tap(0);e.tap(259);e.tap(345);e.tap(604);
        assertEquals(60000.0/345,e.tap(690).bpm,.001);
    }
    @Test public void duplicateTimestampDoesNotEraseStableEstimate() {
        TapTempoEngine e=new TapTempoEngine();e.tap(0);e.tap(500);e.tap(1000);
        assertEquals(120,e.tap(1000).bpm,.001);
    }
    private TapTempoEngine warmNormal() {
        TapTempoEngine e=new TapTempoEngine();e.tap(0);e.tap(500);e.tap(1000);e.tap(1500);return e;
    }
    @Test public void isolatedOutlierIsInterpolatedWithoutChangingRealTimestamps() {
        TapTempoEngine e=warmNormal();
        assertEquals(120,e.tap(2200).bpm,.001); // 700: hold
        TapTempoEngine.Result recovered=e.tap(2700); // 500: replace 700 with (500+500)/2
        assertFalse(recovered.tempoReset);assertEquals(120,recovered.bpm,.001);
        assertEquals(5,recovered.intervalCount);assertEquals(6,recovered.acceptedTaps);
        assertEquals(2700,e.getLastTapTimestampMs());
        assertEquals(120,e.tap(3200).bpm,.001);
    }
    @Test public void delayedMiddleTapRepairsBothIntervalsWithoutReset() {
        TapTempoEngine e=warmNormal();e.tap(2200); // 700
        TapTempoEngine.Result r=e.tap(2500); // 300; pair average 500
        assertFalse(r.tempoReset);assertEquals(120,r.bpm,.001);assertEquals(5,r.intervalCount);
    }
    @Test public void changeUsesMeanOfLastTwoIntervalsNotOldHistory() {
        TapTempoEngine e=warmNormal();e.tap(1850); //350
        TapTempoEngine.Result r=e.tap(2210); //360
        assertTrue(r.tempoReset);assertEquals(60000.0/355,r.bpm,.001);assertEquals(2,r.intervalCount);
    }
    @Test public void inconsistentOutliersWaitForAConsistentPair() {
        TapTempoEngine e=warmNormal();
        assertFalse(e.tap(2200).tempoReset); //700
        assertFalse(e.tap(3200).tempoReset); //1000, does not match 700
        assertEquals(120,e.getBpm(),.001);
        TapTempoEngine.Result r=e.tap(4200); //1000 matches newest candidate
        assertTrue(r.tempoReset);assertEquals(60,r.bpm,.001);
    }
    @Test public void exactTwentyPercentDoesNotStartReset() {
        TapTempoEngine e=warmNormal();
        assertFalse(e.tap(2100).tempoReset); //600 exactly +20%
        assertEquals(60000.0/525,e.getBpm(),.001);
    }
    @Test public void swingOutlierCorrectionUsesCompleteBeatLengths() {
        TapTempoEngine e=new TapTempoEngine();e.setMode(TapTempoEngine.Mode.SWING);
        long t=0;e.tap(t);
        for(int ms:new int[]{375,125,375,125,525,175,375,125}) {t+=ms;e.tap(t);}
        assertEquals(120,e.getBpm(),.001); // beat lengths 500,500,700,500 -> all 500
    }
    @Test public void pendingFlagDoesNotEraseInternalTempoAndClearsAfterRepair() {
        TapTempoEngine e=warmNormal();
        TapTempoEngine.Result suspect=e.tap(2200);
        assertTrue(suspect.tempoChangePending);assertFalse(suspect.tempoReset);
        assertEquals(120,e.getBpm(),.001);assertTrue(suspect.isStable());
        assertTrue(e.tap(2250).tempoChangePending); // ignored accidental tap
        TapTempoEngine.Result repaired=e.tap(2700);
        assertFalse(repaired.tempoChangePending);assertEquals(120,repaired.bpm,.001);
    }
    @Test public void confirmedTempoChangeClearsPendingFlag() {
        TapTempoEngine e=warmNormal();assertTrue(e.tap(1850).tempoChangePending);
        TapTempoEngine.Result changed=e.tap(2210);
        assertTrue(changed.tempoReset);assertFalse(changed.tempoChangePending);
        assertEquals(60000.0/355,changed.bpm,.001);
    }
    @Test public void swingPendingFlagWaitsForCompleteBeatsAndResetClearsIt() {
        TapTempoEngine e=new TapTempoEngine();e.setMode(TapTempoEngine.Mode.SWING);
        long t=0;e.tap(t);
        for(int ms:new int[]{375,125,375,125,525,175}) {t+=ms;e.tap(t);}
        assertTrue(e.tap(t).tempoChangePending);
        t+=375;assertTrue(e.tap(t).tempoChangePending);
        t+=125;assertFalse(e.tap(t).tempoChangePending);assertEquals(120,e.getBpm(),.001);
        e.reset();assertFalse(e.tap(10000).tempoChangePending);
    }
}

