package com.iqonli.ezbpm;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Process;
import android.os.SystemClock;

import java.util.ArrayDeque;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class SamplePreviewPlayer {
    interface Track {
        boolean isInitialized();
        default void setVolume(float gain) {}
        int write(short[] data, int offset, int size);
        void play();
        void stop();
        long playbackHeadFrames();
        int capacityFrames();
        void release();
    }

    interface TrackFactory { Track create(int bufferBytes); }

    interface PlaybackRuntime {
        void setAudioThreadPriority();
        long elapsedRealtime();
        void sleep(long milliseconds) throws InterruptedException;
    }

    public interface ErrorListener { void onError(String message); }

    private static final int PREWARM_TRACKS = 2;
    private static final int MAX_BUFFER_BYTES = PcmSample.MAX_FRAMES * 4;

    private static final class Session {
        volatile boolean cancelled;
        PcmSample sample;
        volatile float gain;
        volatile Track track;
        volatile Thread worker;
    }

    private final Object lock = new Object();
    private final TrackFactory trackFactory;
    private final PlaybackRuntime runtime;
    private final ErrorListener errorListener;
    private final Set<Session> sessions = ConcurrentHashMap.newKeySet();
    private final ArrayDeque<Track> idleTracks = new ArrayDeque<>();
    private final java.util.Map<PcmSample, short[]> preparedPcm = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private boolean released, warming;
    private final boolean prewarmingEnabled;

    public SamplePreviewPlayer() { this(new AndroidTrackFactory(), new AndroidPlaybackRuntime(), null, true); }
    public SamplePreviewPlayer(ErrorListener errorListener) {
        this(new AndroidTrackFactory(), new AndroidPlaybackRuntime(), errorListener, true);
    }
    SamplePreviewPlayer(TrackFactory trackFactory, PlaybackRuntime runtime) {
        this(trackFactory, runtime, null, false);
    }
    SamplePreviewPlayer(TrackFactory trackFactory, PlaybackRuntime runtime, ErrorListener errorListener) {
        this(trackFactory, runtime, errorListener, false);
    }
    private SamplePreviewPlayer(TrackFactory trackFactory, PlaybackRuntime runtime,
                                ErrorListener errorListener, boolean prewarm) {
        if (trackFactory == null || runtime == null) throw new IllegalArgumentException("Preview dependencies cannot be null");
        this.trackFactory = trackFactory;
        this.runtime = runtime;
        this.errorListener = errorListener;
        this.prewarmingEnabled = prewarm;
        if (prewarm) prewarmTracks();
    }

    /** Each click gets an independent static track. Two tracks are pre-created so rapid auditions overlap immediately. */
    public void play(PcmSample sample) { play(sample, 1f); }

    public void setGain(PcmSample sample, float gain) {
        for (Session session : sessions) if (session.sample == sample) {
            session.gain = gain;
            Track track = session.track;
            if (track != null) try { track.setVolume(gain); } catch (IllegalStateException stopped) { }
        }
    }

    public void play(PcmSample sample, float gain) {
        if (!Float.isFinite(gain) || gain < 0 || gain > 1) throw new IllegalArgumentException("Invalid preview volume");
        if (sample == null || sample.frameCount() == 0) {
            reportError("Sample is not loaded");
            return;
        }
        Session session = new Session(); session.sample = sample; session.gain = gain;
        synchronized (lock) {
            if (released) return;
            session.track = idleTracks.pollFirst();
            if (session.track != null && session.track.capacityFrames() < sample.frameCount()) {
                safeRelease(session.track);
                session.track = null;
            }
            sessions.add(session);
            Thread worker = new Thread(() -> run(session, sample), "ezBPM-Preview");
            session.worker = worker;
            worker.start();
        }
        if (prewarmingEnabled) prewarmTracks();
    }

    public void stop() {
        for (Session session : sessions.toArray(new Session[0])) cancel(session);
    }

    public boolean isPlaying() {
        for (Session session : sessions) {
            Thread worker = session.worker;
            if (!session.cancelled && worker != null && worker.isAlive()) return true;
        }
        return false;
    }

    public void release() {
        Track[] idle;
        synchronized (lock) {
            if (released) return;
            released = true;
            idle = idleTracks.toArray(new Track[0]);
            idleTracks.clear();
        }
        for (Track track : idle) safeRelease(track);
        stop();
    }

    private void prewarmTracks() {
        synchronized (lock) {
            if (released || warming || idleTracks.size() >= PREWARM_TRACKS) return;
            warming = true;
        }
        Thread warmup = new Thread(() -> {
            try {
                while (true) {
                    synchronized (lock) {
                        if (released || idleTracks.size() >= PREWARM_TRACKS) break;
                    }
                    Track track = null;
                    try {
                        track = trackFactory.create(MAX_BUFFER_BYTES);
                        if (!track.isInitialized() || track.capacityFrames() < PcmSample.MAX_FRAMES) {
                            safeRelease(track);
                            break;
                        }
                        synchronized (lock) {
                            if (released || idleTracks.size() >= PREWARM_TRACKS) {
                                safeRelease(track);
                                break;
                            }
                            idleTracks.addLast(track);
                            track = null;
                        }
                    } catch (RuntimeException unavailable) {
                        if (track != null) safeRelease(track);
                        break;
                    }
                }
            } finally {
                synchronized (lock) { warming = false; }
            }
        }, "ezBPM-PreviewWarmup");
        warmup.setDaemon(true);
        warmup.start();
    }

    private void run(Session session, PcmSample sample) {
        Track track = session.track;
        try {
            runtime.setAudioThreadPriority();
            if (session.cancelled) return;
            if (track == null) track = trackFactory.create(sample.frameCount() * 4);
            session.track = track;
            if (session.cancelled) return;
            if (!track.isInitialized()) throw new IllegalStateException("AudioTrack initialization failed");
            short[] pcm = prepare(sample);
            writeAll(session, track, pcm);
            if (session.cancelled) return;
            track.setVolume(session.gain);
            track.play();
            waitForPlayback(session, track, sample.frameCount());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException error) {
            if (!session.cancelled) reportError(message(error, "PCM preview failed"));
        } finally {
            if (track != null) {
                try { track.stop(); } catch (RuntimeException ignored) {}
                safeRelease(track);
            }
            session.track = null;
            sessions.remove(session);
            if (prewarmingEnabled) prewarmTracks();
        }
    }

    private void cancel(Session session) {
        session.cancelled = true;
        Track track = session.track;
        if (track != null) {
            try { track.stop(); } catch (RuntimeException ignored) {}
        }
        Thread worker = session.worker;
        if (worker != null) worker.interrupt();
    }

    private void writeAll(Session session, Track track, short[] pcm) throws InterruptedException {
        int offset = 0;
        long deadline = runtime.elapsedRealtime() + 2000L;
        while (offset < pcm.length && !session.cancelled) {
            int written = track.write(pcm, offset, pcm.length - offset);
            if (written < 0) throw new IllegalStateException("AudioTrack.write returned " + written);
            if (written > pcm.length - offset) throw new IllegalStateException("Invalid PCM write count");
            if (written == 0) {
                if (runtime.elapsedRealtime() >= deadline) throw new IllegalStateException("Preview PCM write timed out");
                runtime.sleep(1L);
            }
            else offset += written;
        }
        if (!session.cancelled && offset != pcm.length) throw new IllegalStateException("Preview PCM write was incomplete");
    }

    private void waitForPlayback(Session session, Track track, int frames) throws InterruptedException {
        long duration = frames * 1000L / PcmSample.SAMPLE_RATE;
        long deadline = runtime.elapsedRealtime() + Math.max(500L, duration + 1000L);
        while (!session.cancelled && track.playbackHeadFrames() < frames
                && runtime.elapsedRealtime() < deadline) runtime.sleep(2L);
        if (!session.cancelled && track.playbackHeadFrames() < frames) {
            throw new IllegalStateException("AudioTrack playback head did not reach the end");
        }
    }

    static boolean acceptsStaticState(int state) {
        return state == AudioTrack.STATE_INITIALIZED || state == AudioTrack.STATE_NO_STATIC_DATA;
    }

    /** Weak keys let replaced Samples and their derived buffers be reclaimed together. */
    private short[] prepare(PcmSample sample) {
        synchronized (preparedPcm) {
            short[] pcm = preparedPcm.get(sample);
            if (pcm == null) { pcm = toStereo(sample); preparedPcm.put(sample, pcm); }
            return pcm;
        }
    }

    private static short[] toStereo(PcmSample sample) {
        short[] pcm = new short[sample.frameCount() * 2];
        for (int i = 0; i < sample.frameCount(); i++) {
            float left = Math.max(-1f, Math.min(1f, sample.left[i]));
            float right = Math.max(-1f, Math.min(1f, sample.right[i]));
            pcm[i * 2] = (short) Math.round(left * 32767f);
            pcm[i * 2 + 1] = (short) Math.round(right * 32767f);
        }
        return pcm;
    }

    private void reportError(String message) {
        if (errorListener == null) return;
        try { errorListener.onError(message); } catch (RuntimeException ignored) {}
    }
    private static String message(Throwable error, String fallback) {
        String detail = error.getMessage();
        return detail == null || detail.trim().isEmpty() ? fallback : detail;
    }
    private static void safeRelease(Track track) {
        try { track.release(); } catch (RuntimeException ignored) {}
    }

    private static final class AndroidTrackFactory implements TrackFactory {
        @Override public Track create(int bufferBytes) {
            int minimum = AudioTrack.getMinBufferSize(PcmSample.SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            if (minimum <= 0) throw new IllegalStateException("Device does not support 48 kHz stereo PCM output");
            AudioTrack track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setSampleRate(PcmSample.SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(Math.max(bufferBytes, minimum))
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();
            return new AndroidTrack(track);
        }
    }

    private static final class AndroidTrack implements Track {
        private final AudioTrack track;
        AndroidTrack(AudioTrack track) { this.track = track; }
        @Override public boolean isInitialized() { return acceptsStaticState(track.getState()); }
        @Override public int capacityFrames() { return track.getBufferCapacityInFrames(); }
        @Override public int write(short[] data, int offset, int size) {
            int written = track.write(data, offset, size, AudioTrack.WRITE_BLOCKING);
            // Static writes always start at the beginning of the native buffer; retrying a short write would overwrite audio.
            if (written >= 0 && written != size) throw new IllegalStateException("Incomplete static PCM write");
            return written;
        }
        @Override public void play() { track.play(); }
        @Override public void setVolume(float gain) { track.setVolume(gain); }
        @Override public void stop() { track.stop(); }
        @Override public long playbackHeadFrames() { return Integer.toUnsignedLong(track.getPlaybackHeadPosition()); }
        @Override public void release() { track.release(); }
    }

    private static final class AndroidPlaybackRuntime implements PlaybackRuntime {
        @Override public void setAudioThreadPriority() { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO); }
        @Override public long elapsedRealtime() { return SystemClock.elapsedRealtime(); }
        @Override public void sleep(long milliseconds) throws InterruptedException { Thread.sleep(milliseconds); }
    }
}

