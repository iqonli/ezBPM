package com.iqonli.ezbpm;

/** Stereo floating-point PCM normalized to the application's 48 kHz engine rate. */
public final class PcmSample {
    public static final int SAMPLE_RATE = 48000;
    public static final int MAX_FRAMES = SAMPLE_RATE * 15;

    /** Mono compatibility view, averaged from left and right. */
    public final float[] mono;
    public final float[] left;
    public final float[] right;
    public final String name;
    public final boolean truncated;

    public PcmSample(float[] mono, String name) {
        this(mono, mono, name, false);
    }

    public PcmSample(float[] mono, String name, boolean truncated) {
        this(mono, mono, name, truncated);
    }

    public PcmSample(float[] left, float[] right, String name) {
        this(left, right, name, false);
    }

    public PcmSample(float[] left, float[] right, String name, boolean truncated) {
        if (left == null || right == null || left.length == 0 || left.length != right.length) {
            throw new IllegalArgumentException("Audio sample is empty or channel lengths differ");
        }
        if (left.length > MAX_FRAMES) throw new IllegalArgumentException("Sample exceeds 15 seconds");
        this.left = left.clone();
        this.right = right.clone();
        this.mono = new float[left.length];
        for (int i = 0; i < left.length; i++) {
            float l = this.left[i];
            float r = this.right[i];
            if (!Float.isFinite(l) || !Float.isFinite(r)) {
                throw new IllegalArgumentException("Sample contains a non-finite value");
            }
            this.mono[i] = (l + r) * 0.5f;
        }
        this.name = name == null ? "" : name;
        this.truncated = truncated;
    }

    public int frameCount() {
        return left.length;
    }

    public double durationMs() {
        return left.length * 1000.0 / SAMPLE_RATE;
    }
}
