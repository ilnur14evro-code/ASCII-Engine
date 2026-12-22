package dev.ascii.engine;

import org.json.*;
import java.util.*;
import java.util.concurrent.*;

public final class Terrain {
    private static final int SIZE=16,MAX=64;
    private final LinkedHashMap<Long,double[]> chunks=new LinkedHashMap<Long,double[]>(64,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<Long,double[]> e){return size()>MAX;}
    };
    private final Map<Long,Double> edits=new HashMap<>();
    private final ThreadPoolExecutor loader=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,
        new ArrayBlockingQueue<>(32),r->{Thread t=new Thread(r,"terrain-loader");t.setDaemon(true);return t;},
        new ThreadPoolExecutor.AbortPolicy());
    private static final class Ready {
        final long key,epoch;final double[] data;
        Ready(long key,long epoch,double[] data){this.key=key;this.epoch=epoch;this.data=data;}
    }
    private final ConcurrentLinkedQueue<Ready> ready=new ConcurrentLinkedQueue<>();
    private final Set<Long> pending=new HashSet<>();
    private volatile long epoch;
    private static double[] generate(int cx,int cz,long seed){
        double[] a=new double[SIZE*SIZE];
        for(int j=0;j<SIZE;j++)for(int i=0;i<SIZE;i++)a[j*SIZE+i]=World.height(cx*SIZE+i,cz*SIZE+j,seed);
        return a;
    }
    /** Called on the game thread. Worker results are committed only for the current seed. */
    public void prefetch(double x,double z,double vx,double vz){
        Ready r;while((r=ready.poll())!=null){
            if(r.epoch==epoch){pending.remove(r.key);if(!chunks.containsKey(r.key))chunks.put(r.key,r.data);}
        }
        int cx=(int)Math.floor(x/SIZE),cz=(int)Math.floor(z/SIZE);
        int px=(int)Math.floor((x+vx*1.5)/SIZE),pz=(int)Math.floor((z+vz*1.5)/SIZE);
        request(px,pz);
        for(int d=1;d<=2;d++)for(int j=-d;j<=d;j++)for(int i=-d;i<=d;i++)
            if(Math.max(Math.abs(i),Math.abs(j))==d)request(cx+i,cz+j);
        request(cx,cz);
    }
    private void request(int x,int z){
        long k=key(x,z),e=epoch,s=seed;
        if(chunks.containsKey(k)||pending.size()>=32||!pending.add(k))return;
        try{loader.execute(()->{
            if(e!=epoch)return;
            double[] data=generate(x,z,s);
            if(e==epoch)ready.add(new Ready(k,e,data));
        });}catch(RejectedExecutionException ex){pending.remove(k);}
    }
    public void close(){epoch++;loader.shutdownNow();pending.clear();ready.clear();}
    private long seed;
    private long revision;
    /** Immutable-by-convention copy for background mesh generation. */
    public Terrain snapshot(){
        Terrain copy=new Terrain();copy.seed=seed;copy.revision=revision;copy.edits.putAll(edits);
        return copy;
    }
    public long revision(){return revision;}
    private long key(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}
    public void seed(long s){
        epoch++;loader.getQueue().clear();pending.clear();ready.clear();
        seed=s;chunks.clear();edits.clear();revision++;
    }
    public double height(int x,int z){
        Double edit=edits.get(key(x,z));if(edit!=null)return edit;
        int cx=Math.floorDiv(x,SIZE),cz=Math.floorDiv(z,SIZE);long k=key(cx,cz);
        double[] a=chunks.get(k);
        if(a==null)return World.height(x,z,seed);
        return a[Math.floorMod(z,SIZE)*SIZE+Math.floorMod(x,SIZE)];
    }
    /** Height of the same two triangles used by the terrain mesh. */
    public double surface(double x,double z) {
        int ix=(int)Math.floor(x), iz=(int)Math.floor(z);
        double u=x-ix, v=z-iz;
        double b=height(ix+1,iz), c=height(ix,iz+1);
        if(u+v<=1) return (1-u-v)*height(ix,iz)+u*b+v*c;
        return (1-v)*b+(1-u)*c+(u+v-1)*height(ix+1,iz+1);
    }
    public void set(int x,int z,double h){
        if(!Double.isFinite(h)||Math.abs(h)>10000)throw new IllegalArgumentException("Высота");
        if(edits.size()>=100000&&!edits.containsKey(key(x,z)))throw new IllegalStateException("Лимит изменений");
        edits.put(key(x,z),h);revision++;
    }
    public String serialize()throws JSONException{
        JSONArray a=new JSONArray();for(Map.Entry<Long,Double> e:edits.entrySet()){
            long k=e.getKey();a.put(new JSONArray().put((int)(k>>32)).put((int)k).put(e.getValue()));
        }return new JSONObject().put("schema",1).put("seed",seed).put("edits",a).toString();
    }
    public void restore(String data)throws JSONException{
        JSONObject j=new JSONObject(data);if(j.getInt("schema")!=1)throw new JSONException("Версия рельефа");
        JSONArray a=j.getJSONArray("edits");if(a.length()>100000)throw new JSONException("Лимит изменений");
        // Сначала проверяем всё сохранение: повреждённая строка не должна стереть текущий рельеф.
        long newSeed=j.getLong("seed");
        Map<Long,Double> loaded=new HashMap<>();
        for(int i=0;i<a.length();i++){
            JSONArray row=a.getJSONArray(i);double h=row.getDouble(2);
            if(!Double.isFinite(h)||Math.abs(h)>10000)throw new JSONException("Высота");
            loaded.put(key(row.getInt(0),row.getInt(1)),h);
        }
        seed(newSeed);edits.putAll(loaded);revision++;
    }
    public String biome(int x,int z){
        double moisture=World.noise(x*.015,z*.015,seed+7),h=height(x,z);
        return h< -4?"water":h>9?"rock":moisture>.15?"forest":"plain";
    }
}
