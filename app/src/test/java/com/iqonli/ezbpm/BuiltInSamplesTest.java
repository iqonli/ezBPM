package com.iqonli.ezbpm;

import org.junit.Test;
import static org.junit.Assert.*;

public class BuiltInSamplesTest {
    @Test public void allEightDefaultSlotsContainNonSilentPcm() {
        PcmSample[] bank = BuiltInSamples.createBank();
        assertEquals(8, bank.length);
        for (int slot = 0; slot < bank.length; slot++) {
            PcmSample sample = bank[slot];
            assertNotNull(sample);
            assertEquals(BuiltInSamples.NAMES[slot], sample.name);
            assertTrue(sample.frameCount() > 0);
            float peak = 0;
            for (float value : sample.mono) {
                assertTrue(Float.isFinite(value));
                peak = Math.max(peak, Math.abs(value));
            }
            assertTrue("silent sample in slot " + slot, peak > 0.1f);
        }
    }

    @Test public void defaultDemoSequenceRendersAsACompleteLoop() {
        PcmSample[] bank = BuiltInSamples.createBank();
        DrumLoopRenderer.RenderedLoop loop = DrumLoopRenderer.render(
                java.util.Arrays.asList(
                        new DrumLoopRenderer.Card(true, 0, false, "BPM", "110.12", "1", "1"),
                        new DrumLoopRenderer.Card(false, 0, false, "BPM", "110.12", "1", "3"),
                        new DrumLoopRenderer.Card(true, 2, false, "BPM", "110.12", "1", "1"),
                        new DrumLoopRenderer.Card(false, 0, false, "BPM", "110.12", "2", "3")
                ), bank);
        assertEquals(60000.0 / 110.12, loop.durationMs, 500.0 / PcmSample.SAMPLE_RATE);
        assertEquals(PcmSample.SAMPLE_RATE, loop.sampleRate);
        assertTrue(loop.frameCount >= DrumLoopRenderer.MIN_LOOP_FRAMES);
    }
}
