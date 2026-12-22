package dev.ascii.engine;

import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** CPU skinning for OBJ meshes. Local TRS, xyzw quaternions, column-major matrices. */
public final class SkeletalRig {
    private static final class Pose {
        double[] p={0,0,0},q={0,0,0,1},s={1,1,1};
        Pose copy(){Pose t=new Pose();t.p=p.clone();t.q=q.clone();t.s=s.clone();return t;}
        double[] matrix(){return EngineMath.transform(p,q,s);}
    }
    private static final class Bone {
        String name;int parent;Pose rest;double[] inverse;
    }
    private static final class Frame {
        double time;Pose[] pose;
    }
    private static final class Clip {
        double duration;List<Frame> frames=new ArrayList<>();
    }
    private final List<Bone> bones=new ArrayList<>();
    private final Map<String,Clip> clips=new LinkedHashMap<>();
    private final Map<String,Map<Integer,double[]>> morphs=new HashMap<>();
    private final Map<String,Double> morphWeights=new HashMap<>();
    private int[][] indices;private double[][] weights;
    private List<double[]> vertices,cachedSkin;private boolean skinDirty=true;
    private String current,layer;private double clock,layerClock,layerWeight,speed=1,fade,fadeLength;
    private boolean loop=true,paused,rootMotion;
    private Pose[] previous,pose;
    private double[] rootDelta={0,0,0},rootLast;

    private static double[] vec(JSONObject j,String key,double[] fallback)throws JSONException{
        JSONArray a=j.optJSONArray(key);if(a==null)return fallback.clone();
        if(a.length()!=fallback.length)throw new JSONException("Размер "+key);
        double[] v=new double[a.length()];
        for(int i=0;i<v.length;i++){v[i]=a.getDouble(i);if(!Double.isFinite(v[i]))throw new JSONException("Число "+key);}
        return v;
    }
    private static Pose readPose(JSONObject j,Pose base)throws JSONException{
        Pose p=base.copy();if(j==null)return p;
        p.p=vec(j,"position",p.p);p.q=EngineMath.normalize(vec(j,"rotation",p.q));p.s=vec(j,"scale",p.s);
        double norm=0;for(double v:p.q)norm+=v*v;
        if(norm<.5||p.s[0]<=0||p.s[1]<=0||p.s[2]<=0)throw new JSONException("Преобразование кости");
        return p;
    }
    private static double[] mix(double[] a,double[] b,double t){
        double[] v=new double[a.length];for(int i=0;i<v.length;i++)v[i]=a[i]+(b[i]-a[i])*t;return v;
    }
    private static Pose blend(Pose a,Pose b,double t){
        Pose p=new Pose();p.p=mix(a.p,b.p,t);p.s=mix(a.s,b.s,t);p.q=EngineMath.slerp(a.q,b.q,t);return p;
    }
    public static SkeletalRig load(Path file,SceneTools.Mesh mesh)throws IOException{
        SkeletalRig rig=new SkeletalRig();
        try{
            JSONObject doc=new JSONObject(EngineFiles.read(file));
            if(doc.getInt("schema")!=1)throw new JSONException("Версия скелета");
            JSONArray bs=doc.getJSONArray("bones");
            if(bs.length()<1||bs.length()>128)throw new JSONException("Количество костей");
            List<double[]> global=new ArrayList<>();Set<String> names=new HashSet<>();
            for(int i=0;i<bs.length();i++){
                JSONObject j=bs.getJSONObject(i);Bone b=new Bone();b.name=j.getString("name");b.parent=j.optInt("parent",-1);
                if(!names.add(b.name)||b.parent>=i||b.parent< -1)throw new JSONException("Иерархия костей");
                b.rest=readPose(j,new Pose());double[] m=b.rest.matrix();
                if(b.parent>=0)m=EngineMath.multiply(global.get(b.parent),m);
                global.add(m);b.inverse=EngineMath.inverse(m);rig.bones.add(b);
            }
            JSONArray ws=doc.getJSONArray("weights");int count=mesh.vertices.size();
            if(ws.length()!=count)throw new JSONException("Веса должны соответствовать вершинам OBJ");
            rig.indices=new int[count][];rig.weights=new double[count][];
            for(int i=0;i<count;i++){
                JSONArray row=ws.getJSONArray(i);if(row.length()<1||row.length()>4)throw new JSONException("Количество влияний");
                rig.indices[i]=new int[row.length()];rig.weights[i]=new double[row.length()];double total=0;
                for(int k=0;k<row.length();k++){
                    JSONArray pair=row.getJSONArray(k);int bone=pair.getInt(0);double w=pair.getDouble(1);
                    if(bone<0||bone>=bs.length()||!Double.isFinite(w)||w<0)throw new JSONException("Вес");
                    rig.indices[i][k]=bone;rig.weights[i][k]=w;total+=w;
                }
                if(total<=0)throw new JSONException("Нулевой вес");
                for(int k=0;k<row.length();k++)rig.weights[i][k]/=total;
            }
            long totalFrames=0;
            JSONObject cs=doc.optJSONObject("clips");
            if(cs!=null){
                if(cs.length()>128)throw new JSONException("Количество клипов");
                Iterator<String> keys=cs.keys();while(keys.hasNext()){
                    String name=keys.next();JSONObject obj=cs.getJSONObject(name);Clip clip=new Clip();
                    clip.duration=obj.getDouble("duration");
                    if(!Double.isFinite(clip.duration)||clip.duration<=0)throw new JSONException("Длительность");
                    JSONArray frames=obj.getJSONArray("frames");if(frames.length()<1||frames.length()>2048)throw new JSONException("Кадры");
                    totalFrames+=(long)frames.length()*bs.length();
                    if(totalFrames>32768)throw new JSONException("Лимит ключей скелета");
                    double last=-1;
                    for(int i=0;i<frames.length();i++){
                        JSONObject f=frames.getJSONObject(i);Frame frame=new Frame();frame.time=f.getDouble("time");
                        if(!Double.isFinite(frame.time)||frame.time<=last||frame.time<0||frame.time>clip.duration)throw new JSONException("Время кадра");
                        last=frame.time;JSONObject transforms=f.getJSONObject("bones");frame.pose=new Pose[bs.length()];
                        for(int k=0;k<bs.length();k++){
                            Bone b=rig.bones.get(k);frame.pose[k]=readPose(transforms.optJSONObject(b.name),b.rest);
                        }
                        clip.frames.add(frame);
                    }
                    rig.clips.put(name,clip);
                }
            }
            JSONObject ms=doc.optJSONObject("morphs");
            if(ms!=null){
                if(ms.length()>64)throw new JSONException("Количество морфов");
                Iterator<String> keys=ms.keys();while(keys.hasNext()){
                    String name=keys.next();JSONArray entries=ms.getJSONArray(name);Map<Integer,double[]> deltas=new HashMap<>();
                    for(int k=0;k<entries.length();k++){
                        JSONArray e=entries.getJSONArray(k);int index=e.getInt(0);
                        if(index<0||index>=count)throw new JSONException("Индекс морфа");
                        double[] d={e.getDouble(1),e.getDouble(2),e.getDouble(3)};
                        for(double v:d)if(!Double.isFinite(v))throw new JSONException("Морф");
                        deltas.put(index,d);
                    }rig.morphs.put(name,deltas);
                }
            }
            rig.pose=rig.restPose();rig.vertices=mesh.vertices;return rig;
        }catch(JSONException|IllegalArgumentException e){throw new IOException("Повреждён скелет",e);}
    }
    private Pose[] restPose(){Pose[] a=new Pose[bones.size()];for(int i=0;i<a.length;i++)a[i]=bones.get(i).rest.copy();return a;}
    private Pose[] sample(String name,double time){
        if(name==null)return restPose();Clip c=clips.get(name);if(c==null)return restPose();
        List<Frame> f=c.frames;if(time<=f.get(0).time)return f.get(0).pose;
        int lo=0,hi=f.size()-1;
        if(time>=f.get(hi).time)return f.get(hi).pose;
        while(hi-lo>1){int m=(lo+hi)/2;if(f.get(m).time<=time)lo=m;else hi=m;}
        Frame a=f.get(lo),b=f.get(hi);double t=(time-a.time)/(b.time-a.time);
        Pose[] result=new Pose[bones.size()];for(int i=0;i<result.length;i++)result[i]=blend(a.pose[i],b.pose[i],t);return result;
    }
    public void play(String name,boolean loop,double fadeSeconds){
        if(!clips.containsKey(name)||!Double.isFinite(fadeSeconds)||fadeSeconds<0)throw new IllegalArgumentException("Клип");
        previous=pose.clone();current=name;clock=0;this.loop=loop;paused=false;fade=0;fadeLength=fadeSeconds;
        rootLast=sample(name,0)[0].p.clone();
    }
    public void layer(String name,double weight){
        if(name!=null&&!clips.containsKey(name))throw new IllegalArgumentException("Слой");
        if(!Double.isFinite(weight))throw new IllegalArgumentException("Вес");
        layer=name;layerWeight=EngineMath.clamp(weight,0,1);layerClock=0;
    }
    public void morph(String name,double weight){
        if(!morphs.containsKey(name)||!Double.isFinite(weight))throw new IllegalArgumentException("Морф");
        morphWeights.put(name,EngineMath.clamp(weight,-1,1));skinDirty=true;
    }
    public void pause(boolean p){paused=p;}
    public void speed(double s){if(!Double.isFinite(s)||s<0||s>16)throw new IllegalArgumentException("Скорость");speed=s;}
    public void seek(double t){if(!Double.isFinite(t))throw new IllegalArgumentException("Время");clock=Math.max(0,t);if(current!=null)clock=Math.min(clock,clips.get(current).duration);rootLast=null;update(0);}
    public void rootMotion(boolean enabled){rootMotion=enabled;rootLast=current==null?null:sample(current,clock)[0].p.clone();}
    public double[] rootDelta(){double[] d=rootDelta;rootDelta=new double[3];return d;}
    public void update(double dt){
        rootDelta=new double[3];if(paused)return;
        boolean wrapped=false;
        if(current!=null){
            Clip c=clips.get(current);clock+=dt*speed;
            if(clock>=c.duration){if(loop){clock%=c.duration;wrapped=true;}else clock=c.duration;}
        }
        layerClock+=dt*speed;
        Pose[] next=sample(current,clock),overlay=layer==null?null:sample(layer,layerClock%clips.get(layer).duration);
        fade+=dt;
        for(int i=0;i<next.length;i++){
            Pose p=next[i].copy();
            if(previous!=null&&fadeLength>0&&fade<fadeLength)p=blend(previous[i],p,fade/fadeLength);
            if(overlay!=null){
                Pose rest=bones.get(i).rest,o=overlay[i];
                for(int k=0;k<3;k++){p.p[k]+=(o.p[k]-rest.p[k])*layerWeight;p.s[k]*=1+(o.s[k]/rest.s[k]-1)*layerWeight;}
                double[] inv={-rest.q[0],-rest.q[1],-rest.q[2],rest.q[3]};
                double[] delta=EngineMath.quaternionMultiply(inv,o.q);
                p.q=EngineMath.quaternionMultiply(p.q,EngineMath.slerp(new double[]{0,0,0,1},delta,layerWeight));
            }
            next[i]=p;
        }
        if(rootMotion){
            double[] now=next[0].p.clone();
            if(rootLast!=null){
                rootDelta=Geometry.sub(now,rootLast);
                if(wrapped&&current!=null){
                    Clip clip=clips.get(current);double[] end=sample(current,clip.duration)[0].p,start=sample(current,0)[0].p;
                    for(int k=0;k<3;k++)rootDelta[k]+=end[k]-start[k];
                }
            }
            rootLast=now;next[0].p=bones.get(0).rest.p.clone();
        }
        pose=next;skinDirty=true;
    }
    public List<double[]> skin(){
        if(!skinDirty&&cachedSkin!=null)return cachedSkin;
        double[][] global=new double[bones.size()][],mat=new double[bones.size()][];
        for(int i=0;i<bones.size();i++){
            Bone b=bones.get(i);double[] m=pose[i].matrix();
            global[i]=b.parent<0?m:EngineMath.multiply(global[b.parent],m);
            mat[i]=EngineMath.multiply(global[i],b.inverse);
        }
        List<double[]> out=new ArrayList<>(vertices.size());
        for(int i=0;i<vertices.size();i++){
            double[] v=vertices.get(i).clone(),p=new double[3];
            for(Map.Entry<String,Double> entry:morphWeights.entrySet()){
                double[] d=morphs.get(entry.getKey()).get(i);
                if(d!=null)for(int k=0;k<3;k++)v[k]+=d[k]*entry.getValue();
            }
            for(int j=0;j<indices[i].length;j++){
                double[] m=mat[indices[i][j]];double w=weights[i][j];
                for(int k=0;k<3;k++)p[k]+=(m[k]*v[0]+m[4+k]*v[1]+m[8+k]*v[2]+m[12+k])*w;
            }
            out.add(p);
        }cachedSkin=out;skinDirty=false;return out;
    }
}
