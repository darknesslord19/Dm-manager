package com.darkneslord.dmmanager;

import android.content.Context;
import android.content.SharedPreferences;
import bin.mt.plugin.api.LocalString;
import bin.mt.plugin.api.MTPluginContext;
import com.android.dx.cf.direct.DirectClassFile;
import com.android.dx.cf.direct.StdAttributeFactory;
import com.android.dx.command.dexer.DxContext;
import com.android.dx.dex.DexOptions;
import com.android.dx.dex.cf.CfOptions;
import com.android.dx.dex.cf.CfTranslator;
import com.android.dx.dex.file.DexFile;
import dalvik.system.DexClassLoader;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.json.JSONArray;
import org.json.JSONObject;

/** .mtp eklentileri: açma, telefonda derleme, yükleme. */
final class Plugins {
    private Plugins() { }

    static final class Info {
        File dir;
        String id, name, description, version, preference;
        final List<String> interfaces = new ArrayList<>();
    }

    private static File home(Context c) { return new File(c.getFilesDir(), "plugins"); }

    static List<Info> installed(Context c) {
        List<Info> r = new ArrayList<>();
        File[] dirs = home(c).listFiles();
        if (dirs != null) {
            Arrays.sort(dirs);
            for (File d : dirs) {
                if (d.getName().startsWith(".")) continue;
                try { r.add(read(d)); } catch (Exception e) { /* bozuk kurulum listelenmez */ }
            }
        }
        return r;
    }

    private static String text(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) { return new String(Engine.readUpTo(in, 1 << 20), StandardCharsets.UTF_8); }
    }

    private static Info read(File dir) throws Exception {
        // org.json açıklama satırlarını ve tırnaksız anahtarları kabul eder.
        JSONObject m = new JSONObject(text(new File(dir, "manifest.json")));
        Info i = new Info();
        i.dir = dir;
        i.id = m.getString("pluginID");
        if (!i.id.matches("[A-Za-z0-9_][A-Za-z0-9_.]*")) throw new IOException("Geçersiz eklenti kimliği");
        LocalString s = strings(dir, "String");
        i.name = resolve(s, m.optString("name", i.id));
        i.description = resolve(s, m.optString("description", ""));
        i.version = m.optString("versionName", "");
        i.preference = m.optString("mainPreference", "");
        JSONArray a = m.optJSONArray("interfaces");
        if (a != null) for (int k = 0; k < a.length(); k++) i.interfaces.add(a.getString(k));
        return i;
    }

    private static String resolve(LocalString s, String v) {
        return v.startsWith("{") && v.endsWith("}") ? s.get(v.substring(1, v.length() - 1)) : v;
    }

    /** assets/String.mtl (varsa String-tr.mtl): "anahtar: değer" satırları. */
    private static LocalString strings(File dir, String name) {
        Map<String, String> values = new HashMap<>();
        for (String suffix : new String[]{"", "-tr"}) {
            File f = new File(dir, "assets/" + name.replace("/", "").replace("\\", "") + suffix + ".mtl");
            if (!f.isFile()) continue;
            try {
                for (String line : text(f).split("\r?\n")) {
                    int colon = line.indexOf(':');
                    if (colon > 0) values.put(line.substring(0, colon).trim(), line.substring(colon + 1).trim().replace("\\n", "\n"));
                }
            } catch (IOException e) {
                break;
            }
        }
        return key -> values.containsKey(key) ? values.get(key) : key;
    }

    /** Kurar; eskisi varsa yerine geçer. Uzun sürer, arka planda çağrılmalı. */
    static Info install(Context c, File mtp) throws Exception {
        File temp = new File(home(c), ".kurulum");
        clear(temp);
        if (!temp.mkdirs()) throw new IOException("Klasör oluşturulamadı");
        try {
            unzip(mtp, temp);
            Info info = read(temp);
            compile(c, temp);
            File target = new File(home(c), info.id);
            clear(target);
            if (!temp.renameTo(target)) throw new IOException("Kurulamadı");
            return read(target);
        } finally {
            clear(temp);
        }
    }

    static void remove(Context c, Info info) throws IOException {
        Engine.delete(info.dir);
        c.getSharedPreferences("plugin_" + info.id, 0).edit().clear().apply();
    }

    private static void clear(File f) throws IOException {
        if (f.exists()) Engine.delete(f);
    }

    private static void unzip(File archive, File dir) throws IOException {
        String root = dir.getCanonicalPath() + "/";
        long total = 0;
        try (ZipFile zip = new ZipFile(archive)) {
            Enumeration<? extends ZipEntry> all = zip.entries();
            byte[] b = new byte[8192];
            while (all.hasMoreElements()) {
                ZipEntry e = all.nextElement();
                File out = new File(dir, e.getName());
                if (!out.getCanonicalPath().startsWith(root)) throw new IOException("Güvensiz dosya adı: " + e.getName());
                if (e.isDirectory()) continue;
                out.getParentFile().mkdirs();
                try (InputStream in = zip.getInputStream(e); OutputStream o = new FileOutputStream(out)) {
                    int n;
                    while ((n = in.read(b)) > 0) {
                        total += n;
                        if (total > 50 << 20) throw new IOException("Eklenti çok büyük");
                        o.write(b, 0, n);
                    }
                }
            }
        }
    }

    /** Derleme için gereken android.jar ve arayüz kaynakları; uygulamanın içinden çıkarılır. */
    private static File sdk(Context c) throws Exception {
        long stamp = new File(c.getPackageCodePath()).lastModified();
        File dir = new File(c.getFilesDir(), "sdk"), done = new File(dir, String.valueOf(stamp));
        if (done.exists()) return dir;
        clear(dir);
        copy(c, "android.jar", new File(dir, "android.jar"));
        tree(c, "pluginapi", new File(dir, "api"));
        done.createNewFile();
        return dir;
    }

    private static void copy(Context c, String asset, File to) throws IOException {
        to.getParentFile().mkdirs();
        try (InputStream in = c.getAssets().open(asset); OutputStream out = new FileOutputStream(to)) {
            byte[] b = new byte[65536];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
        }
    }

    private static void tree(Context c, String asset, File to) throws IOException {
        String[] children = c.getAssets().list(asset);
        if (children == null || children.length == 0) { copy(c, asset, to); return; }
        for (String child : children) tree(c, asset + "/" + child, new File(to, child));
    }

    private static void find(File dir, String suffix, List<File> out) {
        File[] all = dir.listFiles();
        if (all == null) return;
        for (File f : all)
            if (f.isDirectory()) find(f, suffix, out);
            else if (f.getName().endsWith(suffix)) out.add(f);
    }

    private static void compile(Context c, File plugin) throws Exception {
        File sdk = sdk(c), classes = new File(plugin, "classes");
        List<File> sources = new ArrayList<>(), libs = new ArrayList<>();
        find(new File(plugin, "src"), ".java", sources);
        find(new File(plugin, "libs"), ".jar", libs);
        if (sources.isEmpty()) throw new IOException("Eklentide derlenecek kaynak (src/*.java) yok");
        StringBuilder path = new StringBuilder();
        for (File f : libs) path.append(path.length() == 0 ? "" : ":").append(f.getPath());
        List<String> args = new ArrayList<>(Arrays.asList("-1.7", "-nowarn", "-proc:none", "-encoding", "UTF-8",
                "-bootclasspath", new File(sdk, "android.jar").getPath(),
                "-sourcepath", new File(sdk, "api").getPath(), "-d", classes.getPath()));
        if (path.length() > 0) { args.add("-classpath"); args.add(path.toString()); }
        for (File f : sources) args.add(f.getPath());
        StringWriter errors = new StringWriter();
        boolean ok = new org.eclipse.jdt.internal.compiler.batch.Main(new PrintWriter(new StringWriter()), new PrintWriter(errors), false, null, null)
                .compile(args.toArray(new String[0]));
        if (!ok) {
            String e = errors.toString();
            throw new IOException("Derlenemedi:\n" + (e.length() > 900 ? e.substring(0, 900) : e));
        }
        // Arayüz sınıfları uygulamada zaten var.
        clear(new File(classes, "bin/mt/plugin/api"));
        clear(new File(classes, "android/support/annotation"));
        dex(classes, libs, new File(plugin, "plugin.dex"));
        clear(classes);
    }

    private static void dex(File classes, List<File> libs, File out) throws Exception {
        DexOptions options = new DexOptions();
        options.minSdkVersion = 26;
        DexFile dex = new DexFile(options);
        DxContext context = new DxContext();
        Set<String> seen = new HashSet<>();
        List<File> own = new ArrayList<>();
        find(classes, ".class", own);
        for (File f : own) {
            String name = f.getPath().substring(classes.getPath().length() + 1);
            try (InputStream in = new FileInputStream(f)) { add(dex, context, options, seen, name, Engine.readUpTo(in, 8 << 20)); }
        }
        for (File jar : libs)
            try (ZipFile zip = new ZipFile(jar)) {
                Enumeration<? extends ZipEntry> all = zip.entries();
                while (all.hasMoreElements()) {
                    ZipEntry e = all.nextElement();
                    if (!e.getName().endsWith(".class") || e.getName().startsWith("META-INF/") || e.getName().endsWith("-info.class")) continue;
                    try (InputStream in = zip.getInputStream(e)) { add(dex, context, options, seen, e.getName(), Engine.readUpTo(in, 8 << 20)); }
                }
            }
        try (OutputStream o = new FileOutputStream(out)) { o.write(dex.toDex(null, false)); }
        // Android 14 yazılabilir dex dosyasını yüklemez.
        out.setReadOnly();
    }

    private static void add(DexFile dex, DxContext context, DexOptions options, Set<String> seen, String name, byte[] bytes) {
        if (!seen.add(name)) return;
        DirectClassFile cf = new DirectClassFile(bytes, name, false);
        cf.setAttributeFactory(StdAttributeFactory.THE_ONE);
        cf.getMagic();
        dex.add(CfTranslator.translate(context, cf, bytes, new CfOptions(), options, dex));
    }

    private static final Map<String, ClassLoader> loaders = new HashMap<>();

    static Object create(Context c, Info info, String className) throws Exception {
        File dex = new File(info.dir, "plugin.dex");
        String key = dex.getPath() + dex.lastModified();
        ClassLoader l = loaders.get(key);
        if (l == null) {
            l = new DexClassLoader(dex.getPath(), c.getCodeCacheDir().getPath(), null, c.getClassLoader());
            loaders.put(key, l);
        }
        return l.loadClass(className).getDeclaredConstructor().newInstance();
    }

    static MTPluginContext context(Context c, Info info) {
        Context app = c.getApplicationContext();
        LocalString main = strings(info.dir, "String");
        return new MTPluginContext() {
            @Override public Context getContext() { return app; }
            @Override public SharedPreferences getPreferences() { return app.getSharedPreferences("plugin_" + info.id, 0); }
            @Override public LocalString getLocalString() { return main; }
            @Override public LocalString getAssetLocalString(String name) { return strings(info.dir, name); }
            @Override public String getString(String key) { return main.get(key); }
        };
    }
}
