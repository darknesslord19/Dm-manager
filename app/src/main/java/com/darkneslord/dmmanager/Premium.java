package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.UUID;

/**
 * Premium / lisans durumu. Doğrulama tamamen GitHub'daki lisanslar.json listesine dayanır:
 * uygulama içine gömülü hiçbir "sihirli" anahtar yoktur; liste tamamen depo sahibinin kontrolündedir.
 *
 * Kurallar:
 *  - "cihazId": tek bir ID, virgülle ayrılmış birden fazla ID ("A, B, C") ya da "*" (her cihaz).
 *  - "yasakli": true olan kayıt hiçbir cihazda çalışmaz.
 *  - Uygulama her açılışta listeyi yeniden kontrol eder (recheck); kayıt silinmiş/yasaklanmış/süresi
 *    dolmuş ya da bu cihaz listeden çıkarılmışsa premium kapanır.
 *  - İnternet yoksa son başarılı kontrolden itibaren GRACE_DAYS gün daha açık kalır, sonra kilitlenir.
 *  - Otomatik deneme süresi yoktur; deneme vermek için panelden kısa süreli (dakika/saat) bir anahtar verilir.
 *  - "bitis": "yyyy-MM-dd" (gün sonuna kadar) ya da "yyyy-MM-ddTHH:mm+03:00" (dakika hassasiyetinde).
 *  - "sure": panelde verilen süre etiketi ("1 Ay", "3 Saat"); VIP satırında aynen gösterilir.
 */
final class Premium {
    private Premium() { }

    private static final String LICENSE_URL =
            "https://raw.githubusercontent.com/darknesslord19/dm-manager/main/lisanslar/lisanslar.json";

    /** İnternetsiz geçebilecek en uzun süre (son başarılı kontrolden itibaren). */
    static final int GRACE_DAYS = 3;
    private static final long DAY = 24L * 60 * 60 * 1000;

    /** Cihaza özel, ilk açılışta üretilip kalıcı saklanan kimlik. */
    static String deviceId(Context c) {
        SharedPreferences p = Ui.prefs(c);
        String id = p.getString("deviceId", null);
        if (id == null) {
            String hex = UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.US).substring(0, 16);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < hex.length(); i += 4) { if (i > 0) sb.append('-'); sb.append(hex, i, i + 4); }
            id = sb.toString();
            p.edit().putString("deviceId", id).apply();
        }
        return id;
    }

    // ------------------------------------------------------------------ durum

    static boolean isActive(Context c) {
        SharedPreferences p = Ui.prefs(c);
        if (!p.getBoolean("premiumActive", false)) return false;
        long now = System.currentTimeMillis();
        long bitis = p.getLong("premiumBitis", 0);
        if (bitis != 0 && now > bitis) { deactivate(c, "Lisansın süresi doldu."); return false; }
        long lastOk = p.getLong("premiumLastOk", 0);
        if (lastOk == 0) { p.edit().putLong("premiumLastOk", now).apply(); return true; } // eski sürümden gelen aktivasyon
        if (now - lastOk > GRACE_DAYS * DAY) {
            deactivate(c, GRACE_DAYS + " gündür lisans doğrulanamadı. İnternete bağlanıp uygulamayı yeniden aç.");
            return false;
        }
        return true;
    }

    /** Özellik kilitlerinin sorduğu fonksiyon. Otomatik deneme yok: premium yalnızca geçerli bir lisansla açılır. */
    static boolean effectiveActive(Context c) { return isActive(c); }

    static String plan(Context c) { return Ui.prefs(c).getString("premiumPlan", ""); }

    static String planLabel(String plan) {
        switch (plan == null ? "" : plan) {
            case "aylik": return "Aylık";
            case "yillik": return "Yıllık";
            case "omur_boyu": return "Ömür Boyu";
            case "owner": return "Sahip";
            case "sureli": return "Süreli";
            default: return plan == null || plan.isEmpty() ? "-" : plan;
        }
    }

    /** VIP satırı: sahip için "Sonsuz", ömür boyu için "Ömür Boyu", süreli lisansta panelde verilen süre ("1 Ay"). */
    static String status(Context c) {
        if (!isActive(c)) return "Yok";
        String plan = plan(c);
        if (plan.equals("owner")) return "Sonsuz";
        if (plan.equals("omur_boyu")) return "Ömür Boyu";
        String sure = Ui.prefs(c).getString("premiumSure", "");
        return sure.isEmpty() ? planLabel(plan) : sure;
    }

    /** Süreli lisansın bitiş anı (ms); süresizse 0. */
    static long expiry(Context c) { return isActive(c) ? Ui.prefs(c).getLong("premiumBitis", 0) : 0; }

    /** "29 gün", "5 saat 12 dk", "8 dk" gibi kalan süre; süresiz ya da aktif değilse boş. */
    static String remaining(Context c) {
        long end = expiry(c);
        if (end == 0) return "";
        long ms = Math.max(0, end - System.currentTimeMillis());
        long min = ms / 60000, h = min / 60, d = h / 24;
        if (d >= 2) return d + " gün";
        if (h >= 1) return h + " saat " + (min % 60) + " dk";
        return Math.max(1, min) + " dk";
    }

    private static void deactivate(Context c, String reason) {
        Ui.prefs(c).edit().putBoolean("premiumActive", false).putString("premiumReason", reason).apply();
    }

    /** Premium neden kapandı (son kapanma sebebi); yoksa boş. */
    static String lastReason(Context c) { return Ui.prefs(c).getString("premiumReason", ""); }

    // ------------------------------------------------------------------ kilit

    /**
     * Premium özellik kapısı. Açıksa true döner; değilse "Bu özellik Premium" penceresini gösterip false döner.
     * Kullanım: {@code if (!Premium.gate(this, "APK imzala")) return;}
     */
    static boolean gate(Activity a, String feature) {
        if (effectiveActive(a)) return true;
        String why = lastReason(a);
        String msg = "\"" + feature + "\" Premium üyelere özel bir özellik.\n\n"
                + (why.isEmpty() ? "Kullanmak için geçerli bir lisans anahtarı gerekiyor." : why)
                + "\n\nPremium ile tüm APK araçları, ağ araçları, eklentiler ve gelişmiş özellikler açılır.";
        new AlertDialog.Builder(a).setTitle("⭐ Premium özellik").setMessage(msg)
                .setNegativeButton("Kapat", null)
                .setPositiveButton("Premium'a Geç", (d, w) -> a.startActivity(new Intent(a, LoginActivity.class)))
                .show();
        return false;
    }

    /** gate() geçerse işi çalıştırır. */
    static void run(Activity a, String feature, Runnable job) { if (gate(a, feature)) job.run(); }

    /** Menü yazılarına kilit işareti: premium değilse "Ad  · PRO". */
    static String label(Context c, String name) { return effectiveActive(c) ? name : name + "  · PRO"; }

    // ------------------------------------------------------------------ liste

    /**
     * GitHub API üzerinden doğrudan okur: raw.githubusercontent.com'daki ~5 dakikalık CDN önbelleği yüzünden
     * panelde eklenen/silinen anahtarlar geç görünüyordu. API saatte 60 isteğe kadar ücretsiz; aşılırsa ya da
     * başka bir hata olursa eski raw adresine düşer.
     */
    private static final String API_URL =
            "https://api.github.com/repos/darknesslord19/Dm-manager/contents/lisanslar/lisanslar.json?ref=main";

    private static JSONArray fetchList() throws Exception {
        try {
            return read(API_URL + "&t=" + System.currentTimeMillis(), true);
        } catch (Exception apiFailed) {
            return read(LICENSE_URL + "?t=" + System.currentTimeMillis(), false);
        }
    }

    private static JSONArray read(String url, boolean api) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(8000);
        con.setReadTimeout(8000);
        con.setUseCaches(false);
        con.setRequestProperty("Cache-Control", "no-cache");
        con.setRequestProperty("User-Agent", "DM-Manager");
        if (api) con.setRequestProperty("Accept", "application/vnd.github.raw");
        try (InputStream in = con.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            JSONArray list = new JSONObject(out.toString("UTF-8")).optJSONArray("lisanslar");
            if (list == null) throw new Exception("Lisans listesi okunamadı.");
            return list;
        } finally {
            con.disconnect();
        }
    }

    /** "*", boş, tek ID ya da virgüllü liste. */
    static boolean deviceMatches(String field, String myDevice) {
        if (field == null) return true;
        String f = field.trim();
        if (f.isEmpty() || f.equals("*")) return true;
        for (String part : f.split("[,;\\s]+"))
            if (part.trim().equalsIgnoreCase(myDevice)) return true;
        return false;
    }

    private static long parseBitis(JSONObject e) {
        String plan = e.optString("plan", "aylik");
        String s = e.optString("bitis", "");
        if (s.isEmpty() || plan.equals("owner") || plan.equals("omur_boyu")) return 0;
        for (String f : new String[]{"yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mmXXX", "yyyy-MM-dd'T'HH:mm"}) {
            try { return new SimpleDateFormat(f, Locale.US).parse(s).getTime(); } catch (Exception ignored) { }
        }
        try { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(s).getTime() + DAY - 1; } // gün sonuna kadar geçerli
        catch (Exception ignored) { return 0; }
    }

    /** Anahtar + cihaz için geçerli kaydı bulur; bulamazsa sebebini anlatan bir Exception fırlatır. */
    private static JSONObject find(JSONArray list, String key, String myDevice) throws Exception {
        boolean keySeen = false;
        for (int i = 0; i < list.length(); i++) {
            JSONObject e = list.getJSONObject(i);
            if (!e.optString("anahtar", "").trim().equalsIgnoreCase(key)) continue;
            keySeen = true;
            if (e.optBoolean("yasakli", false)) throw new Exception("Bu lisans anahtarı yasaklanmış.");
            if (!deviceMatches(e.optString("cihazId", "*"), myDevice)) continue;
            long bitis = parseBitis(e);
            if (bitis != 0 && System.currentTimeMillis() > bitis) throw new Exception("Bu lisansın süresi dolmuş.");
            return e;
        }
        if (keySeen) throw new Exception("Bu anahtar başka bir cihaza kayıtlı. Cihaz ID'ni satıcıya gönder.");
        throw new Exception("Bu lisans anahtarı bulunamadı.");
    }

    private static void apply(Context c, String key, JSONObject e) {
        SharedPreferences.Editor ed = Ui.prefs(c).edit();
        ed.putBoolean("premiumActive", true);
        ed.putString("premiumPlan", e.optString("plan", "aylik"));
        ed.putLong("premiumBitis", parseBitis(e));
        ed.putString("premiumSure", e.optString("sure", ""));
        ed.putLong("premiumLastOk", System.currentTimeMillis());
        ed.putString("lisansAnahtari", key);
        ed.remove("premiumReason");
        ed.apply();
    }

    /** Lisans ekranındaki "Doğrula ve Aktifleştir". */
    static void verify(Activity a, String key, Runnable onSuccess) {
        String k = key == null ? "" : key.trim();
        if (k.isEmpty()) { Ui.toast(a, "Lisans anahtarı boş olamaz."); return; }
        String myDevice = deviceId(a);
        Ui.task(a, () -> find(fetchList(), k, myDevice), (JSONObject entry) -> {
            if (entry == null) return; // Ui.task hata mesajını zaten gösterdi
            apply(a, k, entry);
            if (Ui.prefs(a).getString("user3", "-").equals("-"))
                Ui.prefs(a).edit().putString("user3", new SimpleDateFormat("dd.MM.yyyy", Locale.US).format(new java.util.Date())).apply();
            Ui.toast(a, "Premium aktifleştirildi (" + status(a) + ")");
            onSuccess.run();
        });
    }

    /**
     * Her açılışta arka planda çağrılır. Kayıtlı bir lisans varsa listeyle yeniden karşılaştırır:
     * geçerliyse süreyi/planı tazeler, geçersizse premium'u kapatır. Ağ hatasında hiçbir şey yapmaz
     * (GRACE_DAYS boyunca açık kalır). Durum değiştiyse onChange ana iş parçacığında çalışır.
     */
    static void recheck(Activity a, Runnable onChange) {
        SharedPreferences p = Ui.prefs(a);
        String key = p.getString("lisansAnahtari", "");
        if (key.isEmpty() || !p.getBoolean("premiumActive", false)) return;
        Context app = a.getApplicationContext();
        String myDevice = deviceId(a);
        boolean before = isActive(app);
        String planBefore = plan(app), statusBefore = status(app);
        Ui.IO.execute(() -> {
            JSONArray list;
            try { list = fetchList(); } catch (Exception offline) { return; } // internet yok: grace süresi işler
            try {
                apply(app, key, find(list, key, myDevice));
            } catch (Exception invalid) {
                deactivate(app, Ui.error(invalid));
            }
            boolean after = isActive(app);
            if (after != before || !plan(app).equals(planBefore) || !status(app).equals(statusBefore)) {
                Ui.MAIN.post(() -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    if (!after) Ui.toast(a, "Premium kapandı: " + lastReason(app));
                    if (onChange != null) onChange.run();
                });
            }
        });
    }
}
