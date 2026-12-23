package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.Dialog;
import android.content.pm.ApplicationInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** APK analiz araçları: URL/IP/anahtar avcısı ve reklam/analitik SDK tespiti. Açık dex üzerinde çalışır. */
final class Analyze {
    private Analyze() { }

    private static final Pattern URL = Pattern.compile("\\b(?:https?|ftp|ws|wss)://[^\\s\"'<>()\\[\\]{}]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern IP = Pattern.compile("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b");
    // olası anahtar/token imzaları
    private static final Pattern KEY = Pattern.compile(
            "AIza[0-9A-Za-z_\\-]{35}"                 // Google API key
          + "|AKIA[0-9A-Z]{16}"                       // AWS access key
          + "|gh[pousr]_[0-9A-Za-z]{20,}"             // GitHub token
          + "|xox[baprs]-[0-9A-Za-z\\-]{10,}"         // Slack
          + "|sk_(?:live|test)_[0-9A-Za-z]{10,}|pk_(?:live|test)_[0-9A-Za-z]{10,}" // Stripe
          + "|eyJ[0-9A-Za-z_\\-]{10,}\\.[0-9A-Za-z_\\-]{10,}\\.[0-9A-Za-z_\\-]{5,}" // JWT
          + "|[0-9]{9,12}:[A-Za-z0-9_\\-]{30,}");     // Firebase/FCM server key / bot token

    // paket ön eki -> {ad, tür}  (tür: true=reklam, false=analitik)
    private static final Object[][] SDKS = {
            {"Lcom/google/android/gms/ads", "AdMob", true},
            {"Lcom/google/android/gms/measurement", "Firebase Analytics", false},
            {"Lcom/google/firebase/analytics", "Firebase Analytics", false},
            {"Lcom/applovin", "AppLovin / MAX", true},
            {"Lcom/unity3d/ads", "Unity Ads", true},
            {"Lcom/unity3d/services", "Unity Ads", true},
            {"Lcom/ironsource", "IronSource", true},
            {"Lcom/facebook/ads", "Meta Audience Network", true},
            {"Lcom/vungle", "Vungle", true},
            {"Lcom/adcolony", "AdColony", true},
            {"Lcom/chartboost", "Chartboost", true},
            {"Lcom/mopub", "MoPub", true},
            {"Lcom/inmobi", "InMobi", true},
            {"Lcom/startapp", "StartApp", true},
            {"Lcom/bytedance/sdk", "Pangle (ByteDance)", true},
            {"Lcom/mbridge", "Mintegral", true},
            {"Lcom/tapjoy", "Tapjoy", true},
            {"Lcom/fyber", "Fyber", true},
            {"Lcom/smaato", "Smaato", true},
            {"Lcom/flurry", "Flurry", false},
            {"Lcom/amplitude", "Amplitude", false},
            {"Lcom/appsflyer", "AppsFlyer", false},
            {"Lcom/adjust/sdk", "Adjust", false},
            {"Lcom/onesignal", "OneSignal", false},
            {"Lcom/mixpanel", "Mixpanel", false},
            {"Lio/branch", "Branch", false},
            {"Lcom/segment", "Segment", false},
    };

    // ---- URL / IP / anahtar avcısı ----

    static void urlHunt(Activity a, DexEdit dex) {
        Ui.task(a, () -> {
            TreeSet<String> urls = new TreeSet<>(), ips = new TreeSet<>(), keys = new TreeSet<>();
            for (String s : dex.pool()) {
                if (s == null || s.length() < 4 || s.length() > 2000) continue;
                Matcher m = URL.matcher(s);
                while (m.find()) urls.add(m.group());
                Matcher mk = KEY.matcher(s);
                while (mk.find()) keys.add(mk.group());
                if (s.length() <= 64) {
                    Matcher mi = IP.matcher(s);
                    while (mi.find()) { String ip = mi.group(); if (validIp(ip)) ips.add(ip); }
                }
            }
            LinkedHashMap<String, List<String>> g = new LinkedHashMap<>();
            if (!urls.isEmpty()) g.put("URL (" + urls.size() + ")", new ArrayList<>(urls));
            if (!ips.isEmpty()) g.put("IP (" + ips.size() + ")", new ArrayList<>(ips));
            if (!keys.isEmpty()) g.put("Olası anahtar (" + keys.size() + ")", new ArrayList<>(keys));
            return g;
        }, g -> {
            if (g == null) return;
            if (g.isEmpty()) { Ui.message(a, "URL avcısı", "URL, IP ya da anahtar benzeri dize bulunamadı."); return; }
            showGroups(a, "URL / IP / Anahtar", "Dokun → kopyala. Olası anahtarlar yanlış pozitif olabilir.", g, true);
        });
    }

    private static boolean validIp(String ip) {
        String[] p = ip.split("\\.");
        if (p.length != 4) return false;
        for (String x : p) { try { int v = Integer.parseInt(x); if (v < 0 || v > 255) return false; } catch (Exception e) { return false; } }
        return !ip.equals("0.0.0.0") && !ip.startsWith("0.") && !ip.equals("127.0.0.1");
    }

    // ---- reklam / analitik SDK tespiti ----

    static void adSdk(Activity a, DexEdit dex) {
        Ui.task(a, () -> {
            Map<String, int[]> hit = new LinkedHashMap<>();   // ad -> {sayı, tür(1=reklam/0=analitik)}
            for (String type : dex.where.keySet()) {
                for (Object[] s : SDKS) {
                    if (type.startsWith((String) s[0])) {
                        int[] v = hit.get((String) s[1]);
                        if (v == null) { v = new int[]{0, ((Boolean) s[2]) ? 1 : 0}; hit.put((String) s[1], v); }
                        v[0]++;
                        break;
                    }
                }
            }
            List<Object[]> out = new ArrayList<>();
            for (Map.Entry<String, int[]> e : hit.entrySet()) out.add(new Object[]{e.getKey(), e.getValue()[0], e.getValue()[1] == 1});
            out.sort((x, y) -> (int) y[1] - (int) x[1]);
            return out;
        }, out -> {
            if (out == null) return;
            if (out.isEmpty()) { Ui.message(a, "Ad SDK tespiti", "Bilinen bir reklam/analitik SDK bulunamadı."); return; }
            showSdks(a, out);
        });
    }

    // ---- manifest analizi ----

    private static final Pattern RISKY_PERM = Pattern.compile(
            "INTERNET|SMS|CALL_|CALL_LOG|CONTACTS|LOCATION|RECORD_AUDIO|CAMERA|READ_PHONE|PHONE_STATE"
          + "|QUERY_ALL_PACKAGES|SYSTEM_ALERT_WINDOW|REQUEST_INSTALL|MANAGE_EXTERNAL|WRITE_EXTERNAL|READ_EXTERNAL"
          + "|ACCESSIBILITY|GET_ACCOUNTS|BODY_SENSORS|ACTIVITY_RECOGNITION|BLUETOOTH_CONNECT|NFC|READ_MEDIA", Pattern.CASE_INSENSITIVE);

    static void manifest(Activity a, DexEdit dex, java.io.File source) {
        if (source == null) { Ui.message(a, "Manifest", "Kaynak APK bulunamadı."); return; }
        Ui.task(a, () -> {
            PackageManager pm = a.getPackageManager();
            int f = PackageManager.GET_PERMISSIONS | PackageManager.GET_ACTIVITIES | PackageManager.GET_SERVICES
                  | PackageManager.GET_RECEIVERS | PackageManager.GET_PROVIDERS;
            PackageInfo pi = pm.getPackageArchiveInfo(source.getPath(), f);
            if (pi == null) return null;
            LinkedHashMap<String, List<String>> g = new LinkedHashMap<>();
            List<String> warn = new ArrayList<>();
            ApplicationInfo ai = pi.applicationInfo;
            if (ai != null) {
                if ((ai.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) warn.add("⚠ debuggable = true");
                if ((ai.flags & ApplicationInfo.FLAG_ALLOW_BACKUP) != 0) warn.add("allowBackup = true");
                warn.add("minSdk " + ai.minSdkVersion + "  ·  targetSdk " + ai.targetSdkVersion);
                warn.add("paket: " + pi.packageName);
            }
            if (!warn.isEmpty()) g.put("Bayraklar", warn);
            List<String> exp = new ArrayList<>();
            addExported(exp, pi.activities, "activity");
            addExported(exp, pi.services, "service");
            addExported(exp, pi.receivers, "receiver");
            addExported(exp, pi.providers, "provider");
            if (!exp.isEmpty()) g.put("Dışa açık bileşenler (" + exp.size() + ")", exp);
            if (pi.requestedPermissions != null) {
                List<String> risky = new ArrayList<>(), normal = new ArrayList<>();
                for (String p : pi.requestedPermissions) {
                    if (RISKY_PERM.matcher(p).find()) risky.add("⚠ " + p);
                    else normal.add(p);
                }
                List<String> perms = new ArrayList<>(risky);
                perms.addAll(normal);
                if (!perms.isEmpty()) g.put("İzinler (" + perms.size() + ", riskli ↑)", perms);
            }
            return g;
        }, g -> {
            if (g == null) { Ui.message(a, "Manifest", "Manifest okunamadı."); return; }
            if (g.isEmpty()) { Ui.message(a, "Manifest", "Öne çıkan bir şey bulunamadı."); return; }
            showGroups(a, "Manifest analizi", "Riskli öğeler ⚠ ile işaretli. Dokun → kopyala.", g, true);
        });
    }

    private static void addExported(List<String> out, ComponentInfo[] comps, String kind) {
        if (comps == null) return;
        for (ComponentInfo c : comps) {
            if (!c.exported) continue;
            String n = c.name == null ? "?" : c.name;
            int dot = n.lastIndexOf('.');
            out.add(kind + ": " + (dot < 0 ? n : n.substring(dot + 1)));
        }
    }

    // ---- ortak gösterim ----

    private static void showGroups(Activity a, String title, String sub, LinkedHashMap<String, List<String>> groups, boolean copyTap) {
        boolean dk = Ui.dark(a);
        int tint = Ui.themeTint(a);
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(a);
        header(a, box, title, d);
        TextView s = Ui.text(a, sub, 12.5f, Ui.mu(a));
        Ui.pad(s, 20, 0, 20, 8);
        box.addView(s);
        LinearLayout body = Ui.column(a);
        Ui.pad(body, 0, 0, 0, 10);
        ScrollView sv = new ScrollView(a);
        sv.addView(body);
        box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        for (Map.Entry<String, List<String>> e : groups.entrySet()) {
            TextView gl = Ui.text(a, e.getKey().toUpperCase(new Locale("tr")), 11.5f, tint);
            gl.setTypeface(Typeface.DEFAULT_BOLD);
            Ui.pad(gl, 20, 12, 20, 6);
            body.addView(gl);
            int n = 0;
            for (String v : e.getValue()) {
                if (++n > 400) { TextView more = Ui.text(a, "… " + (e.getValue().size() - 400) + " tane daha", 12, Ui.mu(a)); Ui.pad(more, 20, 4, 20, 4); body.addView(more); break; }
                TextView row = Ui.text(a, v, 13, Ui.tx(a));
                row.setTypeface(Typeface.MONOSPACE);
                row.setTextIsSelectable(true);
                Ui.pad(row, 20, 7, 20, 7);
                if (copyTap) { Ui.ripple(row); row.setOnClickListener(x -> Ui.copy(a, "Değer", v)); }
                body.addView(row);
            }
        }
        finish(a, d, box, dk);
    }

    private static void showSdks(Activity a, List<Object[]> list) {
        boolean dk = Ui.dark(a);
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(a);
        header(a, box, "Ad SDK tespiti (" + list.size() + ")", d);
        TextView s = Ui.text(a, "Bulunan reklam/analitik kütüphaneleri ve sınıf sayısı.", 12.5f, Ui.mu(a));
        Ui.pad(s, 20, 0, 20, 8);
        box.addView(s);
        LinearLayout body = Ui.column(a);
        Ui.pad(body, 12, 0, 12, 10);
        ScrollView sv = new ScrollView(a);
        sv.addView(body);
        box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        for (Object[] o : list) {
            String name = (String) o[0];
            int count = (int) o[1];
            boolean ad = (boolean) o[2];
            LinearLayout r = Ui.row(a);
            r.setGravity(Gravity.CENTER_VERTICAL);
            Ui.pad(r, 14, 12, 14, 12);
            GradientDrawable bg = Ui.round(dk ? 0xff1c242a : 0xffffffff, Ui.dp(a, 13));
            bg.setStroke(Ui.dp(a, 1), dk ? 0xff2a333a : 0xffe3e5e8);
            r.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(a, 8);
            r.setLayoutParams(lp);
            int fg = ad ? 0xffe0675c : 0xff4d9ee8, bgc = ad ? (dk ? 0xff3a1b1a : 0xfffdeae8) : (dk ? 0xff14293b : 0xffe6f1fb);
            TextView badge = Ui.text(a, ad ? "REKLAM" : "ANALİTİK", 9.5f, fg);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setBackground(Ui.round(bgc, Ui.dp(a, 6)));
            Ui.pad(badge, 7, 3, 7, 3);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2);
            bl.rightMargin = Ui.dp(a, 12);
            r.addView(badge, bl);
            TextView nm = Ui.text(a, name, 14.5f, Ui.tx(a));
            nm.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            r.addView(nm, new LinearLayout.LayoutParams(0, -2, 1));
            r.addView(Ui.text(a, count + " sınıf", 12, Ui.mu(a)));
            body.addView(r);
        }
        finish(a, d, box, dk);
    }

    private static void header(Activity a, LinearLayout box, String title, Dialog d) {
        LinearLayout head = Ui.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(head, 20, 14, 6, 6);
        ImageView ic = new ImageView(a);
        ic.setImageDrawable(Ui.icon(a, R.drawable.g_scan, Ui.themeTint(a)));
        head.addView(ic, Ui.dp(a, 24), Ui.dp(a, 24));
        TextView t = Ui.text(a, title, 20, Ui.tx(a));
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        Ui.pad(t, 12, 0, 0, 0);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(Ui.button(a, R.drawable.g_x, Ui.tx(a), "Kapat", d::dismiss), Ui.dp(a, 48), Ui.dp(a, 48));
        box.addView(head);
    }

    private static void finish(Activity a, Dialog d, LinearLayout box, boolean dk) {
        d.setContentView(box);
        d.getWindow().setBackgroundDrawableResource(dk ? R.drawable.dialog_bg_rounded_dark : R.drawable.dialog_bg_rounded);
        d.show();
        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        d.getWindow().setLayout(Math.min(Ui.dp(a, 460), dm.widthPixels - Ui.dp(a, 24)), (int) (dm.heightPixels * 0.86f));
    }
}
