package com.darkneslord.dmmanager;

import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Dialog / Toast Dene: dışarıdan seçilen bir zip/apk/dex içindeki eklenen dialog/toast/overlay
 * sınıflarını bulur, çağrı invoke'unu okur ve modu yalıtılmış bir ekranda (TryActivity) çalıştırır.
 * Kontrol amaçlıdır; dosyaya yazmaz (Pasif/Kaldır yok).
 */
public class DialogTestActivity extends BaseActivity {

    private static final int PICK = 71;
    private DexEdit probe;          // seçilen dosyanın açık hali (sadece okuma/çalıştırma için)
    private File picked;            // DexClassLoader'ın yükleyeceği gerçek dosya
    private LinearLayout center;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.bg(this));
        LinearLayout h = header("Dialog / Toast Dene");
        action(h, R.drawable.i_folder, "Seç", this::pick);
        root.addView(h);

        center = Ui.column(this);
        center.setGravity(Gravity.CENTER);
        Ui.pad(center, 28, 40, 28, 40);
        root.addView(center, new LinearLayout.LayoutParams(-1, 0, 1));
        emptyState();

        setContentView(root);
        if (state == null) pick();   // açılır açılmaz dosya seçtir
    }

    private void emptyState() {
        center.removeAllViews();
        ImageView ic = new ImageView(this);
        ic.setImageDrawable(Ui.icon(this, R.drawable.g_scan, Ui.themeTint(this)));
        center.addView(ic, Ui.dp(this, 46), Ui.dp(this, 46));
        TextView big = Ui.bold(Ui.text(this, "Zip / APK / Dex seç", 16, Ui.tx(this)));
        big.setGravity(Gravity.CENTER);
        Ui.pad(big, 0, 14, 0, 0);
        center.addView(big);
        TextView sm = Ui.text(this, "Kontrol etmek istediğin modu seç. İçindeki dialog/toast sınıflarını ve çağrı invoke'unu bulup izole çalıştırır.", 13, Ui.mu(this));
        sm.setGravity(Gravity.CENTER);
        Ui.pad(sm, 0, 6, 0, 0);
        center.addView(sm);
    }

    private void busy(String msg) {
        center.removeAllViews();
        TextView t = Ui.text(this, msg, 14, Ui.mu(this));
        t.setGravity(Gravity.CENTER);
        center.addView(t);
    }

    private void pick() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(i, PICK); }
        catch (Exception e) { Ui.toast(this, "Dosya seçici açılamadı"); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK) return;
        if (res != RESULT_OK || data == null || data.getData() == null) { if (probe == null) emptyState(); return; }
        Uri uri = data.getData();
        busy("Dosya alınıyor…");
        Ui.task(this, () -> stage(uri), f -> {
            if (f == null) { Ui.toast(this, "Dosya okunamadı"); emptyState(); return; }
            picked = f;
            scan();
        });
    }

    /** content:// → cache'te gerçek bir dosya (uzantısı korunur). */
    private File stage(Uri uri) throws Exception {
        String name = "mod.apk";
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int ci = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (ci >= 0 && c.getString(ci) != null) name = c.getString(ci);
            }
        } catch (Exception ignored) { }
        String low = name.toLowerCase(Locale.ROOT);
        String ext = low.endsWith(".dex") ? ".dex" : low.endsWith(".zip") ? ".zip" : ".apk";
        File dir = new File(getCacheDir(), "dialogtest");
        dir.mkdirs();
        File out = new File(dir, "mod" + ext);
        try (InputStream in = getContentResolver().openInputStream(uri); OutputStream os = new java.io.FileOutputStream(out)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
        }
        return out;
    }

    private void scan() {
        busy("Taranıyor…");
        Ui.task(this, () -> {
            probe = DexEdit.open(picked, null);
            Map<String, Integer> pkgCount = new java.util.HashMap<>();
            for (String t : probe.where.keySet()) {
                String k = Inject.pkg2(t);
                pkgCount.put(k, (pkgCount.containsKey(k) ? pkgCount.get(k) : 0) + 1);
            }
            List<Inject.Finding> all = new ArrayList<>();
            for (String t : probe.where.keySet()) {
                Inject.Finding f = Inject.detect(probe, t, pkgCount);
                if (f != null) all.add(f);
            }
            Collections.sort(all, (x, y) -> y.score - x.score);
            java.util.LinkedHashMap<String, Inject.Finding> groups = new java.util.LinkedHashMap<>();
            for (Inject.Finding f : all) {
                String outer = Inject.outer(f.type);
                if (groups.containsKey(outer)) continue;
                String base = outer.substring(0, outer.length() - 1);
                List<String> mem = new ArrayList<>();
                for (String t : probe.where.keySet()) if (t.equals(outer) || t.startsWith(base + "$")) mem.add(t);
                f.type = outer;
                f.members = mem;
                f.title = Inject.simpleName(outer);
                if (mem.size() > 1) f.sub = f.sub + "  ·  " + mem.size() + " parça";
                groups.put(outer, f);
            }
            List<Inject.Finding> grouped = new ArrayList<>(groups.values());
            if (grouped.size() > 50) grouped = grouped.subList(0, 50);
            return grouped;
        }, grouped -> {
            if (grouped == null) { Ui.toast(this, "Tarama başarısız"); emptyState(); return; }
            if (grouped.isEmpty()) {
                resultSummary(0);
                Ui.message(this, "Sonuç", "Bu dosyada ekrana dialog/toast/overlay çıkaran, sonradan eklenmiş gibi görünen bir sınıf bulunamadı.");
                return;
            }
            resultSummary(grouped.size());
            Inject.show(this, "Dialog / Toast Dene",
                    "Seçilen dosyadaki dialog/toast/overlay sınıfları. En olası en üstte. Dene izole çalıştırır.",
                    grouped, new Inject.Callbacks() {
                @Override public void open(Inject.Finding f) { showSmali(f.type); }
                @Override public void callers(Inject.Finding f) {
                    Ui.task(DialogTestActivity.this, () -> Inject.callSites(probe, f.members), sites -> {
                        if (sites == null) return;
                        if (sites.isEmpty()) { Ui.message(DialogTestActivity.this, f.title, "Bu sınıfa yapılan bir invoke çağrısı bulunamadı."); return; }
                        List<String> names = new ArrayList<>();
                        for (String[] s : sites) {
                            String cls = Inject.simpleName(s[0].endsWith(";") ? s[0] : s[0] + ";");
                            names.add(cls + " : " + s[1] + "\n" + s[2]);
                        }
                        Ui.list(DialogTestActivity.this, "invoke çağrıları (" + names.size() + ")", names, w -> {
                            String[] s = sites.get(w);
                            android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(DialogTestActivity.this)
                                    .setTitle(Inject.simpleName(s[0].endsWith(";") ? s[0] : s[0] + ";") + " : " + s[1])
                                    .setMessage(s[2])
                                    .setNeutralButton("Kopyala", (d, x) -> Ui.copy(DialogTestActivity.this, "invoke", s[2]))
                                    .setPositiveButton("Sınıfı aç", (d, x) -> showSmali(s[0]))
                                    .setNegativeButton("Kapat", null).create();
                            dlg.show();
                            android.widget.TextView mv = dlg.findViewById(android.R.id.message);
                            if (mv != null) mv.setTextIsSelectable(true);
                        });
                    });
                }
                @Override public void disable(Inject.Finding f) { }
                @Override public void remove(Inject.Finding f) { }
                @Override public void run(Inject.Finding f) {
                    Ui.confirm(DialogTestActivity.this, "Dene (dikkat)", f.title + " çalıştırılsın mı? Yalıtılmış bir ekranda çalışır; EXIT editörü kapatmaz. Kendi kaynağına bağlıysa hata verebilir.", "Çalıştır", () ->
                        Ui.task(DialogTestActivity.this, () -> Inject.injectedEntry(probe, f.members), entry ->
                            TryActivity.launch(DialogTestActivity.this, picked.getAbsolutePath(), f.type, entry)));
                }
            }, true);
        });
    }

    private void resultSummary(int n) {
        center.removeAllViews();
        ImageView ic = new ImageView(this);
        ic.setImageDrawable(Ui.icon(this, R.drawable.g_scan, Ui.themeTint(this)));
        center.addView(ic, Ui.dp(this, 42), Ui.dp(this, 42));
        TextView big = Ui.bold(Ui.text(this, n > 0 ? n + " sınıf bulundu" : "Sınıf bulunamadı", 16, Ui.tx(this)));
        big.setGravity(Gravity.CENTER);
        Ui.pad(big, 0, 12, 0, 0);
        center.addView(big);
        TextView again = Ui.text(this, "Başka dosya seçmek için dokun", 13, Ui.themeTint(this));
        again.setGravity(Gravity.CENTER);
        Ui.pad(again, 10, 14, 10, 10);
        Ui.ripple(again);
        again.setClickable(true);
        again.setOnClickListener(v -> pick());
        center.addView(again);
    }

    private void showSmali(String type) {
        if (probe == null) return;
        Ui.task(this, () -> probe.smali(type), s -> {
            if (s == null) { Ui.toast(this, "Açılamadı"); return; }
            ScrollView sv = new ScrollView(this);
            TextView tv = Ui.text(this, s, 12, Ui.tx(this));
            tv.setTypeface(Typeface.MONOSPACE);
            tv.setTextIsSelectable(true);
            Ui.pad(tv, 18, 12, 18, 12);
            sv.addView(tv);
            AlertDialog dlg = new AlertDialog.Builder(this)
                    .setTitle(Inject.simpleName(type))
                    .setView(sv)
                    .setPositiveButton("Kapat", null).create();
            dlg.show();
        });
    }
}
