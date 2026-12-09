package com.iqonli.ezbpm;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Process;
import android.os.SystemClock;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Independent audition tracks; short samples use static mode, longer files stream. */
public final class SamplePreviewPlayer {
    private static final int STATIC_LIMIT_FRAMES = PcmSample.SAMPLE_RATE;

    interface Track {
        boolean isInitialized();
        int write(short[] data, int offset, int size);
        void play();
        void stop();
        long playbackHeadFrames();
        void release();
    }

    interface TrackFactory {
        Track create(boolean staticMode, int bufferBytes);
    }

    interface PlaybackRuntime {
        void setAudioThreadPriority();
        long elapsedRealtime();
        void sleep(long milliseconds) throws InterruptedException;
    }

    private static final class Session {
        final Object lock = new Object();
        final AtomicBoolean cancelled = new AtomicBoolean();
        volatile Track track;
        volatile Thread thread;
    }

    private final Object lifecycleLock = new Object();
    private final Set<Session> sessions = ConcurrentHashMap.newKeySet();
    private final TrackFactory trackFactory;
    private final PlaybackRuntime runtime;
    private boolean released;

    public SamplePreviewPlayer() {
        this(new AndroidTrackFactory(), new AndroidPlaybackRuntime());
    }

    SamplePreviewPlayer(TrackFactory trackFactory, PlaybackRuntime runtime) {
        if (trackFactory == null || runtime == null) throw new IllegalArgumentException("试听依赖不能为空");
        this.trackFactory = trackFactory;
        this.runtime = runtime;
    }

    public void play(PcmSample sample) {
        if (sample == null || sample.frameCount() == 0) return;
        Session session = new Session();
        synchronized (lifecycleLock) {
            if (released) return;
            sessions.add(session);
            Thread worker = new Thread(() -> run(session, sample), "ezBPM-Preview");
            session.thread = worker;
            worker.start();
        }
    }

    public void stop() {
        synchronized (lifecycleLock) {
            for (Session session : sessions) cancel(session);
        }
    }

    public boolean isPlaying() {
        for (Session session : sessions) {
            Thread worker = session.thread;
            if (!session.cancelled.get() && worker != null && worker.isAlive()) return true;
        }
        return false;
    }

    public void release() {
        synchronized (lifecycleLock) {
            if (released) return;
            released = true;
            for (Session session : sessions) cancel(session);
        }
    }

    private void cancel(Session session) {
        session.cancelled.set(true);
        synchronized (session.lock) {
            if (session.track != null) {
                try { session.track.stop(); } catch (RuntimeException ignored) { }
            }
        }
        Thread worker = session.thread;
        if (worker != null) worker.interrupt();
    }

    private void run(Session session, PcmSample sample) {
        Track track = null;
        try {
            runtime.setAudioThreadPriority();
            boolean staticMode = sample.frameCount() <= STATIC_LIMIT_FRAMES;
            int minimum = staticMode ? 4 : PcmSample.SAMPLE_RATE * 4 / 10;
            track = trackFactory.create(staticMode, Math.max(minimum,
                    staticMode ? sample.frameCount() * 4 : minimum));
            synchronized (session.lock) {
                if (session.cancelled.get()) {
                    track.release();
                    return;
                }
                session.track = track;
            }
            if (!track.isInitialized()) throw new IllegalStateException("音色试听 AudioTrack 初始化失败");
            if (staticMode) playStatic(session, sample, track);
            else playStream(session, sample, track);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException ignored) {
        } finally {
            if (track != null) {
                synchronized (session.lock) {
                    if (session.track == track) session.track = null;
                    try { track.stop(); } catch (RuntimeException ignored) { }
                    try { track.release(); } catch (RuntimeException ignored) { }
                }
            }
            sessions.remove(session);
        }
    }

    private void playStatic(Session session, PcmSample sample, Track track) throws InterruptedException {
        int frames = sample.frameCount();
        writeAll(session, track, toStereo(sample, 0, frames));
        if (!startTrack(session, track)) return;
        waitForPlayback(session, track, frames);
    }

    private void playStream(Session session, PcmSample sample, Track track) throws InterruptedException {
        int frames = sample.frameCount();
        if (!startTrack(session, track)) return;
        for (int offset = 0; offset < frames && !session.cancelled.get();) {
            int count = Math.min(2048, frames - offset);
            short[] pcm = toStereo(sample, offset, count);
            writeAll(session, track, pcm);
            offset += count;
        }
        waitForPlayback(session, track, frames);
    }

    private boolean startTrack(Session session, Track track) {
        synchronized (session.lock) {
            if (session.cancelled.get()) return false;
            track.play();
            return true;
        }
    }

    private void writeAll(Session session, Track track, short[] pcm) throws InterruptedException {
        int offset = 0;
        while (offset < pcm.length && !session.cancelled.get()) {
            int written = track.write(pcm, offset, pcm.length - offset);
            if (written < 0) throw new IllegalStateException("试听音频写入失败");
            if (written == 0) runtime.sleep(1L);
            else offset += written;
        }
        if (!session.cancelled.get() && offset != pcm.length)
            throw new IllegalStateException("试听音频数据写入不完整");
    }

    private short[] toStereo(PcmSample sample, int offset, int frames) {
        short[] pcm = new short[frames * 2];
        for (int i = 0; i < frames; i++) {
            float value = sample.mono[offset + i];
            short encoded = (short) Math.round(Math.max(-1f, Math.min(1f, value)) * 32767f);
            pcm[i * 2] = encoded;
            pcm[i * 2 + 1] = encoded;
        }
        return pcm;
    }

    private void waitForPlayback(Session session, Track track, int frames) throws InterruptedException {
        long duration = frames * 1000L / PcmSample.SAMPLE_RATE;
        long deadline = runtime.elapsedRealtime() + Math.max(500L, duration + 1000L);
        while (!session.cancelled.get() && track.playbackHeadFrames() < frames
                && runtime.elapsedRealtime() < deadline) runtime.sleep(1L);
        if (!session.cancelled.get() && track.playbackHeadFrames() < frames)
            throw new IllegalStateException("音色试听超时");
    }

    private static final class AndroidTrackFactory implements TrackFactory {
        @Override public Track create(boolean staticMode, int bufferBytes) {
            int minimum = AudioTrack.getMinBufferSize(PcmSample.SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            if (minimum <= 0) throw new IllegalStateException("设备不支持 48 kHz 双声道 PCM 输出");
            int size = staticMode ? bufferBytes : Math.max(bufferBytes, minimum);
            AudioTrack track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(PcmSample.SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(Math.max(4, size))
                    .setTransferMode(staticMode ? AudioTrack.MODE_STATIC : AudioTrack.MODE_STREAM)
                    .build();
            return new AndroidTrack(track);
        }
    }

    private static final class AndroidTrack implements Track {
        private final AudioTrack track;
        AndroidTrack(AudioTrack track) { this.track = track; }
        @Override public boolean isInitialized() { return track.getState() == AudioTrack.STATE_INITIALIZED; }
        @Override public int write(short[] data, int offset, int size) {
            return track.write(data, offset, size, AudioTrack.WRITE_BLOCKING);
        }
        @Override public void play() { track.play(); }
        @Override public void stop() { track.stop(); }
        @Override public long playbackHeadFrames() {
            return Integer.toUnsignedLong(track.getPlaybackHeadPosition());
        }
        @Override public void release() { track.release(); }
    }

    private static final class AndroidPlaybackRuntime implements PlaybackRuntime {
        @Override public void setAudioThreadPriority() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
        }
        @Override public long elapsedRealtime() { return SystemClock.elapsedRealtime(); }
        @Override public void sleep(long milliseconds) throws InterruptedException {
            Thread.sleep(milliseconds);
        }
    }
}
