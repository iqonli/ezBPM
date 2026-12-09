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

/** Atomic app-private cache for already-decoded sample PCM. */
public final class PcmSampleStore {
    private static final int LEGACY_MAGIC = 0x657A4250;
    private static final int MAGIC = 0x657A4251; // "ezBP"
    private static final int HEADER_BYTES = 12;
    private static final int MAX_FRAMES = PcmSample.MAX_FRAMES;

    private PcmSampleStore() {}

    public static synchronized void save(File filesDir, int slot, PcmSample sample) throws IOException {
        validateSlot(slot);
        if (sample == null || sample.frameCount() <= 0 || sample.frameCount() > MAX_FRAMES) {
            throw new IOException("PCM 音色长度无效");
        }
        File directory = new File(filesDir, "audio-samples");
        if (!directory.exists() && !directory.mkdirs()) throw new IOException("无法创建音色缓存目录");

        File target = fileFor(directory, slot);
        File temporary = File.createTempFile(target.getName(), ".tmp", directory);
        try (FileOutputStream file = new FileOutputStream(temporary);
             DataOutputStream output = new DataOutputStream(new BufferedOutputStream(file))) {
            output.writeInt(MAGIC);
            output.writeInt(PcmSample.SAMPLE_RATE);
            output.writeInt(sample.frameCount());
            output.writeUTF(sample.name);
            output.writeBoolean(sample.truncated);
            for (float value : sample.mono) {
                if (!Float.isFinite(value)) throw new IOException("PCM 包含非有限数值");
                output.writeFloat(value);
            }
            output.flush();
            file.getFD().sync();
        } catch (IOException error) {
            temporary.delete();
            throw error;
        }

        if (Thread.currentThread().isInterrupted()) { temporary.delete(); throw new java.io.InterruptedIOException("音色缓存写入已取消"); }
        try {
            Files.move(temporary.toPath(), target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException atomicMoveUnavailable) {
            try {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException moveFailed) {
                temporary.delete();
                throw new IOException("无法完成音色缓存写入", moveFailed);
            }
        }
    }

    public static synchronized PcmSample load(File filesDir, int slot, String name) throws IOException {
        validateSlot(slot);
        File target = fileFor(new File(filesDir, "audio-samples"), slot);
        if (!target.isFile() || target.length() < HEADER_BYTES) return null;

        try (DataInputStream input = new DataInputStream(new BufferedInputStream(new FileInputStream(target)))) {
            int magic = input.readInt();
            if (magic != MAGIC && magic != LEGACY_MAGIC) throw new IOException("PCM 缓存标识错误");
            int sampleRate = input.readInt();
            int frames = input.readInt();
            if (sampleRate != PcmSample.SAMPLE_RATE || frames <= 0 || frames > MAX_FRAMES) {
                throw new IOException("PCM 缓存参数无效");
            }
            long expected = HEADER_BYTES + (long) frames * 4L;
            String storedName = magic == MAGIC ? input.readUTF() : name;
            boolean truncated = magic == MAGIC && input.readBoolean();
            if (magic == LEGACY_MAGIC && target.length() != expected) throw new IOException("PCM 缓存长度不匹配");

            float[] data = new float[frames];
            for (int i = 0; i < frames; i++) {
                float value = input.readFloat();
                if (!Float.isFinite(value)) throw new IOException("PCM 缓存包含非有限数值");
                data[i] = value;
            }
            if (input.read() != -1) throw new IOException("PCM 缓存包含多余数据");
            return new PcmSample(data, storedName, truncated);
        }
    }

    public static synchronized void delete(File filesDir, int slot) {
        validateSlot(slot);
        File target = fileFor(new File(filesDir, "audio-samples"), slot);
        if (target.exists()) target.delete();
        File directory = target.getParentFile();
        File[] temporaryFiles = directory.listFiles((parent, name) ->
                name.startsWith(target.getName()) && name.endsWith(".tmp"));
        if (temporaryFiles != null) {
            for (File temporary : temporaryFiles) temporary.delete();
        }
    }

    private static File fileFor(File directory, int slot) {
        return new File(directory, "slot-" + (slot + 1) + ".pcm");
    }

    private static void validateSlot(int slot) {
        if (slot < 0 || slot >= 8) throw new IllegalArgumentException("音色槽编号无效");
    }
}
