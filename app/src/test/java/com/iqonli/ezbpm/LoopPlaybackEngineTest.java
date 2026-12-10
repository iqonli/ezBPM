package com.iqonli.ezbpm;

import org.junit.Test;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import static org.junit.Assert.*;

public class LoopPlaybackEngineTest {
    private static DrumLoopRenderer.RenderedLoop loop(float level) {
        PcmSample[] bank=new PcmSample[8];float[] pcm=new float[960];
        for(int i=0;i<pcm.length;i++)pcm[i]=level+(i%13)*.001f;
        Arrays.fill(bank,new PcmSample(pcm,"test"));
        return DrumLoopRenderer.render(Arrays.asList(new DrumLoopRenderer.Card(true,0,false,null,null,null,null),
                new DrumLoopRenderer.Card(false,0,false,"ms","20","1","1")),bank);
    }
    private static short at(DrumLoopRenderer.RenderedLoop loop,int sample) { return (short)Math.round(loop.mono[(sample/2)%loop.frameCount]*32767f); }
    private static void until(BooleanSupplier condition) throws Exception {
        long end=System.nanoTime()+3_000_000_000L;
        while(!condition.getAsBoolean() && System.nanoTime()<end)Thread.sleep(1);
        assertTrue("worker condition timed out",condition.getAsBoolean());
    }
    private static final class Fake implements LoopPlaybackEngine.Sink {
        final ArrayList<Short> output=new ArrayList<>();
        int budget,plays,pauses,flushes,closes,ownerViolations;long owner;volatile long headFrames;
        boolean fail,paused=true; // newly opened device is stopped, not playing
        private void owner(){long id=Thread.currentThread().getId();if(owner==0)owner=id;else if(owner!=id)ownerViolations++;}
        public synchronized void grant(int n){budget+=n;}
        public synchronized int count(){return output.size();}
        public synchronized short get(int n){return output.get(n);}
        public synchronized boolean stopped(){return paused;}
        public synchronized int closed(){return closes;}
        public synchronized int flushed(){return flushes;}
        @Override public synchronized void play(){owner();plays++;paused=false;}
        @Override public synchronized void pause(){owner();pauses++;paused=true;}
        @Override public synchronized void flush(){owner();assertTrue(paused);flushes++;}
        @Override public synchronized int write(short[] data,int offset,int count){
            owner();assertFalse(paused);
            if(fail)return -6;
            int accepted=Math.min(3,Math.min(count,budget)); // deliberately odd stereo short writes
            for(int i=0;i<accepted;i++)output.add(data[offset+i]);budget-=accepted;return accepted;
        }
        @Override public synchronized long playbackHeadFrames(){return headFrames;}
        @Override public synchronized void close(){owner();closes++;}
    }
    @Test public void partialWritesAndBackpressureDoNotLoseOrRepeatAnyStereoSamples() throws Exception {
        Fake sink=new Fake();LoopPlaybackEngine engine=new LoopPlaybackEngine(()->sink,null);
        DrumLoopRenderer.RenderedLoop audio=loop(.1f);
        try {
            engine.start(audio);sink.grant(4101);until(()->sink.count()==4101);
            for(int i=0;i<4101;i++)assertEquals("sample "+i,at(audio,i),sink.get(i));
            assertEquals(0,sink.ownerViolations);
        } finally {engine.release();until(()->sink.closed()==1);}
    }
    @Test public void uneditedPauseRetainsPartiallyWrittenChunkWithoutFlushing() throws Exception {
        Fake sink=new Fake();LoopPlaybackEngine engine=new LoopPlaybackEngine(()->sink,null);DrumLoopRenderer.RenderedLoop audio=loop(.1f);
        try {
            engine.start(audio);sink.grant(101);until(()->sink.count()==101);
            engine.pause();until(sink::stopped);sink.grant(100);
            Thread.sleep(25);assertEquals(101,sink.count());assertEquals(0,sink.flushed());
            engine.resume();until(()->sink.count()==201);
            for(int i=0;i<201;i++)assertEquals(at(audio,i),sink.get(i));
        } finally {engine.release();until(()->sink.closed()==1);}
    }
    @Test public void replacementWaitsForExactOldLoopBoundaryEvenOnAnOddShortWrite() throws Exception {
        Fake sink=new Fake();LoopPlaybackEngine engine=new LoopPlaybackEngine(()->sink,null);
        DrumLoopRenderer.RenderedLoop old=loop(.1f),next=loop(.3f);
        try {
            engine.start(old);sink.grant(1917);until(()->sink.count()==1917);
            engine.updateLoop(next);sink.grant(23);until(()->sink.count()==1940);
            for(int i=0;i<1920;i++)assertEquals(at(old,i),sink.get(i));
            for(int i=1920;i<1940;i++)assertEquals(at(next,i-1920),sink.get(i));
        } finally {engine.release();until(()->sink.closed()==1);}
    }
    @Test public void editedPauseFlushesOnceAndStartsNewLoopAtItsFirstSample() throws Exception {
        Fake sink=new Fake();LoopPlaybackEngine engine=new LoopPlaybackEngine(()->sink,null);DrumLoopRenderer.RenderedLoop next=loop(.4f);
        try {
            engine.start(loop(.1f));sink.grant(101);until(()->sink.count()==101);
            engine.pause();until(sink::stopped);engine.updateLoop(next);
            until(()->sink.flushed()==1);engine.resume();sink.grant(17);until(()->sink.count()==118);
            for(int i=101;i<118;i++)assertEquals(at(next,i-101),sink.get(i));
            assertEquals(0,sink.ownerViolations);
        } finally {engine.release();until(()->sink.closed()==1);}
    }
    @Test public void playbackPositionFollowsConsumedFramesAndSwitchesLoopVersionAtBoundary() throws Exception {
        Fake sink=new Fake();LoopPlaybackEngine engine=new LoopPlaybackEngine(()->sink,null);
        DrumLoopRenderer.RenderedLoop oldLoop=loop(.1f),newLoop=loop(.3f);
        try{
            engine.start(oldLoop);
            until(()->!sink.stopped());
            sink.headFrames=123;
            LoopPlaybackEngine.PlaybackPosition first=engine.getPlaybackPosition();
            assertSame(oldLoop,first.loop);assertEquals(123,first.frame);
            sink.grant(1917);until(()->sink.count()==1917);
            engine.updateLoop(newLoop);sink.grant(3);until(()->sink.count()==1920);
            sink.headFrames=960;
            until(()->{LoopPlaybackEngine.PlaybackPosition p=engine.getPlaybackPosition();return p!=null&&p.loop==newLoop;});
            LoopPlaybackEngine.PlaybackPosition switched=engine.getPlaybackPosition();
            assertSame(newLoop,switched.loop);assertEquals(0,switched.frame);
        }finally{engine.release();until(()->sink.closed()==1);}
    }

    @Test public void releaseDuringInitializationStillClosesTheDeviceWithoutPlaying() throws Exception {
        CountDownLatch entering=new CountDownLatch(1),gate=new CountDownLatch(1);Fake sink=new Fake();
        LoopPlaybackEngine engine=new LoopPlaybackEngine(()->{
            entering.countDown();boolean interrupted=false;
            while(true)try{gate.await();break;}catch(InterruptedException e){interrupted=true;}
            if(interrupted)Thread.currentThread().interrupt();return sink;
        },null);
        engine.start(loop(.1f));entering.await();engine.release();gate.countDown();until(()->sink.closed()==1);
        assertEquals(0,sink.plays);assertFalse(engine.isRunning());
        try{engine.start(loop(.1f));fail();}catch(IllegalStateException expected){}
    }
    @Test public void stopClosesCurrentTrackAndAllowsAFullRestart() throws Exception {
        Fake first = new Fake(), second = new Fake();
        java.util.concurrent.atomic.AtomicInteger opens = new java.util.concurrent.atomic.AtomicInteger();
        LoopPlaybackEngine engine = new LoopPlaybackEngine(() -> opens.getAndIncrement() == 0 ? first : second, null);
        try {
            engine.start(loop(.1f));
            first.grant(100);
            until(() -> first.count() == 100);
            engine.stop();
            until(() -> first.closed() == 1);
            assertFalse(engine.isRunning());
            engine.start(loop(.4f));
            second.grant(20);
            until(() -> second.count() == 20);
            for (int i = 0; i < 20; i++) assertEquals(at(loop(.4f), i), second.get(i));
        } finally {
            engine.release();
            until(() -> second.closed() == 1);
        }
    }

    @Test public void deviceFailureStopsWorkerClosesSinkAndReportsError() throws Exception {
        Fake sink=new Fake();sink.fail=true;AtomicReference<String> error=new AtomicReference<>();
        LoopPlaybackEngine engine=new LoopPlaybackEngine(()->sink,error::set);
        engine.start(loop(.1f));until(()->error.get()!=null);assertFalse(engine.isRunning());assertEquals(1,sink.closed());engine.release();
    }
    @Test public void rapidConcurrentControlsNeverOperateDeviceFromCallingThread() throws Exception {
        Fake sink=new Fake();LoopPlaybackEngine engine=new LoopPlaybackEngine(()->sink,null);DrumLoopRenderer.RenderedLoop audio=loop(.1f);
        try {
            engine.start(audio);sink.grant(10000);
            Thread t=new Thread(()->{for(int i=0;i<500;i++){engine.pause();engine.updateLoop(audio);engine.resume();}});
            t.start();t.join();engine.resume();until(()->sink.count()>0);assertEquals(0,sink.ownerViolations);
        } finally {engine.release();until(()->sink.closed()==1);}
    }
    @Test public void changingGainAffectsCurrentLongLoopWithoutReplacingItsTimeline() throws Exception {
        float[] pcm = new float[48000]; Arrays.fill(pcm, .2f);
        PcmSample[] bank = {new PcmSample(pcm, "long")};
        DrumLoopRenderer.RenderedLoop audio = DrumLoopRenderer.render(Collections.singletonList(
                new DrumLoopRenderer.Card(1, true, Collections.singletonList(0), true, false, null, null, null, null)), bank);
        Fake sink = new Fake(); LoopPlaybackEngine engine = new LoopPlaybackEngine(() -> sink, null);
        try {
            engine.start(audio); sink.grant(960); until(() -> sink.count() == 960);
            float[] gains = {0f}; engine.setSampleGains(gains); gains[0] = 1f;
            sink.grant(2880); until(() -> sink.count() == 3840);
            for (int j = 2880; j < 3840; j++) assertEquals(0, sink.get(j));
            assertTrue(sink.get(0) > 0);
            assertSame(audio, engine.getPlaybackPosition().loop);
            assertEquals(0, sink.flushed()); assertEquals(0, sink.ownerViolations);
        } finally { engine.release(); until(() -> sink.closed() == 1); }
    }
}

