package com.darkneslord.dmmanager;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.media.MediaPlayer;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.StatFs;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;
import android.util.LruCache;
import android.util.Base64;
import android.util.Size;
import android.webkit.JavascriptInterface;
import android.webkit.MimeTypeMap;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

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

/** Arayüzün çağırdığı gerçek dosya işlemleri. */
public class Fs {
    private final MainActivity app;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final byte[] MAGIC = "DMENC1".getBytes(StandardCharsets.US_ASCII);

    Fs(MainActivity app) { this.app = app; }

    private static String error(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    private static boolean isArchiveName(String n) {
        String s = n.toLowerCase(Locale.ROOT);
        return s.endsWith(".zip") || s.endsWith(".apk") || s.endsWith(".jar");
    }

    // ---- listeleme (arşivlerin içi dahil) ----

    @JavascriptInterface public String list(String path) {
        try {
            File f = new File(path);
            if (f.isDirectory()) return listDir(f).toString();
            File archive = f;
            while (archive != null && !archive.exists()) archive = archive.getParentFile();
            if (archive == null || !archive.isFile() || !isArchiveName(archive.getName())) return "null";
            String inner = path.substring(archive.getPath().length()).replaceAll("^/+", "");
            return listZip(archive, inner).toString();
        } catch (Exception e) {
            return "null";
        }
    }

    private JSONObject listDir(File dir) throws JSONException {
        JSONArray items = new JSONArray();
        File[] children = dir.listFiles();
        if (children == null) {
            // Android bazı üst klasörleri listelemeye izin vermez.
            if (dir.getPath().equals("/storage/emulated")) items.put(entry("0", true, 0, dir.lastModified(), true, true, false));
            if (dir.getPath().equals("/storage")) {
                items.put(entry("emulated", true, 0, 0, true, false, true));
                for (File x : app.getExternalFilesDirs(null)) {
                    if (x == null) continue;
                    String[] p = x.getPath().split("/");
                    if (p.length > 2 && !p[2].equals("emulated")) items.put(entry(p[2], true, 0, 0, true, true, true));
                }
            }
        } else {
            // Dosya başına tek stat çağrısı: büyük klasörlerde birkaç kat daha hızlı.
            for (File c : children) {
                try {
                    StructStat s = Os.stat(c.getPath());
                    boolean d = OsConstants.S_ISDIR(s.st_mode);
                    items.put(entry(c.getName(), d, d ? 0 : s.st_size, s.st_mtime * 1000L,
                            (s.st_mode & 0400) != 0, (s.st_mode & 0200) != 0, (s.st_mode & 0100) != 0));
                } catch (ErrnoException e) {
                    items.put(entry(c.getName(), false, 0, 0, false, false, false));
                }
            }
        }
        return new JSONObject().put("items", items);
    }

    private static JSONObject entry(String n, boolean dir, long size, long time, boolean r, boolean w, boolean x) throws JSONException {
        return new JSONObject().put("n", n).put("d", dir).put("s", size).put("m", time)
                .put("p", (r ? "r" : "-") + (w ? "w" : "-") + (x ? "x" : "-") + "------");
    }

    private JSONObject listZip(File archive, String inner) throws Exception {
        String prefix = inner.isEmpty() ? "" : inner + "/";
        Map<String, JSONObject> found = new LinkedHashMap<>();
        try (ZipFile zip = new ZipFile(archive)) {
            Enumeration<? extends ZipEntry> all = zip.entries();
            while (all.hasMoreElements()) {
                ZipEntry e = all.nextElement();
                if (!e.getName().startsWith(prefix) || e.getName().length() == prefix.length()) continue;
                String rest = e.getName().substring(prefix.length());
                int slash = rest.indexOf('/');
                String name = slash < 0 ? rest : rest.substring(0, slash);
                if (name.isEmpty() || found.containsKey(name)) continue;
                boolean dir = slash >= 0;
                found.put(name, entry(name, dir, dir ? 0 : e.getSize(), e.getTime(), true, false, false));
            }
        }
        if (found.isEmpty() && !prefix.isEmpty()) throw new FileNotFoundException();
        return new JSONObject().put("items", new JSONArray(found.values())).put("archive", true);
    }

    /** Arşiv içindeki bir dosyayı da okuyabilen akış. */
    private InputStream open(File f) throws IOException {
        if (f.isFile()) return new FileInputStream(f);
        File archive = f;
        while (archive != null && !archive.exists()) archive = archive.getParentFile();
        if (archive == null || !archive.isFile()) throw new FileNotFoundException(f.getPath());
        ZipFile zip = new ZipFile(archive);
        ZipEntry e = zip.getEntry(f.getPath().substring(archive.getPath().length() + 1));
        if (e == null) { zip.close(); throw new FileNotFoundException(f.getPath()); }
        return new FilterInputStream(zip.getInputStream(e)) {
            @Override public void close() throws IOException { super.close(); zip.close(); }
        };
    }

    private static byte[] readUpTo(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while (out.size() < limit && (n = in.read(b, 0, Math.min(b.length, limit - out.size()))) > 0) out.write(b, 0, n);
        return out.toByteArray();
    }

    /** {text} ya da ikili/büyük dosyalarda {binary: base64 ilk 4 KB}. */
    @JavascriptInterface public String read(String path) {
        try (InputStream in = open(new File(path))) {
            byte[] data = readUpTo(in, 1024 * 1024 + 1);
            boolean binary = data.length > 1024 * 1024;
            for (int i = 0; !binary && i < data.length; i++) binary = data[i] == 0;
            if (!binary) {
                String text = new String(data, StandardCharsets.UTF_8);
                // UTF-8 olmayan dosyayı kaydederken bozmamak için salt hex göster.
                if (Arrays.equals(text.getBytes(StandardCharsets.UTF_8), data)) return new JSONObject().put("text", text).toString();
            }
            return new JSONObject().put("binary", Base64.encodeToString(data, 0, Math.min(data.length, 4096), Base64.NO_WRAP)).toString();
        } catch (Exception e) {
            try { return new JSONObject().put("error", error(e)).toString(); } catch (JSONException x) { return "{}"; }
        }
    }

    /** Boş dönerse kaydedildi, yoksa hata metni. Yazma yarıda kalırsa eski dosya korunur. */
    @JavascriptInterface public String save(String path, String text) {
        try {
            File file = new File(path);
            if (!file.getParentFile().isDirectory()) return "Arşiv içindeki dosyalar salt okunur";
            dispatch("write", new JSONObject().put("path", path).put("text", text));
            return "";
        } catch (Exception e) {
            return error(e);
        }
    }

    @JavascriptInterface public String disk(String path) {
        try {
            StatFs s = new StatFs(path);
            return new JSONObject().put("total", s.getTotalBytes()).put("free", s.getAvailableBytes()).toString();
        } catch (Exception e) {
            return "null";
        }
    }

    // ---- uzun süren işler ----

    @JavascriptInterface public void run(int id, String op, String json) {
        worker.execute(() -> {
            JSONObject result = new JSONObject();
            try {
                Object value = dispatch(op, new JSONObject(json));
                result.put("ok", value == null ? JSONObject.NULL : value);
            } catch (Exception e) {
                try { result.put("error", error(e)); } catch (JSONException ignored) { }
            }
            String js = "DM.done(" + id + "," + result.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029") + ")";
            app.runOnUiThread(() -> app.web.evaluateJavascript(js, null));
        });
    }

    private Object dispatch(String op, JSONObject a) throws Exception {
        String path = a.optString("path");
        File file = new File(path);
        switch (op) {
            case "transfer": {
                File target = new File(a.getString("to"));
                if (!target.isDirectory()) throw new IOException("Hedef bir klasör değil (arşiv içine yazılamaz)");
                for (File src : files(a.getJSONArray("paths"))) transfer(src, target, a.getBoolean("move"));
                return null;
            }
            case "delete":
                for (File f : files(a.getJSONArray("paths"))) delete(f);
                return null;
            case "rename": {
                File to = new File(a.getString("to"));
                if (to.exists()) throw new IOException("Bu adda dosya zaten var");
                if (!file.renameTo(to)) throw new IOException("Adlandırılamadı");
                return null;
            }
            case "mkdir":
                if (file.exists() || !file.mkdir()) throw new IOException("Klasör oluşturulamadı");
                return null;
            case "touch":
                if (!file.createNewFile()) throw new IOException("Dosya zaten var");
                return null;
            case "write": {
                File tmp = File.createTempFile(".dm", ".tmp", file.getParentFile());
                try {
                    try (OutputStream out = new FileOutputStream(tmp)) { out.write(a.getString("text").getBytes(StandardCharsets.UTF_8)); }
                    if (!tmp.renameTo(file)) throw new IOException("Kaydedilemedi");
                } finally {
                    tmp.delete();
                }
                return null;
            }
            case "zip": {
                File out = unique(new File(a.getString("to")), a.getString("name"));
                try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(out)))) {
                    for (File f : files(a.getJSONArray("paths"))) zip(zip, f, f.getName(), out);
                }
                return out.getName();
            }
            case "unzip": {
                File dir = unique(new File(a.getString("to")), a.getString("name"));
                unzip(file, dir);
                return dir.getName();
            }
            case "hash": {
                JSONObject r = new JSONObject();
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
            case "search": {
                JSONArray hits = new JSONArray();
                search(file, a.getString("q").toLowerCase(new Locale("tr")), a.getBoolean("content"), hits);
                return hits;
            }
            case "sizes": {
                JSONArray r = new JSONArray();
                File[] c = file.listFiles();
                if (c != null) for (File f : c) r.put(new JSONArray().put(f.getName()).put(size(f)));
                return r;
            }
            case "split": split(file, a.getInt("count")); return null;
            case "merge": return merge(files(a.getJSONArray("paths")));
            case "encrypt": return encrypt(file, a.getString("password").toCharArray());
            case "decrypt": return decrypt(file, a.getString("password").toCharArray());
            case "apk": return apkInfo(file);
            case "apps": return apps();
            case "extract": return extract(a.getString("pkg"), new File(a.getString("to")));
            case "shell": return shell(a.getString("command"), file);
            default: throw new IOException("Bilinmeyen işlem");
        }
    }

    private static List<File> files(JSONArray a) throws JSONException {
        List<File> r = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) r.add(new File(a.getString(i)));
        return r;
    }

    private static File unique(File dir, String name) throws IOException {
        if (name.isEmpty() || name.contains("/") || name.equals(".") || name.equals("..")) throw new IOException("Geçersiz ad");
        File f = new File(dir, name);
        int dot = name.lastIndexOf('.');
        for (int i = 1; f.exists(); i++)
            f = new File(dir, dot > 0 ? name.substring(0, dot) + " (" + i + ")" + name.substring(dot) : name + " (" + i + ")");
        return f;
    }

    private static boolean isLink(File f) { return Files.isSymbolicLink(f.toPath()); }

    private static void copyStream(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[65536];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
    }

    private void transfer(File src, File targetDir, boolean move) throws IOException {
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

    private void copy(File src, File dst) throws IOException {
        if (isLink(src)) return;
        if (src.isDirectory()) {
            if (!dst.mkdir()) throw new IOException("Klasör oluşturulamadı: " + dst.getName());
            File[] c = src.listFiles();
            if (c == null) throw new IOException("Okunamadı: " + src.getName());
            for (File f : c) copy(f, new File(dst, f.getName()));
        } else {
            try (InputStream in = open(src); OutputStream out = new FileOutputStream(dst)) { copyStream(in, out); }
            if (src.exists()) dst.setLastModified(src.lastModified());
        }
    }

    private static void delete(File f) throws IOException {
        if (!isLink(f) && f.isDirectory()) {
            File[] c = f.listFiles();
            if (c != null) for (File x : c) delete(x);
        }
        if ((f.exists() || isLink(f)) && !f.delete()) throw new IOException("Silinemedi: " + f.getName());
    }

    private static void zip(ZipOutputStream zip, File f, String name, File self) throws IOException {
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

    private static void unzip(File archive, File dir) throws IOException {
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

    private static String hex(byte[] d) {
        StringBuilder s = new StringBuilder();
        for (byte b : d) s.append(String.format("%02x", b & 0xff));
        return s.toString();
    }

    private void search(File dir, String q, boolean content, JSONArray hits) throws Exception {
        File[] c = dir.listFiles();
        if (c == null) return;
        Locale tr = new Locale("tr");
        for (File f : c) {
            if (hits.length() >= 300) return;
            boolean hit = f.getName().toLowerCase(tr).contains(q);
            if (!hit && content && f.isFile() && f.length() < 512 * 1024) {
                try (InputStream in = new FileInputStream(f)) {
                    hit = new String(readUpTo(in, 512 * 1024), StandardCharsets.UTF_8).toLowerCase(tr).contains(q);
                } catch (IOException ignored) { }
            }
            if (hit) hits.put(new JSONArray().put(f.getName()).put(dir.getPath()));
            if (f.isDirectory() && !isLink(f)) search(f, q, content, hits);
        }
    }

    private static long size(File f) {
        if (isLink(f)) return 0;
        if (f.isFile()) return f.length();
        long t = 0;
        File[] c = f.listFiles();
        if (c != null) for (File x : c) t += size(x);
        return t;
    }

    private static void split(File f, int count) throws IOException {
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

    private static String merge(List<File> parts) throws IOException {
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

    private static String encrypt(File f, char[] password) throws Exception {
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

    private static String decrypt(File f, char[] password) throws Exception {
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

    // ---- APK ve uygulamalar ----

    private PackageInfo archive(File f) {
        PackageManager pm = app.getPackageManager();
        PackageInfo p = pm.getPackageArchiveInfo(f.getPath(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (p != null && p.applicationInfo != null) {
            p.applicationInfo.sourceDir = f.getPath();
            p.applicationInfo.publicSourceDir = f.getPath();
        }
        return p;
    }

    private static byte[] png(Drawable d) {
        Bitmap b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, 96, 96);
        d.draw(new Canvas(b));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, out);
        return out.toByteArray();
    }

    /** İkonlar bellekte tutulur; aynı APK ya da resim yeniden çözülmez. */
    private final LruCache<String, byte[]> images = new LruCache<String, byte[]>(8 * 1024 * 1024) {
        @Override protected int sizeOf(String key, byte[] value) { return value.length; }
    };

    private static String stamp(File f) { return f.getPath() + ":" + f.lastModified() + ":" + f.length(); }

    byte[] apkIcon(String path) {
        File f = new File(path);
        String key = stamp(f);
        byte[] data = images.get(key);
        if (data != null) return data;
        PackageManager pm = app.getPackageManager();
        // İkon için imza istenmez: imza doğrulaması tüm APK'yı okur.
        PackageInfo p = pm.getPackageArchiveInfo(path, 0);
        if (p != null && p.applicationInfo != null) {
            p.applicationInfo.sourceDir = path;
            p.applicationInfo.publicSourceDir = path;
        }
        data = png(p == null || p.applicationInfo == null ? pm.getDefaultActivityIcon() : p.applicationInfo.loadIcon(pm));
        images.put(key, data);
        return data;
    }

    byte[] appIcon(String pkg) throws PackageManager.NameNotFoundException {
        return png(app.getPackageManager().getApplicationIcon(pkg));
    }

    byte[] thumb(String path) throws IOException {
        File f = new File(path);
        String key = stamp(f);
        byte[] cached = images.get(key);
        if (cached != null) return cached;
        Size size = new Size(96, 96);
        String n = f.getName().toLowerCase(Locale.ROOT);
        Bitmap b;
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            b = n.matches(".*\\.(mp4|mkv|webm|3gp)$")
                    ? ThumbnailUtils.createVideoThumbnail(f, size, null)
                    : ThumbnailUtils.createImageThumbnail(f, size, null);
        } else {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 8;
            b = BitmapFactory.decodeFile(path, o);
        }
        if (b == null) throw new IOException("Önizleme yok");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 80, out);
        images.put(key, out.toByteArray());
        return out.toByteArray();
    }

    private JSONObject apkInfo(File f) throws Exception {
        PackageInfo p = archive(f);
        if (p == null || p.applicationInfo == null) throw new IOException("APK okunamadı");
        ApplicationInfo a = p.applicationInfo;
        String signer = "İmzasız veya okunamadı";
        if (p.signingInfo != null) {
            Signature[] s = p.signingInfo.getApkContentsSigners();
            if (s != null && s.length > 0)
                signer = hex(MessageDigest.getInstance("SHA-256").digest(s[0].toByteArray())).substring(0, 16) + "…";
        }
        return new JSONObject().put("name", String.valueOf(a.loadLabel(app.getPackageManager())))
                .put("pkg", p.packageName).put("ver", String.valueOf(p.versionName))
                .put("code", p.getLongVersionCode()).put("signer", signer)
                .put("target", a.targetSdkVersion).put("min", a.minSdkVersion).put("size", f.length());
    }

    private JSONArray apps() throws JSONException {
        PackageManager pm = app.getPackageManager();
        List<JSONObject> list = new ArrayList<>();
        for (PackageInfo p : pm.getInstalledPackages(0)) {
            ApplicationInfo a = p.applicationInfo;
            if (a == null) continue;
            long bytes = 0;
            for (File f : apkFiles(a)) bytes += f.length();
            list.add(new JSONObject().put("name", String.valueOf(a.loadLabel(pm))).put("pkg", p.packageName)
                    .put("ver", String.valueOf(p.versionName)).put("size", bytes).put("time", p.lastUpdateTime)
                    .put("split", apkFiles(a).size() > 1).put("system", (a.flags & ApplicationInfo.FLAG_SYSTEM) != 0));
        }
        list.sort((x, y) -> x.optString("name").compareToIgnoreCase(y.optString("name")));
        return new JSONArray(list);
    }

    private static List<File> apkFiles(ApplicationInfo a) {
        List<File> r = new ArrayList<>();
        r.add(new File(a.sourceDir));
        if (a.splitSourceDirs != null) for (String s : a.splitSourceDirs) r.add(new File(s));
        return r;
    }

    /** Tek parçalı uygulama .apk, bölünmüş uygulama .apks olarak çıkarılır. */
    private String extract(String pkg, File dir) throws Exception {
        if (!dir.isDirectory()) throw new IOException("Hedef bir klasör değil");
        PackageManager pm = app.getPackageManager();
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

    // ---- uygulama, renk, müzik ----

    @JavascriptInterface public void launch(String pkg) {
        app.runOnUiThread(() -> {
            Intent i = app.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) app.startActivity(i);
            else android.widget.Toast.makeText(app, "Bu uygulama açılamıyor", android.widget.Toast.LENGTH_SHORT).show();
        });
    }

    @JavascriptInterface public void appSettings(String pkg) {
        app.runOnUiThread(() -> app.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))));
    }

    @JavascriptInterface public void statusColor(String color) {
        app.runOnUiThread(() -> app.getWindow().setStatusBarColor(android.graphics.Color.parseColor(color)));
    }

    private MediaPlayer player;
    private boolean finished;

    @JavascriptInterface public synchronized String play(String path) {
        stop();
        try {
            MediaPlayer m = new MediaPlayer();
            player = m;
            m.setOnCompletionListener(x -> finished = true);
            m.setDataSource(path);
            m.prepare();
            m.start();
            return "";
        } catch (Exception e) {
            stop();
            return "Çalınamadı";
        }
    }

    @JavascriptInterface public synchronized void playPause() {
        if (player == null) return;
        if (player.isPlaying()) player.pause();
        else { finished = false; player.start(); }
    }

    @JavascriptInterface public synchronized void seek(int ms) { if (player != null) player.seekTo(ms); }

    @JavascriptInterface public synchronized String playState() {
        if (player == null) return "null";
        try {
            JSONObject r = new JSONObject().put("position", player.getCurrentPosition()).put("duration", player.getDuration())
                    .put("playing", player.isPlaying()).put("done", finished);
            finished = false;
            return r.toString();
        } catch (JSONException e) {
            return "null";
        }
    }

    @JavascriptInterface public synchronized void stop() {
        finished = false;
        if (player != null) { player.release(); player = null; }
    }

    private String shell(String command, File cwd) throws Exception {
        File out = File.createTempFile("sh", ".txt", app.getCacheDir());
        Process p = new ProcessBuilder("sh", "-c", command).directory(cwd.isDirectory() ? cwd : app.getFilesDir())
                .redirectErrorStream(true).redirectOutput(out).start();
        boolean finished = p.waitFor(15, TimeUnit.SECONDS);
        if (!finished) p.destroyForcibly();
        try (InputStream in = new FileInputStream(out)) {
            return new String(readUpTo(in, 64 * 1024), StandardCharsets.UTF_8) + (finished ? "" : "\n[15 sn sonunda durduruldu]");
        } finally {
            out.delete();
        }
    }

    // ---- başka uygulamalar ----

    @JavascriptInterface public void open(String path, boolean share) {
        app.runOnUiThread(() -> {
            try {
                File f = new File(path);
                String ext = path.substring(path.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
                String type = ext.equals("apk") ? "application/vnd.android.package-archive"
                        : MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
                if (type == null) type = "*/*";
                Uri uri = FileShare.share(f);
                Intent i = share ? new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
                        : new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                app.startActivity(share ? Intent.createChooser(i, "Paylaş") : i);
            } catch (Exception e) {
                android.widget.Toast.makeText(app, "Açacak uygulama bulunamadı", android.widget.Toast.LENGTH_SHORT).show();
            }
        });
    }

    @JavascriptInterface public void exit() { app.runOnUiThread(app::finish); }
    @JavascriptInterface public void permission() { app.runOnUiThread(app::askPermission); }
    @JavascriptInterface public boolean allowed() { return app.hasPermission(); }
}
