package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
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

    /** Hazır ifadeler. Kullanıcının Excel listesinden alınıp düzeltilenler "(liste)" ile işaretli. */
    static List<Item> builtins() {
        List<Item> r = new ArrayList<>();
        // Reklam — metot düzeyi
        r.add(new Item("Reklam", "Reklam metotlarını boşalt (void)  (liste 1, 9)",
                "(?i)(\\.method [^\\n]*\\b(?:" + NAMES + ")\\([^\\n]*\\)V\\n\\s+\\.(?:registers|locals) \\d+)", "$1\n\n    return-void",
                "loadAd, showInterstitial… gibi void reklam metotlarının başına return-void ekler. Listedeki 1. ifade metodu tümden siliyordu; çağrıldığı yerde çökme yapmasın diye gövde korunup baştan çıkılıyor.", false));
        r.add(new Item("Reklam", "Reklam metotları false döndürsün (boolean)  (liste 8)",
                "(?i)(\\.method [^\\n]*\\b(?:" + NAMES + "|isAdLoaded|isLoaded|isReady|canShowAd|hasAd)\\([^\\n]*\\)Z\\n\\s+\\.(?:registers|locals) [1-9]\\d*)", "$1\n\n    const/4 v0, 0x0\n\n    return v0",
                "Excel'de \\b karakterleri bozulmuştu (_x0008_); düzeltildi. En az 1 yazmacı olan metotlara uygulanır.", false));
        // Reklam — çağrı düzeyi
        r.add(new Item("Reklam", "Reklam yükleme/gösterme çağrılarını sil (nop)  (liste 3, 17)",
                "invoke-[^\\n]*\\}, L[^;\\n]+;->(?:" + NAMES + ")\\([^\\n)]*\\)V", "nop", "Liste 2, 3, 17, 18 aynı işi yapıyordu; tek ifadede birleşti.", false));
        r.add(new Item("Reklam", "SDK çağrılarını sil — void (liste 10)",
                "(invoke(?!.*(" + SKIP + ")).*/(" + SDK + ")/.*>((.*(Banner|initAd|Interstitial|load|Native|onAd|Rewarded|show|(fetch|refresh|render|request|video)Ad).*))\\(.*\\)V)",
                "nop", "Bilinen reklam SDK'larının yükle/göster çağrıları. close, destroy, hide gibi kapatma çağrılarına dokunmaz.", false));
        r.add(new Item("Reklam", "SDK sorguları false — boolean (liste 11)",
                "(invoke(?!.*(" + SKIP + ")).*/(" + SDK + ")/.*>((.*(Banner|initAd|Interstitial|load|Native|(can|get|has|is|was)Ad|Rewarded|show|(fetch|refresh|render|request|video)Ad).*))\\(.*\\)Z\\n\\n\\s{4})move-result\\s([pv]\\d+)",
                "const/4 $9, 0x0", "isAdLoaded gibi boolean sorgular yerine false sabiti koyar (çağrı + move-result birlikte değişir).", false));
        r.add(new Item("Reklam", "SDK çağrılarını sil — geniş (liste 13)",
                "(invoke(?!.*(" + SKIP2 + ")).*/(" + SDK + ")/.*>(request.*|(.*(activat|Banner|build|Event|exec|header|html|initAd|initi|JavaScript|Interstitial|load|log|MetaData|metri|Native|onAd|propert|report|response|Rewarded|show|trac|url|(fetch|refresh|render|video)Ad).*)|.*Request)\\(.*\\)V)",
                "nop", "Daha fazla metodu kapsar (init, log, report, track…). Bazı uygulamalarda başlatma hatasına yol açabilir; önce dar olanı dene.", true));
        r.add(new Item("Reklam", "SDK sorguları false — geniş (liste 14)",
                "(invoke(?!.*(" + SKIP2 + ")).*/(" + SDK + ")/.*>(request.*|(.*(activat|Banner|build|Event|exec|header|html|initAd|initi|JavaScript|Interstitial|load|log|MetaData|metri|Native|(can|get|is|has|was)Ad|propert|report|response|Rewarded|show|trac|url|(fetch|refresh|render|video)Ad).*)|.*Request)\\(.*\\)Z\\n\\n\\s{4})move-result\\s([pv]\\d+)",
                "const/4 $9, 0x0", null, true));
        r.add(new Item("Reklam", "SDK load/show — kısa (liste 15)",
                "(invoke(?!.*(" + SKIP + ")).*/(" + SDK + ")/.*>(.*(load|show).*)\\(.*\\)V)", "nop", null, false));
        r.add(new Item("Reklam", "SDK load/show sorguları false — kısa (liste 16)",
                "(invoke(?!.*(" + SKIP + ")).*/(" + SDK + ")/.*>(.*(load|show).*)\\(.*\\)Z\\n\\n\\s{4})move-result\\s([pv]\\d+)", "const/4 $6, 0x0", null, false));
        r.add(new Item("Reklam", "Google (gms) reklam çağrılarını yorum yap (liste 6)",
                "(invoke[^\\n]*/gms/ads/[^\\n]*->(?:loadAd|show|showInterstitial|showVideo|showAd|loadAds|loadUrl|loadData)\\([^\\n]*\\)V)", "#$1",
                "Listedeki hâli tüm gms çağrılarında (WebView vb.) çalışıyordu; yalnız gms/ads paketiyle sınırlandı.", false));
        r.add(new Item("Reklam", "loadAd çağrılarını yorum yap (liste 7)", "(invoke[^\\n]*->loadAd\\([^\\n]*\\)V)", "#$1",
                "Listedeki [VZ] boolean dönüşlerde sonraki move-result'ı bozuyordu; yalnız void.", false));
        r.add(new Item("Reklam", "ads paketindeki load/show yorum yap (liste 19 Vip)", "(invoke[^\\n]*/ads/[^\\n]*>((load|show)(Ad(s)?)?)\\([^\\n]*\\)V)", "#$1", null, false));
        r.add(new Item("Reklam", "AdMob birim kimliklerini sıfırla (liste 4)", "ca-app-pub-\\d{16}/\\d{10}", "ca-app-pub-0000000000000000/0000000000", null, false));
        r.add(new Item("Reklam", "AdMob uygulama kimliğini sıfırla", "ca-app-pub-\\d{16}~\\d{10}", "ca-app-pub-0000000000000000~0000000000", null, false));
        r.add(new Item("Reklam", "Reklam adreslerini 127.0.0.1 yap (liste 12)", "\"(?:https?:)?//[^\"\\n]*(?:" + HOSTS + ")[^\"\\n]*\"", "\"127.0.0.1\"",
                "Listedeki hâl cloudfront, gstatic, mapbox, \"gad\", \"dummy\", \"tapas\" gibi reklam dışı adresleri de bozuyordu (resim, harita, video, giriş). Bunlar çıkarıldı. Liste 5 bunun eski hâliydi.", true));
        // Benim eklediklerim
        r.add(new Item("Reklam", "MobileAds.initialize çağrısını sil", "invoke-static [^\\n]*Lcom/google/android/gms/ads/MobileAds;->initialize\\([^\\n]*\\)V", "nop",
                "AdMob hiç başlamaz; çoğu uygulamada reklamlar tamamen gelmez.", false));
        r.add(new Item("Reklam", "Unity / AppLovin / IronSource başlatmayı sil",
                "invoke-static [^\\n]*L(?:com/unity3d/ads/UnityAds|com/applovin/sdk/AppLovinSdk|com/ironsource/mediationsdk/IronSource);->(?:initialize|init|initializeSdk)[^\\n]*\\)V",
                "nop", null, false));
        r.add(new Item("Reklam", "Facebook Audience Network yükle/göster", "invoke-virtual [^\\n]*Lcom/facebook/ads/[A-Za-z]+Ad;->(?:loadAd|show)\\([^\\n]*\\)[VZ]", "nop",
                "show() boolean döndüren sürümlerde sonraki move-result kalırsa derleme uyarı verir; o satırı da sil.", true));
        r.add(new Item("Analitik", "Firebase Analytics olaylarını kapat", "invoke-virtual [^\\n]*Lcom/google/firebase/analytics/FirebaseAnalytics;->logEvent\\([^\\n]*\\)V", "nop", null, false));
        r.add(new Item("Analitik", "AppsFlyer / Adjust izlemeyi kapat",
                "invoke-[^\\n]*L(?:com/appsflyer/AppsFlyerLib|com/adjust/sdk/Adjust);->(?:start|init|trackEvent|logEvent|onResume)\\([^\\n]*\\)V", "nop", null, false));
        r.add(new Item("VPN", "VPN algılamayı kapat (NetworkCapabilities)",
                "(const/4 ([vp]\\d+), 0x4\\n\\n    invoke-virtual \\{([vp]\\d+), \\2\\}, Landroid/net/NetworkCapabilities;->hasTransport\\(I\\)Z\\n\\n    move-result ([vp]\\d+))",
                "$1\n\n    const/4 $4, 0x0",
                "hasTransport(TRANSPORT_VPN=4) sonucunu false yapar. Listedeki \"VPN Algılama\" ifadesi isConnectedOrConnecting'i değiştiriyordu; o VPN değil genel ağ kontrolüdür ve $1 grubu yoktu, kullanılmadı.", false));
        r.add(new Item("VPN", "VPN arayüz adlarını gizle (tun0, ppp0)", "\"(tun0?|ppp0?|pptp)\"", "\"yok_$1\"", "NetworkInterface adıyla VPN arayan kontroller için.", false));
        r.add(new Item("Diğer", "Ekran görüntüsü engelini kaldır (FLAG_SECURE)",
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

    /** Kategoriye göre listeler; seçilen ifade düzenlenebilir hâlde onaylanır. */
    static void pick(Activity a, String action, Consumer<Item> done) {
        List<Item> all = all();
        List<String> labels = new ArrayList<>();
        String cat = null;
        List<Integer> index = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            Item it = all.get(i);
            if (!it.cat.equals(cat)) { cat = it.cat; labels.add("── " + cat + (it.builtin ? "" : " (benim)") + " ──"); index.add(-1); }
            labels.add((it.risky ? "⚠ " : "") + it.name);
            index.add(i);
        }
        new AlertDialog.Builder(a).setTitle("Hazır ifadeler").setItems(labels.toArray(new String[0]), (d, w) -> {
            if (index.get(w) < 0) { pick(a, action, done); return; }
            confirm(a, all.get(index.get(w)), action, done);
        }).setNeutralButton("Kütüphaneyi yönet", (d, w) -> a.startActivity(new android.content.Intent(a, RegexLibActivity.class)))
                .setNegativeButton("Kapat", null).show();
    }

    private static void confirm(Activity a, Item it, String action, Consumer<Item> done) {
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
                    done.accept(new Item(it.cat, it.name, find.getText().toString(), repl.getText().toString(), it.note, it.risky));
                }).show();
    }
}
