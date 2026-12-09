package com.iqonli.ezbpm;

import android.content.Context;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Original bundled one-shots. Vorbis payloads are unpacked without transcoding. */
public final class BuiltInSamples {
    public static final String[] NAMES = {
            "Kick", "Clap", "Snare", "Chat", "Open hat", "Hi-hat", "Ride", "Crash"
    };
    public static final String[] FILES = {
            "1_kick.wav", "2_clap.wav", "3_snare.wav", "4_chat.wav",
            "5_ohat.wav", "6_hihat.wav", "7_ride.wav", "8_crash.wav"
    };
    private static final String[] LEGACY_NAMES = {
            "Kick", "Snare", "Closed hat", "Open hat", "Clap", "Rim", "Tom", "Shaker"
    };
    private static volatile byte[] archive;

    private BuiltInSamples() {}

    public static boolean isDefaultNameForSlot(int slot, String name) {
        return slot >= 0 && slot < NAMES.length
                && (NAMES[slot].equals(name) || LEGACY_NAMES[slot].equals(name));
    }

    public static File materialize(Context context, int slot) throws IOException {
        if (context == null || slot < 0 || slot >= FILES.length) {
            throw new IllegalArgumentException("Built-in Sample index is invalid");
        }
        byte[] source = readEntry(context, FILES[slot]);
        byte[] audio = extractAudioPayload(source);
        boolean ogg = startsWith(audio, "OggS");
        boolean wav = audio.length >= 12 && startsWith(audio, "RIFF")
                && audio[8] == 'W' && audio[9] == 'A' && audio[10] == 'V' && audio[11] == 'E';
        if (!ogg && !wav) throw new IOException("Built-in Sample archive is invalid: " + FILES[slot]);

        File directory = new File(context.getFilesDir(), "builtin-samples");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Unable to create built-in Sample directory");
        File output = new File(directory, "sample-" + (slot + 1) + (ogg ? ".ogg" : ".wav"));
        File temporary = new File(directory, output.getName() + ".tmp");
        try (FileOutputStream stream = new FileOutputStream(temporary)) {
            stream.write(audio);
            stream.getFD().sync();
        }
        if (output.exists() && !output.delete()) {
            temporary.delete();
            throw new IOException("Unable to replace built-in Sample file");
        }
        if (!temporary.renameTo(output)) {
            temporary.delete();
            throw new IOException("Unable to save built-in Sample file");
        }
        return output;
    }

    public static PcmSample[] loadBank(Context context) throws IOException {
        PcmSample[] bank = new PcmSample[NAMES.length];
        for (int i = 0; i < bank.length; i++) {
            File source = materialize(context, i);
            bank[i] = AudioSampleDecoder.decodeFile(context, source, NAMES[i]);
        }
        return bank;
    }

    static byte[] extractAudioPayload(byte[] source) {
        int offset = findOgg(source);
        return offset < 0 ? source.clone() : Arrays.copyOfRange(source, offset, source.length);
    }

    private static int findOgg(byte[] data) {
        if (data == null) return -1;
        int limit = Math.min(128, data.length - 3);
        for (int i = 0; i <= limit; i++) {
            if (data[i] == 'O' && data[i + 1] == 'g'
                    && data[i + 2] == 'g' && data[i + 3] == 'S') return i;
        }
        return -1;
    }

    private static boolean startsWith(byte[] data, String signature) {
        if (data == null || data.length < signature.length()) return false;
        for (int i = 0; i < signature.length(); i++) {
            if (data[i] != (byte) signature.charAt(i)) return false;
        }
        return true;
    }

    private static byte[] readEntry(Context context, String wanted) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(readArchive(context)))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!wanted.equals(entry.getName())) continue;
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = zip.read(buffer)) != -1) output.write(buffer, 0, count);
                return output.toByteArray();
            }
        }
        throw new IOException("Sample archive is missing: " + wanted);
    }

    private static byte[] readArchive(Context context) throws IOException {
        byte[] cached = archive;
        if (cached != null) return cached;
        synchronized (BuiltInSamples.class) {
            if (archive != null) return archive;
            ByteArrayOutputStream output = new ByteArrayOutputStream(120000);
            try (InputStream input = context.getAssets().open("samples.zip")) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            }
            byte[] decoded = output.toByteArray();
            if (decoded.length < 22 || decoded[0] != 'P' || decoded[1] != 'K') {
                throw new IOException("Built-in Sample archive is corrupted");
            }
            archive = decoded;
            return decoded;
        }
    }

    /** Synthetic fallback remains available for diagnostics if the bundled archive is missing. */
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
            case 2: seconds = 0.34; break;
            case 3: seconds = 0.09; break;
            case 4: seconds = 0.62; break;
            case 5: seconds = 0.09; break;
            case 6: seconds = 0.48; break;
            default: seconds = 0.34; break;
        }
        int frames = (int) Math.round(seconds * rate);
        float[] audio = new float[frames];
        Random random = new Random(0x5EEDL + index * 7919L);
        double phase = 0, previousNoise = 0;
        for (int i = 0; i < frames; i++) {
            double t = i / (double) rate;
            double noise = random.nextDouble() * 2.0 - 1.0;
            double value;
            switch (index) {
                case 0: {
                    double frequency = 48.0 + 112.0 * Math.exp(-t * 20.0);
                    phase += 2.0 * Math.PI * frequency / rate;
                    value = Math.sin(phase) * Math.exp(-t * 7.8)
                            + noise * 0.10 * Math.exp(-t * 90.0);
                    break;
                }
                case 1:
                case 2: {
                    phase = 2.0 * Math.PI * 185.0 * t;
                    value = noise * 0.72 * Math.exp(-t * 18.0)
                            + Math.sin(phase) * 0.28 * Math.exp(-t * 15.0);
                    break;
                }
                case 3:
                case 5: {
                    double high = noise - previousNoise;
                    previousNoise = noise;
                    value = high * 0.42 * Math.exp(-t * 72.0);
                    break;
                }
                case 4: {
                    double high = noise - previousNoise;
                    previousNoise = noise;
                    value = high * 0.36 * Math.exp(-t * 7.0);
                    break;
                }
                case 6: {
                    double envelope = 0;
                    envelope += Math.exp(-Math.abs(t - 0.000) * 250.0);
                    envelope += 0.72 * Math.exp(-Math.abs(t - 0.026) * 250.0);
                    envelope += 0.48 * Math.exp(-Math.abs(t - 0.052) * 250.0);
                    value = noise * 0.30 * envelope * Math.exp(-t * 5.0);
                    break;
                }
                default: {
                    double frequency = 82.0 + 115.0 * Math.exp(-t * 5.5);
                    phase += 2.0 * Math.PI * frequency / rate;
                    value = Math.sin(phase) * 0.82 * Math.exp(-t * 6.5);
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
