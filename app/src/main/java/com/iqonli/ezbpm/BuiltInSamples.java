package com.iqonli.ezbpm;

import java.util.Random;

/** Small deterministic synthesized drum one-shots used until a slot is replaced by an imported file. */
public final class BuiltInSamples {
    public static final String[] NAMES = {
            "Kick", "Snare", "Closed hat", "Open hat",
            "Clap", "Rim", "Tom", "Shaker"
    };

    private BuiltInSamples() {}

    public static PcmSample[] createBank() {
        PcmSample[] bank = new PcmSample[NAMES.length];
        for (int i = 0; i < bank.length; i++) bank[i] = create(i);
        return bank;
    }

    public static PcmSample create(int index) {
        if (index < 0 || index >= NAMES.length) throw new IllegalArgumentException("Invalid sample slot");
        int rate = PcmSample.SAMPLE_RATE;
        double seconds;
        switch (index) {
            case 0: seconds = 0.55; break;
            case 1: seconds = 0.34; break;
            case 2: seconds = 0.09; break;
            case 3: seconds = 0.62; break;
            case 4: seconds = 0.30; break;
            case 5: seconds = 0.16; break;
            case 6: seconds = 0.48; break;
            default: seconds = 0.34; break;
        }
        int frames = (int) Math.round(seconds * rate);
        float[] audio = new float[frames];
        Random random = new Random(0x5EEDL + index * 7919L);
        double phase = 0;
        double previousNoise = 0;

        for (int i = 0; i < frames; i++) {
            double t = i / (double) rate;
            double noise = random.nextDouble() * 2.0 - 1.0;
            double value;
            switch (index) {
                case 0: { // Kick: downward pitch sweep with a short transient.
                    double frequency = 48.0 + 112.0 * Math.exp(-t * 20.0);
                    phase += 2.0 * Math.PI * frequency / rate;
                    value = Math.sin(phase) * Math.exp(-t * 7.8)
                            + noise * 0.10 * Math.exp(-t * 90.0);
                    break;
                }
                case 1: { // Snare: noisy body plus a short tonal shell.
                    phase = 2.0 * Math.PI * 185.0 * t;
                    value = noise * 0.72 * Math.exp(-t * 18.0)
                            + Math.sin(phase) * 0.28 * Math.exp(-t * 15.0);
                    break;
                }
                case 2: { // Closed hi-hat.
                    double high = noise - previousNoise;
                    previousNoise = noise;
                    value = high * 0.42 * Math.exp(-t * 72.0);
                    break;
                }
                case 3: { // Open hi-hat.
                    double high = noise - previousNoise;
                    previousNoise = noise;
                    value = high * 0.36 * Math.exp(-t * 7.0);
                    break;
                }
                case 4: { // Three short clap bursts.
                    double envelope = 0;
                    envelope += Math.exp(-Math.abs(t - 0.000) * 250.0);
                    envelope += 0.72 * Math.exp(-Math.abs(t - 0.026) * 250.0);
                    envelope += 0.48 * Math.exp(-Math.abs(t - 0.052) * 250.0);
                    value = noise * 0.30 * envelope * Math.exp(-t * 5.0);
                    break;
                }
                case 5: { // Rim shot.
                    phase = 2.0 * Math.PI * (1450.0 + 220.0 * Math.exp(-t * 30.0)) * t;
                    value = Math.sin(phase) * 0.65 * Math.exp(-t * 32.0)
                            + noise * 0.08 * Math.exp(-t * 65.0);
                    break;
                }
                case 6: { // Low tom with a modest downward pitch sweep.
                    double frequency = 82.0 + 115.0 * Math.exp(-t * 5.5);
                    phase += 2.0 * Math.PI * frequency / rate;
                    value = Math.sin(phase) * 0.82 * Math.exp(-t * 6.5);
                    break;
                }
                default: { // Shaker: several short bursts of high-frequency noise.
                    double envelope = Math.exp(-t * 15.0);
                    envelope *= 0.45 + 0.55 * Math.pow(Math.max(0,
                            Math.sin(2.0 * Math.PI * 14.0 * t)), 8.0);
                    double high = noise - previousNoise;
                    previousNoise = noise;
                    value = high * 0.30 * envelope;
                    break;
                }
            }
            audio[i] = (float) value;
        }

        normalize(audio, 0.88f);
        return new PcmSample(audio, NAMES[index]);
    }

    static void normalize(float[] data, float targetPeak) {
        float peak = 0;
        for (float value : data) peak = Math.max(peak, Math.abs(value));
        if (peak <= 0) return;
        float gain = targetPeak / peak;
        for (int i = 0; i < data.length; i++) data[i] *= gain;
    }
}
