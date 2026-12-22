package dev.ascii.engine;

import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class ProjectManifest {
    public static final int SCHEMA=2, API=1;
    public String id=UUID.randomUUID().toString(), title="Новый проект", author="", description="", version="1.0.0", entry="main.lua";
    public int api=API;
    public String runtime="lua";
    public JSONObject json() throws JSONException {
        return new JSONObject().put("schema",SCHEMA).put("format","ascii-engine-project").put("id",id).put("title",title).put("author",author)
            .put("description",description).put("version",version).put("entry",entry).put("api",api);
    }
    public static String validId(String id) throws IOException {
        if(id==null || !id.matches("[a-zA-Z0-9][a-zA-Z0-9._-]{0,95}") || id.equals("..")) throw new IOException("Недопустимый ID");
        return id;
    }
    public static ProjectManifest parse(String s) throws IOException {
        try {
            JSONObject j=new JSONObject(s);
            int schema=j.getInt("schema");
            if((schema!=1&&schema!=SCHEMA)||(schema==SCHEMA&&!"ascii-engine-project".equals(j.optString("format"))))
                throw new IOException("Неизвестная версия манифеста");
            ProjectManifest m=new ProjectManifest();
            m.runtime=j.optString("runtime","lua");
            if(!"lua".equals(m.runtime))throw new IOException("Неизвестная среда: "+m.runtime);
             m.id=validId(j.getString("id")); m.title=j.getString("title");
            m.author=j.optString("author",""); m.description=j.optString("description",""); m.version=j.getString("version");
            m.entry=j.getString("entry"); EngineFiles.resolve(Paths.get("/entry"),m.entry);
            if(!m.entry.endsWith(".lua")) throw new IOException("Точка входа должна быть Lua");
            m.api=j.getInt("api"); if(m.api<1 || m.api>API) throw new IOException("Несовместимый API");
            if(m.title.length()>128 || m.version.length()>64) throw new IOException("Слишком длинные метаданные");
            return m;
        } catch(JSONException e){ throw new IOException("Повреждён манифест",e); }
    }
    public static ProjectManifest read(Path root) throws IOException { return parse(EngineFiles.read(EngineFiles.resolve(root,"manifest.json"))); }
    public void save(Path root) throws IOException {
        try { EngineFiles.text(EngineFiles.resolve(root,"manifest.json"),json().toString(2)); }
        catch(JSONException e){throw new IOException(e);}
    }
}
