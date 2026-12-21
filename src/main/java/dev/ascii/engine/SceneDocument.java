package dev.ascii.engine;

import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class SceneDocument {
    public static final class Node {
        public String name="Объект";public double x,y=1,z,r=1;public int color=0xffdddddd;public boolean dynamic;
        JSONObject json()throws JSONException{return new JSONObject().put("name",name).put("x",x).put("y",y).put("z",z)
            .put("r",r).put("color",color).put("dynamic",dynamic);}
    }
    public final List<Node> nodes=new ArrayList<>();
    public static SceneDocument read(Path p)throws IOException{
        SceneDocument d=new SceneDocument();if(!Files.exists(p))return d;
        try{
            JSONObject j=new JSONObject(EngineFiles.read(p));if(j.getInt("schema")!=1)throw new IOException("Версия сцены");
            JSONArray a=j.getJSONArray("nodes");if(a.length()>2048)throw new IOException("Слишком много объектов");
            for(int i=0;i<a.length();i++){
                JSONObject o=a.getJSONObject(i);Node n=new Node();n.name=o.optString("name","Объект");
                n.x=o.getDouble("x");n.y=o.getDouble("y");n.z=o.getDouble("z");n.r=Math.max(.001,o.getDouble("r"));
                n.color=o.optInt("color",0xffdddddd);n.dynamic=o.optBoolean("dynamic");d.nodes.add(n);
            }return d;
        }catch(JSONException e){throw new IOException(e);}
    }
    public void save(Path p)throws IOException{
        try{JSONArray a=new JSONArray();for(Node n:nodes)a.put(n.json());
            EngineFiles.text(p,new JSONObject().put("schema",1).put("nodes",a).toString(2));
        }catch(JSONException e){throw new IOException(e);}
    }
    public void instantiate(World world){
        for(Node n:nodes){World.Body b=world.add(n.x,n.y,n.z,n.r);b.color=n.color;b.dynamic=n.dynamic;}
    }
}
