package dev.ascii.engine;

import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class Projects {
    private final EngineFiles fs;
    private static final String[] DIRS={"scripts","scenes","models","textures","audio","fonts","maps","ui","shaders","resources"};
    private final Path recent;
    public Projects(EngineFiles fs) throws IOException { this.fs=fs; recent=EngineFiles.resolve(fs.dir("settings"),"recent.json"); }
    public Path create(String title, boolean template) throws IOException {
        ProjectManifest m=new ProjectManifest(); m.title=EngineFiles.name(title);
        Path p=EngineFiles.resolve(fs.dir("projects"),m.id);
        Files.createDirectories(p);
        try {
            for(String d:DIRS) Files.createDirectories(EngineFiles.resolve(p,d));
            m.save(p);
            EngineFiles.text(EngineFiles.resolve(p,"main.lua"),template ? starter() : "");
            touch(m.id); return p;
        } catch(IOException e){ EngineFiles.delete(p); throw e; }
    }
    public static String starter() {
        return String.join("\n",
            "-- ASCII Engine: edit this file and press Run.",
            "local x, y = 8, 8",
            "",
            "function init()",
            "  ascii.setPalette({0x66ccff, 0xffffff, 0x66ff99})",
            "end",
            "",
            "function touchDown(id, u, v)",
            "  local w, h = engine.size()",
            "  x = math.max(1, math.min(w-2, math.floor(u*w)))",
            "  y = math.max(1, math.min(h-2, math.floor(v*h)))",
            "end",
            "",
            "function touchMove(id, u, v)",
            "  touchDown(id, u, v)",
            "end",
            "",
            "function draw()",
            "  local w, h = engine.size()",
            "  ascii.clear()",
            "  if h >= 4 then ascii.rect(0, 0, w, h, '+') end",
            "  ascii.text(2, 2, 'ASCII ENGINE', 1)",
            "  if h > 5 then ascii.text(2, 4, 'Touch to move @', 2) end",
            "  ascii.put(x, y, '@', 3)",
            "end",
            "");
    }
    public List<Path> list() throws IOException {
        List<Path> out=new ArrayList<>();
        try(DirectoryStream<Path> ds=Files.newDirectoryStream(fs.dir("projects"))) {
            for(Path p:ds) if(Files.isRegularFile(p.resolve("manifest.json"))) try { ProjectManifest.read(p); out.add(p); } catch(IOException ignored) {}
        } return out;
    }
    public Path open(String id) throws IOException {
        Path p=EngineFiles.resolve(fs.dir("projects"),ProjectManifest.validId(id)); ProjectManifest.read(p); touch(id); return p;
    }
    private void touch(String id) throws IOException {
        JSONArray a=new JSONArray();
        try { a=new JSONArray(EngineFiles.read(recent)); } catch(Exception ignored) {}
        JSONArray b=new JSONArray(); b.put(id);
        for(int i=0;i<a.length() && b.length()<30;i++) if(!id.equals(a.optString(i))) b.put(a.optString(i));
        EngineFiles.text(recent,b.toString());
    }
    public List<String> recent() throws IOException {
        List<String> l=new ArrayList<>();
        try { JSONArray a=new JSONArray(EngineFiles.read(recent)); for(int i=0;i<a.length();i++) l.add(a.getString(i)); }
        catch(Exception ignored) {} return l;
    }
    public Path duplicate(Path source,String title) throws IOException {
        ProjectManifest m=ProjectManifest.read(source); m.id=UUID.randomUUID().toString(); m.title=EngineFiles.name(title);
        Path p=EngineFiles.resolve(fs.dir("projects"),m.id); EngineFiles.space(fs.dir("projects"),EngineFiles.size(source));
        try { EngineFiles.copy(source,p); m.save(p); touch(m.id); return p; } catch(IOException e){EngineFiles.delete(p);throw e;}
    }
    public void rename(Path p,String title) throws IOException { ProjectManifest m=ProjectManifest.read(p);m.title=EngineFiles.name(title);m.save(p); }
    public void saveMetadata(Path p,ProjectManifest m) throws IOException {
        if(!ProjectManifest.read(p).id.equals(m.id)) throw new IOException("ID изменять нельзя");
        try { ProjectManifest.parse(m.json().toString()); m.save(p); } catch(JSONException e){ throw new IOException(e); }
    }
    public void remove(Path p) throws IOException { check(p); EngineFiles.delete(p); }
    private void check(Path p) throws IOException {
        Path base=fs.dir("projects"), n=p.toAbsolutePath().normalize();
        if(!n.getParent().equals(base)) throw new IOException("Чужой проект");
        EngineFiles.resolve(base,n.getFileName().toString());
    }
    public void saveFile(Path project,String relative,String data) throws IOException {
        check(project); Path f=EngineFiles.resolve(project,relative);
        if(f.equals(project.resolve("manifest.json"))){
            ProjectManifest next=ProjectManifest.parse(data);
            if(!next.id.equals(ProjectManifest.read(project).id))throw new IOException("Нельзя менять ID проекта");
        }
        if(Files.exists(f)) {
            Path history=EngineFiles.resolve(fs.dir("backups"),"project-"+ProjectManifest.read(project).id+"/"+UUID.randomUUID());
            EngineFiles.copy(f,history.resolve("content"));
            EngineFiles.text(history.resolve("path.txt"),relative);
        }
        EngineFiles.text(f,data);
    }
    public List<String> files(Path p) throws IOException {
        List<String> out=new ArrayList<>();
        try(java.util.stream.Stream<Path> stream=Files.walk(p)) {
            stream.filter(f->Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS)).forEach(f->out.add(p.relativize(f).toString().replace('\\','/')));
        } Collections.sort(out); return out;
    }
    public void checkpoint(Path p) throws IOException { check(p); fs.backup(p,"project-"+ProjectManifest.read(p).id); }
}
