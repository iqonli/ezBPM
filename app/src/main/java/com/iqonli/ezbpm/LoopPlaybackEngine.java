package com.iqonli.ezbpm;

/** Single-owner playback worker. Device calls, queued PCM and loop phase belong to this thread. */
public final class LoopPlaybackEngine {
    public interface Sink {
        void play();
        void pause();
        void flush();
        /** Nonblocking interleaved stereo write. Zero means backpressure, negative means failure. */
        int write(short[] data, int offset, int count);
        void close();
    }
    public interface Factory { Sink open(); }
    public interface Listener { void failed(String message); }
    private final Object lock = new Object();
    private final Factory factory;
    private final Listener listener;
    private volatile boolean running, paused, released;
    private DrumLoopRenderer.RenderedLoop pending;
    private Thread worker;
    private boolean reset;

    public LoopPlaybackEngine(Factory factory, Listener listener) {
        this.factory = factory; this.listener = listener;
    }
    public void start(DrumLoopRenderer.RenderedLoop loop) {
        if(loop == null || loop.frameCount == 0) throw new IllegalArgumentException("循环缓冲区为空");
        synchronized(lock) {
            if(released) throw new IllegalStateException("播放器已经释放");
            pending = loop;
            if(worker != null) {
                // A newly rendered project while paused starts at its own beginning.
                if(paused) reset = true;
                paused = false; lock.notifyAll(); return;
            }
            running = true; paused = false; reset = false;
            worker = new Thread(this::run, "ezBPM-AudioTrack"); worker.start();
        }
    }
    public void pause() { synchronized(lock) { if(running) paused = true; lock.notifyAll(); } }
    public void resume() { synchronized(lock) { if(running) paused = false; lock.notifyAll(); } }
    public void updateLoop(DrumLoopRenderer.RenderedLoop loop) {
        if(loop == null) return;
        synchronized(lock) {
            if(released) return;
            pending = loop;
            if(paused) reset = true;
            lock.notifyAll();
        }
    }
    public boolean isRunning() { return running; }
    public boolean isPaused() { return running && paused; }
    public void release() {
        synchronized(lock) {
            released = true; running = false; paused = false; pending = null;
            lock.notifyAll(); if(worker != null) worker.interrupt();
        }
        // Never join an audio-device initialization from the UI thread.
    }
    private void run() {
        Sink sink = null; String failure = null;
        try {
            sink = factory.open();
            // Fixed scratch storage; a partially accepted chunk is retained verbatim.
            short[] block = new short[4096];
            int valid = 0, written = 0, frame = 0;
            DrumLoopRenderer.RenderedLoop current;
            synchronized(lock) { current = pending; }
            boolean devicePaused = true;
            while(true) {
                synchronized(lock) {
                    if(!running) break;
                    if(paused || reset) {
                        if(!devicePaused) { sink.pause(); devicePaused = true; }
                        if(reset) {
                            sink.flush(); current = pending; frame = 0; valid = written = 0; reset = false;
                        }
                        if(paused) { lock.wait(); continue; }
                    }
                    if(devicePaused) { sink.play(); devicePaused = false; }
                    if(valid == written && frame == 0) current = pending;
                }
                if(current == null || current.frameCount == 0) throw new IllegalStateException("循环缓冲区无效");
                if(written == valid) {
                    int count = Math.min(block.length / 2, current.frameCount - frame);
                    for(int i = 0; i < count; i++) {
                        float value = current.mono[frame + i];
                        short pcm = (short)Math.round(Math.max(-1f, Math.min(1f, value)) * 32767f);
                        block[2*i] = pcm; block[2*i+1] = pcm;
                    }
                    valid = count * 2; written = 0;
                }
                int accepted = sink.write(block, written, valid - written);
                if(accepted < 0 || accepted > valid - written) throw new IllegalStateException("AudioTrack 写入失败，错误码 " + accepted);
                if(accepted == 0) {
                    synchronized(lock) { if(running && !paused) lock.wait(4); }
                    continue;
                }
                written += accepted;
                if(written == valid) {
                    frame += valid / 2;
                    if(frame == current.frameCount) frame = 0;
                }
            }
        } catch(InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch(Exception error) {
            failure = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
        } finally {
            if(sink != null) try { sink.close(); } catch(RuntimeException ignored) { }
            synchronized(lock) {
                running = false; paused = false; worker = null; pending = null; lock.notifyAll();
            }
        }
        if(failure != null && !released && listener != null) listener.failed(failure);
    }
}
