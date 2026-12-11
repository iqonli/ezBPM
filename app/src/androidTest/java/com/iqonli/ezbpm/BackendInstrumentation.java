package com.iqonli.ezbpm;

import android.app.Instrumentation;
import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import android.graphics.Color;
import android.graphics.drawable.ClipDrawable;
import androidx.recyclerview.widget.RecyclerView;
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
        runOnMainSync(()->{
            TextView[] tabs=(TextView[])field(activity,"tabs");
            ((View)tabs[0].getParent()).performClick();
        });
        await(()->{
            AtomicBoolean ready=new AtomicBoolean();
            runOnMainSync(()->{
                View surface=findDescription(activity.getWindow().getDecorView(),"点击测速区域");
                ready.set(surface!=null&&surface.isShown()&&surface.getWidth()>0&&surface.getHeight()>0);
            });
            return ready.get();
        });
        final int[] point=new int[2];
        runOnMainSync(()->{
            View surface=findDescription(activity.getWindow().getDecorView(),"点击测速区域");
            surface.getLocationOnScreen(point);
            point[0]+=surface.getWidth()/2;point[1]+=surface.getHeight()/2;
        });
        for(int i=0;i<3;i++){
            long downTime=android.os.SystemClock.uptimeMillis();
            android.view.MotionEvent down=android.view.MotionEvent.obtain(downTime,downTime,android.view.MotionEvent.ACTION_DOWN,point[0],point[1],0);
            sendPointerSync(down);down.recycle();
            long upTime=Math.max(downTime+1,android.os.SystemClock.uptimeMillis());
            android.view.MotionEvent up=android.view.MotionEvent.obtain(downTime,upTime,android.view.MotionEvent.ACTION_UP,point[0],point[1],0);
            sendPointerSync(up);up.recycle();
            if(i<2)Thread.sleep(500);
        }
        runOnMainSync(()->{
            Double bpm=(Double)field(activity,"stableBpm");
            check(bpm!=null&&bpm>=100&&bpm<=130,"TAP touch tempo: "+bpm);
            check(Math.abs((Double)field(activity,"displayBpm")-bpm)<0.001,
                    "initial display differs from raw 1x BPM");
            View twice=findTextView(activity.getWindow().getDecorView(),"× 2");
            View half=findTextView(activity.getWindow().getDecorView(),"× 0.5");
            check(twice!=null&&half!=null,"display scale controls missing");
            twice.performClick();
            check(Math.abs((Double)field(activity,"displayBpm")-bpm*2)<0.001,
                    "×2 did not scale the displayed BPM");
            twice.performClick();
            check(Math.abs((Double)field(activity,"displayBpm")-bpm*4)<0.001,
                    "repeated ×2 did not compound on the display value");
            half.performClick();
            check(Math.abs((Double)field(activity,"displayBpm")-bpm*2)<0.001,
                    "×0.5 did not scale the current display value");
            check(Math.abs((Double)field(activity,"stableBpm")-bpm)<0.001,
                    "display scaling modified the raw engine result");
        });
        Thread.sleep(500);
        runOnMainSync(()->{
            View surface=findDescription(activity.getWindow().getDecorView(),"点击测速区域");
            check(surface!=null,"TAP surface missing for 1x reset check");
            surface.performClick();
            Double raw=(Double)field(activity,"stableBpm");
            Double shown=(Double)field(activity,"displayBpm");
            check(raw!=null&&shown!=null&&Math.abs(shown-raw)<0.001,
                    "next TAP did not restore the unscaled BPM");
        });
        Thread.sleep(3200);
        runOnMainSync(()->{
            Double bpm=(Double)field(activity,"stableBpm");
            check(bpm!=null&&bpm>=100&&bpm<=130,
                    "idle period unexpectedly cleared the TAP readout: "+bpm);
        });
    }

    private Object member(Object target,String name) {
        try{java.lang.reflect.Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
        catch(ReflectiveOperationException error){throw new IllegalStateException(error);}
    }
    private void setMember(Object target,String name,Object value) {
        try{java.lang.reflect.Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);f.set(target,value);}
        catch(ReflectiveOperationException error){throw new IllegalStateException(error);}
    }
    private Object invokeArg(MainActivity activity,String name,Class<?> parameter,Object value) {
        try{java.lang.reflect.Method m=MainActivity.class.getDeclaredMethod(name,parameter);m.setAccessible(true);return m.invoke(activity,value);}
        catch(ReflectiveOperationException error){throw new IllegalStateException(error);}
    }
    private View findTextView(View root,String text) {
        if(root instanceof TextView && text.contentEquals(((TextView)root).getText()))return root;
        if(root instanceof ViewGroup){
            ViewGroup group=(ViewGroup)root;
            for(int i=0;i<group.getChildCount();i++){
                View found=findTextView(group.getChildAt(i),text);
                if(found!=null)return found;
            }
        }
        return null;
    }
    private View findDescription(View root,String description) {
        if(description.equals(root.getContentDescription()))return root;
        if(root instanceof ViewGroup){
            ViewGroup group=(ViewGroup)root;
            for(int i=0;i<group.getChildCount();i++){View found=findDescription(group.getChildAt(i),description);if(found!=null)return found;}
        }
        return null;
    }
    private void verifyDefaultsMemoryAuditionAndReset() throws Exception {
        android.content.Intent intent=new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        MainActivity first=(MainActivity)startActivitySync(intent);
        try{
            await(()->{AtomicBoolean ready=new AtomicBoolean();runOnMainSync(()->ready.set((Integer)field(first,"sampleJobs")==0));return ready.get();});
            runOnMainSync(()->{
                java.util.List<?> cards=(java.util.List<?>)field(first,"cards");
                check(cards.size()==3,"first-install loop must contain SET, PLAY and WAIT");
                Object variable=cards.get(0),play=cards.get(1),wait=cards.get(2);
                check((Boolean)member(variable,"set")&&"var1".equals(member(variable,"name"))&&"120".equals(member(variable,"value")),"default SET var1=120");
                check((Boolean)member(play,"vibration"),"default PLAY must vibrate");
                check((Boolean)member(play,"play")&&member(play,"samples").equals(Collections.singletonList(0))&&!(Boolean)member(play,"block"),"default PLAY 1/AWAIT");
                check(!(Boolean)member(wait,"play")&&"BPM".equals(member(wait,"unit"))&&"var1".equals(member(wait,"value"))
                        &&"1".equals(member(wait,"numerator"))&&"1".equals(member(wait,"denominator")),"default WAIT 120 BPM 1/1");
                Object playMemory=invokeArg(first,"createCard",boolean.class,true);
                setMember(playMemory,"samples",new ArrayList<>(Collections.singletonList(4)));setMember(playMemory,"block",true);
                invokeArg(first,"rememberCard",playMemory.getClass(),playMemory);
                Object waitMemory=invokeArg(first,"createCard",boolean.class,false);
                setMember(waitMemory,"unit","ms");setMember(waitMemory,"value","275");
                setMember(waitMemory,"numerator","0.66");setMember(waitMemory,"denominator","1");
                invokeArg(first,"rememberCard",waitMemory.getClass(),waitMemory);
                invoke(first,"saveProjectNow");
            });
        }finally{runOnMainSync(first::finish);waitForIdleSync();}

        MainActivity restored=(MainActivity)startActivitySync(intent);
        try{
            await(()->{AtomicBoolean ready=new AtomicBoolean();runOnMainSync(()->ready.set((Integer)field(restored,"sampleJobs")==0));return ready.get();});
            runOnMainSync(()->{
                Object play=invokeArg(restored,"createCard",boolean.class,true);
                check(member(play,"samples").equals(Collections.singletonList(4))&&(Boolean)member(play,"block"),"PLAY memory did not persist");
                Object wait=invokeArg(restored,"createCard",boolean.class,false);
                check("ms".equals(member(wait,"unit"))&&"275".equals(member(wait,"value"))
                        &&"0.66".equals(member(wait,"numerator"))&&"1".equals(member(wait,"denominator")),"WAIT memory did not persist");
                set(restored,"playMemory",null);set(restored,"waitMemory",null);invoke(restored,"saveProjectNow");
                TextView[] tabs=(TextView[])field(restored,"tabs");((View)tabs[1].getParent()).performClick();
            });
            AtomicReference<View> choice=new AtomicReference<>();
            runOnMainSync(()->choice.set(findDescription(restored.getWindow().getDecorView(),"PLAY Sample 2")));
            check(choice.get()!=null,"PLAY sample selector accessibility");
            runOnMainSync(()->choice.get().performClick());
            SamplePreviewPlayer preview=(SamplePreviewPlayer)field(restored,"previewPlayer");
            await(preview::isPlaying);
            Button transport=(Button)field(restored,"playButton");
            runOnMainSync(transport::performClick);
            await(()->!preview.isPlaying());
            check(!uiBoolean(restored,"playing"),"transport click should stop an audition without unexpectedly starting the loop");
            runOnMainSync(transport::performClick);
            await(()->uiBoolean(restored,"playing"));
            Button[] bankButtons=(Button[])field(restored,"sampleButtons");
            AtomicReference<String> meterState=new AtomicReference<>("not sampled");
            try {
                await(()->{
                    AtomicBoolean changed=new AtomicBoolean();
                    runOnMainSync(()->{
                        invoke(restored,"updatePlaybackVisuals");
                        int color=bankButtons[1].getBackgroundTintList().getDefaultColor();
                        float[] levels=(float[])field(restored,"sampleLevels");
                        LoopPlaybackEngine.PlaybackPosition position=((LoopAudioPlayer)field(restored,"loopPlayer")).getPlaybackPosition();
                        meterState.set("color="+Color.red(color)+", level1="+levels[1]+", position="+(position==null?"null":position.frame+"/"+position.loop.frameCount));
                        changed.set(Color.red(color)<238);
                    });
                    return changed.get();
                });
            } catch (AssertionError error) {
                throw new AssertionError("actual PCM meter did not darken sample 1: "+meterState.get(),error);
            }
            runOnMainSync(()->{
                set(restored,"locked",true);
                invoke(restored,"updateSampleButtonInteraction");
                int bg=bankButtons[1].getBackgroundTintList().getDefaultColor();
                int expected=Color.rgb(255-Color.red(bg),255-Color.green(bg),255-Color.blue(bg));
                check(bankButtons[1].isEnabled(),"locked meter sample must retain full text rendering");
                check(!bankButtons[1].isClickable()&&!bankButtons[1].isLongClickable(),"locked sample bank must reject input");
                check(bankButtons[1].getCurrentTextColor()==expected,"locked sample meter text must be background inverse");
                set(restored,"locked",false);
                invoke(restored,"updateSampleButtonInteraction");
                Object list=field(restored,"list");
                RecyclerView recycler=(RecyclerView)list;
                RecyclerView.ViewHolder holder=recycler.findViewHolderForAdapterPosition(1);
                check(holder!=null,"first card holder missing");
                ClipDrawable fill=(ClipDrawable)member(holder,"progressFill");
                check(fill.getLevel()>0,"card handle progress did not follow AudioTrack");
                transport.performClick();
                String[] names=(String[])field(restored,"samples");names[0]="Custom";
                ((boolean[])field(restored,"sampleBuiltIn"))[0]=false;
                ((File[])field(restored,"sampleSourceFiles"))[0]=null;
                PcmSample[] samples=(PcmSample[])field(restored,"pcmSamples");
                PcmSample custom=new PcmSample(new float[]{.2f,.3f,.4f},"Custom");samples[0]=custom;
                try{PcmSampleStore.save(restored.getFilesDir(),0,custom);}catch(Exception error){throw new IllegalStateException(error);}
                check(bankButtons[0].performLongClick(),"top sample long-press reset listener missing");
            });
            await(()->{
                try {
                    AtomicBoolean ready = new AtomicBoolean();
                    runOnMainSync(() -> ready.set((Integer)field(restored,"sampleJobs")==0
                            && ((File[])field(restored,"sampleSourceFiles"))[0] != null));
                    return PcmSampleStore.load(restored.getFilesDir(),0,"unused")==null && ready.get();
                } catch(IOException error) { return false; }
            });
            runOnMainSync(()->{
                check("Kick".equals(((String[])field(restored,"samples"))[0]),"long press did not restore built-in name");
                check("Kick".equals(((PcmSample[])field(restored,"pcmSamples"))[0].name),"long press did not restore built-in PCM");
                check(((File[])field(restored,"sampleSourceFiles"))[0].getName().endsWith(".ogg"),
                        "Kick was not retained as its original Ogg source");
                PcmSample kick = ((PcmSample[])field(restored,"pcmSamples"))[0];
                boolean stereoDiffers = false;
                for (int i = 0; i < kick.frameCount(); i++) {
                    if (Math.abs(kick.left[i] - kick.right[i]) > 0.00001f) { stereoDiffers = true; break; }
                }
                check(stereoDiffers, "original stereo Kick was downmixed");
                check(((String[])field(restored,"sampleUris"))[0]==null,"long press retained imported URI");
            });
        }finally{runOnMainSync(restored::finish);waitForIdleSync();}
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
            File kickSource = BuiltInSamples.materialize(getTargetContext(), 0);
            File clapSource = BuiltInSamples.materialize(getTargetContext(), 1);
            check(kickSource.getName().endsWith(".ogg"), "Kick source must remain Ogg");
            check(clapSource.getName().endsWith(".wav"), "Clap source must remain WAV");
            PcmSample[] bank=BuiltInSamples.loadBank(getTargetContext());
            check(bank.length == 8 && bank[0].frameCount() > 0 && bank[7].frameCount() > 0,
                    "original sample bank did not decode");
            boolean kickStereo = false;
            for (int i = 0; i < bank[0].frameCount(); i++) {
                if (Math.abs(bank[0].left[i] - bank[0].right[i]) > 0.00001f) { kickStereo = true; break; }
            }
            check(kickStereo, "original Kick channels were not preserved");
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
            verifyDefaultsMemoryAuditionAndReset();
            restoredSamplesCannotRestartPausedPlayback();
            new EditorChecks(this).run();
            result.putString("stream","BACKEND_NATIVE_OK: original WAV/Ogg sample extraction, stereo decode/mix/preview, PCM cache, AudioTrack loop and one-shot preview, TAP, 16-point Normal/Swing, default loop, independent persistent card memories, long-press sample reset, PCM meter, card progress and sample-restore/pause race; blur commits, SET persistence, selection toggle/whole-card taps, batch selection retention, native ActionBar, SLIDE expression/gesture undo/restore and error dialogs\n");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable failure){
            StringWriter trace=new StringWriter();failure.printStackTrace(new PrintWriter(trace));result.putString("stream",trace.toString());finish(Activity.RESULT_CANCELED,result);
        }
    }
}
