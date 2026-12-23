package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.*;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Yama yöneticisi: kaydedilen değişiklik raporları; görüntüle, öğe aç/kapat, içe/dışa al, sil. Uygulama dosya menüsünden. */
public class YamaActivity extends BaseActivity {
    private static final int REQ_IMPORT = 51;
    private LinearLayout list;

    @Override protected void onCreate(Bundle s) {
        super.onCreate(s);
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.bg(this));
        LinearLayout h = header("Yama yöneticisi");
        action(h, R.drawable.i_more, "Seçenekler", () -> Ui.list(this, null, Arrays.asList("İçe al (.dmyama.json)", "Nasıl çalışır?"), w -> {
            if (w == 0) startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_IMPORT);
            else help(this);
        }));
        root.addView(h);
        ScrollView sv = new ScrollView(this);
        list = Ui.column(this);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume();
        fill();
    }

    static void help(Activity a) {
        Ui.message(a, "Değişiklik raporu / yama",
                "DEX düzenleyicide bir sınıfı değiştirip kaydettiğinde (ya da AndroidManifest'i düzenlediğinde) değişiklik otomatik olarak "
                        + "uygulamanın paket adıyla bir yama dosyasına yazılır (DMManager/Yamalar).\n\n"
                        + "Uygulamanın yeni sürümü çıktığında: yeni APK'ya uzun bas › Araçlar › Yama uygula. Her değişiklik çevresindeki satırlarla aranır; "
                        + ".line numaraları ve :cond_/:goto_ etiket numaraları değişse de bulunur. Sonuç yeni bir _yamali.apk dosyasına yazılır, özgün dosyaya dokunulmaz, "
                        + "ayrıntılı rapor gösterilir ve Yamalar klasörüne kaydedilir.\n\n"
                        + "Sınıf adı yeni sürümde değiştiyse (karıştırma) \"Derin arama\" değişen satırları tüm sınıflarda arar.\n\n"
                        + "Kayıt Tercihler › Araçlar ve hareketler › Değişiklik raporunu kaydet ile kapatılabilir.");
    }

    private void fill() {
        list.removeAllViews();
        List<File> all = Yama.all();
        if (all.isEmpty()) {
            TextView e = Ui.text(this, "Henüz yama yok.\n\nDEX düzenleyicide bir sınıfı değiştirip kaydettiğinde değişiklik burada otomatik olarak görünür. "
                    + "Sonra uygulamanın yeni sürümüne uzun basıp Araçlar › Yama uygula ile aynı değişikliği tek dokunuşla yaparsın.", 14, Ui.mu(this));
            Ui.pad(e, 16, 20, 16, 20);
            list.addView(e);
            return;
        }
        for (File f : all) {
            JSONObject o = Yama.load(f);
            if (o == null) continue;
            JSONArray items = o.optJSONArray("ogeler");
            LinearLayout row = Ui.column(this);
            Ui.pad(row, 16, 12, 16, 12);
            Ui.ripple(row);
            row.addView(Ui.text(this, o.optString("ad"), 16, Ui.tx(this)));
            row.addView(Ui.text(this, (items == null ? 0 : items.length()) + " öğe  ·  son değişiklik " + o.optString("guncelleme") + "\nKaynak: " + o.optString("kaynak"), 12, Ui.mu(this)));
            row.setOnClickListener(v -> menu(f, o));
            list.addView(row);
        }
    }

    private void menu(File f, JSONObject o) {
        Ui.list(this, o.optString("ad"), Arrays.asList("Raporu göster", "Öğeleri aç / kapat", "Farkları görüntüle", "Download klasörüne dışa ver", "Yeniden adlandır", "Sil"), w -> {
            try {
                if (w == 0) { MonoActivity.pending = Yama.report(o); startActivity(new Intent(this, MonoActivity.class).putExtra("title", o.optString("ad"))); }
                else if (w == 1) toggle(f, o);
                else if (w == 2) diffs(o);
                else if (w == 3) {
                    File out = Engine.unique(new File(android.os.Environment.getExternalStorageDirectory(), "Download"), f.getName());
                    Files.copy(f.toPath(), out.toPath());
                    Ui.message(this, "Dışa verildi", out.getPath());
                }
                else if (w == 4) Ui.ask(this, "Yama adı", o.optString("ad"), n -> {
                    if (n.isEmpty()) return;
                    try { o.put("ad", n); Yama.save(f, o); fill(); } catch (Exception e) { Ui.toast(this, Ui.error(e)); }
                });
                else Ui.confirm(this, "Sil", o.optString("ad") + " yaması silinsin mi?", "Sil", () -> { f.delete(); fill(); });
            } catch (Exception e) {
                Ui.toast(this, Ui.error(e));
            }
        });
    }

    private void toggle(File f, JSONObject o) throws Exception {
        JSONArray items = o.getJSONArray("ogeler");
        String[] names = new String[items.length()];
        boolean[] on = new boolean[items.length()];
        for (int i = 0; i < items.length(); i++) { names[i] = Yama.label(items.getJSONObject(i)); on[i] = items.getJSONObject(i).optBoolean("acik", true); }
        new AlertDialog.Builder(this).setTitle("Uygulanacak öğeler").setMultiChoiceItems(names, on, (d, i, c) -> on[i] = c)
                .setNegativeButton("İptal", null).setPositiveButton("Tamam", (d, w) -> {
                    try {
                        for (int i = 0; i < on.length; i++) items.getJSONObject(i).put("acik", on[i]);
                        Yama.save(f, o);
                    } catch (Exception e) { Ui.toast(this, Ui.error(e)); }
                }).show();
    }

    private void diffs(JSONObject o) {
        JSONArray items = o.optJSONArray("ogeler");
        if (items == null || items.length() == 0) return;
        List<String> names = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) names.add(Yama.label(items.optJSONObject(i)));
        Ui.list(this, "Hangi öğe?", names, k -> {
            JSONObject it = items.optJSONObject(k);
            String[][] a = Diff.filtered(it.optString("base"), Diff.IGNORE_DEBUG), b = Diff.filtered(it.optString("now"), Diff.IGNORE_DEBUG);
            DiffActivity.show(this, Yama.label(it), "ilk hâl", "değiştirilmiş", Diff.lines(a[0], b[0], a[1], b[1]));
        });
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_IMPORT || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri u = data.getData();
        try (InputStream in = getContentResolver().openInputStream(u)) {
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) buf.write(b, 0, n);
            JSONObject o = new JSONObject(new String(buf.toByteArray(), StandardCharsets.UTF_8));
            if (!o.has("ogeler")) throw new Exception("Bu bir DM yama dosyası değil");
            File f = Engine.unique(Yama.dir(), Yama.file(o.optString("ad", "ice_alinan")).getName());
            Yama.save(f, o);
            fill();
            Ui.toast(this, "İçe alındı: " + o.optString("ad"));
        } catch (Exception e) {
            Ui.message(this, "İçe alınamadı", Ui.error(e));
        }
    }

    // ---- dosya menüsünden: yamayı uygula ----

    /** Hedef APK/DEX için yama seç (paket adı eşleşen yama başta), derin arama seçeneği, uygula, raporu göster. */
    static void applyFlow(Activity a, File target, Runnable refresh) {
        List<File> all = Yama.all();
        if (all.isEmpty()) { help(a); return; }
        String key = Yama.key(a, target);
        String prefix = Yama.file(key).getName().replace(".dmyama.json", "");
        java.util.function.Predicate<File> mine = f -> f.getName().startsWith(prefix);
        all.sort((x, y) -> Boolean.compare(!mine.test(x), !mine.test(y)));
        List<String> names = new ArrayList<>();
        List<JSONObject> objs = new ArrayList<>();
        for (File f : all) {
            JSONObject o = Yama.load(f);
            if (o == null) continue;
            objs.add(o);
            JSONArray it = o.optJSONArray("ogeler");
            names.add((mine.test(f) ? "★ " : "") + o.optString("ad") + "  (" + (it == null ? 0 : it.length()) + " öğe)");
        }
        Ui.list(a, "Hangi yama?", names, k -> {
            CheckBox deep = new CheckBox(a);
            deep.setText("Derin arama (sınıf adı değiştiyse tüm sınıflarda ara; yavaş)");
            LinearLayout box = Ui.boxed(a, Ui.text(a, target.getName() + " dosyasının bir kopyasına uygulanacak (_yamali). Özgün dosya değişmez.", 14, Ui.tx(a)), deep);
            new AlertDialog.Builder(a).setTitle("Yama uygula").setView(box).setNegativeButton("İptal", null)
                    .setPositiveButton("Uygula", (d, w) -> Ui.task(a, () -> Yama.applyTo(a, target, objs.get(k), deep.isChecked()), r -> {
                        if (r == null) return;
                        if (refresh != null) refresh.run();
                        MonoActivity.pending = (String) r[1];
                        a.startActivity(new Intent(a, MonoActivity.class).putExtra("title", "Yama raporu"));
                        if (r[0] != null && ((File) r[0]).getName().endsWith(".apk")) SignDialog.offer(a, (File) r[0]);
                    })).show();
        });
    }
}
