package com.iqonli.ezbpm;

import android.content.ContentResolver;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.AudioFormat;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Native Android MediaExtractor/MediaCodec decoder. Output is mono 48 kHz float PCM. */
public final class AudioSampleDecoder {
    public static final int MAX_SECONDS = 15;
    private static final long TIMEOUT_US = 10000L;

    private AudioSampleDecoder() {}

    public static PcmSample decode(ContentResolver resolver, Uri uri, String displayName) throws IOException {
        if (resolver == null || uri == null) throw new IllegalArgumentException("音频 URI 无效");

        MediaExtractor extractor = new MediaExtractor();
        ParcelFileDescriptor descriptor = null;
        MediaCodec decoder = null;
        boolean started = false;
        FloatBuilder decoded = new FloatBuilder();
        int sourceRate = -1;
        int channels = -1;
        int pcmEncoding = AudioFormat.ENCODING_PCM_16BIT;
        boolean inputDone = false;
        boolean outputDone = false;
        boolean truncated = false;

        try {
            descriptor = resolver.openFileDescriptor(uri, "r");
            if (descriptor == null) throw new IOException("无法打开所选音频文件");
            extractor.setDataSource(descriptor.getFileDescriptor());

            int audioTrack = -1;
            MediaFormat inputFormat = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat candidate = extractor.getTrackFormat(i);
                String mime = candidate.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    audioTrack = i;
                    inputFormat = candidate;
                    break;
                }
            }
            if (audioTrack < 0 || inputFormat == null) throw new IOException("文件中没有可解码的音轨");

            String mime = inputFormat.getString(MediaFormat.KEY_MIME);
            extractor.selectTrack(audioTrack);
            decoder = MediaCodec.createDecoderByType(mime);
            decoder.configure(inputFormat, null, null, 0);
            decoder.start();
            started = true;

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            while (!outputDone) {
                if (!inputDone) {
                    int inputIndex = decoder.dequeueInputBuffer(TIMEOUT_US);
                    if (inputIndex >= 0) {
                        ByteBuffer input = decoder.getInputBuffer(inputIndex);
                        if (input == null) throw new IOException("解码器输入缓冲区不可用");
                        input.clear();
                        int size = extractor.readSampleData(input, 0);
                        if (size < 0) {
                            decoder.queueInputBuffer(inputIndex, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            long presentationTime = extractor.getSampleTime();
                            decoder.queueInputBuffer(inputIndex, 0, size, presentationTime, 0);
                            extractor.advance();
                        }
                    }
                }

                int outputIndex = decoder.dequeueOutputBuffer(info, TIMEOUT_US);
                if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat outputFormat = decoder.getOutputFormat();
                    sourceRate = outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    channels = outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if (outputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        pcmEncoding = outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING);
                    }
                } else if (outputIndex >= 0) {
                    if (info.size > 0) {
                        MediaFormat outputFormat = decoder.getOutputFormat();
                        if (sourceRate <= 0) sourceRate = outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        if (channels <= 0) channels = outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        if (outputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING);
                        }
                        ByteBuffer output = decoder.getOutputBuffer(outputIndex);
                        if (output == null) throw new IOException("解码器输出缓冲区不可用");
                        appendPcm(output, info, channels, pcmEncoding, decoded);
                        if (sourceRate > 0 && decoded.size() >= sourceRate * MAX_SECONDS) {
                            truncated = true;
                            outputDone = true;
                        }
                    }
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true;
                    decoder.releaseOutputBuffer(outputIndex, false);
                }
            }

            if (sourceRate <= 0 || channels <= 0 || decoded.size() == 0) {
                throw new IOException("音频解码后没有可用 PCM 数据");
            }

            float[] source = decoded.toArray();
            int maxSourceFrames = sourceRate * MAX_SECONDS;
            if (source.length > maxSourceFrames) {
                float[] clipped = new float[maxSourceFrames];
                System.arraycopy(source, 0, clipped, 0, clipped.length);
                source = clipped;
                truncated = true;
            }
            float[] resampled = resample(source, sourceRate, PcmSample.SAMPLE_RATE);
            BuiltInSamples.normalize(resampled, 0.90f);
            return new PcmSample(resampled, displayName, truncated);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("无法解码该音频：" + e.getMessage(), e);
        } finally {
            if (decoder != null) {
                if (started) {
                    try { decoder.stop(); } catch (RuntimeException ignored) {}
                }
                try { decoder.release(); } catch (RuntimeException ignored) {}
            }
            try { extractor.release(); } catch (RuntimeException ignored) {}
            if (descriptor != null) {
                try { descriptor.close(); } catch (IOException ignored) {}
            }
        }
    }

    private static void appendPcm(ByteBuffer source, MediaCodec.BufferInfo info,
                                  int channels, int encoding, FloatBuilder target) throws IOException {
        if (channels <= 0) throw new IOException("音频声道数无效");
        ByteBuffer buffer = source.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        buffer.position(info.offset);
        buffer.limit(info.offset + info.size);

        int bytesPerSample;
        if (encoding == AudioFormat.ENCODING_PCM_FLOAT
                || encoding == AudioFormat.ENCODING_PCM_32BIT) bytesPerSample = 4;
        else if (encoding == AudioFormat.ENCODING_PCM_24BIT_PACKED) bytesPerSample = 3;
        else if (encoding == AudioFormat.ENCODING_PCM_16BIT) bytesPerSample = 2;
        else if (encoding == AudioFormat.ENCODING_PCM_8BIT) bytesPerSample = 1;
        else throw new IOException("暂不支持该 PCM 编码：" + encoding);

        int frameBytes = channels * bytesPerSample;
        while (buffer.remaining() >= frameBytes) {
            double sum = 0;
            for (int channel = 0; channel < channels; channel++) {
                float value;
                if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
                    value = buffer.getFloat();
                } else if (encoding == AudioFormat.ENCODING_PCM_32BIT) {
                    value = buffer.getInt() / 2147483648.0f;
                } else if (encoding == AudioFormat.ENCODING_PCM_24BIT_PACKED) {
                    int b0 = buffer.get() & 0xFF;
                    int b1 = buffer.get() & 0xFF;
                    int b2 = buffer.get() & 0xFF;
                    int packed = b0 | (b1 << 8) | (b2 << 16);
                    if ((packed & 0x800000) != 0) packed |= 0xFF000000;
                    value = packed / 8388608.0f;
                } else if (encoding == AudioFormat.ENCODING_PCM_16BIT) {
                    value = buffer.getShort() / 32768.0f;
                } else {
                    value = ((buffer.get() & 0xFF) - 128) / 128.0f;
                }
                if (!Float.isFinite(value)) value = 0;
                sum += value;
            }
            target.add((float) (sum / channels));
        }
    }

    private static float[] resample(float[] source, int sourceRate, int targetRate) {
        if (sourceRate == targetRate) return source;
        int outputFrames = Math.max(1, (int) Math.round(source.length * (double) targetRate / sourceRate));
        float[] output = new float[outputFrames];
        double step = sourceRate / (double) targetRate;
        for (int i = 0; i < outputFrames; i++) {
            double position = i * step;
            int left = Math.min(source.length - 1, (int) position);
            int right = Math.min(source.length - 1, left + 1);
            float fraction = (float) (position - left);
            output[i] = source[left] + (source[right] - source[left]) * fraction;
        }
        return output;
    }

    private static final class FloatBuilder {
        private float[] data = new float[8192];
        private int size;
        void add(float value) {
            if (size == data.length) {
                float[] larger = new float[data.length * 2];
                System.arraycopy(data, 0, larger, 0, data.length);
                data = larger;
            }
            data[size++] = value;
        }
        int size() { return size; }
        float[] toArray() {
            float[] result = new float[size];
            System.arraycopy(data, 0, result, 0, size);
            return result;
        }
    }
}
