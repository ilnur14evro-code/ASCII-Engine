package dev.ascii.engine;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class Mods {
    private final EngineFiles fs;private final Context context;
    public Mods(Context c,EngineFiles fs){context=c;this.fs=fs;}
    private SharedPreferences prefs(String game){return context.getSharedPreferences("mods-"+game,0);}
    public void install(Path content,String id)throws IOException{
        try{
            JSONObject m=new JSONObject(EngineFiles.read(EngineFiles.resolve(content,"mod.json")));
            if(m.getInt("schema")!=1)throw new IOException("Версия мода");
            String game=ProjectManifest.validId(m.getString("gameId"));ProjectManifest.validId(id);
            if(!Files.isDirectory(EngineFiles.resolve(content,"content")))throw new IOException("Нет content");
            Path dest=EngineFiles.resolve(fs.dir("mods"),game+"/"+id);
            if(Files.exists(dest))throw new IOException("Мод уже установлен");
            // Копируем во временный каталог: прерванная установка не оставит половину мода.
            Path tmp=Files.createTempDirectory(fs.dir("temporary"),"mod-");
            try{
                Path staged=tmp.resolve("mod");EngineFiles.copy(content,staged);
                EngineFiles.move(staged,dest);
            }finally{EngineFiles.delete(tmp);}
        }catch(JSONException e){throw new IOException(e);}
    }
    public List<String> list(String game)throws IOException{
        Path dir=EngineFiles.resolve(fs.dir("mods"),ProjectManifest.validId(game));List<String> ids=new ArrayList<>();
        if(Files.isDirectory(dir))try(DirectoryStream<Path> ds=Files.newDirectoryStream(dir)){
            for(Path p:ds)if(Files.isRegularFile(p.resolve("mod.json")))ids.add(p.getFileName().toString());
        }Collections.sort(ids);return ids;
    }
    public boolean enabled(String game,String mod){return prefs(game).getBoolean(mod,false);}
    public void enable(String game,String mod,boolean on){prefs(game).edit().putBoolean(mod,on).apply();}
    public Path mount(Path gameRoot,String id)throws IOException{
        List<String> active=new ArrayList<>();for(String m:list(id))if(enabled(id,m))active.add(m);
        if(active.isEmpty())return gameRoot;
        Path tmp=Files.createTempDirectory(fs.dir("temporary"),"mounted-").resolve("game");
        try{
            EngineFiles.space(fs.dir("temporary"),EngineFiles.size(gameRoot));EngineFiles.copy(gameRoot,tmp);
            for(String mod:active){
                Path content=EngineFiles.resolve(fs.dir("mods"),id+"/"+mod+"/content");
                try(java.util.stream.Stream<Path> stream=Files.walk(content)){
                    Iterator<Path> it=stream.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).iterator();
                    while(it.hasNext()){
                        Path p=it.next();String rel=content.relativize(p).toString().replace('\\','/');
                        if(rel.equals("manifest.json"))throw new IOException("Мод изменяет манифест");
                        EngineFiles.copy(p,EngineFiles.resolve(tmp,rel));
                    }
                }
            }return tmp;
        }catch(IOException e){EngineFiles.delete(tmp.getParent());throw e;}
    }
}
