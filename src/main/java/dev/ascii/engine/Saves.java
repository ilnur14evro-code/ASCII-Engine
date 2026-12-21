package dev.ascii.engine;

import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class Saves {
    private final EngineFiles fs;
    private final boolean workspace;
    public Saves(EngineFiles fs){this(fs,false);}
    public Saves(EngineFiles fs,boolean workspace){this.fs=fs;this.workspace=workspace;}
    public boolean isWorkspace(){return workspace;}
    private Path base() throws IOException {
        return workspace ? EngineFiles.resolve(fs.dir("saves"),".projects") : fs.dir("saves");
    }
    private Path slot(String id,String slot)throws IOException{
        return EngineFiles.resolve(base(),ProjectManifest.validId(id)+"/"+ProjectManifest.validId(slot)+".json");
    }
    public void save(String id,String slot,String data)throws IOException {
        if(data.length()>EngineFiles.TEXT_LIMIT)throw new IOException("Сохранение слишком велико");
        Path p=slot(id,slot);
        try {
            JSONObject j=new JSONObject().put("schema",2).put("encoding","utf-8").put("game",id).put("slot",slot)
                .put("time",System.currentTimeMillis()).put("data",data);
            Path tmp=Files.createTempFile(fs.dir("temporary"),"hash-",".txt");
            try{EngineFiles.text(tmp,data);j.put("sha256",EngineFiles.sha(tmp));}finally{Files.deleteIfExists(tmp);}
            if(j.toString().getBytes("UTF-8").length>EngineFiles.TEXT_LIMIT)throw new IOException("Сохранение слишком велико");
            if(Files.exists(p)){
                try {
                    JSONObject prior=new JSONObject(EngineFiles.read(p));
                    if(prior.optInt("schema")==2&&data.equals(prior.optString("data"))&&j.optString("sha256").equals(prior.optString("sha256")))return;
                } catch(JSONException|IOException ignored) {}
                EngineFiles.copy(p,EngineFiles.resolve(fs.dir("backups"),"save-"+id+"-"+slot+"-"+System.currentTimeMillis()+".json"));
            }
            EngineFiles.text(p,j.toString());
        }catch(JSONException e){throw new IOException(e);}
    }
    public String load(String id,String slot)throws IOException {
        try {
            JSONObject j=new JSONObject(EngineFiles.read(slot(id,slot)));
            int schema=j.getInt("schema");
            if((schema!=1&&schema!=2) || (schema==2&&!"utf-8".equals(j.optString("encoding"))) || !id.equals(j.getString("game")) || !slot.equals(j.getString("slot")))throw new IOException("Несовместимое сохранение");
            String data=j.getString("data"); Path tmp=Files.createTempFile(fs.dir("temporary"),"hash-",".txt");
            try {EngineFiles.text(tmp,data);if(!EngineFiles.sha(tmp).equals(j.getString("sha256")))throw new IOException("Повреждено сохранение");}
            finally{Files.deleteIfExists(tmp);}
            if(schema==1)save(id,slot,data);
            return data;
        }catch(JSONException e){throw new IOException(e);}
    }
    public List<String> list(String id)throws IOException {
        Path p=EngineFiles.resolve(base(),ProjectManifest.validId(id));List<String> out=new ArrayList<>();
        if(Files.isDirectory(p))try(DirectoryStream<Path> ds=Files.newDirectoryStream(p,"*.json")){
            for(Path f:ds){String n=f.getFileName().toString();out.add(n.substring(0,n.length()-5));}
        }Collections.sort(out);return out;
    }
    public void remove(String id,String slot)throws IOException{Files.deleteIfExists(slot(id,slot));}
    public List<Path> backups(String id)throws IOException{
        ProjectManifest.validId(id);List<Path> paths=new ArrayList<>();
        try(DirectoryStream<Path> ds=Files.newDirectoryStream(fs.dir("backups"),"save-"+id+"-*.json")){
            for(Path p:ds)try{
                JSONObject j=new JSONObject(EngineFiles.read(p));
                if(id.equals(j.getString("game")))paths.add(p);
            }catch(Exception ignored){}
        }Collections.sort(paths,Comparator.comparing(Path::toString).reversed());return paths;
    }
    public void restore(Path backup,String id)throws IOException{
        Path base=fs.dir("backups"),p=backup.toAbsolutePath().normalize();
        if(!p.getParent().equals(base)||Files.isSymbolicLink(p))throw new IOException("Недопустимый путь");
        try{
            JSONObject j=new JSONObject(EngineFiles.read(p));
            if(!id.equals(j.getString("game"))||(j.getInt("schema")!=1&&j.getInt("schema")!=2))throw new IOException("Другое сохранение");
            String data=j.getString("data");Path tmp=Files.createTempFile(fs.dir("temporary"),"hash-",".txt");
            try{EngineFiles.text(tmp,data);if(!EngineFiles.sha(tmp).equals(j.getString("sha256")))throw new IOException("Повреждено сохранение");}
            finally{Files.deleteIfExists(tmp);}
            save(id,j.getString("slot"),data);
        }catch(JSONException e){throw new IOException(e);}
    }
    public void export(String id,String slot,Path out,Packages packages)throws IOException {
        load(id,slot);Path dir=Files.createTempDirectory(fs.dir("temporary"),"save-");
        try{EngineFiles.copy(slot(id,slot),dir.resolve("save.json"));packages.pack(dir,out,"asave",id,"1",null);}
        finally{EngineFiles.delete(dir);}
    }
    public void importSave(Path content,String id)throws IOException {
        try {
            JSONObject j=new JSONObject(EngineFiles.read(EngineFiles.resolve(content,"save.json")));
            if(!id.equals(j.getString("game")) || (j.getInt("schema")!=1&&j.getInt("schema")!=2))throw new IOException("Другая игра");
            String slot=j.getString("slot"),data=j.getString("data");
            Path tmp=Files.createTempFile(fs.dir("temporary"),"hash-",".txt");
            try{EngineFiles.text(tmp,data);if(!EngineFiles.sha(tmp).equals(j.getString("sha256")))throw new IOException("Повреждено сохранение");}
            finally{Files.deleteIfExists(tmp);}
            save(id,slot,data);
        }catch(JSONException e){throw new IOException(e);}
    }
}
