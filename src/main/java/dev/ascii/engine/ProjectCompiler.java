package dev.ascii.engine;

import org.luaj.vm2.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class ProjectCompiler {
    private final EngineFiles fs; private final Projects projects;
    public ProjectCompiler(EngineFiles fs,Projects projects){this.fs=fs;this.projects=projects;}
    public static final class Result {
        public final List<String> errors=new ArrayList<>(); public int compiled,cached;
        public boolean ok(){return errors.isEmpty();}
    }
    public Result check(Path root)throws IOException{
        ProjectManifest m=ProjectManifest.read(root);Result r=new Result();LuaRuntime lua=new LuaRuntime(root);
        if(!Files.isRegularFile(EngineFiles.resolve(root,m.entry)))r.errors.add("Отсутствует "+m.entry);
        Path cache=EngineFiles.resolve(fs.dir("cache"),"lua-v1/"+m.id);Files.createDirectories(cache);
        for(String n:projects.files(root)){
            if(!n.endsWith(".lua"))continue;
            Path p=EngineFiles.resolve(root,n);String key=EngineFiles.sha(p);
            String source=EngineFiles.read(p);
            java.util.regex.Matcher imports=java.util.regex.Pattern.compile("\\brequire\\s*\\(\\s*['\\x22]([A-Za-z_][A-Za-z_0-9.]*)['\\x22]\\s*\\)").matcher(source);
            while(imports.find()){
                String module=imports.group(1).replace('.','/')+".lua";
                try{if(!Files.isRegularFile(EngineFiles.resolve(root,module)))r.errors.add(n+": отсутствует модуль "+module);}
                catch(IOException e){r.errors.add(n+": "+e.getMessage());}
            }
            java.util.regex.Matcher resources=java.util.regex.Pattern.compile("(?:resources\\.read|resources\\.mesh|audio\\.play|scene\\.load)\\s*\\(\\s*['\\x22]([^'\\x22]+)['\\x22]").matcher(source);
            while(resources.find()){
                String resource=resources.group(1);
                try{if(!Files.isRegularFile(EngineFiles.resolve(root,resource)))r.errors.add(n+": отсутствует ресурс "+resource);}
                catch(IOException e){r.errors.add(n+": "+e.getMessage());}
            }
            Path marker=EngineFiles.resolve(cache,key+".ok");
            if(Files.exists(marker)&&Files.isRegularFile(EngineFiles.resolve(cache,key+".luac"))){r.cached++;continue;}
            try{
                LuaValue chunk=lua.compile(p);
                // LuaJ compiles source to a prototype. Persist bytecode for subsequent builds.
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                org.luaj.vm2.compiler.DumpState.dump(chunk.checkclosure().p,out,false);
                EngineFiles.write(EngineFiles.resolve(cache,key+".luac"),out.toByteArray());
                EngineFiles.text(marker,key);r.compiled++;
            }catch(LuaError|IOException e){r.errors.add(n+": "+e.getMessage());}
        }return r;
    }
    public void build(Path root,Path output,Packages packages)throws IOException{
        Result r=check(root);if(!r.ok())throw new IOException(android.text.TextUtils.join("\n",r.errors));
        ProjectManifest m=ProjectManifest.read(root);packages.pack(root,output,"agame",m.id,m.version,null);
    }
}
