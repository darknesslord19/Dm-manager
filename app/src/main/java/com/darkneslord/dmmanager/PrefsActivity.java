package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.text.SimpleDateFormat;

/** Tercihler: yalnızca gerçekten çalışan ayarlar. */
public class PrefsActivity extends BaseActivity {
    private static final int[] COLORS = {0xff303030, 0xff000000, 0xffececec, 0xff039be5, 0xff1e88e5, 0xff3949ab,
            0xffea967a, 0xffec7098, 0xff6e57b0, 0xff8dc158, 0xff43a047, 0xff00897b};
    private static final int[] MONET = {0xff816ca8, 0xff958da5, 0xffb58392};

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        build();
    }

    private LinearLayout list;
    private ScrollView scroll;

    private void build() {
        SharedPreferences s = Ui.prefs(this);
        int at = scroll == null ? 0 : scroll.getScrollY();
        LinearLayout root = Ui.column(this);
        root.addView(header("Tercihler"));
        list = Ui.column(this);

        category("Başlat");
        for (int side = 0; side < 2; side++) {
            int k = side;
            String now = s.getString("start" + k, "");
            option("Başlangıç yolu - " + (k == 0 ? "sol" : "sağ") + " pencere", now.isEmpty() ? "Ev" : now.equals("last") ? "Son konum" : now, () ->
                    Ui.list(this, "Başlangıç yolu", Arrays.asList("Ev", "Son konum", "Klasör yaz…"), i -> {
                        if (i == 2) Ui.ask(this, "Klasör yolu", "/storage/emulated/0/", v -> { s.edit().putString("start" + k, v).apply(); build(); });
                        else { s.edit().putString("start" + k, i == 0 ? "" : "last").apply(); build(); }
                    }));
        }

        category("Görünüm");
        option("Başlatıcı simgesi", LauncherIcon.current(this), () -> LauncherIcon.show(this, this::build));
        String[] themes = {"Sistemi takip et", "Açık", "Koyu"};
        choice("Tema", "theme", 1, themes, new int[]{0, 1, 2});
        option("Tema rengi", "Arayüz teması renk şemasını seçin.", this::colors);
        choice("Dosya listesi boyutu", "listSize", 0, new String[]{"Küçük", "Orta", "Büyük"}, new int[]{0, 1, 2});
        choice("Dosya adının maksimum satırı", "nameLines", 2, new String[]{"1", "2", "3"}, new int[]{1, 2, 3});
        choice("Tarih saat biçimi", "date", 0, Ui.DATES, new int[]{0, 1, 2});

        category("Genel");
        toggle("Yedek dosya oluştur", "Dosyayı kaydederken orijinali .bak yedeği olarak saklanır.", "backup", true);
        toggle("Dosya süresini koru", "Kopyalama sırasında dosyaların değiştirilme zamanı korunur.", "keepTime", true);

        category("Geri dönüşüm Kutusu");
        toggle("Geri dönüşüm kutusu özelliğini etkinleştir", "Kapalıyken silinen dosyalar doğrudan silinir.", "binOn", true);
        toggle("Varsayılan olarak geri dönüşüm kutusu", "Silerken \"Geri dönüşüm kutusuna taşı\" işaretli gelir.", "binDefault", true);
        toggle("Silme uyarısını göster", "Kalıcı silmede kırmızı bir uyarı görünür.", "warnDelete", true);

        category("Araçlar ve hareketler");
        toggle("İşlev çubuğu", "Metin ve DEX editörünün altında düzenlenebilir düğme çubuğu.", "fbOn", true);
        option("İşlev çubuğunu düzenle", "Düğme ekle, grupla; MT işlev çubuğu .json dosyası içe al / dışa ver.", () -> startActivity(new Intent(this, FuncBarActivity.class)));
        choice("HTML dosyasına dokununca", "htmlOpen", 0, new String[]{"Sor", "Önizle", "Düzenle"}, new int[]{0, 1, 2});
        option("Hazır ifadeler (regex)", "Reklam, VPN, analitik… ve kendi bul-değiştir ifadelerin.", () -> startActivity(new Intent(this, RegexLibActivity.class)));
        toggle("Değişiklik raporunu kaydet", "DEX ve Manifest değişiklikleri uygulamaya göre yamaya yazılır; yeni sürüme tek dokunuşla uygulanır.", "yamaOn", true);
        option("Yama yöneticisi", "Kayıtlı değişiklik raporları (DMManager/Yamalar).", () -> startActivity(new Intent(this, YamaActivity.class)));

        category("Yerimleri & alt çubuk");
        toggle("Yeni yer imlerini üste ekle", "Yeni yer imleri listenin üstüne eklenir.", "marksTop", false);
        choice("Alt araç çubuğunun alt kenar boşluğu", "barGap", 0, new String[]{"0 dp", "12 dp", "24 dp"}, new int[]{0, 12, 24});

        category("Yedekleme");
        option("Ayarları dışa aktar", "Tüm tercihleri ve yer imlerini bir dosyaya kaydeder.", this::backup);
        option("Ayarları içe aktar", "Daha önce dışa aktarılan bir dosyadan yükler.", this::restore);

        category("Eklentiler");
        option("Eklenti bağlantısı (GitHub)", Store.link(this), () -> Ui.ask(this, "Eklenti bağlantısı (GitHub)", Store.link(this), v -> {
            s.edit().putString("pluginRepo", v).apply();
            build();
        }));
        option("Eklenti Yöneticisi", "Kur, kaldır, aç / kapat.", () -> startActivity(new Intent(this, PluginActivity.class)));

        category("Diğer");
        option("Özel teşekkür", "Kullanılan açık kaynak projeleri.", () -> Ui.message(this, "Özel teşekkür",
                "apksig (Apache 2.0)\nARSCLib (Apache 2.0)\nsmali / baksmali (BSD)\nApache FtpServer ve MINA (Apache 2.0)\nApache Commons Net (Apache 2.0)\nSLF4J (MIT)\nMaterial Icons (Apache 2.0)"));

        scroll = new ScrollView(this);
        scroll.addView(list);
        root.addView(scroll);
        setContentView(root);
        ScrollView now = scroll;
        now.post(() -> now.scrollTo(0, at));
    }

    private void category(String name) {
        if (list.getChildCount() > 0) {
            View line = new View(this);
            line.setBackgroundColor(Ui.line(this));
            list.addView(line, -1, Math.max(1, Ui.dp(this, 1)));
        }
        TextView t = Ui.text(this, name, 14, Ui.accent(this));
        Ui.pad(t, 16, 18, 16, 6);
        list.addView(t);
    }

    private LinearLayout texts(String name, String value) {
        LinearLayout r = Ui.column(this);
        r.addView(Ui.text(this, name, 16, Ui.tx(this)));
        r.addView(Ui.text(this, value, 14, Ui.mu(this)));
        return r;
    }

    private void option(String name, String value, Runnable run) {
        LinearLayout r = texts(name, value);
        Ui.pad(r, 16, 13, 16, 13);
        Ui.ripple(r);
        r.setOnClickListener(v -> run.run());
        list.addView(r);
    }

    private void choice(String name, String key, int def, String[] labels, int[] values) {
        SharedPreferences s = Ui.prefs(this);
        int now = s.getInt(key, def);
        String label = labels[0];
        for (int i = 0; i < values.length; i++) if (values[i] == now) label = labels[i];
        option(name, label, () -> Ui.list(this, name, Arrays.asList(labels), i -> {
            s.edit().putInt(key, values[i]).apply();
            recreate();
        }));
    }

    private void toggle(String name, String description, String key, boolean def) {
        SharedPreferences s = Ui.prefs(this);
        LinearLayout r = Ui.row(this);
        Ui.pad(r, 16, 13, 12, 13);
        Ui.ripple(r);
        r.addView(texts(name, description), new LinearLayout.LayoutParams(0, -2, 1));
        Switch w = new Switch(this);
        w.setChecked(s.getBoolean(key, def));
        w.setOnCheckedChangeListener((v, on) -> s.edit().putBoolean(key, on).apply());
        r.addView(w);
        r.setOnClickListener(v -> w.toggle());
        list.addView(r);
    }

    private void colors() {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(this);
        Ui.pad(box, 20, 20, 20, 18);
        TextView title = Ui.text(this, "Tema rengi", 20, Ui.tx(this));
        Ui.pad(title, 0, 0, 0, 12);
        box.addView(title);
        box.addView(grid(d, COLORS));
        TextView m = Ui.text(this, "———   İzlenimci Renkler   ———", 13, Ui.mu(this));
        m.setGravity(Gravity.CENTER);
        Ui.pad(m, 0, 8, 0, 8);
        box.addView(m);
        box.addView(grid(d, MONET));
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        d.setContentView(sv);
        d.getWindow().setBackgroundDrawableResource(Ui.dark(this) ? R.drawable.dialog_bg_rounded_dark : R.drawable.dialog_bg_rounded);
        d.show();
        d.getWindow().setLayout(Math.min(Ui.dp(this, 340), getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 32)), -2);
    }

    private void backup() {
        Ui.task(this, () -> {
            org.json.JSONObject o = new org.json.JSONObject();
            for (Map.Entry<String, ?> e : Ui.prefs(this).getAll().entrySet()) {
                Object v = e.getValue();
                if (v instanceof Set) o.put(e.getKey(), new org.json.JSONArray((Set<?>) v));
                else o.put(e.getKey(), v);
            }
            File dir = new File("/storage/emulated/0/Download");
            dir.mkdirs();
            File out = Engine.unique(dir, "dm-manager-ayarlar.json");
            Engine.write(out, o.toString(2), false);
            return out;
        }, out -> { if (out != null) Ui.message(this, "Yedeklendi", ((File) out).getPath()); });
    }

    private void restore() {
        Chooser.pick(this, new File("/storage/emulated/0/Download"), "Ayarlar dosyasını seç",
                f -> f.getName().toLowerCase(Locale.ROOT).endsWith(".json"), file ->
                        Ui.confirm(this, "Ayarlar yüklensin mi?", file.getName() + " dosyasındaki ayarlar mevcutlarının üzerine yazılacak.", "Yükle", () ->
                                Ui.task(this, () -> {
                                    String text;
                                    try (java.io.InputStream in = Engine.open(file)) {
                                        text = new String(Engine.readUpTo(in, 4 << 20), java.nio.charset.StandardCharsets.UTF_8);
                                    }
                                    org.json.JSONObject o = new org.json.JSONObject(text);
                                    SharedPreferences.Editor ed = Ui.prefs(this).edit();
                                    java.util.Iterator<String> keys = o.keys();
                                    while (keys.hasNext()) {
                                        String k = keys.next();
                                        Object v = o.get(k);
                                        if (v instanceof Boolean) ed.putBoolean(k, (Boolean) v);
                                        else if (v instanceof Integer) ed.putInt(k, (Integer) v);
                                        else if (v instanceof Long) ed.putLong(k, (Long) v);
                                        else if (v instanceof Double) ed.putFloat(k, ((Double) v).floatValue());
                                        else ed.putString(k, v.toString());
                                    }
                                    ed.apply();
                                    return true;
                                }, ok -> {
                                    if (ok == null) return;
                                    Ui.toast(this, "Ayarlar yüklendi");
                                    recreate();
                                })));
    }

    private GridLayout grid(Dialog d, int[] colors) {
        GridLayout g = new GridLayout(this);
        g.setColumnCount(3);
        for (int color : colors) {
            boolean on = color == Ui.bar(this);
            TextView t = Ui.text(this, on ? "✓" : "", 26, Color.luminance(color) > 0.5 ? 0xff222222 : 0xffffffff);
            t.setGravity(Gravity.CENTER);
            GradientDrawable bg = Ui.round(color, Ui.dp(this, 22));
            bg.setStroke(1, 0xff999999);
            t.setBackground(bg);
            t.setContentDescription(String.format("#%06X", color & 0xffffff));
            t.setOnClickListener(v -> {
                Ui.prefs(this).edit().putInt("color", color).apply();
                d.dismiss();
                recreate();
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.height = Ui.dp(this, 52);
            lp.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
            g.addView(t, lp);
        }
        return g;
    }
}
