package com.iqonli.ezbpm;

import java.util.ArrayList;

/** Single-owner AudioTrack loop writer with boundary-safe hot replacement and explicit Stop. */
public final class LoopPlaybackEngine {
    public interface Sink {
        void play();
        void pause();
        void flush();
        int write(short[] data, int offset, int count);
        default long playbackHeadFrames() { return 0L; }
        void close();
    }
    public interface Factory { Sink open(); }
    public interface Listener { void failed(String message); }

    public static final class PlaybackPosition {
        public final DrumLoopRenderer.RenderedLoop loop;
        public final int frame;
        public final long elapsedFrames;
        PlaybackPosition(DrumLoopRenderer.RenderedLoop loop, int frame, long elapsedFrames) {
            this.loop = loop;
            this.frame = frame;
            this.elapsedFrames = elapsedFrames;
        }
    }

    private static final class Segment {
        final long start;
        final DrumLoopRenderer.RenderedLoop loop;
        Segment(long start, DrumLoopRenderer.RenderedLoop loop) { this.start = start; this.loop = loop; }
    }

    private final Object lock = new Object();
    private final Factory factory;
    private final Listener listener;
    private final ArrayList<Segment> timeline = new ArrayList<>();
    private volatile boolean running, paused, released;
    private volatile Sink activeSink;
    private volatile float[] sampleGains;
    private DrumLoopRenderer.RenderedLoop pending;
    private Thread worker;
    private boolean reset, restartAfterStop;

    public LoopPlaybackEngine(Factory factory, Listener listener) {
        this.factory = factory;
        this.listener = listener;
    }

    public void setSampleGains(float[] gains) {
        if (gains == null) throw new IllegalArgumentException("Sample gains are required");
        for (float gain : gains) if (!Float.isFinite(gain) || gain < 0 || gain > 1)
            throw new IllegalArgumentException("Sample gain must be 0–1");
        sampleGains = gains.clone();
    }

    public void start(DrumLoopRenderer.RenderedLoop loop) {
        if (loop == null || loop.frameCount == 0) throw new IllegalArgumentException("Loop buffer is empty");
        synchronized (lock) {
            if (released) throw new IllegalStateException("Playback engine has been released");
            pending = loop;
            if (worker != null) {
                if (running) {
                    if (paused) reset = true;
                    paused = false;
                } else {
                    restartAfterStop = true;
                }
                lock.notifyAll();
                return;
            }
            launchWorkerLocked();
        }
    }

    public void pause() {
        synchronized (lock) {
            if (running) paused = true;
            lock.notifyAll();
        }
    }

    public void resume() {
        synchronized (lock) {
            if (running) paused = false;
            lock.notifyAll();
        }
    }

    public void stop() {
        synchronized (lock) {
            if (worker == null) return;
            running = false;
            paused = false;
            reset = false;
            restartAfterStop = false;
            pending = null;
            worker.interrupt();
            lock.notifyAll();
        }
    }

    public void updateLoop(DrumLoopRenderer.RenderedLoop loop) {
        if (loop == null) return;
        synchronized (lock) {
            if (released || !running) return;
            pending = loop;
            if (paused) reset = true;
            lock.notifyAll();
        }
    }

    public boolean isRunning() { return running; }
    public boolean isPaused() { return running && paused; }

    public PlaybackPosition getPlaybackPosition() {
        Sink sink = activeSink;
        if (!running || sink == null) return null;
        long head;
        try { head = sink.playbackHeadFrames(); }
        catch (RuntimeException releasedTrack) { return null; }
        synchronized (lock) {
            if (!running || timeline.isEmpty()) return null;
            int selected = 0;
            for (int i = 1; i < timeline.size(); i++) {
                if (timeline.get(i).start <= head) selected = i;
                else break;
            }
            if (selected > 0) timeline.subList(0, selected).clear();
            Segment segment = timeline.get(0);
            long elapsed = Math.max(0L, head - segment.start);
            return new PlaybackPosition(segment.loop, (int) (elapsed % segment.loop.frameCount), elapsed);
        }
    }

    public void release() {
        synchronized (lock) {
            released = true;
            running = false;
            paused = false;
            reset = false;
            restartAfterStop = false;
            pending = null;
            if (worker != null) worker.interrupt();
            lock.notifyAll();
        }
    }

    private void launchWorkerLocked() {
        running = true;
        paused = false;
        reset = false;
        restartAfterStop = false;
        timeline.clear();
        worker = new Thread(this::run, "ezBPM-AudioTrack");
        worker.start();
    }

    private void run() {
        Sink sink = null;
        String failure = null;
        try {
            sink = factory.open();
            activeSink = sink;
            short[] block = new short[960];
            float[] mixed = new float[960];
            float[] appliedGains = sampleGains;
            int valid = 0, written = 0, frame = 0;
            long submittedShorts = sink.playbackHeadFrames() * 2L;
            DrumLoopRenderer.RenderedLoop current;
            synchronized (lock) {
                current = pending;
                timeline.clear();
                timeline.add(new Segment(submittedShorts / 2L, current));
            }
            boolean devicePaused = true;
            while (true) {
                synchronized (lock) {
                    if (!running) break;
                    if (paused || reset) {
                        if (!devicePaused) {
                            sink.pause();
                            devicePaused = true;
                        }
                        if (reset) {
                            sink.flush();
                            current = pending;
                            frame = 0;
                            valid = written = 0;
                            reset = false;
                            submittedShorts = sink.playbackHeadFrames() * 2L;
                            timeline.clear();
                            timeline.add(new Segment(submittedShorts / 2L, current));
                        }
                        if (paused) {
                            lock.wait();
                            continue;
                        }
                    }
                    if (devicePaused) {
                        sink.play();
                        devicePaused = false;
                    }
                    if (valid == written && frame == 0 && current != pending) {
                        current = pending;
                        timeline.add(new Segment(submittedShorts / 2L, current));
                    }
                }
                if (current == null || current.frameCount == 0)
                    throw new IllegalStateException("Loop buffer is invalid");
                if (written == valid) {
                    int count = Math.min(block.length / 2, current.frameCount - frame);
                    float[] targetGains = sampleGains;
                    current.readStereo(frame, count, mixed, targetGains, appliedGains);
                    for (int i = 0; i < count; i++) {
                        float left = mixed[i * 2], right = mixed[i * 2 + 1];
                        float peak = Math.max(Math.abs(left), Math.abs(right));
                        float protection = peak > .98f ? .98f / peak : 1f;
                        block[2 * i] = (short) Math.round(left * protection * 32767f);
                        block[2 * i + 1] = (short) Math.round(right * protection * 32767f);
                    }
                    appliedGains = targetGains;
                    valid = count * 2;
                    written = 0;
                }
                int accepted = sink.write(block, written, valid - written);
                if (accepted < 0 || accepted > valid - written)
                    throw new IllegalStateException("AudioTrack write failed with error code " + accepted);
                if (accepted == 0) {
                    synchronized (lock) {
                        if (running && !paused) lock.wait(4);
                    }
                    continue;
                }
                written += accepted;
                submittedShorts += accepted;
                if (written == valid) {
                    frame += valid / 2;
                    if (frame == current.frameCount) frame = 0;
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception error) {
            failure = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
        } finally {
            if (sink != null) {
                try { sink.close(); } catch (RuntimeException ignored) {}
            }
            activeSink = null;
            synchronized (lock) {
                running = false;
                paused = false;
                reset = false;
                timeline.clear();
                worker = null;
                if (restartAfterStop && !released && pending != null) {
                    restartAfterStop = false;
                    launchWorkerLocked();
                } else {
                    pending = null;
                    restartAfterStop = false;
                }
                lock.notifyAll();
            }
        }
        if (failure != null && !released && listener != null) listener.failed(failure);
    }
}

