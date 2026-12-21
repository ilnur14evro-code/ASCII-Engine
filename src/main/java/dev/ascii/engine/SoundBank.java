package dev.ascii.engine;
import android.media.*;
import java.util.*;
import java.io.*;
import java.util.concurrent.ConcurrentHashMap;

final class SoundBank implements AutoCloseable {
 private final SoundPool pool=new SoundPool.Builder().setMaxStreams(16)
  .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
  .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
 private final Set<Integer> ready=Collections.newSetFromMap(new ConcurrentHashMap<Integer,Boolean>());
 private final HashMap<String,Integer> samples=new HashMap<>();
 private final File cache;
 private volatile boolean closed,paused;
 private float volume=1;
 SoundBank(File root){
  cache=root;
  pool.setOnLoadCompleteListener((p,id,status)->{if(!closed&&status==0)ready.add(id);});
 }
 static void le(OutputStream out,int v,int bytes)throws IOException{
  while(bytes-->0){out.write(v&255);v>>>=8;}
 }
 static void wave(File target,int hz,int ms,int type)throws IOException{
  int rate=24000,n=ms*24;
  Random rng=new Random(42);
  try(BufferedOutputStream out=new BufferedOutputStream(new FileOutputStream(target))){
   out.write("RIFF".getBytes("US-ASCII"));le(out,n*2+36,4);
   out.write("WAVEfmt ".getBytes("US-ASCII"));le(out,16,4);
   le(out,1,2);le(out,1,2);le(out,rate,4);le(out,rate*2,4);le(out,2,2);le(out,16,2);
   out.write("data".getBytes("US-ASCII"));le(out,n*2,4);
   for(int i=0;i<n;i++){
    double phase=(double)i*hz/rate;
    double sample=type==1?2/Math.PI*Math.asin(Math.sin(phase*2*Math.PI)):
      type==2?rng.nextDouble()*2-1:Math.sin(phase*2*Math.PI);
    double env=Math.min(1,Math.min(i/96.,(n-1-i)/240.));
    le(out,(int)(sample*env*23000),2);
   }
  }
 }
 synchronized int tone(int hz,int ms,int type){
  if(closed||hz<20||hz>8000||ms<20||ms>3000||type<0||type>2)return 0;
  String key=hz+":"+ms+":"+type;
  Integer prior=samples.get(key);if(prior!=null)return prior;
  if(samples.size()>=32)return 0;
  File temp=null;
  try{
   temp=File.createTempFile("ascii",".wav",cache);
   wave(temp,hz,ms,type);
   int id=pool.load(temp.getPath(),1);
   if(id!=0)samples.put(key,id);
   return id;
  }catch(IOException e){return 0;}
  finally{if(temp!=null)temp.delete();}
 }
 boolean loaded(int id){return ready.contains(id);}
 synchronized int play(int id,float gain,float pan,float rate,boolean loop){
  if(closed||paused||!loaded(id))return 0;
  float g=volume*Math.max(0,Math.min(1,gain));
  float p=Math.max(-1,Math.min(1,pan));
  return pool.play(id,g*(float)Math.sqrt((1-p)*.5),g*(float)Math.sqrt((1+p)*.5),1,
   loop?-1:0,Math.max(.5f,Math.min(2,rate)));
 }
 synchronized void stop(int stream){if(!closed)pool.stop(stream);}
 synchronized void master(float value){volume=Math.max(0,Math.min(1,value));}
 synchronized void pause(){paused=true;if(!closed)pool.autoPause();}
 synchronized void resume(){paused=false;if(!closed)pool.autoResume();}
 public synchronized void close(){if(!closed){closed=true;pool.release();samples.clear();ready.clear();}}
}