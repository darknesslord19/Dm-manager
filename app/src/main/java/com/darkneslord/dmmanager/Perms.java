package com.darkneslord.dmmanager;

import java.util.HashMap;
import java.util.Map;

/** Bilinen Android izinleri için kısa açıklama ve risk seviyesi (çevrimdışı sözlük). */
final class Perms {
    private Perms() { }

    static final int LOW = 0, MED = 1, HIGH = 2;

    /** {açıklama, risk} — risk: 0 düşük, 1 orta, 2 yüksek. Bilinmeyen izinde null. */
    static String[] info(String perm) {
        String key = perm;
        int dot = key.lastIndexOf('.');
        if (dot >= 0) key = key.substring(dot + 1);
        String[] v = MAP.get(key);
        if (v != null) return v;
        // Bilinmeyen: imza desenine göre tahmin
        boolean risky = perm.matches("(?i).*(SMS|CALL|CONTACT|LOCATION|CAMERA|MICROPHONE|RECORD_AUDIO|PHONE|ACCOUNT|STORAGE|INSTALL|OVERLAY|ALERT_WINDOW|SENSOR|CALENDAR|ADMIN).*");
        return new String[]{risky ? "Hassas olabilecek bir izin." : "Standart/normal bir izin.", risky ? String.valueOf(HIGH) : String.valueOf(LOW)};
    }

    static String riskLabel(int risk) {
        return risk == HIGH ? "Yüksek risk" : risk == MED ? "Orta risk" : "Düşük risk";
    }

    private static final Map<String, String[]> MAP = new HashMap<>();
    private static void p(String k, String desc, int risk) { MAP.put(k, new String[]{desc, String.valueOf(risk)}); }
    static {
        p("INTERNET", "Uygulamanın internete bağlanmasına izin verir.", MED);
        p("ACCESS_NETWORK_STATE", "Ağ bağlantısı durumunu okur.", LOW);
        p("ACCESS_WIFI_STATE", "Wi‑Fi durumunu okur.", LOW);
        p("CHANGE_WIFI_STATE", "Wi‑Fi'yi açıp kapatır/değiştirir.", MED);
        p("CAMERA", "Kamerayla fotoğraf ve video çeker. Kötüye kullanımda gizli çekim yapılabilir.", HIGH);
        p("RECORD_AUDIO", "Mikrofonla ses kaydeder. Gizli dinleme riski.", HIGH);
        p("ACCESS_FINE_LOCATION", "GPS ile kesin konumu alır.", HIGH);
        p("ACCESS_COARSE_LOCATION", "Ağ üzerinden yaklaşık konumu alır.", MED);
        p("ACCESS_BACKGROUND_LOCATION", "Uygulama kapalıyken bile konumu takip eder.", HIGH);
        p("READ_CONTACTS", "Rehberdeki kişileri okur.", HIGH);
        p("WRITE_CONTACTS", "Rehbere kişi ekler/değiştirir.", HIGH);
        p("GET_ACCOUNTS", "Cihazdaki hesapları (Google vb.) listeler.", HIGH);
        p("READ_SMS", "SMS mesajlarını okur. OTP/doğrulama kodu çalınabilir.", HIGH);
        p("SEND_SMS", "SMS gönderir — ücretli mesajlara yol açabilir.", HIGH);
        p("RECEIVE_SMS", "Gelen SMS'leri yakalar.", HIGH);
        p("READ_PHONE_STATE", "Telefon numarası, IMEI ve durum bilgisini okur.", HIGH);
        p("READ_PHONE_NUMBERS", "Cihaz telefon numaralarını okur.", HIGH);
        p("CALL_PHONE", "Kullanıcı onayı olmadan numara arar.", HIGH);
        p("READ_CALL_LOG", "Arama geçmişini okur.", HIGH);
        p("WRITE_CALL_LOG", "Arama geçmişini değiştirir.", HIGH);
        p("READ_EXTERNAL_STORAGE", "Paylaşılan depolamayı okur.", MED);
        p("WRITE_EXTERNAL_STORAGE", "Paylaşılan depolamaya yazar.", MED);
        p("MANAGE_EXTERNAL_STORAGE", "Tüm dosya sistemine tam erişim (çok geniş).", HIGH);
        p("READ_MEDIA_IMAGES", "Galerideki görselleri okur.", MED);
        p("READ_MEDIA_VIDEO", "Galerideki videoları okur.", MED);
        p("READ_MEDIA_AUDIO", "Ses dosyalarını okur.", MED);
        p("POST_NOTIFICATIONS", "Bildirim gösterir.", LOW);
        p("SYSTEM_ALERT_WINDOW", "Diğer uygulamaların üstüne çizer (overlay) — kimlik avı riski.", HIGH);
        p("REQUEST_INSTALL_PACKAGES", "Başka APK'lar kurabilir.", HIGH);
        p("REQUEST_DELETE_PACKAGES", "Uygulama kaldırabilir.", HIGH);
        p("QUERY_ALL_PACKAGES", "Kurulu tüm uygulamaları görür.", MED);
        p("RECEIVE_BOOT_COMPLETED", "Cihaz açılışında kendini başlatır.", LOW);
        p("FOREGROUND_SERVICE", "Ön planda servis çalıştırır.", LOW);
        p("FOREGROUND_SERVICE_LOCATION", "Ön planda konum servisi çalıştırır.", MED);
        p("WAKE_LOCK", "Ekranı/işlemciyi uyanık tutar.", LOW);
        p("VIBRATE", "Titreşim kullanır.", LOW);
        p("BLUETOOTH", "Bluetooth bağlantısı kullanır.", MED);
        p("BLUETOOTH_CONNECT", "Eşleşmiş Bluetooth cihazlarına bağlanır.", MED);
        p("BLUETOOTH_SCAN", "Yakındaki Bluetooth cihazlarını tarar.", MED);
        p("ACTIVITY_RECOGNITION", "Yürüme/koşma gibi hareketleri algılar.", MED);
        p("BODY_SENSORS", "Nabız gibi vücut sensörü verilerini okur.", HIGH);
        p("READ_CALENDAR", "Takvim etkinliklerini okur.", MED);
        p("WRITE_CALENDAR", "Takvime etkinlik ekler/değiştirir.", MED);
        p("USE_BIOMETRIC", "Parmak izi/yüz ile kimlik doğrular.", LOW);
        p("USE_FINGERPRINT", "Parmak izi ile kimlik doğrular.", LOW);
        p("NFC", "NFC donanımını kullanır.", LOW);
        p("CHANGE_NETWORK_STATE", "Ağ bağlantısını değiştirir.", LOW);
        p("DISABLE_KEYGUARD", "Ekran kilidini devre dışı bırakabilir.", MED);
        p("GET_TASKS", "Çalışan uygulamaları öğrenir (eski API).", MED);
        p("PACKAGE_USAGE_STATS", "Uygulama kullanım istatistiklerine erişir.", HIGH);
        p("BIND_ACCESSIBILITY_SERVICE", "Erişilebilirlik servisi — ekranı okuyup kontrol edebilir (çok güçlü).", HIGH);
        p("BIND_DEVICE_ADMIN", "Cihaz yöneticisi — kilitleme/silme yetkisi.", HIGH);
        p("WRITE_SETTINGS", "Sistem ayarlarını değiştirir.", HIGH);
    }
}
