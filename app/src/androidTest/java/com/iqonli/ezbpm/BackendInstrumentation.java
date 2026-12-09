package com.iqonli.ezbpm;

import android.app.Instrumentation;
import android.app.Activity;
import android.os.Bundle;
import android.net.Uri;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;

/** Exercises real framework decoding and AudioTrack on the installed APK, without touching its UI. */
public final class BackendInstrumentation extends Instrumentation {
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private static void await(BooleanSupplier done) throws Exception {
        long end=android.os.SystemClock.elapsedRealtime()+5000;
        while(!done.getAsBoolean()&&android.os.SystemClock.elapsedRealtime()<end)Thread.sleep(5);
        check(done.getAsBoolean(),"audio device transition timed out");
    }
    private File wav(int rate,int channels,int bits,int frames) throws Exception {
        File file=File.createTempFile("ezbpm-fixture-",".wav",getTargetContext().getCacheDir());
        int bytes=bits/8,length=frames*channels*bytes;
        ByteBuffer b=ByteBuffer.allocate(44+length).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes("US-ASCII")).putInt(36+length).put("WAVEfmt ".getBytes("US-ASCII"));
        b.putInt(16).putShort((short)1).putShort((short)channels).putInt(rate).putInt(rate*channels*bytes)
                .putShort((short)(channels*bytes)).putShort((short)bits).put("data".getBytes("US-ASCII")).putInt(length);
        for(int i=0;i<frames;i++)for(int c=0;c<channels;c++)b.putShort((short)(12000*Math.sin(i*2*Math.PI*1000/rate)));
        try(FileOutputStream out=new FileOutputStream(file)){out.write(b.array());}return file;
    }
    private Object field(MainActivity activity,String name) {
        try{java.lang.reflect.Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);}
        catch(ReflectiveOperationException error){throw new IllegalStateException(error);}
    }
    private void set(MainActivity activity,String name,Object value) {
        try{java.lang.reflect.Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);f.set(activity,value);}
        catch(ReflectiveOperationException error){throw new IllegalStateException(error);}
    }
    private void invoke(MainActivity activity,String name) {
        try{java.lang.reflect.Method m=MainActivity.class.getDeclaredMethod(name);m.setAccessible(true);m.invoke(activity);}
        catch(ReflectiveOperationException error){throw new IllegalStateException(error);}
    }
    private boolean uiBoolean(MainActivity activity,String name) {
        AtomicBoolean result=new AtomicBoolean();runOnMainSync(()->result.set((Boolean)field(activity,name)));return result.get();
    }
    private void tapTempoThroughRealTouch(MainActivity activity) throws Exception {
        final int[] point=new int[2];
        runOnMainSync(()->{android.view.View value=(android.view.View)field(activity,"tapValue");value.getLocationOnScreen(point);point[0]+=value.getWidth()/2;point[1]+=value.getHeight()/2;});
        for(int i=0;i<3;i++){
            long time=android.os.SystemClock.uptimeMillis();
            android.view.MotionEvent down=android.view.MotionEvent.obtain(time,time,android.view.MotionEvent.ACTION_DOWN,point[0],point[1],0);
            android.view.MotionEvent up=android.view.MotionEvent.obtain(time,time+1,android.view.MotionEvent.ACTION_UP,point[0],point[1],0);
            sendPointerSync(down);sendPointerSync(up);down.recycle();up.recycle();if(i<2)Thread.sleep(500);
        }
        runOnMainSync(()->{Double bpm=(Double)field(activity,"stableBpm");check(bpm!=null&&bpm>=100&&bpm<=130,"TAP touch tempo: "+bpm);});
        Thread.sleep(3200);runOnMainSync(()->check(field(activity,"stableBpm")==null,"idle TAP did not clear"));
    }
    private void restoredSamplesCannotRestartPausedPlayback() throws Exception {
        android.content.Intent intent=new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        MainActivity activity=(MainActivity)startActivitySync(intent);
        try{
            await(()->{AtomicBoolean ready=new AtomicBoolean();runOnMainSync(()->ready.set((Integer)field(activity,"sampleJobs")==0));return ready.get();});
            tapTempoThroughRealTouch(activity);
            runOnMainSync(()->{
                set(activity,"startPending",true);set(activity,"waitingForSamples",true);
                invoke(activity,"scheduleHotRender"); // previously left a delayed start behind
                invoke(activity,"samplesSettled");
                check(field(activity,"hotRenderTask")==null,"stale delayed start after sample restore");
            });
            await(()->uiBoolean(activity,"playing"));
            runOnMainSync(()->invoke(activity,"toggleLoopPlayback"));
            Thread.sleep(400);check(!uiBoolean(activity,"playing"),"sample completion resumed paused playback");
        }finally{runOnMainSync(activity::finish);waitForIdleSync();}
    }
    @Override public void onStart() {
        Bundle result=new Bundle();
        try {
            for(int[] f:new int[][]{{16000,1},{44100,2},{48000,1}}){
                File file=wav(f[0],f[1],16,f[0]/10);
                try{
                    PcmSample pcm=AudioSampleDecoder.decode(getTargetContext(),Uri.fromFile(file),"fixture");
                    check(Math.abs(pcm.frameCount()-4800)<=2,"decoded duration for "+f[0]);
                    float peak=0;for(float x:pcm.mono)peak=Math.max(peak,Math.abs(x));check(peak>.1f,"decoded silence");
                    PcmSampleStore.save(getTargetContext().getCacheDir(),0,pcm);
                    check(PcmSampleStore.load(getTargetContext().getCacheDir(),0,"stale").name.equals("fixture"),"cache metadata");
                }finally{file.delete();}
            }
            File corrupt=File.createTempFile("ezbpm-bad-",".wav",getTargetContext().getCacheDir());
            try{try{AudioSampleDecoder.decode(getTargetContext(),Uri.fromFile(corrupt),"bad");throw new AssertionError("corrupt audio accepted");}catch(IOException expected){}}finally{corrupt.delete();}
            AtomicInteger played=new AtomicInteger(),paused=new AtomicInteger(),flushed=new AtomicInteger(),closed=new AtomicInteger();
            AtomicReference<String> error=new AtomicReference<>();
            LoopPlaybackEngine engine=new LoopPlaybackEngine(()->{
                LoopAudioPlayer.Device device=new LoopAudioPlayer.Device();
                return new LoopPlaybackEngine.Sink(){
                    public void play(){device.play();played.incrementAndGet();}
                    public void pause(){device.pause();paused.incrementAndGet();}
                    public void flush(){device.flush();flushed.incrementAndGet();}
                    public int write(short[] d,int o,int n){return device.write(d,o,n);}
                    public void close(){device.close();closed.incrementAndGet();}
                };
            },error::set);
            PcmSample[] bank=BuiltInSamples.createBank();
            DrumLoopRenderer.RenderedLoop loop=DrumLoopRenderer.render(Arrays.asList(
                new DrumLoopRenderer.Card(true,0,false,null,null,null,null),
                new DrumLoopRenderer.Card(false,0,false,"ms","50","1","1")),bank);
            try{
                engine.start(loop);await(()->played.get()>0||error.get()!=null);check(error.get()==null,"AudioTrack start: "+error.get());
                Thread.sleep(100);engine.pause();await(()->paused.get()==1);
                engine.updateLoop(loop);await(()->flushed.get()==1);engine.resume();await(()->played.get()==2);
                engine.updateLoop(loop);Thread.sleep(150);check(flushed.get()==1,"running update unexpectedly flushed");
            }finally{engine.release();await(()->closed.get()==1);}
            check(error.get()==null,"AudioTrack failure: "+error.get());
            restoredSamplesCannotRestartPausedPlayback();
            result.putString("stream","BACKEND_NATIVE_OK: WAV decoding 16/44.1/48 kHz, corrupt input, cache, real AudioTrack play/pause/flush/resume/update/release, Activity sample-restore/pause race, real-touch TAP and idle expiry\n");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable failure){
            StringWriter trace=new StringWriter();failure.printStackTrace(new PrintWriter(trace));result.putString("stream",trace.toString());finish(Activity.RESULT_CANCELED,result);
        }
    }
}
