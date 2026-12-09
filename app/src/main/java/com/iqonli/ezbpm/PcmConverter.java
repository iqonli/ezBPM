package com.iqonli.ezbpm;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** Bounded streaming PCM conversion. Memory depends on the 48 kHz output limit, not source rate. */
public final class PcmConverter {
    // Android AudioFormat PCM encoding IDs, kept here so conversion can be tested on a JVM.
    public static final int PCM_16 = 2, PCM_8 = 3, PCM_FLOAT = 4, PCM_24 = 21, PCM_32 = 22;
    private final int rate, channels, encoding, bytesPerFrame, limit;
    private float[] output = new float[8192];
    private int size;
    private long inputFrames, nextOutput;
    private float previous;
    public PcmConverter(int rate, int channels, int encoding, int limit) throws IOException {
        if(rate < 1000 || rate > 768000 || channels < 1 || channels > 32 || limit < 1 || limit > PcmSample.MAX_FRAMES)
            throw new IOException("音频采样率、声道数或长度无效");
        int bytes = encoding == PCM_8 ? 1 : encoding == PCM_16 ? 2 : encoding == PCM_24 ? 3 : (encoding == PCM_FLOAT || encoding == PCM_32) ? 4 : 0;
        if(bytes == 0) throw new IOException("暂不支持该 PCM 编码：" + encoding);
        this.rate=rate; this.channels=channels; this.encoding=encoding; this.limit=limit; bytesPerFrame=bytes*channels;
    }
    public boolean matches(int rate,int channels,int encoding) { return this.rate==rate && this.channels==channels && this.encoding==encoding; }
    public void append(ByteBuffer source,int offset,int length) throws IOException {
        if(offset<0 || length<0 || offset>source.capacity()-length || length%bytesPerFrame!=0) throw new IOException("解码器返回了损坏的 PCM 缓冲区");
        ByteBuffer data=source.duplicate().order(ByteOrder.LITTLE_ENDIAN);data.clear();data.position(offset);data.limit(offset+length);
        while(data.remaining()>=bytesPerFrame && size<limit) {
            if(Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("音频解码已取消");
            double sum=0;
            for(int c=0;c<channels;c++) {
                float value;
                switch(encoding) {
                    case PCM_FLOAT:value=data.getFloat();break;
                    case PCM_8:value=((data.get()&255)-128)/128f;break;
                    case PCM_16:value=data.getShort()/32768f;break;
                    case PCM_24:
                        int bits=(data.get()&255)|((data.get()&255)<<8)|(data.get()<<16);value=bits/8388608f;break;
                    default:value=data.getInt()/2147483648f;
                }
                sum+=Float.isFinite(value)?Math.max(-1f,Math.min(1f,value)):0;
            }
            float sample=(float)(sum/channels);
            while(size<limit && nextOutput*(double)rate/PcmSample.SAMPLE_RATE<=inputFrames) {
                double position=nextOutput*(double)rate/PcmSample.SAMPLE_RATE;
                float value=inputFrames==0?sample:previous+(sample-previous)*(float)(position-(inputFrames-1));
                add(value);nextOutput++;
            }
            previous=sample;inputFrames++;
        }
    }
    private void add(float value) {
        if(size==output.length) output=Arrays.copyOf(output,Math.min(limit,output.length*2));
        output[size++]=value;
    }
    public boolean full() { return size>=limit; }
    public float[] finish() throws IOException {
        if(inputFrames==0) throw new IOException("音频解码后没有可用 PCM 数据");
        int expected=(int)Math.min(limit,Math.round(inputFrames*(double)PcmSample.SAMPLE_RATE/rate));
        while(size<Math.max(1,expected)) add(previous);
        return Arrays.copyOf(output,size);
    }
}
