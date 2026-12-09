package com.iqonli.ezbpm;
import android.media.AudioAttributes;import android.media.AudioFormat;import android.media.AudioTrack;import android.os.Process;import java.util.concurrent.atomic.AtomicInteger;
public final class SamplePreviewPlayer {
 private final Object lock=new Object();private final AtomicInteger generation=new AtomicInteger();private volatile AudioTrack activeTrack;private volatile Thread worker;
 public void play(PcmSample sample){
  if(sample==null||sample.frameCount()==0)return;
  Thread previous=worker;stop();int token=generation.incrementAndGet();
  Thread next=new Thread(()->{
   try{if(previous!=null&&previous!=Thread.currentThread())previous.join();if(token==generation.get())run(sample,token);}
   catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
   finally{synchronized(lock){if(worker==Thread.currentThread())worker=null;}}
  },"ezBPM-Preview");
  synchronized(lock){worker=next;}next.start();
 }
 public void stop(){generation.incrementAndGet();}
 public boolean isPlaying(){Thread t=worker;return t!=null&&t.isAlive();}public void release(){stop();}
 private void run(PcmSample sample,int token){AudioTrack track=null;try{
  Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);int min=AudioTrack.getMinBufferSize(PcmSample.SAMPLE_RATE,AudioFormat.CHANNEL_OUT_STEREO,AudioFormat.ENCODING_PCM_16BIT);if(min<=0)return;
  track=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
   .setAudioFormat(new AudioFormat.Builder().setSampleRate(PcmSample.SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
   .setBufferSizeInBytes(Math.max(min,PcmSample.SAMPLE_RATE*4/10)).setTransferMode(AudioTrack.MODE_STREAM).build();
  if(track.getState()!=AudioTrack.STATE_INITIALIZED)return;synchronized(lock){if(token!=generation.get())return;activeTrack=track;}track.play();
  short[] buffer=new short[2048];int frame=0;while(frame<sample.frameCount()&&token==generation.get()){
   int frames=Math.min(buffer.length/2,sample.frameCount()-frame);for(int i=0;i<frames;i++){short v=(short)Math.round(Math.max(-1f,Math.min(1f,sample.mono[frame+i]))*32767f);buffer[2*i]=v;buffer[2*i+1]=v;}
   int offset=0,length=frames*2;while(offset<length&&token==generation.get()){int n=track.write(buffer,offset,length-offset,AudioTrack.WRITE_NON_BLOCKING);if(n<0)throw new IllegalStateException();if(n==0)Thread.sleep(2);else offset+=n;}if(offset==length)frame+=frames;
  }
  long deadline=android.os.SystemClock.elapsedRealtime()+sample.frameCount()*1000L/PcmSample.SAMPLE_RATE+1000L;
  while(token==generation.get()&&Integer.toUnsignedLong(track.getPlaybackHeadPosition())<sample.frameCount()&&android.os.SystemClock.elapsedRealtime()<deadline)Thread.sleep(3);
 }catch(InterruptedException e){Thread.currentThread().interrupt();}catch(RuntimeException ignored){}
 finally{if(track!=null){try{track.pause();}catch(RuntimeException ignored){}try{track.flush();}catch(RuntimeException ignored){}try{track.release();}catch(RuntimeException ignored){}}synchronized(lock){if(activeTrack==track)activeTrack=null;if(worker==Thread.currentThread())worker=null;}}
 }
}
