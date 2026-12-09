package com.iqonli.ezbpm;

/** Mono floating-point PCM normalized to the application's 48 kHz engine rate. */
public final class PcmSample {
    public static final int SAMPLE_RATE = 48000;
    public static final int MAX_FRAMES = SAMPLE_RATE * 15;

    public final float[] mono;
    public final String name;
    public final boolean truncated;

    public PcmSample(float[] mono, String name) {
        this(mono, name, false);
    }

    public PcmSample(float[] mono, String name, boolean truncated) {
        if (mono == null || mono.length == 0) {
            throw new IllegalArgumentException("Audio sample is empty");
        }
        if (mono.length > MAX_FRAMES) throw new IllegalArgumentException("音色超过 15 秒");
        for (float value : mono) if (!Float.isFinite(value)) throw new IllegalArgumentException("音色包含非有限数值");
        this.mono = mono.clone();
        this.name = name == null ? "" : name;
        this.truncated = truncated;
    }

    public int frameCount() {
        return mono.length;
    }

    public double durationMs() {
        return mono.length * 1000.0 / SAMPLE_RATE;
    }
}
