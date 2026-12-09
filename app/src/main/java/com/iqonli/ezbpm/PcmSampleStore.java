package com.iqonli.ezbpm;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Atomic app-private cache for decoded PCM, retaining both channels. */
public final class PcmSampleStore {
    private static final int LEGACY_MAGIC = 0x657A4250;
    private static final int MONO_MAGIC = 0x657A4251;
    private static final int STEREO_MAGIC = 0x657A4252;
    private static final int HEADER_BYTES = 12;
    private static final int MAX_FRAMES = PcmSample.MAX_FRAMES;

    private PcmSampleStore() {}

    public static synchronized void save(File filesDir, int slot, PcmSample sample) throws IOException {
        validateSlot(slot);
        if (sample == null || sample.frameCount() <= 0 || sample.frameCount() > MAX_FRAMES) {
            throw new IOException("PCM Sample length is invalid");
        }
        File directory = new File(filesDir, "audio-samples");
        if (!directory.exists() && !directory.mkdirs()) throw new IOException("Unable to create Sample cache directory");
        File target = fileFor(directory, slot);
        File temporary = File.createTempFile(target.getName(), ".tmp", directory);
        try (FileOutputStream file = new FileOutputStream(temporary);
             DataOutputStream output = new DataOutputStream(new BufferedOutputStream(file))) {
            output.writeInt(STEREO_MAGIC);
            output.writeInt(PcmSample.SAMPLE_RATE);
            output.writeInt(sample.frameCount());
            output.writeUTF(sample.name);
            output.writeBoolean(sample.truncated);
            for (int i = 0; i < sample.frameCount(); i++) {
                output.writeFloat(sample.left[i]);
                output.writeFloat(sample.right[i]);
            }
            output.flush();
            file.getFD().sync();
        } catch (IOException error) {
            temporary.delete();
            throw error;
        }
        if (Thread.currentThread().isInterrupted()) {
            temporary.delete();
            throw new java.io.InterruptedIOException("Sample cache write was cancelled");
        }
        try {
            Files.move(temporary.toPath(), target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException atomicMoveUnavailable) {
            try {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException moveFailed) {
                temporary.delete();
                throw new IOException("Unable to complete Sample cache write", moveFailed);
            }
        }
    }

    public static synchronized PcmSample load(File filesDir, int slot, String name) throws IOException {
        validateSlot(slot);
        File target = fileFor(new File(filesDir, "audio-samples"), slot);
        if (!target.isFile() || target.length() < HEADER_BYTES) return null;
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(new FileInputStream(target)))) {
            int magic = input.readInt();
            if (magic != LEGACY_MAGIC && magic != MONO_MAGIC && magic != STEREO_MAGIC) {
                throw new IOException("PCM cache signature is invalid");
            }
            int sampleRate = input.readInt();
            int frames = input.readInt();
            if (sampleRate != PcmSample.SAMPLE_RATE || frames <= 0 || frames > MAX_FRAMES) {
                throw new IOException("PCM cache parameters are invalid");
            }
            long legacyExpected = HEADER_BYTES + (long) frames * 4L;
            String storedName = magic == LEGACY_MAGIC ? name : input.readUTF();
            boolean truncated = magic != LEGACY_MAGIC && input.readBoolean();
            if (magic == LEGACY_MAGIC && target.length() != legacyExpected) {
                throw new IOException("PCM cache length does not match");
            }
            float[] left = new float[frames];
            float[] right = new float[frames];
            for (int i = 0; i < frames; i++) {
                left[i] = input.readFloat();
                right[i] = magic == STEREO_MAGIC ? input.readFloat() : left[i];
                if (!Float.isFinite(left[i]) || !Float.isFinite(right[i])) {
                    throw new IOException("PCM cache contains a non-finite value");
                }
            }
            if (input.read() != -1) throw new IOException("PCM cache contains trailing data");
            return new PcmSample(left, right, storedName, truncated);
        }
    }

    public static synchronized void delete(File filesDir, int slot) {
        validateSlot(slot);
        File target = fileFor(new File(filesDir, "audio-samples"), slot);
        if (target.exists()) target.delete();
        File directory = target.getParentFile();
        File[] temporaryFiles = directory.listFiles((parent, name) ->
                name.startsWith(target.getName()) && name.endsWith(".tmp"));
        if (temporaryFiles != null) for (File temporary : temporaryFiles) temporary.delete();
    }

    private static File fileFor(File directory, int slot) {
        return new File(directory, "slot-" + (slot + 1) + ".pcm");
    }

    private static void validateSlot(int slot) {
        if (slot < 0) throw new IllegalArgumentException("Sample slot index cannot be negative");
    }
}
