package dev.ascii.engine;

import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;

public final class Patches {
    private final EngineFiles fs; private final Packages packages; private final Library library;
    public Patches(EngineFiles fs,Packages packages,Library library){this.fs=fs;this.packages=packages;this.library=library;}
    private SortedMap<String,String> index(Path root)throws IOException{
        SortedMap<String,String> map=new TreeMap<>();
        try(java.util.stream.Stream<Path> s=Files.walk(root)){
            Iterator<Path> it=s.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).iterator();
            while(it.hasNext()){
                Path p=it.next();String rel=root.relativize(p).toString().replace('\\','/');
                EngineFiles.resolve(root,rel);map.put(rel,EngineFiles.sha(p));
            }
        }return map;
    }
    private String hash(SortedMap<String,String> map)throws IOException{
        try{
            MessageDigest d=MessageDigest.getInstance("SHA-256");
            for(Map.Entry<String,String> e:map.entrySet())d.update((e.getKey()+"\t"+e.getValue()+"\n").getBytes(StandardCharsets.UTF_8));
            StringBuilder b=new StringBuilder();for(byte v:d.digest())b.append(String.format(Locale.ROOT,"%02x",v&255));return b.toString();
        }catch(NoSuchAlgorithmException e){throw new IOException(e);}
    }
    public void build(Path base,Path target,Path output)throws IOException {
        build(base,target,output,null,null);
    }
    public void build(Path base,Path target,Path output,PrivateKey key,String keyId)throws IOException {
        ProjectManifest a=ProjectManifest.read(base),b=ProjectManifest.read(target);
        if(!a.id.equals(b.id))throw new IOException("Разные проекты");
        SortedMap<String,String> before=index(base),after=index(target);
        Path stage=Files.createTempDirectory(fs.dir("temporary"),"patch-");
        try{
            JSONArray ops=new JSONArray(); Set<String> consumed=new HashSet<>();
            for(String old:before.keySet()){
                if(after.containsKey(old))continue;
                String renamed=null;
                for(String n:after.keySet()) if(!before.containsKey(n)&&!consumed.contains(n)&&before.get(old).equals(after.get(n))){renamed=n;break;}
                if(renamed!=null){ops.put(new JSONObject().put("op","rename").put("path",old).put("to",renamed));consumed.add(renamed);}
                else ops.put(new JSONObject().put("op","delete").put("path",old));
            }
            for(String n:after.keySet()){
                if(consumed.contains(n)||after.get(n).equals(before.get(n)))continue;
                if(n.endsWith(".lua") && before.containsKey(n)){
                    Path old=EngineFiles.resolve(base,n),next=EngineFiles.resolve(target,n);
                    if(Files.size(old)<=EngineFiles.TEXT_LIMIT && Files.size(next)<=EngineFiles.TEXT_LIMIT){
                        byte[] x=Files.readAllBytes(old),y=Files.readAllBytes(next);int prefix=0,suffix=0;
                        while(prefix<x.length&&prefix<y.length&&x[prefix]==y[prefix])prefix++;
                        while(suffix<x.length-prefix&&suffix<y.length-prefix&&x[x.length-1-suffix]==y[y.length-1-suffix])suffix++;
                        if(prefix+suffix>32 && y.length-prefix-suffix<y.length){
                            String delta="delta/"+ops.length();
                            EngineFiles.write(EngineFiles.resolve(stage,delta),Arrays.copyOfRange(y,prefix,y.length-suffix));
                            ops.put(new JSONObject().put("op","splice").put("path",n).put("base",before.get(n))
                                .put("offset",prefix).put("remove",x.length-prefix-suffix).put("source",delta));
                            continue;
                        }
                    }
                }
                String payload="data/"+n; EngineFiles.copy(EngineFiles.resolve(target,n),EngineFiles.resolve(stage,payload));
                ops.put(new JSONObject().put("op","put").put("path",n).put("source",payload));
            }
            JSONObject extra=new JSONObject().put("fromVersion",a.version).put("baseHash",hash(before))
                .put("targetHash",hash(after)).put("operations",ops);
            packages.pack(stage,output,"apatch",a.id,b.version,extra,key,keyId);
        }catch(JSONException e){throw new IOException(e);}finally{EngineFiles.delete(stage);}
    }
    public void apply(Packages.Info info)throws IOException{
        if(!info.type.equals("apatch")||!info.authenticated)throw new IOException("Требуется подписанное обновление");
        String pinned=library.stats(info.id).optString("signerFingerprint","");
        if(pinned.isEmpty()||!pinned.equals(info.signerFingerprint))
            throw new IOException("Обновление должно быть подписано ключом установленной игры");
        Path current=library.path(info.id);
        try{
            JSONObject extra=info.manifest.getJSONObject("extra"); ProjectManifest m=ProjectManifest.read(current);
            if(!m.version.equals(extra.getString("fromVersion")) || !hash(index(current)).equals(extra.getString("baseHash")))
                throw new IOException("Исходная версия не совпадает");
            Path stage=Files.createTempDirectory(fs.dir("temporary"),"apply-");
            try{
                Path game=stage.resolve("game");EngineFiles.copy(current,game);
                JSONArray ops=extra.getJSONArray("operations"); if(ops.length()>40000)throw new IOException("Слишком много операций");
                for(int i=0;i<ops.length();i++){
                    JSONObject op=ops.getJSONObject(i);String type=op.getString("op");
                    Path p=EngineFiles.resolve(game,op.getString("path"));
                    switch(type){
                        case "delete": if(Files.isDirectory(p))throw new IOException("Ожидался файл"); Files.delete(p);break;
                        case "rename": Path to=EngineFiles.resolve(game,op.getString("to"));if(Files.exists(to))throw new IOException("Конфликт имени");EngineFiles.move(p,to);break;
                        case "put": String src=op.getString("source"); if(!src.startsWith("data/"))throw new IOException("Неверный источник");
                            EngineFiles.copy(EngineFiles.resolve(info.contents,src),p);break;
                        case "splice": applySplice(p,op,info.contents);break;
                        default:throw new IOException("Неизвестная операция");
                    }
                }
                ProjectManifest target=ProjectManifest.read(game);
                if(!target.id.equals(info.id)||!target.version.equals(info.version)||!hash(index(game)).equals(extra.getString("targetHash")))
                    throw new IOException("Целевое состояние не совпадает");
                library.install(game,true,info.signerFingerprint);
            }finally{EngineFiles.delete(stage);}
        }catch(JSONException e){throw new IOException(e);}
    }
    private void applySplice(Path p,JSONObject op,Path payload)throws IOException,JSONException{
        if(!p.toString().endsWith(".lua")||!EngineFiles.sha(p).equals(op.getString("base")))throw new IOException("Неверный исходник");
        byte[] old=Files.readAllBytes(p);int start=op.getInt("offset"),len=op.getInt("remove");
        if(start<0||len<0||start>old.length-len)throw new IOException("Неверный диапазон");
        byte[] replacement=Files.readAllBytes(EngineFiles.resolve(payload,op.getString("source")));
        if((long)old.length-len+replacement.length>EngineFiles.TEXT_LIMIT)throw new IOException("Большой исходник");
        ByteArrayOutputStream out=new ByteArrayOutputStream();out.write(old,0,start);out.write(replacement);out.write(old,start+len,old.length-start-len);
        EngineFiles.write(p,out.toByteArray());
    }
}
