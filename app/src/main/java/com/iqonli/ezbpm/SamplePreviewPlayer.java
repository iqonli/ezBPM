package com.iqonli.ezbpm;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Process;
import android.os.SystemClock;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Each audition owns an independent static AudioTrack, so rapid taps overlap. */
public final class SamplePreviewPlayer {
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
            if (!session.cancelled.get() && (track == null || track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING))
                return true;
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
            int frames = sample.frameCount();
            short[] pcm = new short[frames * 2];
            for (int i = 0; i < frames; i++) {
                if ((i & 4095) == 0 && session.cancelled.get()) return;
                short value = (short) Math.round(Math.max(-1f, Math.min(1f, sample.mono[i])) * 32767f);
                pcm[i * 2] = value;
                pcm[i * 2 + 1] = value;
            }
            if (session.cancelled.get()) return;
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(PcmSample.SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(Math.max(4, pcm.length * 2))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();
            if (track.getState() != AudioTrack.STATE_INITIALIZED)
                throw new IllegalStateException("短音频试听 AudioTrack 初始化失败");
            session.track = track;
            if (session.cancelled.get()) return;
            int written = track.write(pcm, 0, pcm.length, AudioTrack.WRITE_BLOCKING);
            if (written != pcm.length) throw new IllegalStateException("短音频试听数据写入不完整");
            if (session.cancelled.get()) return;
            track.play();
            long deadline = SystemClock.elapsedRealtime() + Math.max(500L, frames * 1000L / PcmSample.SAMPLE_RATE + 500L);
            while (!session.cancelled.get()
                    && Integer.toUnsignedLong(track.getPlaybackHeadPosition()) < frames
                    && SystemClock.elapsedRealtime() < deadline) Thread.sleep(1L);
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
}
