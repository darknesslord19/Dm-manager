package com.darkneslord.dmmanager;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * İşlev çubuğu (MT Manager uyumlu): editörün altındaki düğmeler. Gruplar halinde saklanır.
 *
 * Öğe biçimi MT'nin dışa verdiği JSON ile aynıdır, böylece MT'den alınan .json dosyaları doğrudan içe alınır:
 *   "a" kısa basma işlemi (kod), "b" başlık, "c" eklenecek metin, "f" bul-değiştir ayarları
 *   {"a": aranan, "b": yerine, "c": büyük/küçük harf duyarsız, "d": 1 = normal ifade, ...}.
 * DM'nin eklediği alanlar: "g" uzun basma işlemi, "h" uzun basma metni, "i" uzun basma bul-değiştir.
 * Bilinmeyen alanlar ve kodlar silinmez; dışa verirken aynen geri yazılır.
 */
final class FuncBar {
    private FuncBar() { }

    // ---- İşlem kodları ----
    // 0 ve 27 MT ile aynıdır (dosyalardan doğrulandı); 3 MT'de "❌" etiketli düğmede kullanılıyor, satır silme kabul edildi.
    static final int TEXT = 0, DELETE_LINE = 3, REPLACE = 27;
    static final int NONE = -1, REPEAT = -2;

    /** {kod, ad} — düzenleyicideki sırayla. */
    static final Object[][] ACTIONS = {
            {TEXT, "Metin ekle"}, {REPLACE, "Bul ve değiştir"},
            {100, "Kopyala"}, {101, "Kes"}, {102, "Yapıştır"}, {129, "Tümünü seç"},
            {103, "Satırı kopyala"}, {104, "Satırı kes"}, {DELETE_LINE, "Satırı sil"}, {105, "Boş satır"},
            {106, "Satırı değiştir"}, {107, "Satırı yinele"}, {108, "Büyük harfe dönüştür"}, {109, "Küçük harfe dönüştür"},
            {110, "Girintiyi artır"}, {111, "Girintiyi azalt"}, {112, "Yorumu aç/kapat"}, {113, "Kodu yeniden biçimlendir"},
            {114, "Ara"}, {130, "Geri al"}, {131, "Yinele"}, {115, "Önceki pozisyon"}, {116, "Sonraki pozisyon"}, {132, "Satıra atla"},
            {118, "Satırın başına"}, {119, "Satırın sonuna"}, {120, "Dosyanın başına"}, {121, "Dosyanın sonuna"},
            {122, "İmleci sola taşı"}, {123, "İmleci sağa taşı"}, {124, "İmleci yukarı taşı"}, {125, "İmleci aşağı taşı"},
            {126, "Eşleşen paranteze atla"}, {127, "Parantez içini seç"},
            {117, "Tercihler"}, {128, "İşlev çubuğunu düzenle"}};

    static String name(int code) {
        if (code == NONE) return "Yok";
        if (code == REPEAT) return "Kısa basmayı tekrarla";
        for (Object[] a : ACTIONS) if ((int) a[0] == code) return (String) a[1];
        return "Bilinmeyen işlem (kod " + code + ")";
    }

    // ---- Saklama ----

    static final class Group {
        String name;
        JSONArray items;
        Group(String n, JSONArray i) { name = n; items = i; }
    }

    static List<Group> groups(Context c) {
        List<Group> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Ui.prefs(c).getString("fbGroups", ""));
            for (int i = 0; i < a.length(); i++) out.add(new Group(a.getJSONObject(i).optString("n"), a.getJSONObject(i).getJSONArray("items")));
        } catch (Exception ignored) { }
        if (out.isEmpty()) out.add(new Group("Varsayılan", defaults()));
        return out;
    }

    static void save(Context c, List<Group> gs) {
        try {
            JSONArray a = new JSONArray();
            for (Group g : gs) a.put(new JSONObject().put("n", g.name).put("items", g.items));
            Ui.prefs(c).edit().putString("fbGroups", a.toString()).apply();
        } catch (Exception ignored) { }
    }

    static int current(Context c, int size) { return Math.max(0, Math.min(size - 1, Ui.prefs(c).getInt("fbCur", 0))); }

    static void setCurrent(Context c, int i) { Ui.prefs(c).edit().putInt("fbCur", i).apply(); }

    static boolean enabled(Context c) { return Ui.prefs(c).getBoolean("fbOn", true); }

    /** Eski sembol çubuğunun karşılığı. */
    static JSONArray defaults() {
        JSONArray a = new JSONArray();
        try {
            a.put(new JSONObject().put("a", 110).put("b", "→"));
            for (String s : new String[]{"/", "+", "-", "*", "=", "<", ">", "{", "}", "(", ")", ";", "\"", "'", ".", ",", ":", "_", "#", "$$", "[", "]"})
                a.put(new JSONObject().put("a", TEXT).put("b", s.equals("$$") ? "$" : s).put("c", s));
        } catch (Exception ignored) { }
        return a;
    }

    // ---- İçe / dışa ----

    /** MT dizisi ([…]) ya da DM grup dışa aktarımı ({"n":…,"items":[…]}) okunur. */
    static Group parse(String json, String fileName) throws Exception {
        String t = json.trim();
        if (t.startsWith("{")) {
            JSONObject o = new JSONObject(t);
            return new Group(o.optString("n", nameFrom(fileName)), o.getJSONArray("items"));
        }
        JSONArray a = new JSONArray(t);
        for (int i = 0; i < a.length(); i++) if (!a.getJSONObject(i).has("a")) throw new Exception((i + 1) + ". öğede işlem kodu (a) yok");
        return new Group(nameFrom(fileName), a);
    }

    static String nameFrom(String file) {
        String n = file == null ? "İçe alınan" : file.replaceAll("(?i)\\.json$", "").replaceAll("(?i)[._ ]*(islevcubugu|işlevçubuğu|functionbar)[._ ]*", "").trim();
        return n.isEmpty() ? "İçe alınan" : n;
    }

    /** MT'nin okuyabileceği düz dizi biçimi. */
    static String export(Group g) {
        try { return g.items.toString(2); } catch (Exception e) { return g.items.toString(); }
    }
}
