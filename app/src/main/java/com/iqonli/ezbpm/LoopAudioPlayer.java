package com.iqonli.ezbpm;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/** Continuous AudioTrack writer for a pre-rendered cyclic PCM buffer. */
public final class LoopAudioPlayer {
    public interface Listener {
        void onPlaybackError(String message);
    }

    private static final int CHUNK_FRAMES = 2048;
    private final Object lock = new Object();
    private final Listener listener;
    private volatile boolean running;
    private volatile boolean paused;
    private volatile boolean released;
    private volatile AudioTrack track;
    private volatile DrumLoopRenderer.RenderedLoop pendingLoop;
    private Thread worker;
    private boolean resetOnResume;

    public LoopAudioPlayer(Listener listener) {
        this.listener = listener;
    }

    public void start(DrumLoopRenderer.RenderedLoop loop) {
        if (loop == null) throw new IllegalArgumentException("循环缓冲区为空");
        synchronized (lock) {
            if (released) throw new IllegalStateException("播放器已经释放");
            pendingLoop = loop;
            if (worker != null && worker.isAlive()) {
                if (running && paused) {
                    paused = false;
                    resetOnResume = true;
                    AudioTrack current = track;
                    if (current != null) {
                        current.flush();
                        current.play();
                    }
                    lock.notifyAll();
                }
                return;
            }
            running = true;
            paused = false;
            resetOnResume = false;
            worker = new Thread(this::runPlayback, "ezBPM-AudioTrack");
            worker.setPriority(Thread.MAX_PRIORITY);
            worker.start();
        }
    }

    public void pause() {
        synchronized (lock) {
            if (!running || paused) return;
            paused = true;
            AudioTrack current = track;
            if (current != null) current.pause();
        }
    }

    public void resume() {
        synchronized (lock) {
            if (!running || !paused) return;
            paused = false;
            AudioTrack current = track;
            if (current != null) {
                if (resetOnResume) current.flush();
                current.play();
            }
            lock.notifyAll();
        }
    }

    /** A running loop adopts this buffer only after finishing its current cycle. */
    public void updateLoop(DrumLoopRenderer.RenderedLoop loop) {
        if (loop == null) return;
        synchronized (lock) {
            pendingLoop = loop;
            if (running && paused) {
                resetOnResume = true;
                AudioTrack current = track;
                if (current != null) current.flush();
            }
        }
    }

    public boolean isRunning() {
        return running;
    }

    public boolean isPaused() {
        return running && paused;
    }

    public void release() {
        synchronized (lock) {
            released = true;
            running = false;
            paused = false;
            AudioTrack current = track;
            if (current != null) {
                try { current.pause(); } catch (RuntimeException ignored) {}
                try { current.flush(); } catch (RuntimeException ignored) {}
                try { current.stop(); } catch (RuntimeException ignored) {}
            }
            lock.notifyAll();
            if (worker != null) worker.interrupt();
        }
        Thread old = worker;
        if (old != null && old != Thread.currentThread()) {
            try { old.join(1200); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }

    private void runPlayback() {
        AudioTrack local = null;
        try {
            int minimum = AudioTrack.getMinBufferSize(PcmSample.SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            if (minimum <= 0) throw new IllegalStateException("设备不支持 48 kHz 双声道 PCM 输出");

            int bufferBytes = Math.max(minimum * 2, PcmSample.SAMPLE_RATE * 4 / 2);
            local = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setSampleRate(PcmSample.SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .build())
                    .setBufferSizeInBytes(bufferBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            if (local.getState() != AudioTrack.STATE_INITIALIZED) {
                throw new IllegalStateException("AudioTrack 初始化失败");
            }

            synchronized (lock) {
                track = local;
                if (running && !paused) local.play();
            }

            DrumLoopRenderer.RenderedLoop current = pendingLoop;
            int offset = 0;
            while (true) {
                synchronized (lock) {
                    while (running && paused) lock.wait();
                    if (!running) break;
                    if (resetOnResume) {
                        current = pendingLoop;
                        offset = 0;
                        resetOnResume = false;
                    }
                }
                if (current == null || current.frameCount <= 0) {
                    throw new IllegalStateException("循环缓冲区无有效音频帧");
                }

                int frames = Math.min(CHUNK_FRAMES, current.frameCount - offset);
                short[] stereo = new short[frames * 2];
                for (int i = 0; i < frames; i++) {
                    float value = current.mono[offset + i];
                    if (!Float.isFinite(value)) value = 0;
                    value = Math.max(-1.0f, Math.min(1.0f, value));
                    short pcm = (short) Math.round(value * 32767.0f);
                    stereo[i * 2] = pcm;
                    stereo[i * 2 + 1] = pcm;
                }

                int written = local.write(stereo, 0, stereo.length, AudioTrack.WRITE_BLOCKING);
                if (written < 0) {
                    if (!running) break;
                    throw new IllegalStateException("AudioTrack 写入失败，错误码 " + written);
                }
                int writtenFrames = written / 2;
                if (writtenFrames <= 0) continue;
                offset += writtenFrames;

                if (offset >= current.frameCount) {
                    offset = 0;
                    DrumLoopRenderer.RenderedLoop replacement = pendingLoop;
                    if (replacement != null) current = replacement;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Throwable error) {
            if (!released && listener != null) {
                String message = error.getMessage();
                listener.onPlaybackError(message == null ? error.getClass().getSimpleName() : message);
            }
        } finally {
            synchronized (lock) {
                running = false;
                paused = false;
                if (track == local) track = null;
                worker = null;
                lock.notifyAll();
            }
            if (local != null) {
                try { local.pause(); } catch (RuntimeException ignored) {}
                try { local.flush(); } catch (RuntimeException ignored) {}
                try { local.stop(); } catch (RuntimeException ignored) {}
                try { local.release(); } catch (RuntimeException ignored) {}
            }
        }
    }
}
