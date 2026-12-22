package dev.ascii.engine.ai.tools;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;

/** Worker thread only. Caller owns the editor lock. All edits target the private stage. */
public final class ProjectHistory {
    private static final Object LOCK=new Object();
    private final Path live,h,stage,old,active;
    private final long quota;
    interface Probe {void phase(String name)throws IOException;}
    private final Probe probe;
    public ProjectHistory(Path files,String id,long quota)throws IOException{
        this(files,id,quota,s->{});
    }
    ProjectHistory(Path files,String id,long quota,Probe probe)throws IOException{
        if(!id.matches("[A-Za-z0-9_-][A-Za-z0-9_.-]{0,127}")||quota<1)throw new IOException("invalid scope");
        this.quota=quota;this.probe=probe;
        files=files.toRealPath();
        live=files.resolve("ASCIIEngine/projects").resolve(id);
        h=files.resolve("ai/projects").resolve(id).resolve("history");
        for(Path target:new Path[]{live,h})
            for(Path f=target;!f.equals(files);f=f.getParent())
                if(Files.isSymbolicLink(f))throw new IOException("link");
        Files.createDirectories(h);
        stage=h.resolve("stage");old=h.resolve("old");active=h.resolve("active");
    }
    static void wipe(Path p)throws IOException{
        if(Files.isDirectory(p,NOFOLLOW_LINKS)){
            try(DirectoryStream<Path> ds=Files.newDirectoryStream(p)){
                for(Path f:ds)wipe(f);
            }
        }
        Files.deleteIfExists(p);
    }
    private static long size(Path p)throws IOException{
        if(Files.isSymbolicLink(p))throw new IOException("link");
        if(Files.isRegularFile(p,NOFOLLOW_LINKS))return Files.size(p);
        long total=0;
        try(DirectoryStream<Path> ds=Files.newDirectoryStream(p)){
            for(Path f:ds)total=Math.addExact(total,size(f));
        }
        return total;
    }
    private static void copy(Path from,Path to)throws IOException{
        if(Files.isDirectory(from,NOFOLLOW_LINKS)){
            Files.createDirectory(to);
            try(DirectoryStream<Path> ds=Files.newDirectoryStream(from)){
                for(Path f:ds)copy(f,to.resolve(f.getFileName()));
            }
        }else{
            if(!Files.isRegularFile(from,NOFOLLOW_LINKS))throw new IOException("unsafe entry");
            try(InputStream in=Files.newInputStream(from,NOFOLLOW_LINKS);
                FileOutputStream out=new FileOutputStream(to.toFile())){
                byte[] buf=new byte[65536];int n;
                while((n=in.read(buf))!=-1)out.write(buf,0,n);
                out.getFD().sync();
            }
        }
    }
    private static MessageDigest sha(){
        try{return MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    static byte[] hash(Path p)throws IOException{
        MessageDigest d=sha();
        if(Files.isDirectory(p,NOFOLLOW_LINKS)){
            d.update((byte)1);
            List<Path> list=new ArrayList<>();
            try(DirectoryStream<Path> ds=Files.newDirectoryStream(p)){for(Path f:ds)list.add(f);}
            Collections.sort(list);
            for(Path f:list){
                d.update(f.getFileName().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                d.update((byte)0);d.update(hash(f));
            }
        }else{
            if(!Files.isRegularFile(p,NOFOLLOW_LINKS))throw new IOException("unsafe entry");
            d.update((byte)2);
            try(InputStream in=Files.newInputStream(p,NOFOLLOW_LINKS)){
                byte[] buf=new byte[65536];int n;
                while((n=in.read(buf))!=-1)d.update(buf,0,n);
            }
        }
        return d.digest();
    }
    private static void check(Path snap,Path tree)throws IOException{
        if(!Arrays.equals(Files.readAllBytes(snap.resolve("sha256")),hash(tree)))throw new IOException("tree mismatch");
    }
    public static void recoverAll(Path files)throws IOException{
        synchronized(LOCK){
            Path projects=files.resolve("ai/projects");
            if(Files.isSymbolicLink(files.resolve("ai"))||Files.isSymbolicLink(projects))
                throw new IOException("unsafe history root");
            if(Files.notExists(projects,NOFOLLOW_LINKS))return;
            try(DirectoryStream<Path> entries=Files.newDirectoryStream(projects)){
                for(Path dir:entries){
                    if(!Files.isDirectory(dir,NOFOLLOW_LINKS))continue;
                    Path history=dir.resolve("history");
                    if(!Files.isDirectory(history,NOFOLLOW_LINKS))continue;
                    String id=dir.getFileName().toString();
                    boolean interrupted=Files.exists(history.resolve("active"),NOFOLLOW_LINKS);
                    if(!interrupted&&!Files.isDirectory(files.resolve("ASCIIEngine/projects").resolve(id),NOFOLLOW_LINKS))continue;
                    ProjectHistory store=new ProjectHistory(files,id,Long.MAX_VALUE);
                    store.recoverLocked();
                    wipe(history.resolve("restore-source"));
                }
            }
        }
    }
    private void cleanup()throws IOException{
        wipe(old);wipe(stage);wipe(h.resolve("pending"));wipe(h.resolve("trash"));
    }
    public void recover()throws IOException{synchronized(LOCK){recoverLocked();}}
    private void recoverLocked()throws IOException{
        if(Files.exists(active,NOFOLLOW_LINKS)){
            if(Files.exists(old,NOFOLLOW_LINKS)){
                check(active,old);
                if(Files.exists(live,NOFOLLOW_LINKS))Files.move(live,stage,ATOMIC_MOVE);
                Files.move(old,live,ATOMIC_MOVE);
            }
            check(active,live);
            Files.move(active,h.resolve("trash"),ATOMIC_MOVE);
        }
        if(!Files.isDirectory(live,NOFOLLOW_LINKS))throw new IOException("missing project");
        cleanup();
    }
    public List<String> history()throws IOException{synchronized(LOCK){
        List<String> ids=new ArrayList<>();
        try(DirectoryStream<Path> ds=Files.newDirectoryStream(h,"saved-*")){
            for(Path f:ds)ids.add(f.getFileName().toString());
        }
        Collections.sort(ids);return ids;
    }}
    interface Edit {void apply(Path stage)throws IOException;}
    String transaction(Edit edit)throws IOException{synchronized(LOCK){
        recoverLocked();
        long needed=Math.addExact(size(live),32);
        if(needed>quota)throw new IOException("quota");
        List<String> ids=history();
        long number=ids.isEmpty()?1:Math.incrementExact(Long.parseLong(ids.get(ids.size()-1).substring(6)));
        String key=String.format(Locale.ROOT,"saved-%019d",number);
        long used=0;
        for(String id:ids)used=Math.addExact(used,size(h.resolve(id)));
        for(String id:ids){
            if(used<=quota-needed)break;
            Path f=h.resolve(id);used-=size(f);
            Files.move(f,h.resolve("trash"),ATOMIC_MOVE);wipe(h.resolve("trash"));
        }
        Path pending=Files.createDirectory(h.resolve("pending"));
        try{
            copy(live,pending.resolve("tree"));
            try(FileOutputStream out=new FileOutputStream(pending.resolve("sha256").toFile())){
                out.write(hash(live));out.getFD().sync();
            }
            check(pending,pending.resolve("tree"));probe.phase("prepared");
            Files.move(pending,active,ATOMIC_MOVE);probe.phase("active");
            copy(active.resolve("tree"),stage);edit.apply(stage);
            if(!Files.isDirectory(stage,NOFOLLOW_LINKS))throw new IOException("invalid stage");
            byte[] after=hash(stage);probe.phase("staged");check(active,live);
            Files.move(live,old,ATOMIC_MOVE);probe.phase("detached");
            Files.move(stage,live,ATOMIC_MOVE);probe.phase("installed");
            if(!Arrays.equals(after,hash(live)))throw new IOException("install mismatch");
            Files.move(active,h.resolve(key),ATOMIC_MOVE);probe.phase("committed");
        }catch(IOException|RuntimeException e){
            recoverLocked();throw e;
        }
        cleanup();return key;
    }}
    public String restore(String key,String relative)throws IOException{synchronized(LOCK){
        recoverLocked();
        if(!key.matches("saved-[0-9]{19}"))throw new IOException("key");
        Path snap=h.resolve(key),tree=snap.resolve("tree");
        check(snap,tree);
        if(relative!=null){
            for(String part:relative.split("/",-1))
                if(part.isEmpty()||part.equals("..")||part.equals(".")||part.contains("\\")||part.contains(":"))
                    throw new IOException("path");
            if(!Files.isRegularFile(tree.resolve(relative),NOFOLLOW_LINKS))throw new IOException("file");
        }
        Path source=h.resolve("restore-source");
        wipe(source);
        try{
            copy(relative==null?tree:tree.resolve(relative),source);
            if(relative==null)check(snap,source);
            return transaction(stage->{
                Path dest=relative==null?stage:stage.resolve(relative);
                if(relative!=null&&Files.isDirectory(dest,NOFOLLOW_LINKS))throw new IOException("directory");
                Files.createDirectories(dest.getParent());wipe(dest);copy(source,dest);
                if(!Arrays.equals(hash(source),hash(dest)))throw new IOException("restore mismatch");
            });
        }finally{wipe(source);}
    }}
}
