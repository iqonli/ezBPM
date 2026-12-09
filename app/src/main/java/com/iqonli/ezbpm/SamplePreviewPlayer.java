package com.iqonli.ezbpm;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaPlayer;
import android.os.Process;
import android.os.SystemClock;

import java.io.File;
import java.io.IOException;

public final class SamplePreviewPlayer {
    interface Track {
        boolean isInitialized();
        int write(short[] data, int offset, int size);
        void play();
        void stop();
        long playbackHeadFrames();
        void release();
    }

    interface TrackFactory {
        Track create(int bufferBytes);
    }

    interface PlaybackRuntime {
        void setAudioThreadPriority();
        long elapsedRealtime();
        void sleep(long milliseconds) throws InterruptedException;
    }

    public interface ErrorListener {
        void onError(String message);
    }

    private static final class Session {
        final Object lock = new Object();
        volatile boolean cancelled;
        volatile Track track;
        volatile Thread worker;
    }

    private final Object lock = new Object();
    private final TrackFactory trackFactory;
    private final PlaybackRuntime runtime;
    private final ErrorListener errorListener;
    private MediaPlayer mediaPlayer;
    private Session activeSession;
    private boolean mediaPreparing;
    private boolean released;

    public SamplePreviewPlayer() {
        this(new AndroidTrackFactory(), new AndroidPlaybackRuntime(), null);
    }

    public SamplePreviewPlayer(ErrorListener errorListener) {
        this(new AndroidTrackFactory(), new AndroidPlaybackRuntime(), errorListener);
    }

    SamplePreviewPlayer(TrackFactory trackFactory, PlaybackRuntime runtime) {
        this(trackFactory, runtime, null);
    }

    SamplePreviewPlayer(TrackFactory trackFactory, PlaybackRuntime runtime, ErrorListener errorListener) {
        if (trackFactory == null || runtime == null) throw new IllegalArgumentException("试听依赖不能为空");
        this.trackFactory = trackFactory;
        this.runtime = runtime;
        this.errorListener = errorListener;
    }

    /** Plays a bundled or imported source file directly, without resampling or transcoding. */
    public void play(File source) {
        stop();
        if (source == null || !source.isFile()) {
            reportError("试听文件不存在");
            return;
        }

        MediaPlayer player = new MediaPlayer();
        synchronized (lock) {
            if (released) {
                player.release();
                return;
            }
            mediaPlayer = player;
            mediaPreparing = true;
        }

        try {
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            player.setOnPreparedListener(prepared -> {
                synchronized (lock) {
                    if (mediaPlayer != prepared || released) {
                        safeRelease(prepared);
                        return;
                    }
                    mediaPreparing = false;
                }
                try {
                    prepared.start();
                } catch (RuntimeException error) {
                    if (clearMediaPlayer(prepared)) reportError(message(error, "无法开始播放"));
                }
            });
            player.setOnCompletionListener(this::clearMediaPlayer);
            player.setOnErrorListener((failed, what, extra) -> {
                if (clearMediaPlayer(failed)) {
                    reportError("MediaPlayer 错误 " + what + "/" + extra);
                }
                return true;
            });
            player.setDataSource(source.getAbsolutePath());
            player.prepareAsync();
        } catch (IOException | RuntimeException error) {
            if (clearMediaPlayer(player)) reportError(message(error, "无法打开试听文件"));
        }
    }

    /** PCM fallback for user-imported samples that no longer have a source file. */
    public void play(PcmSample sample) {
        stop();
        if (sample == null || sample.frameCount() == 0) {
            reportError("音色尚未载入");
            return;
        }
        Session session = new Session();
        synchronized (lock) {
            if (released) return;
            activeSession = session;
            Thread worker = new Thread(() -> run(session, sample), "ezBPM-Preview");
            session.worker = worker;
            worker.start();
        }
    }

    public void stop() {
        MediaPlayer oldPlayer;
        Session oldSession;
        synchronized (lock) {
            oldPlayer = mediaPlayer;
            mediaPlayer = null;
            mediaPreparing = false;
            oldSession = activeSession;
            activeSession = null;
        }
        if (oldPlayer != null) safeRelease(oldPlayer);
        if (oldSession != null) cancel(oldSession);
    }

    public boolean isPlaying() {
        MediaPlayer player;
        Session session;
        synchronized (lock) {
            if (mediaPreparing) return true;
            player = mediaPlayer;
            session = activeSession;
        }
        if (player != null) {
            try { if (player.isPlaying()) return true; }
            catch (RuntimeException ignored) {}
        }
        Thread worker = session == null ? null : session.worker;
        return worker != null && worker.isAlive() && !session.cancelled;
    }

    public void release() {
        synchronized (lock) {
            if (released) return;
            released = true;
        }
        stop();
    }

    private void run(Session session, PcmSample sample) {
        Track track = null;
        try {
            runtime.setAudioThreadPriority();
            track = trackFactory.create(PcmSample.SAMPLE_RATE * 4 / 10);
            synchronized (session.lock) {
                if (session.cancelled) return;
                session.track = track;
            }
            if (!track.isInitialized()) throw new IllegalStateException("AudioTrack 初始化失败");

            synchronized (session.lock) {
                if (session.cancelled) return;
                track.play();
            }
            int frames = sample.frameCount();
            for (int offset = 0; offset < frames && !session.cancelled;) {
                int count = Math.min(2048, frames - offset);
                writeAll(session, track, toStereo(sample, offset, count));
                offset += count;
            }
            waitForPlayback(session, track, frames);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException error) {
            if (!session.cancelled) reportError(message(error, "PCM 试听失败"));
        } finally {
            if (track != null) {
                synchronized (session.lock) {
                    if (session.track == track) session.track = null;
                    try { track.stop(); } catch (RuntimeException ignored) {}
                    try { track.release(); } catch (RuntimeException ignored) {}
                }
            }
            synchronized (lock) {
                if (activeSession == session) activeSession = null;
            }
        }
    }

    private void cancel(Session session) {
        session.cancelled = true;
        synchronized (session.lock) {
            if (session.track != null) {
                try { session.track.stop(); } catch (RuntimeException ignored) {}
            }
        }
        Thread worker = session.worker;
        if (worker != null) worker.interrupt();
    }

    private void writeAll(Session session, Track track, short[] pcm) throws InterruptedException {
        int offset = 0;
        while (offset < pcm.length && !session.cancelled) {
            int written = track.write(pcm, offset, pcm.length - offset);
            if (written < 0) throw new IllegalStateException("AudioTrack.write 返回 " + written);
            if (written == 0) runtime.sleep(1L);
            else offset += written;
        }
        if (!session.cancelled && offset != pcm.length) {
            throw new IllegalStateException("试听 PCM 数据写入不完整");
        }
    }

    private void waitForPlayback(Session session, Track track, int frames) throws InterruptedException {
        long duration = frames * 1000L / PcmSample.SAMPLE_RATE;
        long deadline = runtime.elapsedRealtime() + Math.max(500L, duration + 1000L);
        while (!session.cancelled && track.playbackHeadFrames() < frames
                && runtime.elapsedRealtime() < deadline) runtime.sleep(2L);
        if (!session.cancelled && track.playbackHeadFrames() < frames) {
            throw new IllegalStateException("试听播放头未走完音频");
        }
    }

    private static short[] toStereo(PcmSample sample, int offset, int frames) {
        short[] pcm = new short[frames * 2];
        for (int i = 0; i < frames; i++) {
            float left = Math.max(-1f, Math.min(1f, sample.left[offset + i]));
            float right = Math.max(-1f, Math.min(1f, sample.right[offset + i]));
            pcm[i * 2] = (short) Math.round(left * 32767f);
            pcm[i * 2 + 1] = (short) Math.round(right * 32767f);
        }
        return pcm;
    }

    private boolean clearMediaPlayer(MediaPlayer player) {
        boolean active;
        synchronized (lock) {
            active = mediaPlayer == player;
            if (active) {
                mediaPlayer = null;
                mediaPreparing = false;
            }
        }
        safeRelease(player);
        return active;
    }

    private static void safeRelease(MediaPlayer player) {
        try { player.release(); } catch (RuntimeException ignored) {}
    }

    private void reportError(String message) {
        if (errorListener == null) return;
        try { errorListener.onError(message); } catch (RuntimeException ignored) {}
    }

    private static String message(Throwable error, String fallback) {
        String detail = error.getMessage();
        return detail == null || detail.trim().isEmpty() ? fallback : detail;
    }

    private static final class AndroidTrackFactory implements TrackFactory {
        @Override public Track create(int bufferBytes) {
            int minimum = AudioTrack.getMinBufferSize(PcmSample.SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            if (minimum <= 0) throw new IllegalStateException("设备不支持 48 kHz 双声道 PCM 输出");
            AudioTrack track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setSampleRate(PcmSample.SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(Math.max(bufferBytes, minimum))
                    .setTransferMode(AudioTrack.MODE_STREAM)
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
