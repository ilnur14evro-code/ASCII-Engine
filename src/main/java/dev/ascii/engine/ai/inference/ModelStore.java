package dev.ascii.engine.ai.inference;

import java.io.*;
import java.security.*;

final class ModelStore {
    static final long LIMIT = 32L << 30, RESERVE = 128L << 20;
    interface Job {
        void progress(long bytes) throws IOException;
        void validate(File file) throws IOException;
        long space(File dir);
    }
    static MessageDigest sha() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }
    static byte[] hash(File file, Job job) throws IOException {
        MessageDigest md = sha();
        byte[] buf = new byte[262144];
        try (InputStream in = new FileInputStream(file)) {
            for (int n; (n=in.read(buf))!=-1;) {
                job.progress(-1);
                md.update(buf,0,n);
            }
        }
        return md.digest();
    }
    static synchronized void clean(File dir) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Нет каталога моделей");
        File[] stale = dir.listFiles((f,n)->n.startsWith(".saf-") && n.endsWith(".part"));
        if (stale==null) throw new IOException("Каталог недоступен");
        for (File f:stale) if (!f.delete()) throw new IOException("Не удалось очистить временный файл");
    }
    static synchronized String save(File dir, InputStream in, long size, Job job) throws IOException {
        clean(dir);
        if (size>LIMIT || size>=0 && size<24) throw new IOException("Недопустимый размер GGUF");
        if (job.space(dir)-RESERVE < Math.max(size,24)) throw new IOException("Недостаточно места");
        File tmp = File.createTempFile(".saf-", ".part",dir);
        boolean moved=false;
        try {
            MessageDigest md = sha();
            long count=0, next=0;
            byte[] buf=new byte[262144];
            try (FileOutputStream out=new FileOutputStream(tmp)) {
                for (int n;(n=in.read(buf))!=-1;) {
                    job.progress(count);
                    if (count+n>LIMIT || size>=0 && count+n>size) throw new IOException("Превышен размер");
                    if (count>=next) {
                        if (job.space(dir)-RESERVE < Math.min(8388608L,size<0?n:size-count))
                            throw new IOException("Недостаточно места");
                        next=count+8388608L;
                    }
                    out.write(buf,0,n);
                    md.update(buf,0,n);
                    count+=n;
                }
                out.getFD().sync();
            }
            if (count<24 || size>=0 && count!=size || tmp.length()!=count) throw new IOException("Неполный файл");
            job.progress(count);
            byte[] digest=md.digest();
            if (!MessageDigest.isEqual(digest,hash(tmp,job))) throw new IOException("Ошибка SHA-256");
            job.validate(tmp);
            StringBuilder id=new StringBuilder();
            for(byte v:digest) id.append(String.format(java.util.Locale.ROOT,"%02x",v&255));
            File dest=new File(dir,id.toString());
            job.progress(-1);
            if(dest.exists()) {
                if(dest.length()!=count || !MessageDigest.isEqual(digest,hash(dest,job)))
                    throw new IOException("Повреждена существующая копия");
                return "Уже импортирована: "+id;
            }
            if(!tmp.renameTo(dest)) throw new IOException("Ошибка публикации");
            moved=true;
            return "Импорт завершён. SHA-256: "+id;
        } finally {
            if(!moved && tmp.exists() && !tmp.delete()) throw new IOException("Не удалось удалить временный файл");
        }
    }
}
