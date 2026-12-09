package com.iqonli.ezbpm;
import java.util.ArrayList;
public final class LoopPlaybackEngine {
 public interface Sink{void play();void pause();void flush();int write(short[] d,int o,int n);default long playbackHeadFrames(){return 0L;}void close();}
 public interface Factory{Sink open();}public interface Listener{void failed(String message);}
 public static final class PlaybackPosition{public final DrumLoopRenderer.RenderedLoop loop;public final int frame;PlaybackPosition(DrumLoopRenderer.RenderedLoop l,int f){loop=l;frame=f;}}
 private static final class Segment{final long start;final DrumLoopRenderer.RenderedLoop loop;Segment(long s,DrumLoopRenderer.RenderedLoop l){start=s;loop=l;}}
 private final Object lock=new Object();private final Factory factory;private final Listener listener;private final ArrayList<Segment> timeline=new ArrayList<>();
 private volatile boolean running,paused,released;private volatile Sink activeSink;private DrumLoopRenderer.RenderedLoop pending;private Thread worker;private boolean reset;
 public LoopPlaybackEngine(Factory f,Listener l){factory=f;listener=l;}
 public void start(DrumLoopRenderer.RenderedLoop loop){if(loop==null||loop.frameCount==0)throw new IllegalArgumentException("循环缓冲区为空");synchronized(lock){if(released)throw new IllegalStateException("播放器已经释放");pending=loop;if(worker!=null){if(paused)reset=true;paused=false;lock.notifyAll();return;}running=true;paused=false;reset=false;timeline.clear();worker=new Thread(this::run,"ezBPM-AudioTrack");worker.start();}}
 public void pause(){synchronized(lock){if(running)paused=true;lock.notifyAll();}}public void resume(){synchronized(lock){if(running)paused=false;lock.notifyAll();}}
 public void updateLoop(DrumLoopRenderer.RenderedLoop loop){if(loop==null)return;synchronized(lock){if(released)return;pending=loop;if(paused)reset=true;lock.notifyAll();}}
 public boolean isRunning(){return running;}public boolean isPaused(){return running&&paused;}
 public PlaybackPosition getPlaybackPosition(){
  Sink sink=activeSink;if(!running||sink==null)return null;
  long head;try{head=sink.playbackHeadFrames();}catch(RuntimeException released){return null;}
  synchronized(lock){if(!running||timeline.isEmpty())return null;int selected=0;
   for(int i=1;i<timeline.size();i++){if(timeline.get(i).start<=head)selected=i;else break;}
   if(selected>0)timeline.subList(0,selected).clear();Segment s=timeline.get(0);
   long elapsed=Math.max(0L,head-s.start);return new PlaybackPosition(s.loop,(int)(elapsed%s.loop.frameCount));
  }
 }
 public void release(){synchronized(lock){released=true;running=false;paused=false;pending=null;lock.notifyAll();if(worker!=null)worker.interrupt();}}
 private void run(){Sink sink=null;String failure=null;try{sink=factory.open();activeSink=sink;short[] block=new short[4096];int valid=0,written=0,frame=0;long submittedShorts=sink.playbackHeadFrames()*2L;DrumLoopRenderer.RenderedLoop current;synchronized(lock){current=pending;timeline.clear();timeline.add(new Segment(submittedShorts/2L,current));}boolean devicePaused=true;
  while(true){synchronized(lock){if(!running)break;if(paused||reset){if(!devicePaused){sink.pause();devicePaused=true;}if(reset){sink.flush();current=pending;frame=0;valid=written=0;reset=false;submittedShorts=sink.playbackHeadFrames()*2L;timeline.clear();timeline.add(new Segment(submittedShorts/2L,current));}if(paused){lock.wait();continue;}}if(devicePaused){sink.play();devicePaused=false;}if(valid==written&&frame==0&&current!=pending){current=pending;timeline.add(new Segment(submittedShorts/2L,current));}}
   if(current==null||current.frameCount==0)throw new IllegalStateException("循环缓冲区无效");
   if(written==valid){int count=Math.min(block.length/2,current.frameCount-frame);for(int i=0;i<count;i++){float v=current.mono[frame+i];short pcm=(short)Math.round(Math.max(-1f,Math.min(1f,v))*32767f);block[2*i]=pcm;block[2*i+1]=pcm;}valid=count*2;written=0;}
   int accepted=sink.write(block,written,valid-written);if(accepted<0||accepted>valid-written)throw new IllegalStateException("AudioTrack 写入失败，错误码 "+accepted);
   if(accepted==0){synchronized(lock){if(running&&!paused)lock.wait(4);}continue;}written+=accepted;submittedShorts+=accepted;if(written==valid){frame+=valid/2;if(frame==current.frameCount)frame=0;}
  }
 }catch(InterruptedException e){Thread.currentThread().interrupt();}catch(Exception e){failure=e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();}
 finally{if(sink!=null)try{sink.close();}catch(RuntimeException ignored){}activeSink=null;synchronized(lock){running=false;paused=false;worker=null;pending=null;timeline.clear();lock.notifyAll();}}
 if(failure!=null&&!released&&listener!=null)listener.failed(failure);
 }
}
