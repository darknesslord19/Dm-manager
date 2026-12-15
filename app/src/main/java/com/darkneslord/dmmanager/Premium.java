package com.darkneslord.dmmanager;

import android.app.Activity;
import android.content.Context;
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
 * uygulama içine gömülü hiçbir "sihirli" anahtar yoktur, bu yüzden APK ters mühendislikle
 * açılsa bile kimse kendine premium açamaz — liste tamamen depo sahibinin kontrolündedir.
 * Sahip (owner) kaydı da aynı listeye, kendi Cihaz ID'siyle, normal bir satır olarak eklenir.
 */
final class Premium {
    private Premium() { }

    /** Depo sahibi bu dosyayı GitHub'da (main dalında) düzenleyerek anahtarları yönetir. */
    private static final String LICENSE_URL =
            "https://raw.githubusercontent.com/darknesslord19/dm-manager/main/lisanslar/lisanslar.json";

    /** Cihaza özel, ilk açılışta üretilip kalıcı saklanan kimlik (hesap/Android ID'den bağımsız). */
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

    static boolean isActive(Context c) {
        SharedPreferences p = Ui.prefs(c);
        if (!p.getBoolean("premiumActive", false)) return false;
        long bitis = p.getLong("premiumBitis", 0);
        if (bitis == 0) return true; // süresiz: ömür boyu / sahip
        if (System.currentTimeMillis() > bitis) { p.edit().putBoolean("premiumActive", false).apply(); return false; }
        return true;
    }

    /** Yeni kurulumda tüm premium özelliklerin otomatik açık kaldığı süre (gün). */
    static final int TRIAL_DAYS = 3;

    /** Denemenin başladığı an; ilk çağrıda (genelde ilk açılışta) otomatik kaydedilir. */
    static long trialStart(Context c) {
        SharedPreferences p = Ui.prefs(c);
        long t = p.getLong("trialStart", 0);
        if (t == 0) { t = System.currentTimeMillis(); p.edit().putLong("trialStart", t).apply(); }
        return t;
    }

    private static long trialEnd(Context c) { return trialStart(c) + TRIAL_DAYS * 24L * 60 * 60 * 1000; }

    /** Gerçek bir lisans zaten aktifse deneme süresi anlamsızdır; yoksa süre dolana kadar true. */
    static boolean isTrialActive(Context c) { return !isActive(c) && System.currentTimeMillis() < trialEnd(c); }

    /** Deneme bitimine kalan gün sayısı (yukarı yuvarlanır), bitmişse 0. */
    static int trialDaysLeft(Context c) {
        long msLeft = trialEnd(c) - System.currentTimeMillis();
        return msLeft <= 0 ? 0 : (int) Math.ceil(msLeft / (24.0 * 60 * 60 * 1000));
    }

    /** Çekmece/SFTP-SMB gibi yerlerin sorması gereken asıl fonksiyon: gerçek lisans VEYA hâlâ süren deneme. */
    static boolean effectiveActive(Context c) { return isActive(c) || isTrialActive(c); }

    static String plan(Context c) { return Ui.prefs(c).getString("premiumPlan", ""); }

    static String planLabel(String plan) {
        switch (plan) {
            case "aylik": return "Aylık";
            case "yillik": return "Yıllık";
            case "omur_boyu": return "Ömür Boyu";
            case "owner": return "Sahip";
            default: return plan == null || plan.isEmpty() ? "-" : plan;
        }
    }

    /** Kullanıcı Bilgisi penceresindeki "VIP" satırı için: "Yıllık · Aktif", "Deneme · 2 gün kaldı" ya da "Yok". */
    static String status(Context c) {
        if (isActive(c)) return planLabel(plan(c)) + " · Aktif";
        if (isTrialActive(c)) return "Deneme · " + trialDaysLeft(c) + " gün kaldı";
        return "Yok";
    }

    /**
     * Anahtarı GitHub'daki listeyle karşılaştırır. Eşleşme: "anahtar" birebir (büyük/küçük harf
     * duyarsız) ve "cihazId" bu cihaza eşit ya da "*" (her cihazda geçerli, ör. promosyon/sahip
     * anahtarı). Eşleşme bulunursa premium'u yerelde etkinleştirir ve onSuccess çalışır;
     * bulunamazsa ya da ağ hatası olursa Ui.task zaten kullanıcıya bir uyarı gösterir.
     */
    static void verify(Activity a, String key, Runnable onSuccess) {
        String k = key == null ? "" : key.trim();
        if (k.isEmpty()) { Ui.toast(a, "Lisans anahtarı boş olamaz."); return; }
        String myDevice = deviceId(a);
        Ui.task(a, () -> {
            HttpURLConnection con = (HttpURLConnection) new URL(LICENSE_URL).openConnection();
            con.setConnectTimeout(8000);
            con.setReadTimeout(8000);
            con.setRequestProperty("Cache-Control", "no-cache");
            InputStream in = con.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            in.close();
            JSONObject root = new JSONObject(out.toString("UTF-8"));
            JSONArray list = root.optJSONArray("lisanslar");
            if (list == null) throw new Exception("Lisans listesi okunamadı.");
            for (int i = 0; i < list.length(); i++) {
                JSONObject e = list.getJSONObject(i);
                String ek = e.optString("anahtar", "");
                String ed = e.optString("cihazId", "*");
                if (ek.equalsIgnoreCase(k) && (ed.isEmpty() || ed.equals("*") || ed.equalsIgnoreCase(myDevice))) return e;
            }
            throw new Exception("Bu anahtar ve cihaz için kayıt bulunamadı.");
        }, (JSONObject entry) -> {
            if (entry == null) return; // Ui.task zaten hata mesajını gösterdi
            String plan = entry.optString("plan", "aylik");
            long bitis = 0;
            String bitisStr = entry.optString("bitis", "");
            if (!bitisStr.isEmpty() && !plan.equals("owner") && !plan.equals("omur_boyu")) {
                try { bitis = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(bitisStr).getTime(); }
                catch (Exception ignored) { }
            }
            SharedPreferences.Editor ed = Ui.prefs(a).edit();
            ed.putBoolean("premiumActive", true);
            ed.putString("premiumPlan", plan);
            ed.putLong("premiumBitis", bitis);
            ed.putString("lisansAnahtari", k);
            // İlk aktivasyonda Kayıt tarihi boşsa otomatik doldur (Kullanıcı Bilgisi'ndeki "Kayıt" alanı = "user3").
            if (Ui.prefs(a).getString("user3", "-").equals("-"))
                ed.putString("user3", new SimpleDateFormat("dd.MM.yyyy", Locale.US).format(new java.util.Date()));
            ed.apply();
            Ui.toast(a, "Premium aktifleştirildi (" + planLabel(plan) + ")");
            onSuccess.run();
        });
    }
}
