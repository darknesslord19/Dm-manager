package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Hazır bul-değiştir ifadeleri (regex kütüphanesi): reklam, VPN algılama, analitik vb.
 * Hazır olanlar koda gömülüdür; kullanıcının ekledikleri DMManager/Regex/kendi.json dosyasındadır.
 * İfadeler tüm sınıf metninde çalışır (çok satırlı ifadeler desteklenir).
 */
final class RegexLib {
    private RegexLib() { }

    static final class Item {
        String cat, name, find, repl, note;
        boolean risky, builtin;
        Item(String cat, String name, String find, String repl, String note, boolean risky) {
            this.cat = cat; this.name = name; this.find = find; this.repl = repl; this.note = note; this.risky = risky;
        }
        JSONObject json() throws Exception {
            return new JSONObject().put("kategori", cat).put("ad", name).put("bul", find).put("degistir", repl).put("not", note == null ? "" : note).put("riskli", risky);
        }
        /** Satırdaki tek satırlık açıklama. */
        String sub() {
            String s = SUBS.get(name);
            if (s != null) return s;
            if (note != null && !note.isEmpty()) { int d = note.indexOf(". "); return d > 0 ? note.substring(0, d) : note; }
            return find;
        }
        /** Satırın sağındaki küçük etiket: ne yaptığı. */
        String tag() {
            String r = repl == null ? "" : repl.trim();
            if (r.contains("return-void")) return "void";
            if (r.contains("const/4") && r.contains("0x0")) return "false";
            if (r.isEmpty() || r.equals("nop")) return "sil";
            if (r.startsWith("#")) return "yorum";
            return "metin";
        }
        static Item of(JSONObject o) {
            return new Item(o.optString("kategori", "Benim"), o.optString("ad"), o.optString("bul"), o.optString("degistir"), o.optString("not"), o.optBoolean("riskli"));
        }
    }

    private static final String NAMES = "loadAd|requestNativeAd|showInterstitial|fetchAd|fetchAds|onAdLoaded|requestInterstitialAd|showAd|loadAds"
            + "|requestBannerAd|loadNextAd|createInterstitialAd|setNativeAd|loadBannerAd|loadNativeAd|loadRewardedAd|loadRewardedInterstitialAd"
            + "|loadAdViewAd|showInterstitialAd|showNativeAd|showBannerAd|showVideoAd";
    private static final String SDK = "adcolony|admob|ads|adsdk|aerserv|appbrain|applovin|appodeal|appodealx|appsflyer|bytedance/sdk/openadsdk"
            + "|chartboost|flurry|fyber|hyprmx|inmobi|ironsource|mbrg|mbridge|mintegral|moat|mobfox|mobilefuse|mopub|my/target|ogury|Omid"
            + "|onesignal|presage|smaato|smartadserver|snap/adkit|snap/appadskit|startapp|taboola|tapjoy|tappx|vungle";
    private static final String SKIP = "close|Destroy|Dismiss|Disabl|error|player|remov|expir|fail|hide|skip|stop";
    private static final String SKIP2 = "close|Deactiv|Destroy|Dismiss|Disabl|error|player|remov|expir|fail|hide|skip|stop|Throw";
    private static final String HOSTS = "61\\.145\\.124\\.238|/2mdn\\.net|-ads\\.|\\.5rocks\\.io|\\.ad\\.|\\.adadapted|\\.admitad\\.|\\.admost\\.|\\.ads\\.|\\.aerserv\\."
            + "|\\.airpush\\.|\\.batmobil\\.|\\.chartboost\\.|\\.cloudmobi\\.|\\.conviva\\.|\\.fyber\\.|\\.mng-ads\\.|\\.mydas\\.|\\.talkingdata\\.|\\.tapdaq\\."
            + "|\\.unity3d\\.com/|\\.unityads\\.|\\.wapstart\\.|\\.zapr\\.|/ad\\.|/ads[/?]|accengage|ad4push|ad4screen|adbuddiz|adc3-launch|adcolony|adfurikun|adincube"
            + "|adkmob|admixer|admob|admost|ads\\.mdotm\\.|adsafeprotected|adservice|adsmogo|adsrvr|adswizz|adtech\\.de|adwhirl|amazon-adsystem|amobee"
            + "|appboy|appbrain|applovin|applvn|appmetrica|appnext|appodeal|appsflyer|apsalar|avocarrot|axonix|banners\\.mobile\\.yandex\\.net|burstly|cauly"
            + "|chartboost|comscore|criteo\\.|doubleclick|flurry|fwmrm|getads|glispa|google\\.com/dfp|googleads|googlesyndication|googletagmanager|greystripe"
            + "|heyzap|hyprmx|inmobi|inneractive|integralads|kochava|localytics|millennialmedia|mixpanel|moatads|mobfox|mopub|native_ads|nativex\\."
            + "|nexage\\.|openx\\.|pagead|pubmatic|pubnative|scorecardresearch|smaato|smartadserver|startappservice|supersonicads|taboola|tapjoy|teads\\.|vungle";

    /** Satırlarda görünen kısa açıklamalar (uzun açıklama "not" alanında, ayrıntı penceresinde). */
    private static final Map<String, String> SUBS = new HashMap<>();
    static {
        SUBS.put("Reklam metotlarını boşalt", "loadAd, showInterstitial… hemen döner");
        SUBS.put("Reklam metotları false döndürsün", "isAdLoaded, canShowAd… → false");
        SUBS.put("Yükleme/gösterme çağrılarını sil", "invoke … loadAd satırını kaldırır");
        SUBS.put("SDK çağrılarını sil", "AdMob, Unity, AppLovin, IronSource…");
        SUBS.put("SDK sorgularını false yap", "isLoaded, isReady… → false");
        SUBS.put("SDK çağrılarını sil (geniş)", "init, log, track da dahil; önce dar olanı dene");
        SUBS.put("SDK sorgularını false yap (geniş)", "Daha çok sorgu kapsar");
        SUBS.put("SDK yükle/göster (kısa)", "Yalnız load/show adlı çağrılar");
        SUBS.put("SDK yükle/göster sorguları (kısa)", "Yalnız load/show sorguları → false");
        SUBS.put("Google reklam çağrılarını yorum yap", "Yalnız gms/ads paketi");
        SUBS.put("loadAd çağrılarını yorum yap", "Yalnız void loadAd çağrıları");
        SUBS.put("ads paketindeki çağrıları yorum yap", "…/ads/… içindeki load/show");
        SUBS.put("AdMob birim kimliklerini sıfırla", "ca-app-pub-…/… → sıfır");
        SUBS.put("AdMob uygulama kimliğini sıfırla", "ca-app-pub-…~… → sıfır");
        SUBS.put("Reklam adreslerini engelle", "Reklam sunucuları → 127.0.0.1");
        SUBS.put("MobileAds.initialize sil", "AdMob hiç başlamaz");
        SUBS.put("Unity / AppLovin / IronSource başlatma", "SDK init çağrılarını siler");
        SUBS.put("Facebook Audience Network", "loadAd / show çağrılarını siler");
        SUBS.put("Firebase olaylarını kapat", "logEvent çağrılarını siler");
        SUBS.put("AppsFlyer / Adjust izlemeyi kapat", "Olay ve başlatma çağrıları");
        SUBS.put("VPN algılamayı kapat", "hasTransport(VPN) → false");
        SUBS.put("VPN arayüz adlarını gizle", "tun0, ppp0, pptp dizeleri");
        SUBS.put("Ekran görüntüsü engelini kaldır", "FLAG_SECURE bayrağını kaldırır");
    }

    /** Hazır ifadeler (Hazır Regexler). Kullanıcının Excel listesinden alınıp düzeltilenler notlarında belirtilir. */
    static List<Item> builtins() {
        List<Item> r = new ArrayList<>();
        // Reklam — metot düzeyi
        r.add(new Item("Reklam", "Reklam metotlarını boşalt",
                "(?i)(\\.method [^\\n]*\\b(?:" + NAMES + ")\\([^\\n]*\\)V\\n\\s+\\.(?:registers|locals) \\d+)", "$1\n\n    return-void",
                "loadAd, showInterstitial… gibi void reklam metotlarının başına return-void ekler. Listedeki 1. ifade metodu tümden siliyordu; çağrıldığı yerde çökme yapmasın diye gövde korunup baştan çıkılıyor.", false));
        r.add(new Item("Reklam", "Reklam metotları false döndürsün",
                "(?i)(\\.method [^\\n]*\\b(?:" + NAMES + "|isAdLoaded|isLoaded|isReady|canShowAd|hasAd)\\([^\\n]*\\)Z\\n\\s+\\.(?:registers|locals) [1-9]\\d*)", "$1\n\n    const/4 v0, 0x0\n\n    return v0",
                "Excel'de \\b karakterleri bozulmuştu (_x0008_); düzeltildi. En az 1 yazmacı olan metotlara uygulanır.", false));
        // Reklam — çağrı düzeyi
        r.add(new Item("Reklam", "Yükleme/gösterme çağrılarını sil",
                "invoke-[^\\n]*\\}, L[^;\\n]+;->(?:" + NAMES + ")\\([^\\n)]*\\)V", "nop", "Liste 2, 3, 17, 18 aynı işi yapıyordu; tek ifadede birleşti.", false));
        r.add(new Item("Reklam", "SDK çağrılarını sil",
                "(invoke(?!.*(" + SKIP + ")).*/(" + SDK + ")/.*>((.*(Banner|initAd|Interstitial|load|Native|onAd|Rewarded|show|(fetch|refresh|render|request|video)Ad).*))\\(.*\\)V)",
                "nop", "Bilinen reklam SDK'larının yükle/göster çağrıları. close, destroy, hide gibi kapatma çağrılarına dokunmaz.", false));
        r.add(new Item("Reklam", "SDK sorgularını false yap",
                "(invoke(?!.*(" + SKIP + ")).*/(" + SDK + ")/.*>((.*(Banner|initAd|Interstitial|load|Native|(can|get|has|is|was)Ad|Rewarded|show|(fetch|refresh|render|request|video)Ad).*))\\(.*\\)Z\\n\\n\\s{4})move-result\\s([pv]\\d+)",
                "const/4 $9, 0x0", "isAdLoaded gibi boolean sorgular yerine false sabiti koyar (çağrı + move-result birlikte değişir).", false));
        r.add(new Item("Reklam", "SDK çağrılarını sil (geniş)",
                "(invoke(?!.*(" + SKIP2 + ")).*/(" + SDK + ")/.*>(request.*|(.*(activat|Banner|build|Event|exec|header|html|initAd|initi|JavaScript|Interstitial|load|log|MetaData|metri|Native|onAd|propert|report|response|Rewarded|show|trac|url|(fetch|refresh|render|video)Ad).*)|.*Request)\\(.*\\)V)",
                "nop", "Daha fazla metodu kapsar (init, log, report, track…). Bazı uygulamalarda başlatma hatasına yol açabilir; önce dar olanı dene.", true));
        r.add(new Item("Reklam", "SDK sorgularını false yap (geniş)",
                "(invoke(?!.*(" + SKIP2 + ")).*/(" + SDK + ")/.*>(request.*|(.*(activat|Banner|build|Event|exec|header|html|initAd|initi|JavaScript|Interstitial|load|log|MetaData|metri|Native|(can|get|is|has|was)Ad|propert|report|response|Rewarded|show|trac|url|(fetch|refresh|render|video)Ad).*)|.*Request)\\(.*\\)Z\\n\\n\\s{4})move-result\\s([pv]\\d+)",
                "const/4 $9, 0x0", null, true));
        r.add(new Item("Reklam", "SDK yükle/göster (kısa)",
                "(invoke(?!.*(" + SKIP + ")).*/(" + SDK + ")/.*>(.*(load|show).*)\\(.*\\)V)", "nop", null, false));
        r.add(new Item("Reklam", "SDK yükle/göster sorguları (kısa)",
                "(invoke(?!.*(" + SKIP + ")).*/(" + SDK + ")/.*>(.*(load|show).*)\\(.*\\)Z\\n\\n\\s{4})move-result\\s([pv]\\d+)", "const/4 $6, 0x0", null, false));
        r.add(new Item("Reklam", "Google reklam çağrılarını yorum yap",
                "(invoke[^\\n]*/gms/ads/[^\\n]*->(?:loadAd|show|showInterstitial|showVideo|showAd|loadAds|loadUrl|loadData)\\([^\\n]*\\)V)", "#$1",
                "Listedeki hâli tüm gms çağrılarında (WebView vb.) çalışıyordu; yalnız gms/ads paketiyle sınırlandı.", false));
        r.add(new Item("Reklam", "loadAd çağrılarını yorum yap", "(invoke[^\\n]*->loadAd\\([^\\n]*\\)V)", "#$1",
                "Listedeki [VZ] boolean dönüşlerde sonraki move-result'ı bozuyordu; yalnız void.", false));
        r.add(new Item("Reklam", "ads paketindeki çağrıları yorum yap", "(invoke[^\\n]*/ads/[^\\n]*>((load|show)(Ad(s)?)?)\\([^\\n]*\\)V)", "#$1", null, false));
        r.add(new Item("Reklam", "AdMob birim kimliklerini sıfırla", "ca-app-pub-\\d{16}/\\d{10}", "ca-app-pub-0000000000000000/0000000000", null, false));
        r.add(new Item("Reklam", "AdMob uygulama kimliğini sıfırla", "ca-app-pub-\\d{16}~\\d{10}", "ca-app-pub-0000000000000000~0000000000", null, false));
        r.add(new Item("Reklam", "Reklam adreslerini engelle", "\"(?:https?:)?//[^\"\\n]*(?:" + HOSTS + ")[^\"\\n]*\"", "\"127.0.0.1\"",
                "Listedeki hâl cloudfront, gstatic, mapbox, \"gad\", \"dummy\", \"tapas\" gibi reklam dışı adresleri de bozuyordu (resim, harita, video, giriş). Bunlar çıkarıldı. Liste 5 bunun eski hâliydi.", true));
        // Benim eklediklerim
        r.add(new Item("Reklam", "MobileAds.initialize sil", "invoke-static [^\\n]*Lcom/google/android/gms/ads/MobileAds;->initialize\\([^\\n]*\\)V", "nop",
                "AdMob hiç başlamaz; çoğu uygulamada reklamlar tamamen gelmez.", false));
        r.add(new Item("Reklam", "Unity / AppLovin / IronSource başlatma",
                "invoke-static [^\\n]*L(?:com/unity3d/ads/UnityAds|com/applovin/sdk/AppLovinSdk|com/ironsource/mediationsdk/IronSource);->(?:initialize|init|initializeSdk)[^\\n]*\\)V",
                "nop", null, false));
        r.add(new Item("Reklam", "Facebook Audience Network", "invoke-virtual [^\\n]*Lcom/facebook/ads/[A-Za-z]+Ad;->(?:loadAd|show)\\([^\\n]*\\)[VZ]", "nop",
                "show() boolean döndüren sürümlerde sonraki move-result kalırsa derleme uyarı verir; o satırı da sil.", true));
        r.add(new Item("Analitik", "Firebase olaylarını kapat", "invoke-virtual [^\\n]*Lcom/google/firebase/analytics/FirebaseAnalytics;->logEvent\\([^\\n]*\\)V", "nop", null, false));
        r.add(new Item("Analitik", "AppsFlyer / Adjust izlemeyi kapat",
                "invoke-[^\\n]*L(?:com/appsflyer/AppsFlyerLib|com/adjust/sdk/Adjust);->(?:start|init|trackEvent|logEvent|onResume)\\([^\\n]*\\)V", "nop", null, false));
        r.add(new Item("VPN", "VPN algılamayı kapat",
                "(const/4 ([vp]\\d+), 0x4\\n\\n    invoke-virtual \\{([vp]\\d+), \\2\\}, Landroid/net/NetworkCapabilities;->hasTransport\\(I\\)Z\\n\\n    move-result ([vp]\\d+))",
                "$1\n\n    const/4 $4, 0x0",
                "hasTransport(TRANSPORT_VPN=4) sonucunu false yapar. Listedeki \"VPN Algılama\" ifadesi isConnectedOrConnecting'i değiştiriyordu; o VPN değil genel ağ kontrolüdür ve $1 grubu yoktu, kullanılmadı.", false));
        r.add(new Item("VPN", "VPN arayüz adlarını gizle", "\"(tun0?|ppp0?|pptp)\"", "\"yok_$1\"", "NetworkInterface adıyla VPN arayan kontroller için.", false));
        r.add(new Item("Diğer", "Ekran görüntüsü engelini kaldır",
                "(?<a>const/16 [vp]\\d+, )0x2000(?=\\n\\n    invoke-virtual \\{[^\\n]*\\}, Landroid/view/Window;->(?:setFlags|addFlags)\\(I+\\)V)", "${a}0x0", null, false));
        for (Item i : r) i.builtin = true;
        return r;
    }

    // ---- kullanıcı ifadeleri ----

    static File userFile() {
        File d = new File(android.os.Environment.getExternalStorageDirectory(), "DMManager/Regex");
        d.mkdirs();
        return new File(d, "kendi.json");
    }

    static List<Item> user() {
        List<Item> r = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(new String(Files.readAllBytes(userFile().toPath()), StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) r.add(Item.of(a.getJSONObject(i)));
        } catch (Exception ignored) { }
        return r;
    }

    static void saveUser(List<Item> items) throws Exception {
        JSONArray a = new JSONArray();
        for (Item i : items) a.put(i.json());
        Files.write(userFile().toPath(), a.toString(1).getBytes(StandardCharsets.UTF_8));
    }

    static List<Item> all() {
        List<Item> r = new ArrayList<>(user());
        r.addAll(builtins());
        return r;
    }

    /** İfadenin geçerli olup olmadığı; değilse hata metni. */
    static String check(String find) {
        try { java.util.regex.Pattern.compile(find); return null; } catch (Exception e) { return Ui.error(e); }
    }

    // ---- seçici ----

    /** Liste satırı: ad, tek satır açıklama, sağda "Riskli" ve ne yaptığını gösteren küçük etiket. */
    static View row(Context c, Item it, Runnable tap) {
        boolean dk = Ui.dark(c);
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Ui.dp(c, 52));
        Ui.pad(r, 20, 9, 16, 9);
        Ui.ripple(r);
        LinearLayout t = Ui.column(c);
        TextView n = Ui.text(c, it.name, 15, Ui.tx(c));
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(n);
        TextView sub = Ui.text(c, it.sub(), 12.5f, Ui.mu(c));
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(sub);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (it.risky) {
            TextView w = Ui.text(c, "Riskli", 11, dk ? 0xffffb74d : 0xffb45309);
            GradientDrawable g = Ui.round(dk ? 0x33ff9800 : 0xfffff8ec, Ui.dp(c, 6));
            g.setStroke(Ui.dp(c, 1), dk ? 0x66ffb74d : 0xfff3c98b);
            w.setBackground(g);
            Ui.pad(w, 6, 2, 6, 2);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = Ui.dp(c, 8);
            r.addView(w, lp);
        }
        TextView tag = Ui.text(c, it.tag(), 11, Ui.tx(c));
        tag.setTypeface(Typeface.MONOSPACE);
        tag.setBackground(Ui.round(dk ? 0xff3a3a3a : 0xfff1f3f4, Ui.dp(c, 6)));
        Ui.pad(tag, 7, 3, 7, 3);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = Ui.dp(c, 8);
        r.addView(tag, lp);
        r.setOnClickListener(v -> tap.run());
        return r;
    }

    /** Büyük harfli, vurgu renkli bölüm başlığı (sağda sayı, isteğe bağlı açılır/kapanır ok). */
    static View section(Context c, String title, int count, Boolean open, Runnable tap) {
        LinearLayout h = Ui.row(c);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setMinimumHeight(Ui.dp(c, open == null ? 36 : 48));
        Ui.pad(h, 20, 6, 16, 4);
        TextView t = Ui.text(c, title.toUpperCase(new Locale("tr")), 12, open == null || open ? Ui.themeTint(c) : Ui.tx(c));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLetterSpacing(0.06f);
        h.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (count >= 0) h.addView(Ui.text(c, String.valueOf(count), 12, Ui.mu(c)));
        if (open != null) {
            ImageView ch = new ImageView(c);
            ch.setImageDrawable(Ui.icon(c, open ? R.drawable.g_chev_d : R.drawable.g_chev_r, Ui.mu(c)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, 18), Ui.dp(c, 18));
            lp.leftMargin = Ui.dp(c, 8);
            h.addView(ch, lp);
        }
        if (tap != null) { Ui.ripple(h); h.setOnClickListener(v -> tap.run()); }
        return h;
    }

    private static final int FIRST_ROWS = 7;

    private static View checkbox(Activity a, boolean on, int accent, boolean dk) {
        android.widget.FrameLayout f = new android.widget.FrameLayout(a);
        GradientDrawable g = Ui.round(on ? accent : 0, Ui.dp(a, 6));
        g.setStroke(Ui.dp(a, on ? 0 : 2), on ? accent : (dk ? 0xff566069 : 0xffb8c0c6));
        f.setBackground(g);
        if (on) {
            ImageView iv = new ImageView(a);
            iv.setImageDrawable(Ui.icon(a, R.drawable.g_done, dk ? 0xff06100e : 0xffffffff));
            int p = Ui.dp(a, 3);
            iv.setPadding(p, p, p, p);
            f.addView(iv, new android.widget.FrameLayout.LayoutParams(-1, -1));
        }
        return f;
    }

    /** Onay kutulu satır: tıkla seç, uzun bas düzenle/uygula. */
    private static View selRow(Activity a, Item it, boolean on, int accent, boolean dk, Runnable toggle, Runnable edit) {
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(r, 16, 11, 14, 11);
        Ui.ripple(r);
        r.setClickable(true);
        r.setOnClickListener(v -> toggle.run());
        r.setOnLongClickListener(v -> { edit.run(); return true; });
        LinearLayout.LayoutParams cbl = new LinearLayout.LayoutParams(Ui.dp(a, 21), Ui.dp(a, 21));
        cbl.rightMargin = Ui.dp(a, 12);
        r.addView(checkbox(a, on, accent, dk), cbl);
        LinearLayout mid = Ui.column(a);
        TextView n = Ui.text(a, it.name, 14.5f, Ui.tx(a));
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(n);
        TextView s = Ui.text(a, it.sub(), 11.5f, Ui.mu(a));
        s.setSingleLine(true);
        s.setEllipsize(TextUtils.TruncateAt.END);
        Ui.pad(s, 0, 2, 0, 0);
        mid.addView(s);
        r.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout tags = Ui.row(a);
        tags.setGravity(Gravity.CENTER_VERTICAL);
        if (it.risky) {
            TextView rk = Ui.text(a, "Riskli", 9.5f, 0xffd98f24);
            rk.setTypeface(Typeface.DEFAULT_BOLD);
            GradientDrawable rb = Ui.round(dk ? 0xff302713 : 0xfffaf0d8, Ui.dp(a, 5));
            rb.setStroke(Ui.dp(a, 1), 0xff4a3a16);
            rk.setBackground(rb);
            Ui.pad(rk, 6, 3, 6, 3);
            LinearLayout.LayoutParams rkl = new LinearLayout.LayoutParams(-2, -2);
            rkl.rightMargin = Ui.dp(a, 6);
            tags.addView(rk, rkl);
        }
        TextView tg = Ui.text(a, it.tag(), 11, dk ? 0xffaeb8bf : 0xff5f6368);
        tg.setTypeface(Typeface.MONOSPACE);
        GradientDrawable tb = Ui.round(dk ? 0xff1c242a : 0xfff1f3f4, Ui.dp(a, 7));
        tb.setStroke(Ui.dp(a, 1), dk ? 0xff2a333a : 0xffe3e5e8);
        tg.setBackground(tb);
        Ui.pad(tg, 8, 3, 8, 3);
        tags.addView(tg);
        r.addView(tags);
        return r;
    }

    /** Bölüm başlığı altındaki "Tümünü seç / Seçimi kaldır" satırı. */
    private static View selectAllRow(Activity a, boolean on, int accent, boolean dk, int count, Runnable toggle) {
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(r, 16, 4, 16, 8);
        Ui.ripple(r);
        r.setClickable(true);
        r.setOnClickListener(v -> toggle.run());
        LinearLayout.LayoutParams cbl = new LinearLayout.LayoutParams(Ui.dp(a, 18), Ui.dp(a, 18));
        cbl.rightMargin = Ui.dp(a, 11);
        r.addView(checkbox(a, on, accent, dk), cbl);
        TextView t = Ui.text(a, (on ? "Seçimi kaldır" : "Tümünü seç") + " (" + count + ")", 12.5f, accent);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        r.addView(t);
        return r;
    }

    /** Hazır Regexler seçicisi: arama, kategori çipleri, çoklu seçim (ilk açılışta bölümler kapalı), toplu uygula. */
    static void pick(Activity a, String action, Consumer<java.util.List<Item>> done) {
        List<Item> all = all();
        boolean dk = Ui.dark(a);
        int accent = Ui.themeTint(a);                    // tema rengine uyar (mavi fallback yok)
        int onAcc = dk ? 0xff10140f : 0xffffffff;        // dolu zeminde (çip/Uygula/kutu) okunur yazı rengi
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(a);

        // başlık
        LinearLayout head = Ui.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(head, 20, 14, 6, 8);
        ImageView ic = new ImageView(a);
        ic.setImageDrawable(Ui.icon(a, R.drawable.g_regex, accent));
        head.addView(ic, Ui.dp(a, 24), Ui.dp(a, 24));
        TextView title = Ui.text(a, "Hazır Regexler", 20, Ui.tx(a));
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        Ui.pad(title, 12, 0, 0, 0);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(Ui.button(a, R.drawable.g_x, Ui.tx(a), "Kapat", d::dismiss), Ui.dp(a, 48), Ui.dp(a, 48));
        box.addView(head);

        // arama
        LinearLayout sb = Ui.row(a);
        sb.setGravity(Gravity.CENTER_VERTICAL);
        sb.setBackground(Ui.round(dk ? 0xff3a3a3a : 0xfff1f3f4, Ui.dp(a, 12)));
        Ui.pad(sb, 14, 0, 10, 0);
        ImageView si = new ImageView(a);
        si.setImageDrawable(Ui.icon(a, R.drawable.g_search_line, Ui.mu(a)));
        sb.addView(si, Ui.dp(a, 20), Ui.dp(a, 20));
        EditText q = new EditText(a);
        q.setHint("Ara: loadAd, VPN, AdMob…");
        q.setSingleLine(true);
        q.setTextSize(14);
        q.setBackground(null);
        q.setTextColor(Ui.tx(a));
        q.setHintTextColor(Ui.mu(a));
        Ui.pad(q, 10, 0, 0, 0);
        sb.addView(q, new LinearLayout.LayoutParams(0, Ui.dp(a, 44), 1));
        LinearLayout.LayoutParams sbl = new LinearLayout.LayoutParams(-1, -2);
        sbl.leftMargin = sbl.rightMargin = Ui.dp(a, 16);
        box.addView(sb, sbl);

        // çipler
        LinkedHashMap<String, Integer> cats = new LinkedHashMap<>();
        int mine = 0;
        for (Item it : all) {
            if (!it.builtin) { mine++; continue; }
            cats.put(it.cat, cats.getOrDefault(it.cat, 0) + 1);
        }
        List<String> chipKeys = new ArrayList<>();
        chipKeys.add("");
        chipKeys.addAll(cats.keySet());
        chipKeys.add("\u0000benim");
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = Ui.row(a);
        Ui.pad(chips, 16, 12, 16, 6);
        hs.addView(chips);
        box.addView(hs);

        LinearLayout body = Ui.column(a);
        ScrollView sv = new ScrollView(a);
        sv.addView(body);
        box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

        String[] chip = {""};
        Set<String> opened = new HashSet<>();            // ilk açılışta tüm bölümler KAPALI (kategori özeti)
        Set<String> expanded = new HashSet<>();
        Set<Item> sel = new java.util.LinkedHashSet<>();
        int[] mineCount = {mine};
        Runnable[] fill = new Runnable[1];
        Runnable[] drawFoot = new Runnable[1];
        Runnable drawChips = () -> {
            chips.removeAllViews();
            for (String k : chipKeys) {
                boolean on = k.equals(chip[0]);
                int n = k.isEmpty() ? all.size() : k.startsWith("\u0000") ? mineCount[0] : cats.get(k);
                String label = (k.isEmpty() ? "Tümü" : k.startsWith("\u0000") ? "Benim" : k) + " " + n;
                TextView c = Ui.text(a, label, 13, on ? onAcc : Ui.tx(a));
                GradientDrawable g = Ui.round(on ? accent : 0, Ui.dp(a, 16));
                if (!on) g.setStroke(Ui.dp(a, 1), dk ? 0xff555555 : 0xffdadce0);
                c.setBackground(g);
                c.setGravity(Gravity.CENTER);
                Ui.pad(c, 12, 0, 12, 0);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, Ui.dp(a, 34));
                lp.rightMargin = Ui.dp(a, 8);
                c.setOnClickListener(v -> { chip[0] = k; fill[0].run(); });
                chips.addView(c, lp);
            }
        };
        Consumer<Item> editOne = it -> { d.dismiss(); confirm(a, it, action, done); };
        Consumer<Item> toggle = it -> { if (!sel.remove(it)) sel.add(it); fill[0].run(); };
        fill[0] = () -> {
            drawChips.run();
            body.removeAllViews();
            String s = q.getText().toString().trim().toLowerCase(new Locale("tr"));
            List<Item> shown = new ArrayList<>();
            for (Item it : all) {
                if (chip[0].startsWith("\u0000") ? it.builtin : !chip[0].isEmpty() && (!it.builtin || !it.cat.equals(chip[0]))) continue;
                if (!s.isEmpty() && !(it.name + " " + it.sub() + " " + it.cat + " " + (it.note == null ? "" : it.note)).toLowerCase(new Locale("tr")).contains(s)) continue;
                shown.add(it);
            }
            if (shown.isEmpty()) {
                TextView e = Ui.text(a, chip[0].startsWith("\u0000") && s.isEmpty()
                        ? "Henüz kendi regexin yok. Aşağıdaki \"Kendi regexini ekle\" ile ekleyebilir ya da hazır birinin kopyasını kaydedebilirsin."
                        : "Eşleşen regex yok.", 14, Ui.mu(a));
                Ui.pad(e, 20, 20, 20, 20);
                body.addView(e);
                drawFoot[0].run();
                return;
            }
            if (!s.isEmpty() || !chip[0].isEmpty()) { // düz liste
                for (Item it : shown) { Item fit = it; body.addView(selRow(a, fit, sel.contains(fit), accent, dk, () -> toggle.accept(fit), () -> editOne.accept(fit))); }
                drawFoot[0].run();
                return;
            }
            // Tümü: bölümler — benimkiler en üstte, sonra kategoriler; ilk açılışta hepsi kapalı
            LinkedHashMap<String, List<Item>> groups = new LinkedHashMap<>();
            for (Item it : shown) groups.computeIfAbsent(it.builtin ? it.cat : "\u0000Benim", k -> new ArrayList<>()).add(it);
            for (Map.Entry<String, List<Item>> e : groups.entrySet()) {
                String key = e.getKey();
                List<Item> items = e.getValue();
                boolean open = opened.contains(key);
                body.addView(section(a, key.replace("\u0000", ""), items.size(), open, () -> {
                    if (!opened.remove(key)) opened.add(key);
                    fill[0].run();
                }));
                if (!open) continue;
                boolean allOn = true;
                for (Item it : items) if (!sel.contains(it)) { allOn = false; break; }
                final List<Item> gitems = items;
                body.addView(selectAllRow(a, allOn, accent, dk, items.size(), () -> {
                    boolean on2 = true;
                    for (Item it : gitems) if (!sel.contains(it)) { on2 = false; break; }
                    for (Item it : gitems) { if (on2) sel.remove(it); else sel.add(it); }
                    fill[0].run();
                }));
                boolean full = expanded.contains(key) || items.size() <= FIRST_ROWS + 1;
                int lim = full ? items.size() : FIRST_ROWS;
                for (int i = 0; i < lim; i++) { Item it = items.get(i); body.addView(selRow(a, it, sel.contains(it), accent, dk, () -> toggle.accept(it), () -> editOne.accept(it))); }
                if (!full) {
                    TextView more = Ui.text(a, "+ " + (items.size() - lim) + " tane daha göster", 13, accent);
                    more.setTypeface(Typeface.DEFAULT_BOLD);
                    Ui.pad(more, 20, 12, 20, 12);
                    Ui.ripple(more);
                    more.setOnClickListener(v -> { expanded.add(key); fill[0].run(); });
                    body.addView(more);
                }
            }
            drawFoot[0].run();
        };
        q.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence x, int i, int j, int k) { }
            @Override public void onTextChanged(CharSequence x, int i, int j, int k) { }
            @Override public void afterTextChanged(android.text.Editable e) { fill[0].run(); }
        });

        // alt çubuk (seçime göre değişir)
        View line = new View(a);
        line.setBackgroundColor(dk ? 0xff444444 : 0xffe8eaed);
        box.addView(line, -1, Ui.dp(a, 1));
        LinearLayout foot = Ui.row(a);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        box.addView(foot);
        drawFoot[0] = () -> {
            foot.removeAllViews();
            Ui.pad(foot, 8, 4, 8, 8);
            if (sel.isEmpty()) {
                LinearLayout add = Ui.row(a);
                add.setGravity(Gravity.CENTER_VERTICAL);
                Ui.pad(add, 12, 0, 12, 0);
                Ui.ripple(add);
                ImageView pi = new ImageView(a);
                pi.setImageDrawable(Ui.icon(a, R.drawable.g_plus_line, accent));
                add.addView(pi, Ui.dp(a, 20), Ui.dp(a, 20));
                TextView at = Ui.text(a, "Kendi regexini ekle", 14, accent);
                at.setTypeface(Typeface.DEFAULT_BOLD);
                Ui.pad(at, 8, 0, 0, 0);
                add.addView(at);
                add.setOnClickListener(v -> { d.dismiss(); a.startActivity(new Intent(a, RegexLibActivity.class).putExtra("ekle", true)); });
                foot.addView(add, new LinearLayout.LayoutParams(-2, Ui.dp(a, 48)));
                foot.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1));
                TextView manage = Ui.text(a, "Yönet", 14, accent);
                manage.setTypeface(Typeface.DEFAULT_BOLD);
                manage.setGravity(Gravity.CENTER);
                Ui.pad(manage, 14, 0, 14, 0);
                Ui.ripple(manage);
                manage.setOnClickListener(v -> { d.dismiss(); a.startActivity(new Intent(a, RegexLibActivity.class)); });
                foot.addView(manage, new LinearLayout.LayoutParams(-2, Ui.dp(a, 48)));
            } else {
                TextView clr = Ui.text(a, "Temizle", 14, Ui.mu(a));
                clr.setTypeface(Typeface.DEFAULT_BOLD);
                clr.setGravity(Gravity.CENTER);
                Ui.pad(clr, 16, 0, 16, 0);
                Ui.ripple(clr);
                clr.setOnClickListener(v -> { sel.clear(); fill[0].run(); });
                foot.addView(clr, new LinearLayout.LayoutParams(-2, Ui.dp(a, 48)));
                foot.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1));
                TextView apply = Ui.text(a, "Uygula (" + sel.size() + ")", 14, onAcc);
                apply.setTypeface(Typeface.DEFAULT_BOLD);
                apply.setGravity(Gravity.CENTER);
                apply.setBackground(Ui.round(accent, Ui.dp(a, 11)));
                Ui.pad(apply, 22, 0, 22, 0);
                Ui.ripple(apply);
                apply.setOnClickListener(v -> { java.util.List<Item> list = new ArrayList<>(sel); d.dismiss(); done.accept(list); });
                LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-2, Ui.dp(a, 44));
                al.rightMargin = Ui.dp(a, 6);
                foot.addView(apply, al);
            }
        };

        fill[0].run();
        d.setContentView(box);
        d.getWindow().setBackgroundDrawableResource(dk ? R.drawable.dialog_bg_rounded_dark : R.drawable.dialog_bg_rounded);
        d.show();
        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        d.getWindow().setLayout(Math.min(Ui.dp(a, 420), dm.widthPixels - Ui.dp(a, 28)), (int) (dm.heightPixels * 0.86f));
        d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private static void confirm(Activity a, Item it, String action, Consumer<java.util.List<Item>> done) {
        EditText find = Ui.field(a, it.find, "Bul (regex)"), repl = Ui.field(a, it.repl, "Değiştir");
        find.setSingleLine(false); find.setMaxLines(6); find.setTextSize(12);
        repl.setSingleLine(false); repl.setMaxLines(4); repl.setTextSize(12);
        find.setTypeface(android.graphics.Typeface.MONOSPACE);
        repl.setTypeface(android.graphics.Typeface.MONOSPACE);
        LinearLayout box = Ui.boxed(a);
        if (it.note != null && !it.note.isEmpty()) box.addView(Ui.text(a, (it.risky ? "⚠ " : "") + it.note, 13, it.risky ? 0xffe65100 : Ui.mu(a)));
        box.addView(Ui.text(a, "Bul", 12, Ui.mu(a)));
        box.addView(find);
        box.addView(Ui.text(a, "Değiştir ($1 = 1. grup)", 12, Ui.mu(a)));
        box.addView(repl);
        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        new AlertDialog.Builder(a).setTitle(it.name).setView(sv).setNegativeButton("İptal", null)
                .setNeutralButton("Kopyasını kaydet", (d, w) -> {
                    try {
                        List<Item> u = user();
                        u.add(0, new Item("Benim", it.name + " (kopya)", find.getText().toString(), repl.getText().toString(), it.note, it.risky));
                        saveUser(u);
                        Ui.toast(a, "Kendi ifadelerine eklendi");
                    } catch (Exception e) { Ui.toast(a, Ui.error(e)); }
                })
                .setPositiveButton(action, (d, w) -> {
                    String err = check(find.getText().toString());
                    if (err != null) { Ui.message(a, "Geçersiz ifade", err); return; }
                    done.accept(java.util.Collections.singletonList(new Item(it.cat, it.name, find.getText().toString(), repl.getText().toString(), it.note, it.risky)));
                }).show();
    }
}
