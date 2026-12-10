package com.iqonli.ezbpm;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/** Android device adapter; all AudioTrack operations execute on the engine's owner thread. */
public final class LoopAudioPlayer {
    public interface Listener { void onPlaybackError(String message); }
    private final LoopPlaybackEngine engine;
    public LoopAudioPlayer(Listener listener) {
        engine = new LoopPlaybackEngine(Device::new, message -> { if(listener != null) listener.onPlaybackError(message); });
    }
    public void setSampleGains(float[] gains) { engine.setSampleGains(gains); }
    public void start(DrumLoopRenderer.RenderedLoop loop) { engine.start(loop); }
    public void pause() { engine.pause(); }
    public void stop() { engine.stop(); }
    public void resume() { engine.resume(); }
    public void updateLoop(DrumLoopRenderer.RenderedLoop loop) { engine.updateLoop(loop); }
    public boolean isRunning() { return engine.isRunning(); }
    public boolean isPaused() { return engine.isPaused(); }
    public LoopPlaybackEngine.PlaybackPosition getPlaybackPosition() { return engine.getPlaybackPosition(); }
    public void release() { engine.release(); }

    static final class Device implements LoopPlaybackEngine.Sink {
        private final AudioTrack track;
        Device() {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
            int minimum = AudioTrack.getMinBufferSize(PcmSample.SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            if(minimum <= 0) throw new IllegalStateException("Device does not support 48 kHz stereo PCM output");
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(PcmSample.SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(Math.max(minimum, PcmSample.SAMPLE_RATE * 4 / 20))
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    .setTransferMode(AudioTrack.MODE_STREAM).build();
            if(track.getState() != AudioTrack.STATE_INITIALIZED) { track.release(); throw new IllegalStateException("AudioTrack initialization failed"); }
        }
        @Override public void play() { track.play(); }
        @Override public void pause() { track.pause(); }
        @Override public void flush() { track.flush(); }
        @Override public int write(short[] data, int offset, int count) { return track.write(data, offset, count, AudioTrack.WRITE_NON_BLOCKING); }
        @Override public long playbackHeadFrames() { return Integer.toUnsignedLong(track.getPlaybackHeadPosition()); }
        @Override public void close() {
            try { track.pause(); } catch(RuntimeException ignored) { }
            try { track.flush(); } catch(RuntimeException ignored) { }
            try { track.stop(); } catch(RuntimeException ignored) { }
            track.release();
        }
    }
}

