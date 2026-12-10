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
        assertTrue(reset.tempoReset);
        assertFalse(reset.isStable());
        TapTempoEngine.Result stable = engine.tap(2200);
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

    @Test public void idleExpiryClearsTheDisplayedTempoWithoutAnotherTap() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.tap(0);
        engine.tap(500);
        engine.tap(1000);
        assertTrue(engine.tap(1500).isStable());
        assertFalse(engine.expireIfIdle(4500)); // exactly 3000 ms is not expired
        assertTrue(engine.expireIfIdle(4501));
        assertFalse(Double.isFinite(engine.getBpm()));
        assertEquals(Long.MIN_VALUE, engine.getLastTapTimestampMs());
    }

    @Test public void slowTempoHasNoThreeSecondIntervalLimit() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.tap(0); engine.tap(4000);
        assertEquals(15, engine.tap(8000).bpm, .001);
        assertEquals(15, engine.getBpm(), .001);
        assertEquals(15, engine.tap(12000).bpm, .001);
    }

    @Test public void modeSwitchRetainsScaledReadoutUntilNextTap() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.tap(0); engine.tap(500); engine.tap(1000); engine.scaleBpm(.5);
        engine.setMode(TapTempoEngine.Mode.SWING);
        assertEquals(60, engine.getBpm(), .001);
        engine.setMode(TapTempoEngine.Mode.NORMAL);
        assertEquals(60, engine.getBpm(), .001);
        assertEquals(120, engine.scaleBpm(2), .001);
        assertEquals(0, engine.tap(500000).intervalCount);
        assertFalse(Double.isFinite(engine.getBpm()));
    }

    @Test public void restoredReadoutCanBeScaledAndExplicitResetStillClearsIt() {
        TapTempoEngine engine = new TapTempoEngine(); engine.restoreReadout(123.45);
        assertEquals(246.9, engine.scaleBpm(2), .001);
        engine.setMode(TapTempoEngine.Mode.SWING);
        assertEquals(246.9, engine.getBpm(), .001);
        engine.reset(); assertFalse(Double.isFinite(engine.getBpm()));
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
        assertTrue(reset.tempoReset);
        assertFalse(reset.isStable());
        engine.tap(2725);
        TapTempoEngine.Result stable = engine.tap(2900);
        assertTrue(stable.isStable());
        assertEquals(60000.0 / 700.0, stable.bpm, 0.001);
    }

    @Test public void fastSwingShortIntervalsAreNotMistakenForDoubleTaps() {
        TapTempoEngine e=new TapTempoEngine();e.setMode(TapTempoEngine.Mode.SWING);
        e.tap(0);e.tap(259);e.tap(345);e.tap(604);
        assertEquals(60000.0/345,e.tap(690).bpm,.001);
    }
    @Test public void scalingSurvivesSubsequentTapsAndResetClearsIt() {
        TapTempoEngine e=new TapTempoEngine();e.tap(0);e.tap(500);e.tap(1000);
        assertEquals(60,e.scaleBpm(.5),.001);assertEquals(60,e.tap(1500).bpm,.001);
        assertEquals(120,e.scaleBpm(2),.001);
        e.reset();e.tap(2000);e.tap(2500);assertEquals(120,e.tap(3000).bpm,.001);
    }
    @Test public void duplicateTimestampDoesNotEraseStableEstimate() {
        TapTempoEngine e=new TapTempoEngine();e.tap(0);e.tap(500);e.tap(1000);
        assertEquals(120,e.tap(1000).bpm,.001);
    }
}

