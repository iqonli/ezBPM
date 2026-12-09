package com.iqonli.ezbpm;

import org.junit.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;

public class SamplePreviewPlayerTest {
    private static final class FakeTrack implements SamplePreviewPlayer.Track {
        final boolean staticMode;
        final int maxWrite;
        final AtomicInteger written = new AtomicInteger();
        final AtomicBoolean started = new AtomicBoolean();
        final AtomicBoolean stopped = new AtomicBoolean();
        final CountDownLatch finished = new CountDownLatch(1);

        FakeTrack(boolean staticMode, int maxWrite) {
            this.staticMode = staticMode;
            this.maxWrite = maxWrite;
        }

        @Override public boolean isInitialized() { return true; }
        @Override public int write(short[] data, int offset, int size) {
            if (stopped.get()) return -1;
            int count = Math.min(size, maxWrite);
            written.addAndGet(count);
            return count;
        }
        @Override public void play() { started.set(true); }
        @Override public void stop() { stopped.set(true); finished.countDown(); }
        @Override public long playbackHeadFrames() {
            return finished.getCount() == 0 ? written.get() / 2L : 0L;
        }
        @Override public void release() { finished.countDown(); }
        void finish() { finished.countDown(); }
    }

    private static final class FakeFactory implements SamplePreviewPlayer.TrackFactory {
        final List<FakeTrack> tracks = new CopyOnWriteArrayList<>();
        volatile int maxWrite = Integer.MAX_VALUE;
        @Override public SamplePreviewPlayer.Track create(boolean staticMode, int bufferBytes) {
            FakeTrack track = new FakeTrack(staticMode, maxWrite);
            tracks.add(track);
            return track;
        }
    }

    private static final class FakeRuntime implements SamplePreviewPlayer.PlaybackRuntime {
        @Override public void setAudioThreadPriority() { }
        @Override public long elapsedRealtime() { return System.nanoTime() / 1_000_000L; }
        @Override public void sleep(long milliseconds) throws InterruptedException {
            Thread.sleep(milliseconds);
        }
    }

    private static PcmSample sample(int frames) {
        return new PcmSample(new float[frames], "test");
    }

    private static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(2L);
        assertTrue("condition timed out", condition.getAsBoolean());
    }

    @Test public void rapidShortAuditionsRunOnIndependentOverlappingTracks() throws Exception {
        FakeFactory factory = new FakeFactory();
        SamplePreviewPlayer player = new SamplePreviewPlayer(factory, new FakeRuntime());
        try {
            player.play(sample(48));
            player.play(sample(48));
            await(() -> factory.tracks.size() == 2
                    && factory.tracks.get(0).started.get()
                    && factory.tracks.get(1).started.get());
            assertNotSame(factory.tracks.get(0), factory.tracks.get(1));
            assertTrue(factory.tracks.get(0).staticMode);
            assertTrue(factory.tracks.get(1).staticMode);
            assertFalse(factory.tracks.get(0).stopped.get());
            assertFalse(factory.tracks.get(1).stopped.get());
            factory.tracks.forEach(FakeTrack::finish);
            await(() -> !player.isPlaying());
        } finally {
            player.release();
        }
    }

    @Test public void oneMillisecondAndFiftyMillisecondSamplesUseStaticMode() throws Exception {
        FakeFactory factory = new FakeFactory();
        SamplePreviewPlayer player = new SamplePreviewPlayer(factory, new FakeRuntime());
        try {
            player.play(sample(48));
            await(() -> factory.tracks.size() == 1 && factory.tracks.get(0).started.get());
            assertTrue(factory.tracks.get(0).staticMode);
            factory.tracks.get(0).finish();
            await(() -> !player.isPlaying());

            player.play(sample(2400));
            await(() -> factory.tracks.size() == 2 && factory.tracks.get(1).started.get());
            assertTrue(factory.tracks.get(1).staticMode);
            factory.tracks.get(1).finish();
            await(() -> !player.isPlaying());
        } finally {
            player.release();
        }
    }

    @Test public void samplesLongerThanOneSecondUseStreamingMode() throws Exception {
        FakeFactory factory = new FakeFactory();
        SamplePreviewPlayer player = new SamplePreviewPlayer(factory, new FakeRuntime());
        try {
            player.play(sample(PcmSample.SAMPLE_RATE + 1));
            await(() -> factory.tracks.size() == 1 && factory.tracks.get(0).started.get());
            assertFalse(factory.tracks.get(0).staticMode);
            factory.tracks.get(0).finish();
            await(() -> !player.isPlaying());
        } finally {
            player.release();
        }
    }

    @Test public void staticPartialWritesAreCompletedWithoutDroppingFrames() throws Exception {
        FakeFactory factory = new FakeFactory();
        factory.maxWrite = 17;
        SamplePreviewPlayer player = new SamplePreviewPlayer(factory, new FakeRuntime());
        try {
            player.play(sample(50));
            await(() -> factory.tracks.size() == 1 && factory.tracks.get(0).started.get());
            assertEquals(100, factory.tracks.get(0).written.get());
            factory.tracks.get(0).finish();
            await(() -> !player.isPlaying());
        } finally {
            player.release();
        }
    }

    @Test public void stopCancelsEveryConcurrentAudition() throws Exception {
        FakeFactory factory = new FakeFactory();
        SamplePreviewPlayer player = new SamplePreviewPlayer(factory, new FakeRuntime());
        try {
            player.play(sample(4800));
            player.play(sample(4800));
            await(() -> factory.tracks.size() == 2
                    && factory.tracks.get(0).started.get()
                    && factory.tracks.get(1).started.get());
            player.stop();
            await(() -> !player.isPlaying());
            assertTrue(factory.tracks.get(0).stopped.get());
            assertTrue(factory.tracks.get(1).stopped.get());
        } finally {
            player.release();
        }
    }

    @Test public void releaseRejectsNewAuditions() throws Exception {
        FakeFactory factory = new FakeFactory();
        SamplePreviewPlayer player = new SamplePreviewPlayer(factory, new FakeRuntime());
        player.release();
        player.play(sample(48));
        Thread.sleep(20L);
        assertTrue(factory.tracks.isEmpty());
    }
}
