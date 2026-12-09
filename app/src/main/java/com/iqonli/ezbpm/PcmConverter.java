package com.iqonli.ezbpm;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** Bounded streaming PCM conversion. Preserves mono/stereo channels while resampling to 48 kHz. */
public final class PcmConverter {
    public static final int PCM_16 = 2, PCM_8 = 3, PCM_FLOAT = 4, PCM_24 = 21, PCM_32 = 22;
    private final int rate, channels, encoding, bytesPerFrame, limit;
    private float[] left = new float[8192];
    private float[] right = new float[8192];
    private int size;
    private long inputFrames, nextOutput;
    private float previousLeft, previousRight;

    public PcmConverter(int rate, int channels, int encoding, int limit) throws IOException {
        if (rate < 1000 || rate > 768000 || channels < 1 || channels > 32
                || limit < 1 || limit > PcmSample.MAX_FRAMES) {
            throw new IOException("Audio sample rate, channel count or length is invalid");
        }
        int bytes = encoding == PCM_8 ? 1 : encoding == PCM_16 ? 2
                : encoding == PCM_24 ? 3 : (encoding == PCM_FLOAT || encoding == PCM_32) ? 4 : 0;
        if (bytes == 0) throw new IOException("Unsupported PCM encoding: " + encoding);
        this.rate = rate;
        this.channels = channels;
        this.encoding = encoding;
        this.limit = limit;
        this.bytesPerFrame = bytes * channels;
    }

    public boolean matches(int rate, int channels, int encoding) {
        return this.rate == rate && this.channels == channels && this.encoding == encoding;
    }

    public void append(ByteBuffer source, int offset, int length) throws IOException {
        if (offset < 0 || length < 0 || offset > source.capacity() - length || length % bytesPerFrame != 0) {
            throw new IOException("Decoder returned a malformed PCM buffer");
        }
        ByteBuffer data = source.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        data.clear();
        data.position(offset);
        data.limit(offset + length);
        while (data.remaining() >= bytesPerFrame && size < limit) {
            if (Thread.currentThread().isInterrupted()) {
                throw new java.io.InterruptedIOException("Audio decoding was cancelled");
            }
            double sumLeft = 0, sumRight = 0;
            int leftCount = 0, rightCount = 0;
            for (int c = 0; c < channels; c++) {
                float value;
                switch (encoding) {
                    case PCM_FLOAT: value = data.getFloat(); break;
                    case PCM_8: value = ((data.get() & 255) - 128) / 128f; break;
                    case PCM_16: value = data.getShort() / 32768f; break;
                    case PCM_24:
                        int bits = (data.get() & 255) | ((data.get() & 255) << 8) | (data.get() << 16);
                        value = bits / 8388608f;
                        break;
                    default: value = data.getInt() / 2147483648f;
                }
                value = Float.isFinite(value) ? Math.max(-1f, Math.min(1f, value)) : 0f;
                if (channels == 1) {
                    sumLeft = sumRight = value;
                    leftCount = rightCount = 1;
                } else if (channels == 2) {
                    if (c == 0) { sumLeft = value; leftCount = 1; }
                    else { sumRight = value; rightCount = 1; }
                } else if ((c & 1) == 0) {
                    sumLeft += value;
                    leftCount++;
                } else {
                    sumRight += value;
                    rightCount++;
                }
            }
            float sampleLeft = (float) (sumLeft / Math.max(1, leftCount));
            float sampleRight = (float) (sumRight / Math.max(1, rightCount));
            while (size < limit && nextOutput * (double) rate / PcmSample.SAMPLE_RATE <= inputFrames) {
                double position = nextOutput * (double) rate / PcmSample.SAMPLE_RATE;
                float fraction = (float) (position - (inputFrames - 1));
                float outLeft = inputFrames == 0 ? sampleLeft
                        : previousLeft + (sampleLeft - previousLeft) * fraction;
                float outRight = inputFrames == 0 ? sampleRight
                        : previousRight + (sampleRight - previousRight) * fraction;
                add(outLeft, outRight);
                nextOutput++;
            }
            previousLeft = sampleLeft;
            previousRight = sampleRight;
            inputFrames++;
        }
    }

    private void add(float l, float r) {
        if (size == left.length) {
            int capacity = Math.min(limit, left.length * 2);
            left = Arrays.copyOf(left, capacity);
            right = Arrays.copyOf(right, capacity);
        }
        left[size] = l;
        right[size] = r;
        size++;
    }

    public boolean full() {
        return size >= limit;
    }

    public float[][] finishStereo() throws IOException {
        if (inputFrames == 0) throw new IOException("No usable PCM data was decoded");
        int expected = (int) Math.min(limit,
                Math.round(inputFrames * (double) PcmSample.SAMPLE_RATE / rate));
        while (size < Math.max(1, expected)) add(previousLeft, previousRight);
        return new float[][]{Arrays.copyOf(left, size), Arrays.copyOf(right, size)};
    }

    /** Compatibility helper for mono-oriented callers and tests. */
    public float[] finish() throws IOException {
        float[][] stereo = finishStereo();
        float[] mono = new float[stereo[0].length];
        for (int i = 0; i < mono.length; i++) mono[i] = (stereo[0][i] + stereo[1][i]) * 0.5f;
        return mono;
    }
}
