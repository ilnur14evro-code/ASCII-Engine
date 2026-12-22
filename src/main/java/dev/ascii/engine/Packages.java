package dev.ascii.engine;

import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import java.util.zip.*;

public final class Packages {
    public static final long MAX_FILE=256L*1024*1024, MAX_TOTAL=1024L*1024*1024;
    private static final int MAX_ENTRIES=20000;
    private static final Set<String> TYPES=new HashSet<>(Arrays.asList("agame","apatch","aproject","asave","amod","apack"));
    private final EngineFiles fs;
    public Packages(EngineFiles fs){this.fs=fs;}
    public static final class Info {
        public JSONObject manifest;
        public String type,id,version,signerFingerprint;
        public long bytes;
        public boolean authenticated;
        public Path contents;
    }
    private static String ext(String type) throws IOException {
        if(!TYPES.contains(type)) throw new IOException("Неизвестный тип пакета"); return type;
    }
    private static byte[] readSmall(ZipFile zip,ZipEntry e,int limit) throws IOException {
        if(e==null) throw new IOException("Отсутствует запись пакета");
        try(InputStream in=zip.getInputStream(e); ByteArrayOutputStream out=new ByteArrayOutputStream()){
            EngineFiles.transfer(in,out,limit); return out.toByteArray();
        }
    }
    public Info unpack(Path archive,Path dest,boolean requireSignature) throws IOException {
        if(Files.size(archive)>MAX_TOTAL) throw new IOException("Пакет слишком большой");
        Files.createDirectories(dest);
        boolean done=false;
        try(ZipFile zip=new ZipFile(archive.toFile())) {
            Map<String,ZipEntry> entries=new LinkedHashMap<>();
            Enumeration<? extends ZipEntry> it=zip.entries(); long total=0;
            while(it.hasMoreElements()){
                ZipEntry e=it.nextElement(); String n=e.getName();
                if(e.isDirectory()) throw new IOException("Записи каталогов запрещены");
                if(n.length()>512||n.split("/",-1).length>32)throw new IOException("Слишком глубокий путь");
                EngineFiles.resolve(dest,n);
                if(entries.put(n,e)!=null || entries.size()>MAX_ENTRIES) throw new IOException("Повтор записи или слишком много файлов");
                long size=e.getSize();
                if(size<0 || size>MAX_FILE || size>MAX_TOTAL-total) throw new IOException("Недопустимый размер");
                total+=size;
            }
            byte[] raw=readSmall(zip,entries.remove("package.json"),1024*1024);
            JSONObject m=new JSONObject(new String(raw,StandardCharsets.UTF_8));
            int schema=m.getInt("schema");
            if((schema!=1&&schema!=2) || (schema==2&&!"ascii-engine".equals(m.optString("format"))) || m.getInt("api")>ProjectManifest.API || m.getInt("api")<1)
                throw new IOException("Несовместимый пакет");
            Info info=new Info(); info.type=ext(m.getString("type")); info.id=ProjectManifest.validId(m.getString("id"));
            info.version=m.getString("version"); info.manifest=m; info.contents=dest; info.bytes=total;
            ZipEntry sig=entries.remove("signature.bin");
            if(sig!=null) {
                String keyId=ProjectManifest.validId(m.getString("keyId"));
                Path key=EngineFiles.resolve(fs.dir("settings"),"trusted-keys/"+keyId+".der");
                if(!Files.exists(key)) throw new IOException("Неизвестный ключ: "+keyId);
                try {
                    PublicKey pub=KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Files.readAllBytes(key)));
                    Signature verifier=Signature.getInstance("SHA256withRSA"); verifier.initVerify(pub); verifier.update(raw);
                    if(!verifier.verify(readSmall(zip,sig,8192))) throw new IOException("Неверная подпись");
                    info.authenticated=true;
                    byte[] fingerprint=MessageDigest.getInstance("SHA-256").digest(pub.getEncoded());
                    StringBuilder hex=new StringBuilder();for(byte b:fingerprint)hex.append(String.format(Locale.ROOT,"%02x",b&255));
                    info.signerFingerprint=hex.toString();
                } catch(GeneralSecurityException e){throw new IOException(e);}
            }
            if(requireSignature && !info.authenticated) throw new IOException("Требуется доверенная подпись");
            JSONArray files=m.getJSONArray("files"); Set<String> seen=new HashSet<>();
            if(files.length()>MAX_ENTRIES) throw new IOException("Слишком много файлов");
            EngineFiles.space(dest,total);
            for(int i=0;i<files.length();i++){
                JSONObject f=files.getJSONObject(i); String rel=f.getString("path");
                Path target=EngineFiles.resolve(dest,rel); String key="payload/"+rel;
                ZipEntry e=entries.remove(key);
                if(e==null || !seen.add(rel) || e.getSize()!=f.getLong("size")) throw new IOException("Неверная запись: "+rel);
                Files.createDirectories(target.getParent());
                try(InputStream in=zip.getInputStream(e); OutputStream out=Files.newOutputStream(target,StandardOpenOption.CREATE_NEW)){
                    if(EngineFiles.transfer(in,out,e.getSize())!=e.getSize()) throw new IOException("Неполный файл");
                }
                if(!EngineFiles.sha(target).equals(f.getString("sha256"))) throw new IOException("Контрольная сумма: "+rel);
            }
            if(!entries.isEmpty()) throw new IOException("Лишние записи пакета");
            if(info.type.equals("agame")||info.type.equals("aproject")){
                ProjectManifest project=ProjectManifest.read(dest);
                if(!project.id.equals(info.id)||!project.version.equals(info.version)||
                    !Files.isRegularFile(EngineFiles.resolve(dest,project.entry)))throw new IOException("Манифест проекта не совпадает с пакетом");
            }
            done=true;
            return info;
        } catch(JSONException e){throw new IOException("Повреждён пакет",e);}
        // Любая ошибка (JSON, формат, диск) не должна оставлять распакованные файлы.
        finally{if(!done)EngineFiles.delete(dest);}
    }
    public void pack(Path source,Path output,String type,String id,String version,JSONObject extra) throws IOException {
        pack(source,output,type,id,version,extra,null,null);
    }
    public void pack(Path source,Path output,String type,String id,String version,JSONObject extra,PrivateKey key,String keyId) throws IOException {
        ext(type); ProjectManifest.validId(id);
        List<Path> files=new ArrayList<>();
        try(java.util.stream.Stream<Path> s=Files.walk(source)){
            s.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).forEach(files::add);
        }
        files.sort(Comparator.comparing(p->source.relativize(p).toString()));
        if(files.size()>MAX_ENTRIES-1) throw new IOException("Слишком много файлов");
        Path tmp=Files.createTempFile(output.getParent(),".package-",".tmp");
        try {
            JSONArray index=new JSONArray(); long total=0;
            for(Path p:files){
                String rel=source.relativize(p).toString().replace('\\','/'); EngineFiles.resolve(source,rel);
                long n=Files.size(p); if(n>MAX_FILE || n>MAX_TOTAL-total) throw new IOException("Слишком большой проект"); total+=n;
                index.put(new JSONObject().put("path",rel).put("size",n).put("sha256",EngineFiles.sha(p)));
            }
            JSONObject manifest=new JSONObject().put("schema",2).put("format","ascii-engine").put("api",ProjectManifest.API).put("type",type)
                .put("id",id).put("version",version).put("files",index);
            if(extra!=null) manifest.put("extra",extra);
            if(key!=null) manifest.put("keyId",ProjectManifest.validId(keyId));
            byte[] raw=manifest.toString().getBytes(StandardCharsets.UTF_8);
            byte[] signature=null;
            if(key!=null)try{
                Signature signer=Signature.getInstance("SHA256withRSA");signer.initSign(key);signer.update(raw);signature=signer.sign();
            }catch(GeneralSecurityException e){throw new IOException(e);}
            try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(tmp))){
                zip.putNextEntry(new ZipEntry("package.json")); zip.write(raw); zip.closeEntry();
                if(signature!=null){zip.putNextEntry(new ZipEntry("signature.bin"));zip.write(signature);zip.closeEntry();}
                for(int i=0;i<files.size();i++){
                    String rel=index.getJSONObject(i).getString("path"); zip.putNextEntry(new ZipEntry("payload/"+rel));
                    try(InputStream in=Files.newInputStream(files.get(i))){EngineFiles.transfer(in,zip,MAX_FILE);} zip.closeEntry();
                }
            }
            EngineFiles.move(tmp,output);
        } catch(JSONException e){throw new IOException(e);} finally {Files.deleteIfExists(tmp);}
    }
    public Path importFile(android.content.Context c,android.net.Uri uri) throws IOException {
        Path p=EngineFiles.resolve(fs.dir("packages"),UUID.randomUUID()+".zip");
        EngineFiles.importUri(c,uri,p,MAX_TOTAL); return p;
    }
}
