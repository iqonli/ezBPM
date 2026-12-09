package com.iqonli.ezbpm;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;

/** Native decoder. Original files remain untouched; decoded PCM retains stereo channels. */
public final class AudioSampleDecoder {
    public static final int MAX_SECONDS = 15;
    private static final long TIMEOUT_US = 10000L;
    private static final long MAX_DECODE_MILLIS = 60000L;

    private interface DataSource {
        void set(MediaExtractor extractor) throws IOException;
    }

    private AudioSampleDecoder() {}

    public static PcmSample decode(Context context, Uri uri, String displayName) throws IOException {
        if (context == null || uri == null) throw new IllegalArgumentException("音频 URI 无效");
        Context app = context.getApplicationContext();
        return decodeSource(extractor -> extractor.setDataSource(app, uri, null), displayName);
    }

    public static PcmSample decodeFile(Context context, File file, String displayName) throws IOException {
        if (context == null || file == null || !file.isFile()) throw new IOException("音色文件不存在");
        String path = file.getAbsolutePath();
        return decodeSource(extractor -> extractor.setDataSource(path), displayName);
    }

    private static PcmSample decodeSource(DataSource source, String displayName) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
        boolean started = false;
        PcmConverter converter = null;
        int sourceRate = -1;
        int channels = -1;
        int pcmEncoding = AudioFormat.ENCODING_PCM_16BIT;
        boolean inputDone = false;
        boolean outputDone = false;
        boolean truncated = false;
        long decodeStartedAt = SystemClock.elapsedRealtime();

        try {
            source.set(extractor);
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
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("音频解码已取消");
                if (SystemClock.elapsedRealtime() - decodeStartedAt > MAX_DECODE_MILLIS) {
                    throw new IOException("音频解码超时");
                }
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
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        MediaFormat outputFormat = decoder.getOutputFormat();
                        if (sourceRate <= 0) sourceRate = outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        if (channels <= 0) channels = outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        if (outputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING);
                        }
                        ByteBuffer output = decoder.getOutputBuffer(outputIndex);
                        if (output == null) throw new IOException("解码器输出缓冲区不可用");
                        if (converter == null) {
                            converter = new PcmConverter(sourceRate, channels, pcmEncoding, PcmSample.MAX_FRAMES);
                        } else if (!converter.matches(sourceRate, channels, pcmEncoding)) {
                            throw new IOException("音频在解码过程中改变了 PCM 格式");
                        }
                        converter.append(output, info.offset, info.size);
                        if (converter.full()) {
                            truncated = true;
                            outputDone = true;
                        }
                    }
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true;
                    decoder.releaseOutputBuffer(outputIndex, false);
                }
            }
            if (converter == null) throw new IOException("音频解码后没有可用 PCM 数据");
            float[][] stereo = converter.finishStereo();
            return new PcmSample(stereo[0], stereo[1], displayName, truncated);
        } catch (IOException error) {
            throw error;
        } catch (Exception error) {
            throw new IOException("无法解码该音频：" + error.getMessage(), error);
        } finally {
            if (decoder != null) {
                if (started) try { decoder.stop(); } catch (RuntimeException ignored) {}
                try { decoder.release(); } catch (RuntimeException ignored) {}
            }
            try { extractor.release(); } catch (RuntimeException ignored) {}
        }
    }
}
