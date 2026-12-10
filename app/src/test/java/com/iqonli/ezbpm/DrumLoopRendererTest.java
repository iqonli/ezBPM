package com.iqonli.ezbpm;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class DrumLoopRendererTest {
    private PcmSample[] bank(float[] sample) {
        PcmSample[] bank = new PcmSample[8];
        for (int i = 0; i < 8; i++) bank[i] = new PcmSample(sample, "test");
        return bank;
    }

    private DrumLoopRenderer.Card play(int sample, boolean block) {
        return new DrumLoopRenderer.Card(true, sample, block, "BPM", "120", "1", "1");
    }

    private DrumLoopRenderer.Card waitMs(String value, String n, String d) {
        return new DrumLoopRenderer.Card(false, 0, false, "ms", value, n, d);
    }

    @Test public void stereoKickChannelsSurviveLoopMixing() {
        PcmSample[] samples = bank(new float[]{0f, 0f, 0f, 0f});
        samples[0] = new PcmSample(
                new float[]{.2f, .3f, .4f, .5f},
                new float[]{-.4f, -.3f, -.2f, -.1f}, "Stereo kick");
        DrumLoopRenderer.RenderedLoop loop = DrumLoopRenderer.render(
                Arrays.asList(play(0, true), waitMs("20", "1", "1")), samples);
        assertEquals(.17f, loop.left[0], .0001f);
        assertEquals(-.34f, loop.right[0], .0001f);
        assertNotEquals(loop.left[0], loop.right[0], .0001f);
    }

    @Test public void waitDurationUsesBpmAndFraction() {
        DrumLoopRenderer.Card bpm = new DrumLoopRenderer.Card(false,0,false,"BPM","110.12","1","3");
        DrumLoopRenderer.Card ms = waitMs("250","0.66","1");
        assertEquals(181.62, DrumLoopRenderer.waitDurationMs(bpm), 0.01);
        assertEquals(165.0, DrumLoopRenderer.waitDurationMs(ms), 0.0001);
    }

    @Test public void awaitDoesNotAdvanceAndBlockAdvancesBySampleFrames() {
        PcmSample[] samples = bank(new float[]{0.5f,0.5f,0.5f,0.5f});
        DrumLoopRenderer.RenderedLoop awaitLoop = DrumLoopRenderer.render(
                Arrays.asList(play(0,false), waitMs("20","1","1")), samples);
        DrumLoopRenderer.RenderedLoop blockLoop = DrumLoopRenderer.render(
                Arrays.asList(play(0,true), waitMs("20","1","1")), samples);
        assertEquals(960, awaitLoop.frameCount);
        assertEquals(964, blockLoop.frameCount);
    }

    @Test public void asyncTailWrapsIntoBeginningOfLoop() {
        float[] sample = new float[16];
        Arrays.fill(sample, 0.1f);
        DrumLoopRenderer.RenderedLoop loop = DrumLoopRenderer.render(
                Arrays.asList(waitMs("19.8958333333","1","1"), play(0,false),
                        waitMs("0.1041666667","1","1")), bank(sample));
        assertEquals(960, loop.frameCount);
        assertEquals(0.085f, loop.mono[0], 0.0001f);
        assertEquals(0.085f, loop.mono[10], 0.0001f);
        assertEquals(0.0f, loop.mono[11], 0.0001f);
        assertEquals(0.085f, loop.mono[955], 0.0001f);
        assertEquals(0.085f, loop.mono[959], 0.0001f);
    }

    @Test public void eventsAtSameTimeAreMixedAndPeakLimited() {
        PcmSample[] samples = bank(new float[]{0.9f,0.9f,0.9f,0.9f});
        DrumLoopRenderer.RenderedLoop loop = DrumLoopRenderer.render(
                Arrays.asList(play(0,false),play(1,false),waitMs("20","1","1")), samples);
        for (float value : loop.mono) assertTrue(value <= 0.98001f && value >= -0.98001f);
        assertTrue(loop.mono[0] > 0.9f);
    }

    @Test public void longAsyncSampleIsFoldedAcrossMultipleCycles() {
        float[] sample = new float[2000];
        Arrays.fill(sample, 0.1f);
        DrumLoopRenderer.RenderedLoop loop = DrumLoopRenderer.render(
                Arrays.asList(waitMs("20","1","1"),play(0,false)), bank(sample));
        assertEquals(960, loop.frameCount);
        assertEquals(0.255f, loop.mono[0], 0.0001f); // source frames 0, 960 and 1920
        assertEquals(0.255f, loop.mono[3], 0.0001f);
        assertEquals(0.17f, loop.mono[80], 0.0001f);
    }

    @Test public void emptyPlanIsAValidSilentLoop() {
        DrumLoopRenderer.RenderedLoop loop = DrumLoopRenderer.render(Collections.emptyList(), bank(new float[]{0.1f}));
        assertEquals(DrumLoopRenderer.MIN_LOOP_FRAMES, loop.frameCount);
        for (float value : loop.mono) assertEquals(0f, value, 0f);
    }

    @Test public void actualPerSlotPcmAmplitudeAndCardProgressAreExposed() {
        float[] pcm = new float[480];
        Arrays.fill(pcm, 0.2f);
        DrumLoopRenderer.RenderedLoop loop = DrumLoopRenderer.render(Arrays.asList(
                new DrumLoopRenderer.Card(101L, true, 0, false, "BPM", "120", "1", "1"),
                new DrumLoopRenderer.Card(102L, false, 0, false, "ms", "20", "1", "1")
        ), bank(pcm));
        assertEquals(0f, loop.cardProgress(101L, 0), 0f);
        assertEquals(0.25f, loop.cardProgress(101L, 240), 0.001f);
        assertEquals(0.5f, loop.cardProgress(101L, 480), 0.001f);
        assertEquals(0.75f, loop.cardProgress(101L, 720), 0.001f);
        assertEquals(0f, loop.cardProgress(102L, 0), 0f);
        assertEquals(0.25f, loop.cardProgress(102L, 240), 0.001f);
        assertEquals(0.5f, loop.cardProgress(102L, 480), 0.001f);
        assertEquals(0.75f, loop.cardProgress(102L, 720), 0.001f);
        float[] levels = new float[8];
        loop.sampleRmsAt(0, levels);
        assertEquals(0.17f, levels[0], 0.001f);
        for (int i = 1; i < 8; i++) assertEquals(0f, levels[i], 0f);
    }

    @Test public void awaitCardsShareFollowingBlockProgressGroup() {
        float[] sample = new float[480];
        Arrays.fill(sample, 0.2f);
        PcmSample[] samples = bank(sample);
        DrumLoopRenderer.RenderedLoop loop = DrumLoopRenderer.render(Arrays.asList(
                new DrumLoopRenderer.Card(201L,true,0,false,"BPM","120","1","1"),
                new DrumLoopRenderer.Card(202L,true,1,false,"BPM","120","1","1"),
                new DrumLoopRenderer.Card(203L,true,2,true,"BPM","120","1","1"),
                new DrumLoopRenderer.Card(204L,false,0,false,"ms","20","1","1")
        ), samples);
        for (long id : new long[]{201L,202L,203L}) {
            assertEquals(0f, loop.cardProgress(id,0), 0f);
            assertEquals(0.5f, loop.cardProgress(id,240), 0.001f);
            assertEquals(1f, loop.cardProgress(id,480), 0.001f);
        }
        assertEquals(0f, loop.cardProgress(204L,480), 0f);
    }

    @Test public void trailingAwaitsJoinFirstGroupAcrossLoopSeam() {
        PcmSample[] samples = bank(new float[]{0.2f,0.2f,0.2f,0.2f});
        DrumLoopRenderer.RenderedLoop loop = DrumLoopRenderer.render(Arrays.asList(
                new DrumLoopRenderer.Card(301L,false,0,false,"ms","20","1","1"),
                new DrumLoopRenderer.Card(302L,true,0,false,"BPM","120","1","1")
        ), samples);
        assertEquals(0.25f, loop.cardProgress(301L,240), 0.001f);
        assertEquals(0.25f, loop.cardProgress(302L,240), 0.001f);
        assertEquals(0.5f, loop.cardProgress(301L,480), 0.001f);
        assertEquals(0.5f, loop.cardProgress(302L,480), 0.001f);
        assertEquals(0.75f, loop.cardProgress(302L,720), 0.001f);
    }

    @Test public void zeroWaitDoesNotConsumeAwaitsOrBecomeTheFirstProgressGroup() {
        PcmSample[] samples = bank(new float[480]);
        DrumLoopRenderer.RenderedLoop loop = DrumLoopRenderer.render(Arrays.asList(
                new DrumLoopRenderer.Card(401L,false,0,false,"ms","500","0","1"),
                new DrumLoopRenderer.Card(402L,true,0,false,"BPM","120","1","1"),
                new DrumLoopRenderer.Card(403L,false,0,false,"ms","20","1","1"),
                new DrumLoopRenderer.Card(404L,true,1,false,"BPM","120","1","1")
        ), samples);
        assertEquals(960, loop.frameCount);
        assertEquals(1f, loop.cardProgress(401L,0), 0f);
        for (long id : new long[]{402L,403L,404L}) {
            assertEquals(0f, loop.cardProgress(id,0), 0f);
            assertEquals(0.5f, loop.cardProgress(id,480), 0.001f);
            assertEquals(0.75f, loop.cardProgress(id,720), 0.001f);
        }
    }

    @Test public void invalidPlansAreRejected() {
        PcmSample[] samples = bank(new float[]{0.1f,0.1f});
        try {
            DrumLoopRenderer.render(Collections.singletonList(waitMs("100","1","0")), samples);
            fail("zero denominator must fail");
        } catch (IllegalArgumentException expected) { }
        try {
            DrumLoopRenderer.render(Collections.singletonList(waitMs("0","1","1")), samples);
            fail("zero duration must fail");
        } catch (IllegalArgumentException expected) { }
        try {
            DrumLoopRenderer.render(Collections.singletonList(waitMs("1","1","1")), samples);
            fail("sub-20ms loop must fail");
        } catch (IllegalArgumentException expected) { }
        try {
            DrumLoopRenderer.render(Collections.singletonList(waitMs("121000","1","1")), samples);
            fail("overlong loop must fail");
        } catch (IllegalArgumentException expected) { }
    }

    @Test public void zeroNumeratorIsAllowedOnlyWhenOtherCardsGiveLoopLength() {
        PcmSample[] samples = bank(new float[]{0.1f,0.1f});
        DrumLoopRenderer.RenderedLoop loop = DrumLoopRenderer.render(
                Arrays.asList(waitMs("500","0","1"),waitMs("20","1","1")), samples);
        assertEquals(960, loop.frameCount);
    }

    @Test public void subFrameWaitsAccumulateWithoutLosingTempo() {
        java.util.ArrayList<DrumLoopRenderer.Card> cards=new java.util.ArrayList<>();
        for(int i=0;i<3000;i++)cards.add(waitMs("0.333333333333","1","1"));
        assertEquals(48000,DrumLoopRenderer.render(cards,bank(new float[]{.1f})).frameCount);
    }
    @Test public void cancellationStopsObsoleteRendering() {
        try{DrumLoopRenderer.render(Collections.singletonList(waitMs("20","1","1")),bank(new float[]{.1f}),()->true);fail();}
        catch(java.util.concurrent.CancellationException expected){}
    }
    @Test public void invalidSampleValuesAreRejectedAtConstruction() {
        try{new PcmSample(new float[]{Float.NaN},"bad");fail();}catch(IllegalArgumentException expected){}
    }
    @Test public void multipleSamplesStartTogetherAndBlockUsesLongestDuration() {
        PcmSample[] samples = new PcmSample[10];
        for (int i = 0; i < samples.length; i++) {
            float[] pcm = new float[i == 8 ? 960 : 240];
            Arrays.fill(pcm, .1f);
            samples[i] = new PcmSample(pcm, "sample-" + i);
        }
        DrumLoopRenderer.RenderedLoop loop = DrumLoopRenderer.render(Arrays.asList(
                new DrumLoopRenderer.Card(901L, true, Arrays.asList(0, 8), true, true,
                        "BPM", "120", "1", "1"),
                waitMs("20", "1", "1")
        ), samples);
        assertEquals(1920, loop.frameCount);
        assertEquals(1, loop.vibrationFrames().size());
        assertEquals(Integer.valueOf(0), loop.vibrationFrames().get(0));
        float[] levels = new float[10];
        loop.sampleRmsAt(0, levels);
        assertTrue(levels[0] > 0f);
        assertTrue(levels[8] > 0f);
        assertEquals(0f, levels[9], 0f);
    }

    @Test public void multiSampleAwaitDoesNotBlockAndVibrationIsExposed() {
        PcmSample[] samples = new PcmSample[9];
        for (int i = 0; i < samples.length; i++) samples[i] = new PcmSample(new float[960], "sample-" + i);
        DrumLoopRenderer.RenderedLoop loop = DrumLoopRenderer.render(Arrays.asList(
                new DrumLoopRenderer.Card(902L, true, Arrays.asList(1, 8), false, true,
                        "BPM", "120", "1", "1"),
                waitMs("20", "1", "1")
        ), samples);
        assertEquals(960, loop.frameCount);
        assertEquals(1, loop.vibrationFrames().size());
        assertEquals(Integer.valueOf(0), loop.vibrationFrames().get(0));
    }

    @Test public void simultaneousVibrationOnlyPlaysProduceOnePulse() {
        DrumLoopRenderer.Card first = new DrumLoopRenderer.Card(1, true, Collections.emptyList(), false, true, null, null, null, null);
        DrumLoopRenderer.Card second = new DrumLoopRenderer.Card(2, true, Collections.emptyList(), true, true, null, null, null, null);
        DrumLoopRenderer.RenderedLoop loop = DrumLoopRenderer.render(Arrays.asList(first, second, waitMs("100", "1", "1")), bank(new float[]{.5f}));
        assertEquals(Collections.singletonList(0), loop.vibrationFrames());
        for (float value : loop.left) assertEquals(0f, value, 0f);
        assertEquals(4800, loop.frameCount);
    }
    @Test public void perSampleGainChangesBothChannelsWithoutChangingTimingOrVibration() {
        float[] left = new float[960], right = new float[960];
        Arrays.fill(left, .2f); Arrays.fill(right, .4f);
        PcmSample[] bank = {new PcmSample(left, right, "stereo")};
        DrumLoopRenderer.Card card = new DrumLoopRenderer.Card(1, true, Collections.singletonList(0), true, true, null, null, null, null);
        DrumLoopRenderer.RenderedLoop silent = DrumLoopRenderer.render(Collections.singletonList(card), bank, new float[]{0f}, () -> false);
        DrumLoopRenderer.RenderedLoop half = DrumLoopRenderer.render(Collections.singletonList(card), bank, new float[]{.5f}, () -> false);
        assertEquals(960, half.frameCount); assertEquals(960, silent.frameCount);
        assertEquals(.085f, half.left[0], .00001f); assertEquals(.17f, half.right[0], .00001f);
        assertEquals(0f, silent.left[0], 0f); assertEquals(Collections.singletonList(0), silent.vibrationFrames());
    }
    @Test public void liveGainMatchesRerenderEvenForTailFoldedSeveralTimes() {
        float[] source = new float[3000]; Arrays.fill(source, .1f);
        PcmSample[] bank = {new PcmSample(source, "tail")};
        java.util.List<DrumLoopRenderer.Card> plan = Arrays.asList(
                new DrumLoopRenderer.Card(1, true, Collections.singletonList(0), false, false, null, null, null, null),
                waitMs("20", "1", "1"));
        DrumLoopRenderer.RenderedLoop muted = DrumLoopRenderer.render(plan, bank, new float[]{0f}, () -> false);
        DrumLoopRenderer.RenderedLoop reference = DrumLoopRenderer.render(plan, bank, new float[]{.5f}, () -> false);
        float[] output = new float[1920];
        muted.readStereo(0, 960, output, new float[]{.5f}, new float[]{.5f});
        for (int j = 0; j < 960; j++) {
            assertEquals(reference.left[j], output[j * 2], .000001f);
            assertEquals(reference.right[j], output[j * 2 + 1], .000001f);
        }
        assertEquals(960, muted.frameCount);
    }
}

