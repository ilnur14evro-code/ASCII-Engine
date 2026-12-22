package dev.ascii.engine;

import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Transform tracks in local coordinates. Times are seconds, yaw is radians. */
public final class Animations {
    private static final class Key {
        double t,x,y,z,yaw,pitch,scale; String easing;
        Key(JSONObject j)throws JSONException {
            t=j.getDouble("time");x=j.getDouble("x");y=j.getDouble("y");z=j.getDouble("z");yaw=j.optDouble("yaw",0);pitch=j.optDouble("pitch",0);easing=j.optString("easing","linear");scale=j.optDouble("scale",1);
            if(!Double.isFinite(t)||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Double.isFinite(yaw)||!Double.isFinite(pitch)||!Double.isFinite(scale)||scale<=0||t<0)
                throw new JSONException("Invalid keyframe");
        }
    }
    private static final class Track {
        List<Key> keys; double time,speed;boolean loop,wasDynamic,paused;
    }
    private final Map<Integer,Track> tracks=new HashMap<>();
    public void play(World world,int id,Path file,boolean loop,double speed)throws IOException {
        if(!Double.isFinite(speed)||speed<=0||speed>16)throw new IOException("Скорость анимации");
        try{
            JSONObject j=new JSONObject(EngineFiles.read(file));
            if(j.getInt("schema")!=1)throw new IOException("Версия анимации");
            JSONArray a=j.getJSONArray("keys");if(a.length()<2||a.length()>4096)throw new IOException("Количество ключей");
            Track t=new Track();t.keys=new ArrayList<>();t.loop=loop;t.speed=speed;
            double last=-1;
            for(int i=0;i<a.length();i++){
                Key k=new Key(a.getJSONObject(i));if(k.t<=last)throw new IOException("Порядок ключей");
                t.keys.add(k);last=k.t;
            }
            if(t.keys.get(0).t!=0||last<=0)throw new IOException("Первый ключ должен быть в 0");
            World.Body b=world.get(id);stop(world,id);t.wasDynamic=b.dynamic;b.dynamic=false;tracks.put(id,t);apply(b,t,0);
        }catch(JSONException e){throw new IOException("Повреждена анимация",e);}
    }
    public static double hermite(double a,double b,double ta,double tb,double u){
        double u2=u*u,u3=u2*u;
        return (2*u3-3*u2+1)*a+(u3-2*u2+u)*ta+(-2*u3+3*u2)*b+(u3-u2)*tb;
    }
    private void apply(World.Body b,Track t,double time){
        int lo=0,hi=t.keys.size()-1;
        while(hi-lo>1){int m=(lo+hi)/2;if(t.keys.get(m).t<=time)lo=m;else hi=m;}
        Key a=t.keys.get(lo),c=t.keys.get(hi);double u=Math.max(0,Math.min(1,(time-a.t)/(c.t-a.t)));
        if("smooth".equals(a.easing))u=u*u*(3-2*u);
        b.pitch=a.pitch+(c.pitch-a.pitch)*u;
        if("hermite".equals(a.easing)){
            Key prev=t.keys.get(Math.max(0,lo-1)),next=t.keys.get(Math.min(t.keys.size()-1,hi+1));
            double dt=c.t-a.t;
            b.x=hermite(a.x,c.x,(c.x-prev.x)/(c.t-prev.t)*dt,(next.x-a.x)/(next.t-a.t)*dt,u);
            b.y=hermite(a.y,c.y,(c.y-prev.y)/(c.t-prev.t)*dt,(next.y-a.y)/(next.t-a.t)*dt,u);
            b.z=hermite(a.z,c.z,(c.z-prev.z)/(c.t-prev.t)*dt,(next.z-a.z)/(next.t-a.t)*dt,u);
        }else{b.x=a.x+(c.x-a.x)*u;b.y=a.y+(c.y-a.y)*u;b.z=a.z+(c.z-a.z)*u;}
        b.scale=a.scale+(c.scale-a.scale)*u;
        double angle=Math.atan2(Math.sin(c.yaw-a.yaw),Math.cos(c.yaw-a.yaw));b.yaw=a.yaw+angle*u;
    }
    public void step(World world,double dt){
        Iterator<Map.Entry<Integer,Track>> it=tracks.entrySet().iterator();
        while(it.hasNext()){
            Map.Entry<Integer,Track> e=it.next();Track t=e.getValue();
            try{
                World.Body b=world.get(e.getKey());if(t.paused)continue;double end=t.keys.get(t.keys.size()-1).t;t.time+=dt*t.speed;
                if(t.time>=end){
                    if(t.loop)t.time%=end;
                    else{apply(b,t,end);b.dynamic=t.wasDynamic;it.remove();continue;}
                }
                apply(b,t,t.time);
            }catch(IllegalArgumentException ex){it.remove();}
        }
    }
    public boolean pause(int id,boolean paused){
        Track t=tracks.get(id);if(t==null)return false;t.paused=paused;return true;
    }
    public boolean speed(int id,double speed){
        if(!Double.isFinite(speed)||speed<=0||speed>16)throw new IllegalArgumentException("Скорость анимации");
        Track t=tracks.get(id);if(t==null)return false;t.speed=speed;return true;
    }
    public boolean seek(World world,int id,double seconds){
        if(!Double.isFinite(seconds))throw new IllegalArgumentException("Время анимации");
        Track t=tracks.get(id);if(t==null)return false;
        t.time=Math.max(0,Math.min(t.keys.get(t.keys.size()-1).t,seconds));
        apply(world.get(id),t,t.time);return true;
    }
    public String state(int id){Track t=tracks.get(id);return t==null?"stopped":t.paused?"paused":"playing";}
    public void stop(World world,int id){
        Track t=tracks.remove(id);if(t!=null)try{world.get(id).dynamic=t.wasDynamic;}catch(IllegalArgumentException ignored){}
    }
    public void clear(){tracks.clear();}
}
