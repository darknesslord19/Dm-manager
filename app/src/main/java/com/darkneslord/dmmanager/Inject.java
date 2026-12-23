package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import dalvik.system.DexClassLoader;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Sonradan eklenen (enjekte) sınıfları bulur: ekrana dialog/toast/overlay çıkaran sınıflar,
 * özellikle uygulamanın kendi paketine benzemeyenler. Bulunanı açma, çağıranları bulma,
 * pasif yapma (çağrılarını nop'lama), kaldırma ve deneme (gerçekten çalıştırma) seçenekleri.
 */
final class Inject {
    private Inject() { }

    static final Predicate<String> DIALOG = s -> s.contains("Landroid/app/Dialog;") || s.contains("AlertDialog")
            || s.contains("Landroid/app/AlertDialog") || s.contains("Landroidx/appcompat/app/AlertDialog");
    static final Predicate<String> TOAST = s -> s.contains("Landroid/widget/Toast;");
    static final Predicate<String> OVERLAY = s -> s.contains("Landroid/view/WindowManager")
            || s.contains("TYPE_APPLICATION_OVERLAY");
    static final Predicate<String> UI_ANY = s -> DIALOG.test(s) || TOAST.test(s) || OVERLAY.test(s);
    private static final java.util.regex.Pattern MOD_NAME = java.util.regex.Pattern.compile(
            "mod|hack|menu|inject|patch|cheat|dpmods|lucky|vip|unlock|overlay|float", java.util.regex.Pattern.CASE_INSENSITIVE);

    static final class Finding {
        String type, title, sub;
        int score;
        java.util.List<String> members;   // bu mod'a ait tüm smali parçaları (iç sınıflar dahil)
        String entry;                     // host'un onCreate'inde çağırdığı metot adı (varsa)
    }

    /** İç sınıfları atıp dış (ana) sınıfı verir: Lp/DPDialog$Cfg; -> Lp/DPDialog; */
    static String outer(String type) {
        int d = type.indexOf('$');
        return d < 0 ? type : type.substring(0, d) + ";";
    }

    /** Lp/q/DPDialog; -> DPDialog */
    static String simpleName(String type) {
        int s = type.lastIndexOf('/');
        return type.substring(s < 0 ? 1 : s + 1, type.length() - 1);
    }

    // invoke-... {..}, Lowner;->method(  →  owner=grup1, method=grup2
    private static final java.util.regex.Pattern INVOKE = java.util.regex.Pattern.compile(
            "invoke-[\\w-]+(?:/range)?\\s*\\{[^}]*\\}\\s*,\\s*(L[\\w/$]+;)->([A-Za-z_<][\\w$<>]*)\\(");

    /** ".method public static onCreate(...)V" → onCreate */
    private static String methodOf(String decl) {
        int p = decl.indexOf('(');
        if (p < 0) return "";
        int sp = decl.lastIndexOf(' ', p);
        return decl.substring(sp + 1, p);
    }

    /** Hangi yaşam döngüsü metodundan çağrıldığı: onCreate en güçlü sinyal ("anahtar buraya eklenir"). */
    private static int rankOf(String enclosing) {
        String e = enclosing.toLowerCase(Locale.ROOT);
        if (e.equals("oncreate")) return 5;
        if (e.equals("attachbasecontext")) return 4;
        if (e.equals("<clinit>")) return 3;
        if (e.equals("onresume") || e.equals("onstart") || e.equals("onwindowfocuschanged")) return 2;
        if (e.equals("main")) return 2;
        return 1;
    }

    /**
     * Host'un (mod dışı bir sınıfın) mod üzerinde çağırdığı giriş metodu adı; yoksa null.
     * Gerçek invoke satırlarını tarar ve en çok onCreate/attachBaseContext/&lt;clinit&gt; içinden
     * çağrılanı seçer — "onCreate'e eklenen anahtar" bu şekilde kesin bulunur.
     */
    static String injectedEntry(DexEdit dex, java.util.List<String> members) {
        String best = null;
        int bestRank = -1;
        for (String caller : dex.where.keySet()) {
            if (members.contains(caller)) continue;
            boolean hit = false;
            for (String m : members) { try { if (dex.refers(caller, s -> s.contains(m))) { hit = true; break; } } catch (Exception e) { } }
            if (!hit) continue;
            String smali;
            try { smali = dex.smali(caller); } catch (Exception e) { continue; }
            String method = "";
            for (String row : smali.split("\n", -1)) {
                String t = row.trim();
                if (t.startsWith(".method")) { method = methodOf(t); continue; }
                if (t.startsWith(".end method")) { method = ""; continue; }
                if (!t.startsWith("invoke-")) continue;
                java.util.regex.Matcher mt = INVOKE.matcher(t);
                if (!mt.find()) continue;
                String owner = mt.group(1), name = mt.group(2);
                if (!members.contains(owner) || name.equals("<init>")) continue;
                int rank = rankOf(method);
                if (rank > bestRank) { bestRank = rank; best = name; if (rank == 5) return best; }
            }
        }
        return best;
    }

    static String pkg2(String type) {
        int a = type.indexOf('/');
        if (a < 0) return type;
        int b = type.indexOf('/', a + 1);
        return b < 0 ? type.substring(0, a) : type.substring(0, b);
    }

    /** Bir sınıf enjekte mod adayı mı? Tek geçişte eler: önce hızlı aday kontrolü, sonra sadece aday için ayrıntı. */
    static Finding detect(DexEdit dex, String type, Map<String, Integer> pkgCount) {
        // Hızlı ön eleme: tek refers geçişi (çoğu sınıf burada elenir).
        if (!dex.refers(type, UI_ANY)) return null;
        // Sadece enjekte gibi görünenler: tek paket (az sınıf) ya da mod adı. SDK gürültüsünü at.
        int pc = pkgCount.containsKey(pkg2(type)) ? pkgCount.get(pkg2(type)) : 0;
        boolean rare = pc <= 4;
        boolean kw = MOD_NAME.matcher(type).find();
        if (!(rare || kw)) return null;
        boolean dialog = dex.refers(type, DIALOG);
        boolean toast = dex.refers(type, TOAST);
        boolean overlay = dex.refers(type, OVERLAY);
        Finding f = new Finding();
        f.type = type;
        int s = type.lastIndexOf('/');
        String cls = type.substring(s < 0 ? 1 : s + 1, type.length() - 1);
        String pkg = type.substring(1, (s < 0 ? type.length() - 1 : s)).replace('/', '.');
        f.title = cls;
        List<String> tags = new ArrayList<>();
        if (dialog) tags.add("dialog");
        if (toast) tags.add("toast");
        if (overlay) tags.add("overlay");
        if (rare) tags.add("tek paket");
        if (kw) tags.add("mod adı");
        f.sub = pkg + "  ·  " + TextUtils.join(", ", tags);
        f.score = (dialog ? 60 : 0) + (toast ? 40 : 0) + (overlay ? 55 : 0) + (rare ? 40 : 0) + (kw ? 30 : 0);
        return f;
    }

    /** Bu mod'a yapılan invoke çağrılarının yeri: {çağıran tür, satır no, satır metni}. "invokeleri göster". */
    static java.util.List<String[]> callSites(DexEdit dex, java.util.List<String> members) {
        java.util.List<String[]> r = new java.util.ArrayList<>();
        for (String caller : dex.where.keySet()) {
            if (members.contains(caller)) continue;
            boolean hit = false;
            for (String m : members) { try { if (dex.refers(caller, s -> s.contains(m))) { hit = true; break; } } catch (Exception e) { } }
            if (!hit) continue;
            String smali;
            try { smali = dex.smali(caller); } catch (Exception e) { continue; }
            String[] rows = smali.split("\n", -1);
            String method = "";
            for (int i = 0; i < rows.length; i++) {
                String t = rows[i].trim();
                if (t.startsWith(".method")) { method = methodOf(t); continue; }
                if (t.startsWith(".end method")) { method = ""; continue; }
                if (!t.startsWith("invoke-")) continue;
                java.util.regex.Matcher mt = INVOKE.matcher(t);
                if (mt.find() && members.contains(mt.group(1))) {
                    String ctx = method.isEmpty() ? "" : method + "() → ";
                    r.add(new String[]{caller, String.valueOf(i + 1), ctx + t});
                }
            }
        }
        return r;
    }

    /** Bu sınıfı çağıran (invoke eden) diğer sınıflar. */
    static List<String> callers(DexEdit dex, String type) {
        List<String> r = new ArrayList<>();
        Predicate<String> p = s -> s.contains(type);
        for (String c : dex.where.keySet()) {
            if (c.equals(type)) continue;
            try { if (dex.refers(c, p)) r.add(c); } catch (Exception ignored) { }
        }
        return r;
    }

    /** Pasif yap: bu sınıfa yapılan tüm invoke çağrılarını kaldırır (nop). {değişen sınıf, kaldırılan çağrı}. */
    static int[] disableCalls(DexEdit dex, String type, File dir) throws Exception {
        String ref = type + "->";
        int classes = 0, calls = 0;
        for (String c : new ArrayList<>(dex.where.keySet())) {
            if (c.equals(type)) continue;
            String smali;
            try { smali = dex.smali(c); } catch (Exception e) { continue; }
            if (!smali.contains(ref)) continue;
            String[] rows = smali.split("\n", -1);
            StringBuilder out = new StringBuilder();
            boolean awaitResult = false;
            int removed = 0;
            for (String row : rows) {
                String t = row.trim();
                if (awaitResult && t.startsWith("move-result")) {
                    String reg = t.substring(t.lastIndexOf(' ') + 1);
                    int sp = 0; while (sp < row.length() && (row.charAt(sp) == ' ' || row.charAt(sp) == '\t')) sp++;
                    String indent = row.substring(0, sp);
                    if (t.startsWith("move-result-wide")) out.append(indent).append("const-wide/16 ").append(reg).append(", 0x0\n");
                    else out.append(indent).append("const/4 ").append(reg).append(", 0x0\n");
                    awaitResult = false;
                    continue;
                }
                if (t.startsWith("invoke-") && t.contains(ref)) { awaitResult = true; removed++; continue; }
                if (!t.isEmpty() && !t.startsWith("#") && !t.startsWith(".") && !t.startsWith(":")) awaitResult = false;
                out.append(row).append('\n');
            }
            if (removed == 0) continue;
            try { dex.compile(c, out.toString(), dir); classes++; calls += removed; }
            catch (Exception ignored) { }
        }
        return new int[]{classes, calls};
    }

    // ---- gerçekten çalıştırma (deneme) ----

    /** Arka planda: kaynağı salt-okunur kopyalayıp DexClassLoader ile sınıfı yükler. */
    static Class<?> load(Activity a, File source, String type) throws Exception {
        File dir = new File(a.getCacheDir(), "trydex");
        dir.mkdirs();
        File copy = new File(dir, "try" + (source.getName().toLowerCase(Locale.ROOT).endsWith(".apk") ? ".apk" : ".dex"));
        Files.copy(source.toPath(), copy.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        copy.setWritable(false, false);
        copy.setReadOnly();
        File opt = new File(dir, "opt");
        opt.mkdirs();
        DexClassLoader loader = new DexClassLoader(copy.getAbsolutePath(), opt.getAbsolutePath(), null, a.getClassLoader());
        String dot = type.substring(1, type.length() - 1).replace('/', '.');
        return loader.loadClass(dot);
    }

    /** Gerçek sebebi (InvocationTargetException vb. sarmalayıcıları açarak) okunur bir mesaja çevirir. */
    static String rootMsg(Throwable t) {
        while (t.getCause() != null && t.getCause() != t) t = t.getCause();
        String m = t.getMessage();
        return t.getClass().getSimpleName() + (m == null ? "" : ": " + m);
    }

    /** UI thread'de: uygun giriş metodunu bulup çağırır (dialog/toast burada açılır). Bir aday patlarsa diğerini dener. */
    static String invokeEntry(Activity a, Class<?> cls, String preferred, java.util.function.Consumer<Dialog> onDialog) throws Throwable {
        Throwable last = null;
        // 0) host'un onCreate'inde çağırdığı metot (varsa) önce denenir
        if (preferred != null) {
            for (Method m : cls.getDeclaredMethods()) {
                if (!m.getName().equals(preferred) || m.getReturnType() != void.class) continue;
                Class<?>[] pt = m.getParameterTypes();
                try {
                    m.setAccessible(true);
                    if (Modifier.isStatic(m.getModifiers())) {
                        if (pt.length == 0) { m.invoke(null); return "static " + preferred + "() [onCreate'teki çağrı]"; }
                        if (pt.length == 1 && ctxParam(pt[0])) { m.invoke(null, a); return "static " + preferred + "(Context) [onCreate'teki çağrı]"; }
                    }
                } catch (Throwable t) { last = t; }
            }
        }
        // 1) static void m(Activity/Context)
        for (Method m : cls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class && m.getParameterTypes().length == 1 && ctxParam(m.getParameterTypes()[0])) {
                try { m.setAccessible(true); m.invoke(null, a); return "static " + m.getName() + "(Context) çağrıldı."; }
                catch (Throwable t) { last = t; }
            }
        }
        // 2) static void show/open/display/main (argümansız)
        for (Method m : cls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class && m.getParameterTypes().length == 0 && entryName(m.getName())) {
                try { m.setAccessible(true); m.invoke(null); return "static " + m.getName() + "() çağrıldı."; }
                catch (Throwable t) { last = t; }
            }
        }
        // 3) new(Activity/Context) [+ show()]
        for (Constructor<?> c : cls.getDeclaredConstructors()) {
            if (c.getParameterTypes().length == 1 && ctxParam(c.getParameterTypes()[0])) {
                try {
                    c.setAccessible(true);
                    Object o = c.newInstance(a);
                    if (o instanceof Dialog) { if (onDialog != null) onDialog.accept((Dialog) o); ((Dialog) o).show(); return "new(Context) + Dialog.show()."; }
                    String shown = callShow(o, a);
                    if (shown != null) return "new(Context) + " + shown + " çağrıldı.";
                    last = new NoSuchMethodException("new(Context) oldu ama show() yok");
                } catch (Throwable t) { last = t; }
            }
        }
        // 4) new() [+ show(Activity)/show()]
        for (Constructor<?> c : cls.getDeclaredConstructors()) {
            if (c.getParameterTypes().length == 0) {
                try {
                    c.setAccessible(true);
                    Object o = c.newInstance();
                    if (o instanceof Dialog) { if (onDialog != null) onDialog.accept((Dialog) o); ((Dialog) o).show(); return "new() + Dialog.show()."; }
                    String shown = callShow(o, a);
                    if (shown != null) return "new() + " + shown + " çağrıldı.";
                } catch (Throwable t) { last = t; }
            }
        }
        if (last != null) throw last;
        throw new NoSuchMethodException("Uygun giriş metodu yok (ör. show(Activity) / static show(Context)).");
    }

    private static boolean ctxParam(Class<?> p) { return p == Context.class || p == Activity.class || p.isAssignableFrom(Activity.class); }
    private static boolean entryName(String n) {
        String s = n.toLowerCase(Locale.ROOT);
        return s.equals("show") || s.equals("open") || s.equals("display") || s.equals("main") || s.equals("init") || s.startsWith("show");
    }

    private static String callShow(Object o, Activity a) {
        for (Method m : o.getClass().getDeclaredMethods()) {
            if (!entryName(m.getName()) || m.getReturnType() != void.class) continue;
            try {
                if (m.getParameterTypes().length == 0) { m.setAccessible(true); m.invoke(o); return m.getName() + "()"; }
                if (m.getParameterTypes().length == 1 && ctxParam(m.getParameterTypes()[0])) { m.setAccessible(true); m.invoke(o, a); return m.getName() + "(Context)"; }
            } catch (Exception ignored) { }
        }
        return null;
    }

    // ---- sonuç ekranı ----

    interface Callbacks {
        void open(Finding f);
        void callers(Finding f);
        void disable(Finding f);
        void remove(Finding f);
        void run(Finding f);
    }

    static void show(Activity a, List<Finding> all, Callbacks cb) {
        show(a, "Eklenen sınıflar", "Ekrana dialog/toast/overlay çıkaran sınıflar. En olası mod en üstte.", all, cb, false);
    }

    static void show(Activity a, String titleText, String subText, List<Finding> all, Callbacks cb, boolean testOnly) {
        boolean dk = Ui.dark(a);
        int accent = Ui.accent(a);
        android.app.Dialog d = new android.app.Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(a);

        LinearLayout head = Ui.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(head, 20, 14, 6, 6);
        ImageView ic = new ImageView(a);
        ic.setImageDrawable(Ui.icon(a, R.drawable.g_scan, accent));
        head.addView(ic, Ui.dp(a, 24), Ui.dp(a, 24));
        TextView title = Ui.text(a, titleText, 20, Ui.tx(a));
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        Ui.pad(title, 12, 0, 0, 0);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(Ui.button(a, R.drawable.g_x, Ui.tx(a), "Kapat", d::dismiss), Ui.dp(a, 48), Ui.dp(a, 48));
        box.addView(head);

        TextView sum = Ui.text(a, subText, 13, Ui.mu(a));
        Ui.pad(sum, 20, 0, 20, 8);
        box.addView(sum);

        LinearLayout body = Ui.column(a);
        Ui.pad(body, 12, 0, 12, 8);
        ScrollView sv = new ScrollView(a);
        sv.addView(body);
        box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        for (Finding f : all) body.addView(card(a, f, dk, accent, cb, d, testOnly));

        d.setContentView(box);
        d.getWindow().setBackgroundDrawableResource(dk ? R.drawable.dialog_bg_rounded_dark : R.drawable.dialog_bg_rounded);
        d.show();
        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        d.getWindow().setLayout(Math.min(Ui.dp(a, 460), dm.widthPixels - Ui.dp(a, 24)), (int) (dm.heightPixels * 0.88f));
    }

    private static View card(Activity a, Finding f, boolean dk, int accent, Callbacks cb, android.app.Dialog host, boolean testOnly) {
        int tint = Ui.themeTint(a);
        LinearLayout c = Ui.column(a);
        Ui.pad(c, 14, 12, 14, 10);
        GradientDrawable bg = Ui.round(dk ? 0xff2e2e2e : 0xffffffff, Ui.dp(a, 14));
        bg.setStroke(Ui.dp(a, 1), dk ? 0xff444444 : 0xffe3e5e8);
        c.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(a, 8);
        c.setLayoutParams(lp);

        TextView t = Ui.text(a, f.title, 15, Ui.tx(a));
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        c.addView(t);
        TextView sub = Ui.text(a, f.sub, 12.5f, Ui.mu(a));
        Ui.pad(sub, 0, 3, 0, 0);
        c.addView(sub);

        View sep = new View(a);
        sep.setBackgroundColor(dk ? 0xff3a3a3a : 0xfff1f3f4);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, Ui.dp(a, 1));
        sl.topMargin = Ui.dp(a, 10);
        c.addView(sep, sl);
        LinearLayout row = Ui.row(a);
        Ui.pad(row, 0, 4, 0, 0);
        row.addView(tile(a, R.drawable.g_folder_open, "Aç", tint, () -> cb.open(f)));
        row.addView(tile(a, R.drawable.g_play, "Dene", tint, () -> cb.run(f)));
        row.addView(tile(a, R.drawable.g_link, "Çağıranlar", tint, () -> cb.callers(f)));
        if (!testOnly) {
            row.addView(tile(a, R.drawable.g_pause, "Pasif", 0xffb45309, () -> cb.disable(f)));
            row.addView(tile(a, R.drawable.g_trash, "Kaldır", 0xffc62828, () -> cb.remove(f)));
        }
        c.addView(row);
        return c;
    }

    /** İkon üstte, altında kısa yazı; tıklanabilir aksiyon. */
    private static View tile(Activity a, int icon, String label, int color, Runnable run) {
        LinearLayout t = Ui.column(a);
        t.setGravity(Gravity.CENTER);
        Ui.pad(t, 2, 8, 2, 8);
        Ui.ripple(t);
        t.setClickable(true);
        t.setOnClickListener(v -> run.run());
        ImageView iv = new ImageView(a);
        iv.setImageDrawable(Ui.icon(a, icon, color));
        t.addView(iv, Ui.dp(a, 23), Ui.dp(a, 23));
        TextView lb = Ui.text(a, label, 11.5f, color);
        lb.setGravity(Gravity.CENTER);
        lb.setSingleLine(true);
        Ui.pad(lb, 0, 5, 0, 0);
        t.addView(lb);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        return t;
    }
}
