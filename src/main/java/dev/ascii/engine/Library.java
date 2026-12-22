package dev.ascii.engine;

import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class Library {
    private final EngineFiles fs;
    public Library(EngineFiles fs){this.fs=fs;}
    private Path game(String id) throws IOException { return EngineFiles.resolve(fs.dir("games"),ProjectManifest.validId(id)); }
    private Path meta(String id) throws IOException { return EngineFiles.resolve(fs.dir("settings"),"library/"+ProjectManifest.validId(id)+".json"); }
    private Path journal(String id) throws IOException {return EngineFiles.resolve(fs.dir("settings"),"transactions/"+ProjectManifest.validId(id)+".json");}
    public synchronized void recover() throws IOException {
        Path dir=EngineFiles.resolve(fs.dir("settings"),"transactions");
        if(!Files.isDirectory(dir))return;
        try(DirectoryStream<Path> ds=Files.newDirectoryStream(dir,"*.json")){
            for(Path j:ds) {
                try {
                    JSONObject t=new JSONObject(EngineFiles.read(j)); String id=ProjectManifest.validId(t.getString("id"));
                    Path dest=game(id), old=EngineFiles.resolve(fs.dir("backups"),t.getString("backup"));
                    if(Files.exists(old)) { EngineFiles.delete(dest); EngineFiles.move(old,dest); }
                    else if(!t.optBoolean("hadOld",true)) EngineFiles.delete(dest);
                    Files.delete(j);
                }catch(JSONException e){throw new IOException(e);}
            }
        }
    }
    public synchronized void install(Path content,boolean replace) throws IOException {
        install(content,replace,null);
    }
    public synchronized void install(Path content,boolean replace,String signer) throws IOException {
        ProjectManifest m=ProjectManifest.read(content);
        if(!Files.isRegularFile(EngineFiles.resolve(content,m.entry))) throw new IOException("Нет точки входа");
        Path dest=game(m.id); boolean exists=Files.exists(dest);
        if(exists && !replace) throw new IOException("Игра с таким ID уже установлена");
        String pinned=stats(m.id).optString("signerFingerprint","");
        if(exists&&!pinned.isEmpty()&&!pinned.equals(signer))
            throw new IOException("Ключ автора игры не совпадает");
        Path tmp=Files.createTempDirectory(fs.dir("temporary"),"install-").resolve("game");
        String backup="game-"+m.id+"-"+UUID.randomUUID(); Path old=EngineFiles.resolve(fs.dir("backups"),backup);
        Path j=journal(m.id); boolean moved=false;
        try {
            EngineFiles.space(fs.dir("temporary"),EngineFiles.size(content)); EngineFiles.copy(content,tmp);
            JSONObject txn=new JSONObject().put("id",m.id).put("backup",backup).put("hadOld",exists);
            EngineFiles.text(j,txn.toString());
            if(exists) {EngineFiles.move(dest,old); moved=true;}
            EngineFiles.move(tmp,dest);
            JSONObject stats=stats(m.id); long now=System.currentTimeMillis();
            if(!stats.has("installed"))stats.put("installed",now);
            if(signer!=null&&!signer.isEmpty())stats.put("signerFingerprint",signer);
            stats.put("updated",now); EngineFiles.text(meta(m.id),stats.toString());
            Files.deleteIfExists(j);
        } catch(Exception e){
            if(moved){EngineFiles.delete(dest);EngineFiles.move(old,dest);}
            else if(!exists)EngineFiles.delete(dest);
            Files.deleteIfExists(j); throw new IOException(e);
        } finally { EngineFiles.delete(tmp.getParent()); }
    }
    public JSONObject stats(String id) throws IOException {
        try {return new JSONObject(EngineFiles.read(meta(id)));}catch(Exception e){return new JSONObject();}
    }
    public synchronized void launched(String id,long elapsedMs) throws IOException {
        try {
            JSONObject j=stats(id); if(!Files.isDirectory(game(id)))return;
            j.put("lastPlayed",System.currentTimeMillis()); j.put("playMs",j.optLong("playMs")+Math.max(0,elapsedMs));
            EngineFiles.text(meta(id),j.toString());
        }catch(JSONException e){throw new IOException(e);}
    }
    public void favorite(String id,boolean value) throws IOException {
        try{JSONObject j=stats(id);j.put("favorite",value);EngineFiles.text(meta(id),j.toString());}
        catch(JSONException e){throw new IOException(e);}
    }
    public Path path(String id)throws IOException {Path p=game(id);ProjectManifest.read(p);return p;}
    public List<ProjectManifest> list() throws IOException {
        List<ProjectManifest> out=new ArrayList<>();
        try(DirectoryStream<Path> ds=Files.newDirectoryStream(fs.dir("games"))) {
            for(Path p:ds)try{out.add(ProjectManifest.read(p));}catch(IOException ignored){}
        }return out;
    }
    public void remove(String id,boolean keepSaves) throws IOException {
        EngineFiles.delete(game(id));Files.deleteIfExists(meta(id));
        if(!keepSaves) EngineFiles.delete(EngineFiles.resolve(fs.dir("saves"),ProjectManifest.validId(id)));
    }
}
