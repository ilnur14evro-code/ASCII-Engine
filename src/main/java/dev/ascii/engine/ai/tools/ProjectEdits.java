package dev.ascii.engine.ai.tools;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

final class ProjectEdits {
    final Path files;
    final String id;
    final ToolRegistry.Approval approval;
    ProjectEdits(Path base,String id,ToolRegistry.Approval approval){
        files=base.getParent().getParent();this.id=id;this.approval=approval;
    }
    static String version(Path f)throws Exception{
        MessageDigest d=MessageDigest.getInstance("SHA-256");
        try(InputStream in=Files.newInputStream(f,NOFOLLOW_LINKS)){
            byte[] buf=new byte[32768];int n;
            while((n=in.read(buf))!=-1)d.update(buf,0,n);
        }
        StringBuilder s=new StringBuilder();
        for(byte v:d.digest())s.append(String.format(Locale.ROOT,"%02x",v&255));
        return s.toString();
    }
    void install(ToolRegistry r,Set<String> allow){
        allow.add("apply_patch");allow.add("undo_patch");
        r.register("apply_patch",m->patch(m,false),"path","sha256","line","before","text");
        r.register("undo_patch",m->patch(m,true),"path","sha256");
        for(String op:Arrays.asList("create_file","create_directory","edit_file","write_file","move_file","rename_file","delete_file")){
            allow.add(op);
            List<String> keys=new ArrayList<>();keys.add("path");
            if(!op.startsWith("create_"))keys.add("sha256");
            if(op.equals("edit_file"))keys.add("before");
            if(op.matches("(create|edit|write)_file"))keys.add("text");
            if(op.matches("(move|rename)_file"))keys.add("to");
            r.register(op,m->run(op,new HashMap<>(m)),keys.toArray(new String[0]));
        }
    }
    static Path target(Path root,String name)throws IOException{
        Path f=root;
        if(name.length()>1024)throw new IOException();
        for(String part:name.split("/",-1)){
            if(!part.matches("[\\p{L}\\p{N}_. -]{1,200}")||part.trim().isEmpty()||part.equals(".")||part.equals(".."))throw new IOException();
            f=f.resolve(part);
            if(Files.isSymbolicLink(f))throw new IOException();
        }
        if(!Files.isDirectory(f.getParent(),NOFOLLOW_LINKS))throw new IOException();
        return f;
    }
    static String decode(String s)throws IOException{
        StringBuilder out=new StringBuilder();
        for(int i=0;i<s.length();i++){
            char ch=s.charAt(i);
            if(ch=='%'){
                if(i+2>=s.length())throw new IOException();
                String key=s.substring(i+1,i+3);
                if(!key.matches("25|22|5[Cc]|0[Aa]|09|0[Dd]"))throw new IOException();
                ch=(char)Integer.parseInt(key,16);i+=2;
            }
            out.append(ch);
        }
        return out.toString();
    }
    String run(String op,Map<String,String> m)throws Exception{
        ProjectHistory history=new ProjectHistory(files,id,128L*1024*1024);
        String name=m.get("path");
        Path root=files.resolve("ASCIIEngine/projects").resolve(id);
        Path src=target(root,name);
        String to=m.get("to");
        if(to!=null){
            Path dest=target(root,to);
            if(Files.exists(dest,NOFOLLOW_LINKS)||op.equals("rename_file")&&!dest.getParent().equals(src.getParent()))throw new IOException();
        }
        boolean create=op.startsWith("create_");
        if(create){
            if(!Files.notExists(src,NOFOLLOW_LINKS))throw new IOException("exists");
        }else if(!Files.isRegularFile(src,NOFOLLOW_LINKS)||!version(src).equals(m.get("sha256")))throw new IOException("conflict");
        String text=decode(m.getOrDefault("text",""));
        String before=decode(m.getOrDefault("before",""));
        String prompt=id+"\n"+op+"\n"+name+(to==null?"":" → "+to)+"\n"+m.getOrDefault("sha256","")+
            (before.isEmpty()?"":"\nБыло:\n"+before)+"\nНовый текст:\n"+text;
        if(!approval.confirm(prompt))throw new IOException("denied");
        return history.transaction(stage->{
            Path f=target(stage,name);
            if(!create){
                try{
                    if(!Files.isRegularFile(f,NOFOLLOW_LINKS)||!version(f).equals(m.get("sha256")))throw new IOException("conflict");
                }catch(Exception ex){throw new IOException(ex);}
            }
            switch(op){
                case "create_directory":Files.createDirectory(f);break;
                case "create_file":Files.write(f,text.getBytes(StandardCharsets.UTF_8),StandardOpenOption.CREATE_NEW);break;
                case "delete_file":Files.delete(f);break;
                case "rename_file":case "move_file":Files.move(f,target(stage,to));break;
                case "write_file":Files.write(f,text.getBytes(StandardCharsets.UTF_8),StandardOpenOption.TRUNCATE_EXISTING);break;
                case "edit_file":
                    if(before.isEmpty()||Files.size(f)>4194304)throw new IOException();
                    String old=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(Files.readAllBytes(f))).toString();
                    int i=old.indexOf(before);
                    if(i<0||old.indexOf(before,i+1)>=0)throw new IOException();
                    byte[] data=old.replace(before,text).getBytes(StandardCharsets.UTF_8);
                    if(data.length>4194304)throw new IOException();
                    Files.write(f,data,StandardOpenOption.TRUNCATE_EXISTING);break;
                default:throw new IOException();
            }
        });
    }

    private final Map<String,Change> undo=new HashMap<>();
    static final class Change {
        int offset;String before,after,hash;
    }
    static String diff(String prefix,String text){
        return prefix+text.replace("\r","␍").replace("\n","↵\n"+prefix);
    }
    private synchronized String patch(Map<String,String> m,boolean reverse)throws Exception{
        String name=m.get("path"),sha=m.get("sha256");
        Path f=target(files.resolve("ASCIIEngine/projects").resolve(id),name);
        if(!Files.isRegularFile(f,NOFOLLOW_LINKS)||Files.size(f)>4194304)throw new IOException();
        byte[] raw=Files.readAllBytes(f);
        if(!digest(raw).equals(sha))throw new IOException("stale");
        String source=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(raw)).toString();
        Change change=new Change();
        if(reverse){
            Change saved=undo.get(name);
            if(saved==null||!sha.equals(saved.hash))throw new IOException();
            change.before=saved.after;change.after=saved.before;change.offset=saved.offset;
        }else{
            change.before=decode(m.get("before"));change.after=decode(m.get("text"));
            if(change.before.isEmpty()||change.before.equals(change.after))throw new IOException();
            int line=Integer.parseInt(m.get("line"));
            if(line<0)throw new IOException();
            int pos=0;
            for(int i=1;i<line;i++){
                pos=source.indexOf('\n',pos)+1;
                if(pos==0)throw new IOException();
            }
            int at=source.indexOf(change.before,pos);
            int end=line==0?-1:source.indexOf('\n',pos);
            int other=at<0?-1:source.indexOf(change.before,at+1);
            if(at<0||(end>=0&&at>end)||(other>=0&&(end<0||other<=end)))throw new IOException("ambiguous");
            change.offset=at;
        }
        int at=change.offset;
        if(!source.startsWith(change.before,at))throw new IOException();
        String next=source.substring(0,at)+change.after+source.substring(at+change.before.length());
        byte[] preview=next.getBytes(StandardCharsets.UTF_8);
        if(preview.length>4194304||!next.equals(new String(preview,StandardCharsets.UTF_8)))throw new IOException();
        change.hash=digest(preview);
        int row=1;
        for(int i=0;i<at;i++)if(source.charAt(i)=='\n')row++;
        String details=(reverse?"Отменить правку":"Применить правку")+" · "+id+"/"+name+
            "\n@@ "+row+":"+(at-source.lastIndexOf('\n',at-1))+" @@\n"+
            diff("- ",change.before)+"\n"+diff("+ ",change.after);
        if(!approval.confirm(details))throw new IOException("denied");
        new ProjectHistory(files,id,128L*1024*1024).transaction(stage->{
            Path dest=target(stage,name);
            if(!Arrays.equals(raw,Files.readAllBytes(dest)))throw new IOException("conflict");
            Files.write(dest,preview,StandardOpenOption.TRUNCATE_EXISTING);
        });
        if(reverse)undo.remove(name);else undo.put(name,change);
        return change.hash;
    }
    static String digest(byte[] raw)throws Exception{
        StringBuilder s=new StringBuilder();
        for(byte v:MessageDigest.getInstance("SHA-256").digest(raw))s.append(String.format(Locale.ROOT,"%02x",v&255));
        return s.toString();
    }
}
