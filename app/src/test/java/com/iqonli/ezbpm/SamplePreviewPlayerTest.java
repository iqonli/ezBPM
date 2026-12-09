package com.iqonli.ezbpm;

import org.junit.Test;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import static org.junit.Assert.*;

public class SamplePreviewPlayerTest {
    private static class FakeTrack implements SamplePreviewPlayer.Track {
        final AtomicInteger written = new AtomicInteger();
        volatile boolean started;
        volatile boolean stopped;
        volatile boolean released;
        final int maxWrite;
        final int forcedError;
        volatile short[] firstBlock;
        FakeTrack(int maxWrite) { this(maxWrite, 0); }
        FakeTrack(int maxWrite, int forcedError) { this.maxWrite = maxWrite; this.forcedError = forcedError; }
        @Override public boolean isInitialized() { return true; }
        @Override public int write(short[] data, int offset, int size) {
            if (stopped) return -6;
            if (forcedError < 0) return forcedError;
            if (firstBlock == null) firstBlock = java.util.Arrays.copyOfRange(data, offset,
                    offset + Math.min(size, 8));
            int count = Math.min(size, maxWrite);
            written.addAndGet(count);
            return count;
        }
        @Override public void play() { started = true; }
        @Override public void stop() { stopped = true; }
        @Override public long playbackHeadFrames() { return started ? written.get() / 2L : 0L; }
        @Override public void release() { released = true; }
    }

    private static final class FakeFactory implements SamplePreviewPlayer.TrackFactory {
        final List<FakeTrack> tracks = new CopyOnWriteArrayList<>();
        volatile int maxWrite = Integer.MAX_VALUE;
        volatile int forcedError;
        @Override public SamplePreviewPlayer.Track create(int bufferBytes) {
            assertTrue(bufferBytes >= PcmSample.SAMPLE_RATE * 4 / 10);
            FakeTrack track = new FakeTrack(maxWrite, forcedError);
            tracks.add(track);
            return track;
        }
    }

    private static final class FakeRuntime implements SamplePreviewPlayer.PlaybackRuntime {
        @Override public void setAudioThreadPriority() {}
        @Override public long elapsedRealtime() { return System.nanoTime() / 1_000_000L; }
        @Override public void sleep(long milliseconds) throws InterruptedException { Thread.sleep(milliseconds); }
    }

    private static PcmSample sample(int frames) {
        float[] pcm = new float[frames];
        for (int i = 0; i < frames; i++) pcm[i] = (float) Math.sin(i * 0.1);
        return new PcmSample(pcm, "test");
    }

    private static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(2L);
        assertTrue("condition timed out", condition.getAsBoolean());
    }

    @Test public void shortSamplesUseStreamingAudioTrackAndWriteEveryFrame() throws Exception {
        FakeFactory factory = new FakeFactory();
        factory.maxWrite = 17;
        SamplePreviewPlayer player = new SamplePreviewPlayer(factory, new FakeRuntime());
        try {
            player.play(sample(48));
            await(() -> factory.tracks.size() == 1 && factory.tracks.get(0).released);
            FakeTrack track = factory.tracks.get(0);
            assertTrue(track.started);
            assertEquals(96, track.written.get());
            assertTrue(track.released);
        } finally {
            player.release();
        }
    }

    @Test public void stereoPreviewWritesLeftAndRightIndependently() throws Exception {
        FakeFactory factory = new FakeFactory();
        SamplePreviewPlayer player = new SamplePreviewPlayer(factory, new FakeRuntime());
        try {
            player.play(new PcmSample(new float[]{.25f, .25f}, new float[]{-.5f, -.5f}, "stereo"));
            await(() -> factory.tracks.size() == 1 && factory.tracks.get(0).released);
            short[] pcm = factory.tracks.get(0).firstBlock;
            assertNotNull(pcm);
            assertEquals(8192, pcm[0], 1);
            assertEquals(-16384, pcm[1], 1);
        } finally {
            player.release();
        }
    }

    @Test public void newAuditionStopsThePreviousOne() throws Exception {
        FakeFactory factory = new FakeFactory();
        SamplePreviewPlayer player = new SamplePreviewPlayer(factory, new FakeRuntime());
        try {
            player.play(sample(PcmSample.SAMPLE_RATE * 2));
            await(() -> factory.tracks.size() == 1 && factory.tracks.get(0).started);
            player.play(sample(64));
            await(() -> factory.tracks.size() == 2 && factory.tracks.get(1).released);
            assertTrue(factory.tracks.get(0).stopped);
            assertTrue(factory.tracks.get(0).released);
            assertEquals(128, factory.tracks.get(1).written.get());
        } finally {
            player.release();
        }
    }

    @Test public void stopCancelsCurrentAuditionAndReleaseRejectsNewOnes() throws Exception {
        FakeFactory factory = new FakeFactory();
        SamplePreviewPlayer player = new SamplePreviewPlayer(factory, new FakeRuntime());
        player.play(sample(PcmSample.SAMPLE_RATE * 2));
        await(() -> factory.tracks.size() == 1 && factory.tracks.get(0).started);
        player.stop();
        await(() -> factory.tracks.get(0).released);
        assertTrue(factory.tracks.get(0).stopped);
        player.release();
        player.play(sample(48));
        Thread.sleep(20L);
        assertEquals(1, factory.tracks.size());
    }

    @Test public void audioTrackWriteErrorsAreReported() throws Exception {
        FakeFactory factory = new FakeFactory();
        factory.forcedError = -6;
        java.util.concurrent.atomic.AtomicReference<String> error = new java.util.concurrent.atomic.AtomicReference<>();
        SamplePreviewPlayer player = new SamplePreviewPlayer(factory, new FakeRuntime(), error::set);
        try {
            player.play(sample(48));
            await(() -> error.get() != null);
            assertTrue(error.get().contains("-6"));
        } finally {
            player.release();
        }
    }
}
