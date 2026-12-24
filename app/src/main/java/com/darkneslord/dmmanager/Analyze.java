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

    // ---- Gömülü sır tarayıcı ----

    // {etiket, regex, risk}
    private static final Object[][] SECRET_DEFS = {
            {"Google API", "AIza[0-9A-Za-z_\\-]{35}", Perms.HIGH},
            {"AWS anahtarı", "AKIA[0-9A-Z]{16}", Perms.HIGH},
            {"GitHub token", "gh[pousr]_[0-9A-Za-z]{20,}", Perms.HIGH},
            {"Slack token", "xox[baprs]-[0-9A-Za-z\\-]{10,}", Perms.HIGH},
            {"Stripe (canlı)", "(?:sk|rk)_live_[0-9A-Za-z]{10,}", Perms.HIGH},
            {"Stripe (test)", "(?:sk|pk|rk)_test_[0-9A-Za-z]{10,}", Perms.MED},
            {"JWT", "eyJ[0-9A-Za-z_\\-]{10,}\\.[0-9A-Za-z_\\-]{10,}\\.[0-9A-Za-z_\\-]{5,}", Perms.MED},
            {"Firebase / FCM", "[0-9]{9,12}:[A-Za-z0-9_\\-]{30,}", Perms.HIGH},
            {"Google OAuth", "[0-9]+-[0-9a-z]+\\.apps\\.googleusercontent\\.com", Perms.MED},
            {"Özel anahtar (PEM)", "-----BEGIN [A-Z ]*PRIVATE KEY-----", Perms.HIGH},
    };
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9+/_\\-]{32,120}={0,2}");

    static void secrets(Activity a, DexEdit dex) {
        Ui.task(a, () -> {
            Pattern[] pats = new Pattern[SECRET_DEFS.length];
            TreeSet<String>[] hits = new TreeSet[SECRET_DEFS.length];
            for (int i = 0; i < SECRET_DEFS.length; i++) { pats[i] = Pattern.compile((String) SECRET_DEFS[i][1]); hits[i] = new TreeSet<>(); }
            TreeSet<String> matched = new TreeSet<>(), entropy = new TreeSet<>();
            for (String s : dex.pool()) {
                if (s == null || s.length() < 8 || s.length() > 4000) continue;
                for (int i = 0; i < pats.length; i++) {
                    Matcher m = pats[i].matcher(s);
                    while (m.find()) { hits[i].add(m.group()); matched.add(m.group()); }
                }
            }
            for (String s : dex.pool()) {
                if (s == null || s.length() < 32 || s.length() > 4000 || s.indexOf(' ') >= 0 || s.indexOf('/') >= 0) continue;
                Matcher mt = TOKEN.matcher(s);
                while (mt.find()) {
                    String t = mt.group();
                    if (t.length() < 32 || t.length() > 120 || matched.contains(t) || !mixed(t) || shannon(t) < 4.2) continue;
                    entropy.add(t);
                    if (entropy.size() >= 200) break;
                }
                if (entropy.size() >= 200) break;
            }
            List<Object[]> groups = new ArrayList<>();
            for (int i = 0; i < SECRET_DEFS.length; i++)
                if (!hits[i].isEmpty()) groups.add(new Object[]{SECRET_DEFS[i][0], SECRET_DEFS[i][2], new ArrayList<>(hits[i])});
            if (!entropy.isEmpty()) groups.add(new Object[]{"Olası sır (entropi)", Perms.MED, new ArrayList<>(entropy)});
            return groups;
        }, groups -> {
            if (groups == null) return;
            if (groups.isEmpty()) { Ui.message(a, "Gömülü sırlar", "Bilinen imza ya da yüksek entropili anahtar bulunamadı."); return; }
            showSecrets(a, groups);
        });
    }

    private static boolean mixed(String s) {
        boolean up = false, lo = false, di = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'A' && c <= 'Z') up = true;
            else if (c >= 'a' && c <= 'z') lo = true;
            else if (c >= '0' && c <= '9') di = true;
        }
        return (up || lo) && di;
    }

    private static double shannon(String s) {
        int[] f = new int[128];
        int n = 0;
        for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); if (c < 128) { f[c]++; n++; } }
        if (n == 0) return 0;
        double h = 0;
        for (int c : f) if (c > 0) { double p = (double) c / n; h -= p * (Math.log(p) / Math.log(2)); }
        return h;
    }

    private static String mask(String s) {
        if (s.startsWith("-----BEGIN")) return s.length() > 40 ? s.substring(0, 40) + "…" : s;
        if (s.length() <= 12) return s;
        return s.substring(0, 6) + "••••" + s.substring(s.length() - 4);
    }

    @SuppressWarnings("unchecked")
    private static void showSecrets(Activity a, List<Object[]> groups) {
        boolean dk = Ui.dark(a);
        int tint = Ui.themeTint(a);
        int cardBg = dk ? 0xff2b2b2b : 0xfff6f6f8, cardBorder = dk ? 0xff3a3a3a : 0xffeaeaed;
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(a);
        header(a, box, "Gömülü sırlar", d);
        TextView s = Ui.text(a, "Entropi + imza eşleşmesi · dokun = tam değeri kopyala", 12.5f, Ui.mu(a));
        Ui.pad(s, 20, 0, 20, 8);
        box.addView(s);
        LinearLayout body = Ui.column(a);
        Ui.pad(body, 14, 0, 14, 14);
        ScrollView sv = new ScrollView(a);
        sv.addView(body);
        box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        for (Object[] g : groups) {
            String label = (String) g[0];
            int risk = (Integer) g[1];
            List<String> vals = (List<String>) g[2];
            int rc = risk == Perms.HIGH ? 0xffD64545 : risk == Perms.MED ? 0xffC9922A : Ui.mu(a);
            LinearLayout gh = Ui.row(a);
            gh.setGravity(Gravity.CENTER_VERTICAL);
            Ui.pad(gh, 4, 14, 4, 7);
            TextView gl = Ui.text(a, (label + " · " + vals.size()).toUpperCase(new Locale("tr")), 11.5f, tint);
            gl.setTypeface(Typeface.DEFAULT_BOLD);
            gh.addView(gl, new LinearLayout.LayoutParams(0, -2, 1));
            gh.addView(Ui.text(a, risk == Perms.HIGH ? "yüksek" : risk == Perms.MED ? "orta" : "düşük", 11, rc));
            body.addView(gh);
            LinearLayout card = Ui.column(a);
            GradientDrawable cg = Ui.round(cardBg, Ui.dp(a, 14));
            cg.setStroke(Ui.dp(a, 1), cardBorder);
            card.setBackground(cg);
            int n = 0, shown = Math.min(vals.size(), 200);
            for (String v : vals) {
                n++;
                LinearLayout r = Ui.row(a);
                r.setGravity(Gravity.CENTER_VERTICAL);
                Ui.pad(r, 12, 9, 6, 9);
                ImageView ic = new ImageView(a);
                ic.setImageDrawable(Ui.icon(a, R.drawable.g_key, tint));
                r.addView(ic, Ui.dp(a, 18), Ui.dp(a, 18));
                TextView val = Ui.text(a, mask(v), 12.5f, Ui.tx(a));
                val.setTypeface(Typeface.MONOSPACE);
                Ui.pad(val, 10, 0, 6, 0);
                r.addView(val, new LinearLayout.LayoutParams(0, -2, 1));
                r.addView(Ui.button(a, R.drawable.g_copy, Ui.mu(a), "Kopyala", () -> Ui.copy(a, "Sır", v)), Ui.dp(a, 40), Ui.dp(a, 40));
                Ui.ripple(r);
                r.setOnClickListener(x -> Ui.copy(a, "Sır", v));
                card.addView(r);
                if (n < shown) { View ln = new View(a); ln.setBackgroundColor(cardBorder); card.addView(ln, -1, Ui.dp(a, 1)); }
                if (n >= 200) break;
            }
            body.addView(card);
        }
        finish(a, d, box, dk);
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
            List<String[]> flags = new ArrayList<>();
            ApplicationInfo ai = pi.applicationInfo;
            if (ai != null) {
                flags.add(new String[]{"minSdk " + ai.minSdkVersion, "0"});
                flags.add(new String[]{"targetSdk " + ai.targetSdkVersion, "0"});
                if ((ai.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) flags.add(new String[]{"⚠ debuggable", "1"});
                if ((ai.flags & ApplicationInfo.FLAG_ALLOW_BACKUP) != 0) flags.add(new String[]{"allowBackup", "1"});
            }
            List<String[]> comps = new ArrayList<>();
            exported(comps, pi.activities, "activity");
            exported(comps, pi.services, "service");
            exported(comps, pi.receivers, "receiver");
            exported(comps, pi.providers, "provider");
            List<String[]> perms = new ArrayList<>();
            if (pi.requestedPermissions != null) {
                List<String[]> risky = new ArrayList<>(), normal = new ArrayList<>();
                for (String p : pi.requestedPermissions) {
                    boolean r = RISKY_PERM.matcher(p).find();
                    (r ? risky : normal).add(new String[]{p, r ? "1" : "0"});
                }
                perms.addAll(risky);
                perms.addAll(normal);
            }
            return new Object[]{flags, pi.packageName, comps, perms};
        }, model -> {
            if (model == null) { Ui.message(a, "Manifest", "Manifest okunamadı."); return; }
            renderManifest(a, dex, source, (Object[]) model);
        });
    }

    private static void exported(List<String[]> out, ComponentInfo[] comps, String kind) {
        if (comps == null) return;
        for (ComponentInfo c : comps) {
            if (!c.exported) continue;
            String n = c.name == null ? "?" : c.name;
            int dot = n.lastIndexOf('.');
            out.add(new String[]{kind, n, dot < 0 ? n : n.substring(dot + 1)});
        }
    }

    private static int compIcon(String kind) {
        switch (kind) {
            case "service": return R.drawable.g_settings;
            case "receiver": return R.drawable.g_dns;
            case "provider": return R.drawable.g_db;
            default: return R.drawable.g_layers;
        }
    }

    private static String shortPerm(String p) {
        int dot = p.lastIndexOf('.');
        return dot < 0 ? p : p.substring(dot + 1);
    }

    private static TextView pill(Activity a, String label, int iconRes, int color, int bg, int border) {
        TextView t = new TextView(a);
        t.setText(label);
        t.setTextSize(13);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        android.graphics.drawable.Drawable ic = Ui.icon(a, iconRes, color);
        int s = Ui.dp(a, 17);
        ic.setBounds(0, 0, s, s);
        t.setCompoundDrawables(ic, null, null, null);
        t.setCompoundDrawablePadding(Ui.dp(a, 6));
        Ui.pad(t, 12, 11, 12, 11);
        GradientDrawable g = Ui.round(bg, Ui.dp(a, 12));
        g.setStroke(Ui.dp(a, 1), border);
        Ui.rippleOver(t, g);
        return t;
    }

    /** İzne dokununca: ne işe yaradığı + risk seviyesi + Kopyala/Sil. */
    private static void permInfo(Activity a, java.io.File src, DexEdit dex, String name, Runnable reopen) {
        boolean dk = Ui.dark(a);
        String[] inf = Perms.info(name);
        int risk = Integer.parseInt(inf[1]);
        int rc = risk == Perms.HIGH ? 0xffD64545 : risk == Perms.MED ? 0xffC9922A : (dk ? 0xff6cc08f : 0xff2E9E6B);
        int rbg = risk == Perms.HIGH ? (dk ? 0xff3a2a2a : 0xffFBEBEB) : risk == Perms.MED ? (dk ? 0xff3a352a : 0xffFBF4E8) : (dk ? 0xff2a3a30 : 0xffEAF5EE);
        int rbd = risk == Perms.HIGH ? (dk ? 0xff5a3a3a : 0xffF3C9C9) : risk == Perms.MED ? (dk ? 0xff5a4f2a : 0xffF0E0B0) : (dk ? 0xff2f5a45 : 0xffC9E6D4);
        int cardBg = dk ? 0xff2b2b2b : 0xfff6f6f8, cardBorder = dk ? 0xff3a3a3a : 0xffeaeaed;

        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(a);
        Ui.pad(box, 18, 18, 18, 16);

        LinearLayout head = Ui.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ic = new ImageView(a);
        ic.setImageDrawable(Ui.icon(a, R.drawable.g_shield, rc));
        ic.setBackground(Ui.round(rbg, Ui.dp(a, 12)));
        int ip = Ui.dp(a, 9);
        ic.setPadding(ip, ip, ip, ip);
        head.addView(ic, Ui.dp(a, 44), Ui.dp(a, 44));
        LinearLayout col = Ui.column(a);
        Ui.pad(col, 12, 0, 6, 0);
        TextView nm = Ui.text(a, shortPerm(name), 16, Ui.tx(a));
        nm.setTypeface(Typeface.MONOSPACE);
        col.addView(nm);
        String prefix = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : "izin";
        col.addView(Ui.text(a, prefix, 12, Ui.mu(a)));
        head.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(head);

        TextView badge = Ui.text(a, Perms.riskLabel(risk), 11.5f, rc);
        Ui.pad(badge, 11, 4, 11, 4);
        GradientDrawable bgd = Ui.round(rbg, Ui.dp(a, 20));
        bgd.setStroke(Ui.dp(a, 1), rbd);
        badge.setBackground(bgd);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.topMargin = Ui.dp(a, 12);
        box.addView(badge, blp);

        LinearLayout desc = Ui.column(a);
        GradientDrawable dg = Ui.round(cardBg, Ui.dp(a, 12));
        dg.setStroke(Ui.dp(a, 1), cardBorder);
        desc.setBackground(dg);
        Ui.pad(desc, 12, 10, 12, 12);
        desc.addView(Ui.text(a, "Ne işe yarar", 12, Ui.mu(a)));
        TextView dt = Ui.text(a, inf[0], 13.5f, Ui.tx(a));
        Ui.pad(dt, 0, 4, 0, 0);
        desc.addView(dt);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
        dlp.topMargin = Ui.dp(a, 12);
        box.addView(desc, dlp);

        LinearLayout btns = Ui.row(a);
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(-1, -2);
        blp2.topMargin = Ui.dp(a, 12);
        TextView copy = pill(a, "Kopyala", R.drawable.g_copy, Ui.accent(a), dk ? 0xff2b2b2b : 0xfff1f1f3, dk ? 0xff3a3a3a : 0xffe4e4e7);
        copy.setOnClickListener(x -> Ui.copy(a, "İzin", name));
        btns.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        TextView del = pill(a, "Sil", R.drawable.g_trash, 0xffA32D2D, dk ? 0xff3a2a2a : 0xffFBEBEB, dk ? 0xff5a3a3a : 0xffF3C9C9);
        LinearLayout.LayoutParams delp = new LinearLayout.LayoutParams(0, -2, 1);
        delp.leftMargin = Ui.dp(a, 8);
        del.setOnClickListener(x -> { d.dismiss(); delPerm(a, src, dex, name, reopen); });
        btns.addView(del, delp);
        box.addView(btns, blp2);

        d.setContentView(box);
        d.getWindow().setBackgroundDrawableResource(dk ? R.drawable.dialog_bg_rounded_dark : R.drawable.dialog_bg_rounded);
        d.show();
        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        d.getWindow().setLayout(Math.min(Ui.dp(a, 400), dm.widthPixels - Ui.dp(a, 40)), -2);
    }

    private static void delPerm(Activity a, java.io.File src, DexEdit dex, String name, Runnable reopen) {
        Ui.confirm(a, "İzni kaldır", name + "\n\nManifestten silinecek (APK değişir, .bak yedeklenir, yeniden imzalanmalı).", "Sil", () ->
                Ui.task(a, () -> ApkEdit.removePermission(src, name), res -> {
                    if (res == null) return;
                    Ui.toast(a, "İzin kaldırıldı");
                    SignDialog.offer(a, src);
                    reopen.run();
                }));
    }

    private static void delComp(Activity a, java.io.File src, DexEdit dex, String[] cc, Runnable reopen) {
        Ui.confirm(a, "Bileşeni kaldır", cc[2] + "  (" + cc[0] + ")\n\nManifestten silinecek. Uygulama bu bileşeni kullanıyorsa bozulabilir (.bak yedeklenir, yeniden imzalanmalı).", "Sil", () ->
                Ui.task(a, () -> ApkEdit.removeComponent(src, cc[0], cc[1]), res -> {
                    if (res == null) return;
                    Ui.toast(a, "Bileşen kaldırıldı");
                    SignDialog.offer(a, src);
                    reopen.run();
                }));
    }

    @SuppressWarnings("unchecked")
    private static void renderManifest(Activity a, DexEdit dex, java.io.File source, Object[] model) {
        List<String[]> flags = (List<String[]>) model[0];
        String pkg = (String) model[1];
        List<String[]> comps = (List<String[]>) model[2];
        List<String[]> perms = (List<String[]>) model[3];
        boolean dk = Ui.dark(a);
        int tint = Ui.themeTint(a);
        int red = 0xffD64545, redTrash = 0xffC24141;
        int redBg = dk ? 0xff3a2a2a : 0xffFBEBEB, redBorder = dk ? 0xff5a3a3a : 0xffF3C9C9, redTx = dk ? 0xffe88a8a : 0xff7a1f1f;
        int cardBg = dk ? 0xff2b2b2b : 0xfff6f6f8, cardBorder = dk ? 0xff3a3a3a : 0xffeaeaed;
        int chipBg = dk ? 0xff333333 : 0xfff0f0f2, chipBorder = dk ? 0xff444444 : 0xffe4e4e7;

        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(a);
        header(a, box, "Manifest analizi", d);
        int riskCount = 0;
        for (String[] p : perms) if ("1".equals(p[1])) riskCount++;
        TextView sub = Ui.text(a, "Riskli ⚠ kırmızı · çöp = sil · dokun = kopyala", 12.5f, Ui.mu(a));
        Ui.pad(sub, 20, 0, 20, 8);
        box.addView(sub);
        LinearLayout body = Ui.column(a);
        Ui.pad(body, 14, 0, 14, 14);
        ScrollView sv = new ScrollView(a);
        sv.addView(body);
        box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

        Runnable reopen = () -> { d.dismiss(); manifest(a, dex, source); };

        if (!flags.isEmpty()) {
            section(a, body, "BAYRAKLAR", tint);
            LinearLayout chipRow = null;
            for (int i = 0; i < flags.size(); i++) {
                if (i % 2 == 0) { chipRow = Ui.row(a); Ui.pad(chipRow, 4, 2, 4, 2); body.addView(chipRow); }
                String[] fl = flags.get(i);
                boolean risky = "1".equals(fl[1]);
                TextView chip = Ui.text(a, fl[0], 12.5f, risky ? redTx : Ui.tx(a));
                Ui.pad(chip, 12, 6, 12, 6);
                GradientDrawable cb = Ui.round(risky ? redBg : chipBg, Ui.dp(a, 20));
                cb.setStroke(Ui.dp(a, 1), risky ? redBorder : chipBorder);
                chip.setBackground(cb);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = Ui.dp(a, 6);
                chipRow.addView(chip, lp);
            }
            if (pkg != null) {
                TextView pk = Ui.text(a, pkg, 12.5f, Ui.mu(a));
                pk.setTypeface(Typeface.MONOSPACE);
                Ui.pad(pk, 6, 8, 6, 2);
                Ui.ripple(pk);
                final String fp = pkg;
                pk.setOnClickListener(x -> Ui.copy(a, "Paket", fp));
                body.addView(pk);
            }
        }

        if (!comps.isEmpty()) {
            section(a, body, "DIŞA AÇIK BİLEŞENLER · " + comps.size(), tint);
            LinearLayout card = Ui.column(a);
            GradientDrawable cg = Ui.round(cardBg, Ui.dp(a, 14));
            cg.setStroke(Ui.dp(a, 1), cardBorder);
            card.setBackground(cg);
            for (int i = 0; i < comps.size(); i++) {
                final String[] cc = comps.get(i);
                LinearLayout r = Ui.row(a);
                r.setGravity(Gravity.CENTER_VERTICAL);
                Ui.pad(r, 12, 8, 6, 8);
                ImageView ic = new ImageView(a);
                ic.setImageDrawable(Ui.icon(a, compIcon(cc[0]), tint));
                r.addView(ic, Ui.dp(a, 20), Ui.dp(a, 20));
                TextView nm = Ui.text(a, cc[2], 13, Ui.tx(a));
                nm.setTypeface(Typeface.MONOSPACE);
                Ui.pad(nm, 10, 0, 6, 0);
                r.addView(nm, new LinearLayout.LayoutParams(0, -2, 1));
                TextView badge = Ui.text(a, cc[0], 10, Ui.mu(a));
                Ui.pad(badge, 7, 2, 7, 2);
                badge.setBackground(Ui.round(dk ? 0xff3a3a3a : 0xffececef, Ui.dp(a, 8)));
                r.addView(badge);
                r.addView(Ui.button(a, R.drawable.g_trash, Ui.mu(a), "Sil", () -> delComp(a, source, dex, cc, reopen)), Ui.dp(a, 42), Ui.dp(a, 42));
                Ui.ripple(r);
                r.setOnClickListener(x -> Ui.copy(a, "Bileşen", cc[1]));
                card.addView(r);
                if (i < comps.size() - 1) {
                    View ln = new View(a);
                    ln.setBackgroundColor(cardBorder);
                    card.addView(ln, -1, Ui.dp(a, 1));
                }
            }
            body.addView(card);
        }

        if (!perms.isEmpty()) {
            LinearLayout lrow = Ui.row(a);
            lrow.setGravity(Gravity.CENTER_VERTICAL);
            Ui.pad(lrow, 4, 15, 4, 6);
            TextView l = Ui.text(a, "İZİNLER · " + perms.size(), 11.5f, tint);
            l.setTypeface(Typeface.DEFAULT_BOLD);
            lrow.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
            if (riskCount > 0) lrow.addView(Ui.text(a, riskCount + " riskli", 11.5f, red));
            body.addView(lrow);
            for (String[] pp : perms) {
                boolean risky = "1".equals(pp[1]);
                final String name = pp[0].replaceFirst("^⚠\\s*", "");
                LinearLayout r = Ui.row(a);
                r.setGravity(Gravity.CENTER_VERTICAL);
                Ui.pad(r, 11, 7, 6, 7);
                GradientDrawable rg = Ui.round(risky ? redBg : cardBg, Ui.dp(a, 12));
                rg.setStroke(Ui.dp(a, 1), risky ? redBorder : cardBorder);
                TextView mk = Ui.text(a, risky ? "⚠" : "•", 15, risky ? red : Ui.mu(a));
                r.addView(mk, Ui.dp(a, 20), -2);
                TextView nm = Ui.text(a, shortPerm(name), 12.5f, risky ? redTx : Ui.tx(a));
                nm.setTypeface(Typeface.MONOSPACE);
                Ui.pad(nm, 8, 0, 6, 0);
                r.addView(nm, new LinearLayout.LayoutParams(0, -2, 1));
                r.addView(Ui.button(a, R.drawable.g_trash, risky ? redTrash : Ui.mu(a), "Sil", () -> delPerm(a, source, dex, name, reopen)), Ui.dp(a, 42), Ui.dp(a, 42));
                Ui.rippleOver(r, rg);
                r.setOnClickListener(x -> permInfo(a, source, dex, name, reopen));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = Ui.dp(a, 7);
                body.addView(r, lp);
            }
        }
        finish(a, d, box, dk);
    }

    private static void section(Activity a, LinearLayout body, String label, int tint) {
        TextView gl = Ui.text(a, label, 11.5f, tint);
        gl.setTypeface(Typeface.DEFAULT_BOLD);
        Ui.pad(gl, 4, 14, 4, 7);
        body.addView(gl);
    }

    // ---- ortak gösterim ----

    private static int groupIcon(String key) {
        String k = key.toLowerCase(new Locale("tr"));
        if (k.startsWith("url")) return R.drawable.g_link;
        if (k.startsWith("ip")) return R.drawable.g_dns;
        if (k.contains("anahtar") || k.contains("key") || k.contains("token")) return R.drawable.g_key;
        return R.drawable.g_file;
    }

    private static void showGroups(Activity a, String title, String sub, LinkedHashMap<String, List<String>> groups, boolean copyTap) {
        boolean dk = Ui.dark(a);
        int tint = Ui.themeTint(a);
        int cardBg = dk ? 0xff2b2b2b : 0xfff6f6f8, cardBorder = dk ? 0xff3a3a3a : 0xffeaeaed;
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(a);
        header(a, box, title, d);
        TextView s = Ui.text(a, sub, 12.5f, Ui.mu(a));
        Ui.pad(s, 20, 0, 20, 8);
        box.addView(s);
        LinearLayout body = Ui.column(a);
        Ui.pad(body, 14, 0, 14, 14);
        ScrollView sv = new ScrollView(a);
        sv.addView(body);
        box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        for (Map.Entry<String, List<String>> e : groups.entrySet()) {
            final List<String> vals = e.getValue();
            LinearLayout gh = Ui.row(a);
            gh.setGravity(Gravity.CENTER_VERTICAL);
            Ui.pad(gh, 4, 14, 4, 7);
            TextView gl = Ui.text(a, e.getKey().toUpperCase(new Locale("tr")), 11.5f, tint);
            gl.setTypeface(Typeface.DEFAULT_BOLD);
            gh.addView(gl, new LinearLayout.LayoutParams(0, -2, 1));
            TextView all = Ui.text(a, "Tümünü kopyala", 11.5f, tint);
            Ui.pad(all, 10, 4, 6, 4);
            Ui.ripple(all);
            all.setOnClickListener(x -> {
                StringBuilder sb = new StringBuilder();
                for (String v : vals) sb.append(v.replaceFirst("^⚠\\s*", "")).append('\n');
                Ui.copy(a, e.getKey(), sb.toString().trim());
            });
            gh.addView(all);
            body.addView(gh);

            LinearLayout card = Ui.column(a);
            GradientDrawable cg = Ui.round(cardBg, Ui.dp(a, 14));
            cg.setStroke(Ui.dp(a, 1), cardBorder);
            card.setBackground(cg);
            int icon = groupIcon(e.getKey());
            int n = 0, shown = Math.min(vals.size(), 400);
            for (String v0 : vals) {
                if (++n > 400) {
                    TextView more = Ui.text(a, "… " + (vals.size() - 400) + " tane daha", 12, Ui.mu(a));
                    Ui.pad(more, 14, 8, 14, 8);
                    card.addView(more);
                    break;
                }
                final String v = v0.replaceFirst("^⚠\\s*", "");
                LinearLayout r = Ui.row(a);
                r.setGravity(Gravity.CENTER_VERTICAL);
                Ui.pad(r, 12, 9, 6, 9);
                ImageView ic = new ImageView(a);
                ic.setImageDrawable(Ui.icon(a, icon, tint));
                r.addView(ic, Ui.dp(a, 18), Ui.dp(a, 18));
                TextView val = Ui.text(a, v, 12.5f, Ui.tx(a));
                val.setTypeface(Typeface.MONOSPACE);
                Ui.pad(val, 10, 0, 6, 0);
                r.addView(val, new LinearLayout.LayoutParams(0, -2, 1));
                if (copyTap) {
                    r.addView(Ui.button(a, R.drawable.g_copy, Ui.mu(a), "Kopyala", () -> Ui.copy(a, "Değer", v)), Ui.dp(a, 40), Ui.dp(a, 40));
                    Ui.ripple(r);
                    r.setOnClickListener(x -> Ui.copy(a, "Değer", v));
                }
                card.addView(r);
                if (n < shown) {
                    View ln = new View(a);
                    ln.setBackgroundColor(cardBorder);
                    card.addView(ln, -1, Ui.dp(a, 1));
                }
            }
            body.addView(card);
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
