package com.iqonli.ezbpm;
import org.junit.Test;
import java.nio.*;
import java.io.IOException;
import static org.junit.Assert.*;
public class PcmConverterTest {
    @Test public void pcm8IsUnsignedAndStereoIsAveraged() throws Exception {
        PcmConverter c=new PcmConverter(48000,2,PcmConverter.PCM_8,100);
        c.append(ByteBuffer.wrap(new byte[]{0,(byte)128,(byte)255,(byte)128}),0,4);
        assertArrayEquals(new float[]{-.5f,127f/256},c.finish(),.00001f);
    }
    @Test public void stereoChannelsRemainDistinctAfterResampling() throws Exception {
        ByteBuffer data = ByteBuffer.allocate(4410 * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < 4410; i++) {
            data.putShort((short) (Math.sin(i * .1) * 12000));
            data.putShort((short) (Math.cos(i * .1) * 8000));
        }
        PcmConverter converter = new PcmConverter(44100, 2, PcmConverter.PCM_16, 10000);
        converter.append(data, 0, data.capacity());
        float[][] stereo = converter.finishStereo();
        assertEquals(4800, stereo[0].length);
        assertEquals(stereo[0].length, stereo[1].length);
        assertNotEquals(stereo[0][100], stereo[1][100], 0.0001f);
    }
    @Test public void packed24PreservesNegativeSign() throws Exception {
        PcmConverter c=new PcmConverter(48000,1,PcmConverter.PCM_24,100);
        c.append(ByteBuffer.wrap(new byte[]{0,0,(byte)128,(byte)255,(byte)255,127}),0,6);
        assertArrayEquals(new float[]{-1f,8388607f/8388608},c.finish(),.000001f);
    }
    @Test public void resamplingIsIdenticalAcrossBufferBoundariesAndHasExpectedLength() throws Exception {
        ByteBuffer data=ByteBuffer.allocate(4410*2).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=0;i<4410;i++)data.putShort((short)(Math.sin(i*.1)*10000));
        PcmConverter whole=new PcmConverter(44100,1,2,10000),split=new PcmConverter(44100,1,2,10000);
        whole.append(data,0,data.capacity());
        for(int i=0;i<4410;i+=7)split.append(data,i*2,Math.min(7,4410-i)*2);
        float[] result=whole.finish();assertEquals(4800,result.length);assertArrayEquals(result,split.finish(),0);
    }
    @Test public void upsamplingAndDownsamplingEndWithCorrectFrameCount() throws Exception {
        for(int rate:new int[]{8000,16000,22050,44100,48000,96000,192000}){
            PcmConverter c=new PcmConverter(rate,1,2,PcmSample.MAX_FRAMES);
            c.append(ByteBuffer.allocate(rate/10*2),0,rate/10*2);assertEquals("rate "+rate,4800,c.finish().length);
        }
    }
    @Test public void outputCapIsEnforcedInsideLargeCodecBuffer() throws Exception {
        PcmConverter c=new PcmConverter(48000,1,2,17);c.append(ByteBuffer.allocate(48000),0,48000);
        assertTrue(c.full());assertEquals(17,c.finish().length);
    }
    @Test public void floatNanAndInfinityAreSilenced() throws Exception {
        ByteBuffer b=ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putFloat(Float.NaN).putFloat(Float.POSITIVE_INFINITY).putFloat(.5f);
        PcmConverter c=new PcmConverter(48000,1,4,100);c.append(b,0,12);assertArrayEquals(new float[]{0,0,.5f},c.finish(),0);
    }
    @Test public void corruptFormatsAndBufferBoundsAreRejected() throws Exception {
        for(int[] f:new int[][]{{0,1,2},{48000,0,2},{48000,Integer.MAX_VALUE,2},{48000,1,999}}){
            try{new PcmConverter(f[0],f[1],f[2],100);fail();}catch(IOException expected){}
        }
        PcmConverter c=new PcmConverter(48000,2,2,100);
        try{c.append(ByteBuffer.allocate(8),0,7);fail();}catch(IOException expected){}
        try{c.append(ByteBuffer.allocate(8),7,8);fail();}catch(IOException expected){}
    }
}
