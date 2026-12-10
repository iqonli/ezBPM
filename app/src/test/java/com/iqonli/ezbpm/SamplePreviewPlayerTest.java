package com.iqonli.ezbpm;

import org.junit.Test;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import static org.junit.Assert.*;

public class SamplePreviewPlayerTest {
    @Test public void staticTrackCanReceiveDataBeforeItIsReadyToPlay() {
        assertTrue(SamplePreviewPlayer.acceptsStaticState(2));
        assertTrue(SamplePreviewPlayer.acceptsStaticState(1));
        assertFalse(SamplePreviewPlayer.acceptsStaticState(0));
    }

    private static class FakeTrack implements SamplePreviewPlayer.Track {
        volatile float gain;
        @Override public void setVolume(float value) { gain = value; }
        final AtomicInteger written = new AtomicInteger();
        volatile boolean started, stopped, released, writtenBeforeStart, allowComplete;
        final int maxWrite, forcedError;
        volatile short[] firstBlock;
        FakeTrack(int maxWrite,int forcedError,boolean allowComplete) {
            this.maxWrite=maxWrite;this.forcedError=forcedError;this.allowComplete=allowComplete;
        }
        @Override public boolean isInitialized(){return true;}
        @Override public int write(short[] data,int offset,int size){
            if(stopped)return -6;
            if(forcedError<0)return forcedError;
            if(firstBlock==null)firstBlock=java.util.Arrays.copyOfRange(data,offset,offset+Math.min(size,8));
            int count=Math.min(size,maxWrite);written.addAndGet(count);return count;
        }
        @Override public void play(){writtenBeforeStart=written.get()>0;started=true;}
        @Override public void stop(){stopped=true;allowComplete=true;}
        @Override public long playbackHeadFrames(){return started&&allowComplete?written.get()/2L:0L;}
        @Override public int capacityFrames(){return 1_000_000;}
        @Override public void release(){released=true;}
    }
    private static final class FakeFactory implements SamplePreviewPlayer.TrackFactory {
        final List<FakeTrack> tracks=new CopyOnWriteArrayList<>();
        volatile int maxWrite=Integer.MAX_VALUE,forcedError;
        volatile boolean autoComplete=true;
        @Override public SamplePreviewPlayer.Track create(int bufferBytes){
            assertTrue(bufferBytes>0);
            FakeTrack track=new FakeTrack(maxWrite,forcedError,autoComplete);tracks.add(track);return track;
        }
    }
    private static final class FakeRuntime implements SamplePreviewPlayer.PlaybackRuntime {
        @Override public void setAudioThreadPriority(){}
        @Override public long elapsedRealtime(){return System.nanoTime()/1_000_000L;}
        @Override public void sleep(long milliseconds)throws InterruptedException{Thread.sleep(milliseconds);}
    }
    private static PcmSample sample(int frames){
        float[] pcm=new float[frames];for(int i=0;i<frames;i++)pcm[i]=(float)Math.sin(i*.1);
        return new PcmSample(pcm,"test");
    }
    private static void await(BooleanSupplier condition)throws Exception{
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
        while(!condition.getAsBoolean()&&System.nanoTime()<deadline)Thread.sleep(2L);
        assertTrue("condition timed out",condition.getAsBoolean());
    }

    @Test public void shortSamplesAreWrittenBeforeStaticTrackStarts()throws Exception{
        FakeFactory factory=new FakeFactory();factory.maxWrite=17;
        SamplePreviewPlayer player=new SamplePreviewPlayer(factory,new FakeRuntime());
        try{
            player.play(sample(48));
            await(()->!player.isPlaying());
            FakeTrack track=factory.tracks.get(0);
            assertTrue(track.started);assertTrue(track.writtenBeforeStart);assertEquals(96,track.written.get());assertTrue(track.stopped);
        }finally{player.release();}
    }

    @Test public void stereoPreviewWritesLeftAndRightIndependently()throws Exception{
        FakeFactory factory=new FakeFactory();
        SamplePreviewPlayer player=new SamplePreviewPlayer(factory,new FakeRuntime());
        try{
            player.play(new PcmSample(new float[]{.25f,.25f},new float[]{-.5f,-.5f},"stereo"));
            await(()->!player.isPlaying());
            short[] pcm=factory.tracks.get(0).firstBlock;
            assertNotNull(pcm);assertEquals(8192,pcm[0],1);assertEquals(-16384,pcm[1],1);
        }finally{player.release();}
    }

    @Test public void repeatedAuditionsOverlapInsteadOfStoppingTheFirst()throws Exception{
        FakeFactory factory=new FakeFactory();factory.autoComplete=false;
        SamplePreviewPlayer player=new SamplePreviewPlayer(factory,new FakeRuntime());
        try{
            player.play(sample(PcmSample.SAMPLE_RATE*2));
            await(()->factory.tracks.size()==1&&factory.tracks.get(0).started);
            player.play(sample(64));
            await(()->factory.tracks.size()==2&&factory.tracks.get(1).started);
            assertFalse(factory.tracks.get(0).stopped);assertFalse(factory.tracks.get(0).released);
            assertFalse(factory.tracks.get(1).stopped);assertEquals(128,factory.tracks.get(1).written.get());
            factory.tracks.get(0).allowComplete=true;factory.tracks.get(1).allowComplete=true;
            await(()->!player.isPlaying());
        }finally{player.release();}
    }

    @Test public void stopCancelsEveryAuditionAndReleaseRejectsNewOnes()throws Exception{
        FakeFactory factory=new FakeFactory();factory.autoComplete=false;
        SamplePreviewPlayer player=new SamplePreviewPlayer(factory,new FakeRuntime());
        player.play(sample(PcmSample.SAMPLE_RATE*2));
        await(()->factory.tracks.size()==1&&factory.tracks.get(0).started);
        player.play(sample(PcmSample.SAMPLE_RATE*2));
        await(()->factory.tracks.size()==2&&factory.tracks.get(1).started);
        player.stop();
        await(()->!player.isPlaying());
        assertTrue(factory.tracks.get(0).stopped);assertTrue(factory.tracks.get(1).stopped);
        player.release();await(()->factory.tracks.get(0).released&&factory.tracks.get(1).released);player.play(sample(48));Thread.sleep(20L);assertEquals(2,factory.tracks.size());
    }

    @Test public void audioTrackWriteErrorsAreReported()throws Exception{
        FakeFactory factory=new FakeFactory();factory.forcedError=-6;
        java.util.concurrent.atomic.AtomicReference<String> error=new java.util.concurrent.atomic.AtomicReference<>();
        SamplePreviewPlayer player=new SamplePreviewPlayer(factory,new FakeRuntime(),error::set);
        try{player.play(sample(48));await(()->error.get()!=null);assertTrue(error.get().contains("-6"));}
        finally{player.release();}
    }
    @Test public void auditionUsesGainWithoutChangingPcm() throws Exception {
        FakeFactory factory = new FakeFactory(); factory.autoComplete = false;
        SamplePreviewPlayer player = new SamplePreviewPlayer(factory, new FakeRuntime());
        try {
            PcmSample sample = sample(960); player.play(sample, .25f);
            await(() -> !factory.tracks.isEmpty() && factory.tracks.get(0).started);
            assertEquals(.25f, factory.tracks.get(0).gain, 0f);
            player.setGain(sample, .5f); assertEquals(.5f, factory.tracks.get(0).gain, 0f);
        } finally { player.release(); }
    }
}

