package com.iqonli.ezbpm;

import org.junit.Test;
import static org.junit.Assert.*;

public class TapTempoEngineTest {
    @Test public void normalMeasuresStableQuarterNoteTempo() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.tap(0);
        engine.tap(500);
        assertFalse(engine.tap(1000).isStable());
        TapTempoEngine.Result result = engine.tap(1500);
        assertTrue(result.isStable());
        assertEquals(120.0, result.bpm, 0.001);
    }

    @Test public void normalUsesMedianAndToleratesSmallJitter() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.tap(0);
        engine.tap(480);
        engine.tap(990);
        engine.tap(1485);
        TapTempoEngine.Result result = engine.tap(1990);
        assertTrue(result.isStable());
        assertEquals(120.0, result.bpm, 2.0);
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
        assertFalse(engine.tap(2200).isStable());
        TapTempoEngine.Result stable = engine.tap(2550);
        assertTrue(stable.isStable());
        assertEquals(60000.0 / 350.0, stable.bpm, 0.001);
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

    @Test public void idleAndModeSwitchResetSampling() {
        TapTempoEngine engine = new TapTempoEngine();
        engine.tap(0);
        engine.tap(500);
        engine.tap(1000);
        assertTrue(engine.tap(4501).acceptedTaps == 1);
        assertFalse(Double.isFinite(engine.getBpm()));

        engine.tap(5001);
        engine.setMode(TapTempoEngine.Mode.SWING);
        assertFalse(Double.isFinite(engine.getBpm()));
        assertEquals(0, engine.tap(5501).intervalCount);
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

        engine.tap(1625); // pair 250 + 250 = 500; still same
        TapTempoEngine.Result reset = engine.tap(1875); // next pair 250 + 250
        assertTrue(reset.isStable());
        assertEquals(120.0, reset.bpm, 0.001);
    }
}
