package com.iqonli.ezbpm;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Process;
import android.os.SystemClock;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Independent audition tracks: short samples use static mode, longer files stream. */
public final class SamplePreviewPlayer {
    private static final int STATIC_LIMIT_FRAMES = PcmSample.SAMPLE_RATE;
    private static final class Session {
        final AtomicBoolean cancelled = new AtomicBoolean();
        volatile AudioTrack track;
        volatile Thread thread;
    }

    private final Set<Session> sessions = ConcurrentHashMap.newKeySet();
    private volatile boolean released;

    public void play(PcmSample sample) {
        if (released || sample == null || sample.frameCount() == 0) return;
        Session session = new Session();
        sessions.add(session);
        Thread worker = new Thread(() -> run(session, sample), "ezBPM-Preview");
        session.thread = worker;
        worker.start();
    }

    public void stop() {
        for (Session session : sessions) {
            session.cancelled.set(true);
            AudioTrack track = session.track;
            if (track != null) {
                try { track.stop(); } catch (RuntimeException ignored) {}
            }
            Thread worker = session.thread;
            if (worker != null) worker.interrupt();
        }
    }

    public boolean isPlaying() {
        for (Session session : sessions) {
            AudioTrack track = session.track;
            if (session.cancelled.get()) continue;
            if (track == null) return true;
            try { if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) return true; }
            catch (RuntimeException ignored) {}
        }
        return false;
    }

    public void release() {
        released = true;
        stop();
    }

    private void run(Session session, PcmSample sample) {
        AudioTrack track = null;
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
            track = sample.frameCount() <= STATIC_LIMIT_FRAMES
                    ? createTrack(AudioTrack.MODE_STATIC, sample.frameCount() * 4)
                    : createTrack(AudioTrack.MODE_STREAM, Math.max(
                            AudioTrack.getMinBufferSize(PcmSample.SAMPLE_RATE, AudioFormat.CHANNEL_OUT_STEREO,
                                    AudioFormat.ENCODING_PCM_16BIT),
                            PcmSample.SAMPLE_RATE * 4 / 10));
            if (track.getState() != AudioTrack.STATE_INITIALIZED)
                throw new IllegalStateException("音色试听 AudioTrack 初始化失败");
            session.track = track;
            if (session.cancelled.get()) return;
            if (sample.frameCount() <= STATIC_LIMIT_FRAMES) playStatic(session, sample, track);
            else playStream(session, sample, track);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException ignored) {
        } finally {
            if (track != null) {
                try { track.stop(); } catch (RuntimeException ignored) {}
                try { track.release(); } catch (RuntimeException ignored) {}
            }
            sessions.remove(session);
        }
    }

    private AudioTrack createTrack(int mode, int bufferBytes) {
        return new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(PcmSample.SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(Math.max(4, bufferBytes))
                .setTransferMode(mode)
                .build();
    }

    private void playStatic(Session session, PcmSample sample, AudioTrack track) throws InterruptedException {
        int frames = sample.frameCount();
        short[] pcm = toStereo(sample, 0, frames);
        int written = track.write(pcm, 0, pcm.length, AudioTrack.WRITE_BLOCKING);
        if (written != pcm.length) throw new IllegalStateException("短音频试听数据写入不完整");
        if (session.cancelled.get()) return;
        track.play();
        waitForPlayback(session, track, frames);
    }

    private void playStream(Session session, PcmSample sample, AudioTrack track) throws InterruptedException {
        int frames = sample.frameCount();
        track.play();
        for (int offset = 0; offset < frames && !session.cancelled.get();) {
            int count = Math.min(2048, frames - offset);
            short[] pcm = toStereo(sample, offset, count);
            int written = 0;
            while (written < pcm.length && !session.cancelled.get()) {
                int accepted = track.write(pcm, written, pcm.length - written, AudioTrack.WRITE_BLOCKING);
                if (accepted < 0) throw new IllegalStateException("试听音频写入失败");
                if (accepted == 0) Thread.sleep(1L);
                else written += accepted;
            }
            if (written == pcm.length) offset += count;
        }
        waitForPlayback(session, track, frames);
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

    private void waitForPlayback(Session session, AudioTrack track, int frames) throws InterruptedException {
        long duration = frames * 1000L / PcmSample.SAMPLE_RATE;
        long deadline = SystemClock.elapsedRealtime() + Math.max(500L, duration + 500L);
        while (!session.cancelled.get()
                && Integer.toUnsignedLong(track.getPlaybackHeadPosition()) < frames
                && SystemClock.elapsedRealtime() < deadline) Thread.sleep(1L);
    }
}
