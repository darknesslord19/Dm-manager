package com.darkneslord.dmmanager;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;


import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Gerçek dosya işlemleri. Uzun sürenler arka plan iş parçacığından çağrılır. */
final class Engine {
    private static final byte[] MAGIC = "DMENC1".getBytes(StandardCharsets.US_ASCII);

    private Engine() { }

    static final class Item {
        String name, path;
        boolean dir, archived, r = true, w, x;
        long size, time;
    }

    static boolean isArchiveName(String n) {
        String s = n.toLowerCase(Locale.ROOT);
        return s.endsWith(".zip") || s.endsWith(".apk") || s.endsWith(".jar") || s.endsWith(".apks")
                || s.endsWith(".xapk") || s.endsWith(".aab") || s.endsWith(".cs3") || s.endsWith(".cs2")
                || s.endsWith(".aia") || s.endsWith(".epub");
    }

    /** "Karakter seti" menüsünden seçilen arşivlerin ad kodlaması. */
    static final Map<String, java.nio.charset.Charset> CHARSETS = new HashMap<>();

    static ZipFile zip(File archive) throws IOException {
        java.nio.charset.Charset c = CHARSETS.get(archive.getPath());
        return c == null ? new ZipFile(archive) : new ZipFile(archive, c);
    }

    /** Arşivdeki her girdiyi okuyup boyut ve CRC denetimi yapar. */
    static String test(File archive) throws IOException {
        int count = 0;
        try (ZipFile z = zip(archive)) {
            byte[] b = new byte[65536];
            for (Enumeration<? extends ZipEntry> all = z.entries(); all.hasMoreElements(); ) {
                ZipEntry e = all.nextElement();
                if (e.isDirectory()) continue;
                CRC32 crc = new CRC32();
                try (InputStream in = z.getInputStream(e)) {
                    for (int n; (n = in.read(b)) > 0; ) crc.update(b, 0, n);
                }
                if (e.getCrc() >= 0 && crc.getValue() != e.getCrc()) throw new IOException("Bozuk girdi: " + e.getName());
                count++;
            }
        }
        return count + " dosya sınandı, hata yok";
    }

    /** path bir arşivin içindeyse o arşiv dosyasını döndürür (ad ya da içerik imzasına göre). */
    static File archiveOf(String path) {
        File f = new File(path);
        if (f.isDirectory()) return null;
        while (f != null && !f.exists()) f = f.getParentFile();
        return f != null && f.isFile() && (isArchiveName(f.getName()) || looksZip(f)) ? f : null;
    }

    /** İçerik ZIP imzası mı (PK..)? Uzantı ne olursa olsun (.dl, .gk, .cs3 …). */
    static boolean looksZip(File f) {
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[4];
            return in.read(b) == 4 && b[0] == 'P' && b[1] == 'K' && (b[2] == 3 || b[2] == 5 || b[2] == 7);
        } catch (Exception e) { return false; }
    }

    /** İçerik RAR imzası mı (Rar!)? */
    static boolean looksRar(File f) {
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[4];
            return in.read(b) == 4 && b[0] == 'R' && b[1] == 'a' && b[2] == 'r' && b[3] == '!';
        } catch (Exception e) { return false; }
    }

    private static Item item(String parent, String name, boolean dir, long size, long time) {
        Item i = new Item();
        i.name = name;
        i.path = (parent.endsWith("/") ? parent : parent + "/") + name;
        i.dir = dir;
        i.size = size;
        i.time = time;
        return i;
    }

    /** Klasör ya da arşiv içeriği; yol yoksa null. */
    static void create(File f, boolean dir) throws IOException {
        if (Restricted.use(f)) {
            if (Restricted.exists(f)) throw new IOException("Bu adda öğe zaten var");
            Restricted.run(dir ? "mkdir" : "touch", f.getPath());
        } else if (f.exists() || !(dir ? f.mkdir() : f.createNewFile())) throw new IOException("Oluşturulamadı");
    }

    static void rename(File from, File to) throws IOException {
        if (Restricted.use(from)) {
            if (Restricted.exists(to)) throw new IOException("Bu adda dosya zaten var");
            Restricted.run("mv", from.getPath(), to.getPath());
        } else {
            if (to.exists()) throw new IOException("Bu adda dosya zaten var");
            if (!from.renameTo(to)) throw new IOException("Adlandırılamadı: " + from.getName());
        }
    }

    static List<Item> list(Context c, String path) {
        File f = new File(path);
        List<Item> items = new ArrayList<>();
        if (Restricted.use(f)) {
            try {
                List<String> rows = Restricted.list(path);
                if (rows == null) return null;
                for (String row : rows) {
                    String[] p = row.split("\t", 4);
                    items.add(item(path, p[3], p[0].equals("d"), Long.parseLong(p[1]), Long.parseLong(p[2])));
                }
                return items;
            } catch (IOException e) {
                return items;
            }
        }
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children == null) {
                // Android bazı üst klasörleri listelemeye izin vermez.
                if (path.equals("/storage/emulated")) items.add(item(path, "0", true, 0, f.lastModified()));
                if (path.equals("/storage")) {
                    items.add(item(path, "emulated", true, 0, 0));
                    for (File x : c.getExternalFilesDirs(null)) {
                        if (x == null) continue;
                        String[] p = x.getPath().split("/");
                        if (p.length > 2 && !p[2].equals("emulated")) items.add(item(path, p[2], true, 0, 0));
                    }
                }
                return items;
            }
            for (File x : children) {
                try {
                    StructStat s = Os.stat(x.getPath());
                    boolean d = OsConstants.S_ISDIR(s.st_mode);
                    Item i = item(path, x.getName(), d, d ? 0 : s.st_size, s.st_mtime * 1000L);
                    i.r = (s.st_mode & 0400) != 0;
                    i.w = (s.st_mode & 0200) != 0;
                    i.x = (s.st_mode & 0100) != 0;
                    items.add(i);
                } catch (ErrnoException e) {
                    items.add(item(path, x.getName(), false, 0, 0));
                }
            }
            return items;
        }
        File archive = archiveOf(path);
        if (archive == null) return null;
        String inner = path.substring(archive.getPath().length()).replaceAll("^/+", "");
        String prefix = inner.isEmpty() ? "" : inner + "/";
        Map<String, Item> found = new LinkedHashMap<>();
        try (ZipFile zip = zip(archive)) {
            Enumeration<? extends ZipEntry> all = zip.entries();
            while (all.hasMoreElements()) {
                ZipEntry e = all.nextElement();
                if (!e.getName().startsWith(prefix) || e.getName().length() == prefix.length()) continue;
                String rest = e.getName().substring(prefix.length());
                int slash = rest.indexOf('/');
                String name = slash < 0 ? rest : rest.substring(0, slash);
                if (name.isEmpty()) continue;
                Item known = found.get(name);
                if (known != null) {
                    if (known.dir) known.size += Math.max(0, e.getSize());
                    continue;
                }
                boolean dir = slash >= 0;
                Item i = item(path, name, dir, Math.max(0, e.getSize()), e.getTime());
                i.archived = true;
                found.put(name, i);
            }
        } catch (IOException e) {
            return null;
        }
        if (found.isEmpty() && !prefix.isEmpty()) return null;
        items.addAll(found.values());
        return items;
    }

    /** Arşiv içindeki bir dosyayı da okuyabilen akış. */
    static InputStream open(File f) throws IOException {
        if (Restricted.use(f)) return Restricted.in(f);
        if (f.isFile()) return new FileInputStream(f);
        File archive = f;
        while (archive != null && !archive.exists()) archive = archive.getParentFile();
        if (archive == null || !archive.isFile()) throw new FileNotFoundException(f.getPath());
        ZipFile zip = zip(archive);
        ZipEntry e = zip.getEntry(f.getPath().substring(archive.getPath().length() + 1));
        if (e == null) { zip.close(); throw new FileNotFoundException(f.getPath()); }
        return new FilterInputStream(zip.getInputStream(e)) {
            @Override public void close() throws IOException { super.close(); zip.close(); }
        };
    }

    static byte[] readUpTo(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while (out.size() < limit && (n = in.read(b, 0, Math.min(b.length, limit - out.size()))) > 0) out.write(b, 0, n);
        return out.toByteArray();
    }

    static void write(File file, String text, boolean backup) throws IOException {
        writeBytes(file, text.getBytes(StandardCharsets.UTF_8), backup);
    }

    /** Dosyayı ham baytlarla değiştirir (hex editör için); metin dosyalarında write() bunu çağırır. */
    static void writeBytes(File file, byte[] data, boolean backup) throws IOException {
        if (Restricted.use(file)) {
            if (backup && Restricted.exists(file)) Restricted.run("cp", file.getPath(), file.getPath() + ".bak");
            try (OutputStream out = Restricted.out(file)) { out.write(data); }
            return;
        }
        File parent = file.getParentFile();
        if (parent == null || !parent.isDirectory()) throw new IOException("Arşiv içindeki dosyalar salt okunur");
        if (backup && file.isFile()) {
            try (InputStream in = new FileInputStream(file); OutputStream out = new FileOutputStream(file.getPath() + ".bak")) { copyStream(in, out); }
        }
        File tmp = File.createTempFile(".dm", ".tmp", parent);
        try {
            try (OutputStream out = new FileOutputStream(tmp)) { out.write(data); }
            if (!tmp.renameTo(file)) throw new IOException("Kaydedilemedi");
        } finally {
            tmp.delete();
        }
    }

    static Map<String, String> hashes(File file) throws Exception {
        Map<String, String> r = new LinkedHashMap<>();
        for (String alg : new String[]{"MD5", "SHA-1", "SHA-256"}) {
            MessageDigest d = MessageDigest.getInstance(alg);
            try (InputStream in = open(file)) {
                byte[] b = new byte[65536];
                for (int n; (n = in.read(b)) > 0; ) d.update(b, 0, n);
            }
            r.put(alg, hex(d.digest()));
        }
        return r;
    }

    static String zipFiles(List<File> sources, File dir, String name) throws IOException {
        File out = unique(dir, name);
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(out)))) {
            for (File f : sources) zip(zip, f, f.getName(), out);
        } catch (IOException e) {
            out.delete();
            throw e;
        }
        return out.getName();
    }

    static File unique(File dir, String name) throws IOException {
        if (name.isEmpty() || name.contains("/") || name.equals(".") || name.equals("..")) throw new IOException("Geçersiz ad");
        File f = new File(dir, name);
        int dot = name.lastIndexOf('.');
        for (int i = 1; Restricted.use(f) ? Restricted.exists(f) : f.exists(); i++)
            f = new File(dir, dot > 0 ? name.substring(0, dot) + " (" + i + ")" + name.substring(dot) : name + " (" + i + ")");
        return f;
    }

    private static boolean isLink(File f) { return Files.isSymbolicLink(f.toPath()); }

    static void copyStream(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[65536];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
    }

    static void transfer(File src, File targetDir, boolean move) throws IOException {
        if (Restricted.use(src) || Restricted.use(targetDir)) {
            if ((targetDir.getPath() + "/").startsWith(src.getPath() + "/")) throw new IOException("Klasör kendi içine aktarılamaz");
            if (move && targetDir.equals(src.getParentFile())) return;
            File dst = unique(targetDir, src.getName());
            if (move) Restricted.run("mv", src.getPath(), dst.getPath());
            else Restricted.run("cp", "-r", src.getPath(), dst.getPath());
            return;
        }
        String from = src.getCanonicalPath(), to = targetDir.getCanonicalPath();
        if (src.isDirectory() && (to.equals(from) || to.startsWith(from + "/"))) throw new IOException("Klasör kendi içine aktarılamaz");
        if (move && src.getParentFile() != null && src.getParentFile().getCanonicalPath().equals(to)) return;
        File dst = unique(targetDir, src.getName());
        if (move && src.exists() && src.renameTo(dst)) return;
        try {
            copy(src, dst);
        } catch (IOException e) {
            delete(dst); // yarım kalan kopyayı bırakma; kaynak yerinde kalır
            throw e;
        }
        if (move) {
            if (!src.exists()) throw new IOException("Arşivden taşınamaz, kopyalandı");
            delete(src);
        }
    }

    /** Tercihler: "Dosya süresini koru". */
    static volatile boolean keepTime = true;

    static void copy(File src, File dst) throws IOException {
        if (isLink(src)) return;
        if (src.isDirectory()) {
            if (!dst.mkdir()) throw new IOException("Klasör oluşturulamadı: " + dst.getName());
            File[] c = src.listFiles();
            if (c == null) throw new IOException("Okunamadı: " + src.getName());
            for (File f : c) copy(f, new File(dst, f.getName()));
        } else {
            try (InputStream in = open(src); OutputStream out = new FileOutputStream(dst)) { copyStream(in, out); }
            if (src.exists() && keepTime) dst.setLastModified(src.lastModified());
        }
    }

    static void delete(File f) throws IOException {
        if (Restricted.use(f)) {
            // data ve obb klasörlerinin kendisi silinmez.
            if (f.getPath().matches(".*/Android/(data|obb)/?") || f.getPath().contains("/../")) throw new IOException("Bu klasör silinemez");
            Restricted.run("rm", "-rf", f.getPath());
            return;
        }
        if (!isLink(f) && f.isDirectory()) {
            File[] c = f.listFiles();
            if (c != null) for (File x : c) delete(x);
        }
        if ((f.exists() || isLink(f)) && !f.delete()) throw new IOException("Silinemedi: " + f.getName());
    }

    static void zip(ZipOutputStream zip, File f, String name, File self) throws IOException {
        if (isLink(f) || f.equals(self)) return;
        if (f.isDirectory()) {
            zip.putNextEntry(new ZipEntry(name + "/"));
            zip.closeEntry();
            File[] c = f.listFiles();
            if (c == null) throw new IOException("Okunamadı: " + f.getName());
            for (File x : c) zip(zip, x, name + "/" + x.getName(), self);
        } else {
            zip.putNextEntry(new ZipEntry(name));
            try (InputStream in = new FileInputStream(f)) { copyStream(in, zip); }
            zip.closeEntry();
        }
    }

    /** "Ekle" penceresinin seçimleri. level: -1 "APK modu", 0 sıkıştırmadan, 1-9 sıkıştırma düzeyi. */
    static final class AddOptions {
        static final int REPLACE = 0, NEWER = 1, SKIP = 2;
        int level = -1, mode = REPLACE;
        /** Tek öğe eklenirken yeni ad; null ise kendi adı. */
        String name;
    }

    /** Arşive (zip/jar/apk/apks) dosya ya da klasörleri ekler; atlanan dosya sayısını döndürür.
     *  Eski hal .bak olarak kalır; APK ise yeniden imzalanmalıdır. */
    static int writeIntoArchive(File archive, String destDir, List<File> sources, AddOptions options) throws IOException {
        String prefix = destDir == null || destDir.isEmpty() ? "" : destDir + "/";
        Map<String, File> adding = new LinkedHashMap<>();
        for (File src : sources) {
            String own = options.name != null && sources.size() == 1 ? options.name : src.getName();
            collectArchiveEntries(src, prefix + own, adding);
        }
        int skipped = 0;
        Set<String> stored = new HashSet<>();
        boolean storedLibs = false;
        File tmp = File.createTempFile(".dm", ".zip", archive.getParentFile());
        try {
            try (ZipFile old = zip(archive); ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
                Enumeration<? extends ZipEntry> all = old.entries();
                while (all.hasMoreElements()) {
                    ZipEntry e = all.nextElement();
                    if (e.getMethod() == ZipEntry.STORED) {
                        stored.add(e.getName());
                        if (e.getName().startsWith("lib/") && e.getName().endsWith(".so")) storedLibs = true;
                    }
                    File incoming = adding.get(e.getName());
                    if (incoming != null) {
                        boolean keep = options.mode == AddOptions.SKIP
                                || options.mode == AddOptions.NEWER && incoming.lastModified() <= e.getTime();
                        if (!keep) continue;
                        adding.remove(e.getName());
                        if (!e.isDirectory()) skipped++;
                    }
                    ZipEntry copy = new ZipEntry(e.getName());
                    copy.setTime(e.getTime());
                    // resources.arsc gibi sıkıştırılmamış girdiler öyle kalmalı, yoksa APK kurulmaz.
                    if (e.getMethod() == ZipEntry.STORED) store(copy, e.getSize(), e.getCrc());
                    out.putNextEntry(copy);
                    if (!e.isDirectory()) { try (InputStream in = old.getInputStream(e)) { copyStream(in, out); } }
                    out.closeEntry();
                }
                out.setLevel(options.level > 0 ? options.level : Deflater.DEFAULT_COMPRESSION);
                for (Map.Entry<String, File> add : adding.entrySet()) {
                    String n = add.getKey();
                    boolean raw = options.level == 0 || stored.contains(n) || n.equals("resources.arsc")
                            || storedLibs && n.startsWith("lib/") && n.endsWith(".so");
                    addArchiveEntry(out, add.getValue(), n, raw);
                }
            }
        } catch (IOException e) {
            tmp.delete();
            throw e;
        }
        try (InputStream in = new FileInputStream(archive); OutputStream o = new FileOutputStream(archive.getPath() + ".bak")) { copyStream(in, o); }
        if (!tmp.renameTo(archive)) { tmp.delete(); throw new IOException("Kaydedilemedi"); }
        return skipped;
    }

    private static void collectArchiveEntries(File f, String name, Map<String, File> out) throws IOException {
        if (isLink(f)) return;
        if (f.isDirectory()) {
            out.put(name + "/", f);
            File[] c = f.listFiles();
            if (c == null) throw new IOException("Okunamadı: " + f.getName());
            for (File x : c) collectArchiveEntries(x, name + "/" + x.getName(), out);
        } else out.put(name, f);
    }

    private static void store(ZipEntry e, long size, long crc) {
        e.setMethod(ZipEntry.STORED);
        e.setSize(size);
        e.setCompressedSize(size);
        e.setCrc(crc);
    }

    private static void addArchiveEntry(ZipOutputStream zip, File f, String name, boolean raw) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        if (name.endsWith("/")) {
            zip.putNextEntry(entry);
            zip.closeEntry();
            return;
        }
        if (raw) {
            CRC32 crc = new CRC32();
            long size = 0;
            try (InputStream in = open(f)) {
                byte[] b = new byte[65536];
                for (int n; (n = in.read(b)) > 0; size += n) crc.update(b, 0, n);
            }
            store(entry, size, crc.getValue());
        }
        zip.putNextEntry(entry);
        try (InputStream in = open(f)) { copyStream(in, zip); }
        zip.closeEntry();
    }

    /** İki arşivi (apk/zip/jar) karşılaştırır: eklenen / kaldırılan / değiştirilen dosyalar. */
    static String compareArchives(File a, File b) throws IOException {
        Map<String, long[]> ia = archiveIndex(a), ib = archiveIndex(b);
        List<String> added = new ArrayList<>(), removed = new ArrayList<>(), changed = new ArrayList<>();
        for (String name : ib.keySet()) if (!ia.containsKey(name)) added.add(name);
        for (String name : ia.keySet()) if (!ib.containsKey(name)) removed.add(name);
        for (String name : ia.keySet()) {
            long[] x = ib.get(name);
            if (x == null) continue;
            long[] y = ia.get(name);
            if (x[0] != y[0] || x[1] != y[1]) changed.add(name);
        }
        Collections.sort(added);
        Collections.sort(removed);
        Collections.sort(changed);
        StringBuilder s = new StringBuilder();
        s.append("Eski dosya: ").append(a.getName()).append('\n');
        s.append("Yeni dosya: ").append(b.getName()).append("\n\n");
        s.append("Eklenen dosyalar (").append(added.size()).append("):\n====================\n");
        for (String n : added) s.append(n).append('\n');
        s.append("\nKaldırılan dosyalar (").append(removed.size()).append("):\n====================\n");
        for (String n : removed) s.append(n).append('\n');
        s.append("\nDeğiştirilen dosyalar (").append(changed.size()).append("):\n====================\n");
        for (String n : changed) s.append(n).append('\n');
        return s.toString();
    }

    private static Map<String, long[]> archiveIndex(File archive) throws IOException {
        Map<String, long[]> m = new LinkedHashMap<>();
        try (ZipFile z = zip(archive)) {
            Enumeration<? extends ZipEntry> all = z.entries();
            while (all.hasMoreElements()) {
                ZipEntry e = all.nextElement();
                if (e.isDirectory()) continue;
                m.put(e.getName(), new long[]{Math.max(0, e.getSize()), e.getCrc()});
            }
        }
        return m;
    }

    static void unzip(File archive, File dir) throws IOException {
        if (!dir.mkdir()) throw new IOException("Klasör oluşturulamadı");
        String root = dir.getCanonicalPath() + "/";
        try (ZipFile zip = new ZipFile(archive)) {
            Enumeration<? extends ZipEntry> all = zip.entries();
            while (all.hasMoreElements()) {
                ZipEntry e = all.nextElement();
                File out = new File(dir, e.getName());
                if (!(out.getCanonicalPath() + "/").startsWith(root)) throw new IOException("Arşivde güvensiz yol var");
                if (e.isDirectory()) { out.mkdirs(); continue; }
                out.getParentFile().mkdirs();
                try (InputStream in = zip.getInputStream(e); OutputStream o = new FileOutputStream(out)) { copyStream(in, o); }
            }
        }
    }

    static String hex(byte[] d) {
        StringBuilder s = new StringBuilder();
        for (byte b : d) s.append(String.format("%02x", b & 0xff));
        return s.toString();
    }

    static void search(File dir, String q, boolean content, List<File> hits) {
        File[] c = dir.listFiles();
        if (c == null) return;
        Locale tr = new Locale("tr");
        for (File f : c) {
            if (hits.size() >= 500) return;
            boolean hit = f.getName().toLowerCase(tr).contains(q);
            if (!hit && content && f.isFile() && f.length() < 512 * 1024) {
                try (InputStream in = new FileInputStream(f)) {
                    hit = new String(readUpTo(in, 512 * 1024), StandardCharsets.UTF_8).toLowerCase(tr).contains(q);
                } catch (IOException ignored) { }
            }
            if (hit) hits.add(f);
            if (f.isDirectory() && !isLink(f)) search(f, q, content, hits);
        }
    }

    static long size(File f) {
        if (isLink(f)) return 0;
        if (f.isFile()) return f.length();
        long t = 0;
        File[] c = f.listFiles();
        if (c != null) for (File x : c) t += size(x);
        return t;
    }

    static void split(File f, int count) throws IOException {
        long total = f.length(), part = (total + count - 1) / count;
        for (int i = 1; i <= count; i++)
            if (new File(f.getPath() + String.format(".%03d", i)).exists()) throw new IOException("Parça dosyaları zaten var");
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[65536];
            for (int i = 1; i <= count; i++) {
                try (OutputStream out = new FileOutputStream(f.getPath() + String.format(".%03d", i))) {
                    for (long left = part; left > 0; ) {
                        int n = in.read(b, 0, (int) Math.min(b.length, left));
                        if (n < 0) break;
                        out.write(b, 0, n);
                        left -= n;
                    }
                }
            }
        }
    }

    static String merge(List<File> parts) throws IOException {
        Collections.sort(parts);
        String base = parts.get(0).getName().replaceAll("\\.\\d{3}$", "");
        for (int i = 0; i < parts.size(); i++)
            if (!parts.get(i).getName().equals(base + String.format(".%03d", i + 1))) throw new IOException("Parçalar eksik: tümünü seç");
        File out = unique(parts.get(0).getParentFile(), base);
        try (OutputStream o = new FileOutputStream(out)) {
            for (File p : parts) try (InputStream in = new FileInputStream(p)) { copyStream(in, o); }
        }
        return out.getName();
    }

    // ---- şifreleme: DMENC1 | salt(16) | iv(12) | AES-256-GCM ----

    private static Cipher cipher(int mode, char[] password, byte[] salt, byte[] iv) throws Exception {
        byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(new PBEKeySpec(password, salt, 120000, 256)).getEncoded();
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        return c;
    }

    static String encrypt(File f, char[] password) throws Exception {
        byte[] salt = new byte[16], iv = new byte[12];
        new SecureRandom().nextBytes(salt);
        new SecureRandom().nextBytes(iv);
        File out = unique(f.getParentFile(), f.getName() + ".enc");
        Cipher c = cipher(Cipher.ENCRYPT_MODE, password, salt, iv);
        try (InputStream in = new FileInputStream(f); OutputStream o = new FileOutputStream(out)) {
            o.write(MAGIC); o.write(salt); o.write(iv);
            try (CipherOutputStream enc = new CipherOutputStream(o, c)) { copyStream(in, enc); }
        }
        return out.getName();
    }

    static String decrypt(File f, char[] password) throws Exception {
        File out = unique(f.getParentFile(), f.getName().replaceAll("\\.enc$", ""));
        try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
            byte[] magic = new byte[MAGIC.length], salt = new byte[16], iv = new byte[12];
            in.readFully(magic); in.readFully(salt); in.readFully(iv);
            if (!Arrays.equals(magic, MAGIC)) throw new IOException("Bu dosya DM Manager ile şifrelenmemiş");
            Cipher c = cipher(Cipher.DECRYPT_MODE, password, salt, iv);
            try (OutputStream o = new FileOutputStream(out); InputStream dec = new CipherInputStream(in, c)) { copyStream(dec, o); }
            catch (IOException e) { out.delete(); throw new IOException("Parola yanlış veya dosya bozuk"); }
        }
        return out.getName();
    }

    // ---- uygulamalar ----

    static final class App {
        String name, pkg, ver;
        long size, splitSize, time;
        boolean system, split;
    }

    static List<App> apps(Context c) {
        PackageManager pm = c.getPackageManager();
        List<App> list = new ArrayList<>();
        for (PackageInfo p : pm.getInstalledPackages(0)) {
            ApplicationInfo a = p.applicationInfo;
            if (a == null) continue;
            App x = new App();
            for (File f : apkFiles(a)) x.size += f.length();
            x.splitSize = x.size - new File(a.sourceDir).length();
            x.name = String.valueOf(a.loadLabel(pm));
            x.pkg = p.packageName;
            x.ver = String.valueOf(p.versionName);
            x.time = p.lastUpdateTime;
            x.split = apkFiles(a).size() > 1;
            x.system = (a.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            list.add(x);
        }
        return list;
    }

    private static List<File> apkFiles(ApplicationInfo a) {
        List<File> r = new ArrayList<>();
        r.add(new File(a.sourceDir));
        if (a.splitSourceDirs != null) for (String s : a.splitSourceDirs) r.add(new File(s));
        return r;
    }

    /** Tek parçalı uygulama .apk, bölünmüş uygulama .apks olarak çıkarılır. */
    static String extract(Context c, String pkg, File dir) throws Exception {
        if (!dir.isDirectory()) throw new IOException("Hedef bir klasör değil");
        PackageManager pm = c.getPackageManager();
        PackageInfo p = pm.getPackageInfo(pkg, 0);
        List<File> parts = apkFiles(p.applicationInfo);
        String base = (p.applicationInfo.loadLabel(pm) + "_" + p.versionName).replaceAll("[\\\\/:*?\"<>|]", "_");
        File out = unique(dir, base + (parts.size() > 1 ? ".apks" : ".apk"));
        try {
            if (parts.size() == 1) {
                try (InputStream in = new FileInputStream(parts.get(0)); OutputStream o = new FileOutputStream(out)) { copyStream(in, o); }
            } else {
                try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(out)))) {
                    for (File f : parts) zip(zip, f, f.getName(), out);
                }
            }
        } catch (IOException e) {
            out.delete();
            throw e;
        }
        return out.getName();
    }

    static String shell(Context c, String command, File cwd) throws Exception {
        File out = File.createTempFile("kabuk", ".txt", c.getCacheDir());
        Process p = new ProcessBuilder("sh", "-c", command).directory(cwd.isDirectory() ? cwd : c.getFilesDir())
                .redirectErrorStream(true).redirectOutput(out).start();
        boolean finished = p.waitFor(15, TimeUnit.SECONDS);
        if (!finished) p.destroyForcibly();
        try (InputStream in = new FileInputStream(out)) {
            return new String(readUpTo(in, 64 * 1024), StandardCharsets.UTF_8) + (finished ? "" : "\n[15 sn sonunda durduruldu]");
        } finally {
            out.delete();
        }
    }
}
