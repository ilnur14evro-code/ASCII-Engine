package dev.ascii.engine;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.*;
import java.util.*;

public final class EngineFiles {
    public final Path root;
    public static final long TEXT_LIMIT = 4L * 1024 * 1024;
    private static final String[] DIRS = {"games","projects","saves","packages","updates","backups","resources","mods","settings","cache","logs","exports","temporary"};
    public EngineFiles(Context context) throws IOException {
        root = context.getFilesDir().toPath().resolve("ASCIIEngine").toAbsolutePath().normalize();
        Files.createDirectories(root);
        for (String dir : DIRS) Files.createDirectories(root.resolve(dir));
        clearTemporary();
    }
    public Path dir(String name) throws IOException {
        if (!Arrays.asList(DIRS).contains(name)) throw new IOException("Неизвестный раздел");
        return resolve(root, name);
    }
    public static Path resolve(Path base, String relative) throws IOException {
        if (relative == null || relative.isEmpty() || relative.indexOf('\\') >= 0 || relative.indexOf('\0') >= 0)
            throw new IOException("Недопустимый путь");
        Path r = Paths.get(relative);
        if (r.isAbsolute()) throw new IOException("Абсолютный путь запрещён");
        for (Path p : r) if (p.toString().equals("..") || p.toString().equals(".")) throw new IOException("Недопустимый путь");
        Path b = base.toAbsolutePath().normalize(), out = b.resolve(r).normalize();
        if (!out.startsWith(b) || out.equals(b)) throw new IOException("Выход за пределы каталога");
        for (Path p = out; p != null && p.startsWith(b); p = p.getParent())
            if (Files.isSymbolicLink(p)) throw new IOException("Символьная ссылка запрещена");
        return out;
    }
    public static String name(String value) throws IOException {
        String s = value == null ? "" : value.trim();
        if (!s.matches("[\\p{L}\\p{N}_ -]{1,64}")) throw new IOException("Недопустимое имя");
        return s;
    }
    public static void space(Path p, long bytes) throws IOException {
        if (bytes < 0) throw new IOException("Недопустимый размер");
        File existing = p.toAbsolutePath().toFile();
        while (existing != null && !existing.exists()) existing = existing.getParentFile();
        if (existing == null) throw new IOException("Каталог хранения недоступен");
        long available;
        try { available = new android.os.StatFs(existing.getAbsolutePath()).getAvailableBytes(); }
        catch (IllegalArgumentException e) { throw new IOException("Не удалось проверить свободное место", e); }
        if (available < bytes) throw new IOException("Недостаточно места");
    }
    public static long transfer(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buf = new byte[32768]; long n = 0; int k;
        while ((k = in.read(buf)) != -1) {
            if (k > limit - n) throw new IOException("Превышен размер файла");
            out.write(buf, 0, k); n += k;
        }
        return n;
    }
    public static void move(Path from, Path to) throws IOException {
        Files.createDirectories(to.getParent());
        try { Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
        catch (AtomicMoveNotSupportedException e) { Files.move(from, to, StandardCopyOption.REPLACE_EXISTING); }
    }
    public static void write(Path file, byte[] data) throws IOException {
        Files.createDirectories(file.getParent()); space(file.getParent(), data.length);
        Path tmp = Files.createTempFile(file.getParent(), ".write-", ".tmp");
        try {
            try (FileOutputStream out = new FileOutputStream(tmp.toFile())) { out.write(data); out.getFD().sync(); }
            move(tmp, file);
        } finally { Files.deleteIfExists(tmp); }
    }
    public static void text(Path file, String text) throws IOException { write(file, text.getBytes(StandardCharsets.UTF_8)); }
    public static String read(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            transfer(in, out, TEXT_LIMIT); return out.toString("UTF-8");
        }
    }
    public static String sha(Path file) throws IOException {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(file)) { byte[] b = new byte[32768]; int n; while ((n=in.read(b))!=-1) d.update(b,0,n); }
            StringBuilder s = new StringBuilder(); for (byte b : d.digest()) s.append(String.format(Locale.ROOT,"%02x",b & 255)); return s.toString();
        } catch (NoSuchAlgorithmException e) { throw new IOException(e); }
    }
    public static void copy(Path from, Path to) throws IOException {
        if (Files.isSymbolicLink(from)) throw new IOException("Ссылка запрещена");
        if (Files.isDirectory(from)) {
            Files.createDirectories(to);
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(from)) {
                for (Path p : ds) copy(p, resolve(to, p.getFileName().toString()));
            }
        } else {
            Files.createDirectories(to.getParent()); Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }
    public static void delete(Path p) throws IOException {
        if (!Files.exists(p, LinkOption.NOFOLLOW_LINKS)) return;
        Files.walkFileTree(p, new SimpleFileVisitor<Path>() {
            public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException { Files.delete(f); return FileVisitResult.CONTINUE; }
            public FileVisitResult postVisitDirectory(Path d, IOException e) throws IOException { if(e!=null) throw e; Files.delete(d); return FileVisitResult.CONTINUE; }
        });
    }
    public static long size(Path p) throws IOException {
        if (!Files.exists(p)) return 0;
        final long[] n = {0};
        Files.walkFileTree(p, new SimpleFileVisitor<Path>() {
            public FileVisitResult visitFile(Path f, BasicFileAttributes a) { if(a.isRegularFile()) n[0]+=a.size(); return FileVisitResult.CONTINUE; }
        }); return n[0];
    }
    public void clearTemporary() throws IOException {
        Path p = root.resolve("temporary"); delete(p); Files.createDirectories(p);
    }
    public Path backup(Path source, String label) throws IOException {
        Path dest = resolve(dir("backups"), name(label)+"-"+System.currentTimeMillis());
        space(dest.getParent(), size(source)); copy(source,dest); return dest;
    }
    public void restore(Path backup, Path target) throws IOException {
        Path b = backup.toAbsolutePath().normalize(), t = target.toAbsolutePath().normalize();
        if (!b.startsWith(dir("backups")) || !t.startsWith(root) || t.equals(root)) throw new IOException("Недопустимое восстановление");
        Path tmp = Files.createTempDirectory(dir("temporary"),"restore-").resolve("data");
        Path old = tmp.getParent().resolve("old");
        try {
            copy(b,tmp);
            if(Files.exists(t)) move(t,old);
            try { move(tmp,t); } catch(IOException e) { if(Files.exists(old)) move(old,t); throw e; }
        } finally { delete(tmp.getParent()); }
    }
    public static void importUri(Context c, Uri uri, Path dest, long limit) throws IOException {
        Files.createDirectories(dest.getParent());
        Path tmp = Files.createTempFile(dest.getParent(),".import-",".tmp");
        try {
            try(InputStream in=c.getContentResolver().openInputStream(uri); OutputStream out=Files.newOutputStream(tmp)) {
                if(in==null) throw new IOException("Файл недоступен"); transfer(in,out,limit);
            }
            move(tmp,dest);
        } finally { Files.deleteIfExists(tmp); }
    }
    public static void exportUri(Context c, Uri uri, Path file) throws IOException {
        try(InputStream in=Files.newInputStream(file); OutputStream out=c.getContentResolver().openOutputStream(uri,"wt")) {
            if(out==null) throw new IOException("Файл недоступен"); transfer(in,out,Long.MAX_VALUE);
        }
    }
}
