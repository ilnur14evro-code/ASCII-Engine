package dev.ascii.engine;

import org.json.*;
import java.util.*;

public final class Terrain {
    private static final int SIZE=16,MAX=64;
    private final LinkedHashMap<Long,double[]> chunks=new LinkedHashMap<Long,double[]>(64,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<Long,double[]> e){return size()>MAX;}
    };
    private final Map<Long,Double> edits=new HashMap<>();
    private long seed;
    private long revision;
    public long revision(){return revision;}
    private long key(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}
    public void seed(long s){seed=s;chunks.clear();edits.clear();revision++;}
    public double height(int x,int z){
        Double edit=edits.get(key(x,z));if(edit!=null)return edit;
        int cx=Math.floorDiv(x,SIZE),cz=Math.floorDiv(z,SIZE);long k=key(cx,cz);
        double[] a=chunks.get(k);
        if(a==null){a=new double[SIZE*SIZE];
            for(int j=0;j<SIZE;j++)for(int i=0;i<SIZE;i++)a[j*SIZE+i]=World.height(cx*SIZE+i,cz*SIZE+j,seed);
            chunks.put(k,a);
        }
        return a[Math.floorMod(z,SIZE)*SIZE+Math.floorMod(x,SIZE)];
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
        seed(j.getLong("seed"));
        for(int i=0;i<a.length();i++){JSONArray row=a.getJSONArray(i);set(row.getInt(0),row.getInt(1),row.getDouble(2));}
    }
    public String biome(int x,int z){
        double moisture=World.noise(x*.015,z*.015,seed+7),h=height(x,z);
        return h< -4?"water":h>9?"rock":moisture>.15?"forest":"plain";
    }
}
