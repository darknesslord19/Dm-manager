package com.darkneslord.dmmanager;

import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.os.Bundle;
import android.os.Environment;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * İmza Anahtarı: anahtar üret (JKS=PKCS12 / BKS), içe aktar, ve APK imzala (apksig v1/v2/v3).
 * Anahtarlar yalnızca cihazda (DMManager/Anahtarlar) tutulur.
 */
public class SignActivity extends BaseActivity {

    private static final int PICK_KS = 81, PICK_APK = 82;
    private LinearLayout listBox;
    private File pendingApk;   // dışarıdan imzalanacak APK (uzun bas → İmzala)

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.bg(this));
        LinearLayout h = header("İmza Anahtarı");
        action(h, R.drawable.i_folder, "İçe aktar", this::importKeystore);
        action(h, R.drawable.g_plus_line, "Üret", this::generateDialog);
        root.addView(h);

        ScrollView sv = new ScrollView(this);
        listBox = Ui.column(this);
        Ui.pad(listBox, 0, 4, 0, 24);
        sv.addView(listBox);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        String apk = getIntent().getStringExtra("apk");
        if (apk != null) pendingApk = new File(apk);
        refresh();
        if (pendingApk != null) Ui.message(this, "APK imzala", pendingApk.getName() + " imzalanacak. Listeden bir anahtar seç (yoksa üret ya da içe aktar).");
    }

    private void refresh() {
        listBox.removeAllViews();
        if (pendingApk != null) {
            TextView banner = Ui.text(this, "İmzalanacak: " + pendingApk.getName(), 13, Ui.themeTint(this));
            Ui.pad(banner, 20, 14, 20, 6);
            listBox.addView(banner);
        }
        File[] files = Keys.dir().listFiles();
        List<File> ks = new ArrayList<>();
        if (files != null) for (File f : files) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            if (f.isFile() && (n.endsWith(".jks") || n.endsWith(".bks") || n.endsWith(".keystore") || n.endsWith(".p12") || n.endsWith(".pfx")))
                ks.add(f);
        }
        TextView grp = Ui.text(this, "ANAHTARLAR", 12, Ui.mu(this));
        grp.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        Ui.pad(grp, 20, 14, 20, 6);
        listBox.addView(grp);

        if (ks.isEmpty()) {
            TextView empty = Ui.text(this, "Henüz anahtar yok. Üretmek için + , içe aktarmak için klasör simgesine dokun.", 13.5f, Ui.mu(this));
            Ui.pad(empty, 20, 8, 20, 8);
            listBox.addView(empty);
            return;
        }
        for (File f : ks) listBox.addView(keyRow(f));
    }

    private View keyRow(File f) {
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(row, 18, 13, 14, 13);
        Ui.ripple(row);
        row.setClickable(true);
        row.setOnClickListener(v -> keyMenu(f));

        ImageView ic = new ImageView(this);
        ic.setImageDrawable(Ui.icon(this, R.drawable.g_key, Ui.themeTint(this)));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26));
        ip.rightMargin = Ui.dp(this, 13);
        row.addView(ic, ip);

        LinearLayout col = Ui.column(this);
        TextView name = Ui.bold(Ui.text(this, f.getName(), 14.5f, Ui.tx(this)));
        name.setSingleLine(true);
        col.addView(name);
        String kind = f.getName().toLowerCase(Locale.ROOT).endsWith(".bks") ? "BKS" : "JKS/PKCS12";
        TextView meta = Ui.text(this, kind + "  ·  " + (f.length() / 1024) + " KB", 12, Ui.mu(this));
        Ui.pad(meta, 0, 2, 0, 0);
        col.addView(meta);
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        return row;
    }

    private void keyMenu(File f) {
        List<String> items = new ArrayList<>();
        items.add("APK imzala");
        items.add("Alias’ları göster");
        items.add("Paylaş");
        items.add("Sil");
        Ui.list(this, f.getName(), items, i -> {
            if (i == 0) signFlow(f);
            else if (i == 1) showAliases(f);
            else if (i == 2) { try { startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, FileShare.share(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Paylaş")); } catch (Exception e) { Ui.toast(this, "Paylaşılamadı"); } }
            else if (i == 3) Ui.confirm(this, "Sil", f.getName() + " silinsin mi?", "Sil", () -> { f.delete(); refresh(); });
        });
    }

    private void showAliases(File f) {
        askPass("Keystore parolası", sp -> Ui.task(this, () -> Keys.aliases(f, sp), al -> {
            if (al == null) { Ui.message(this, "Hata", "Keystore açılamadı. Parola yanlış ya da dosya bozuk olabilir."); return; }
            if (al.isEmpty()) { Ui.message(this, f.getName(), "Alias bulunamadı."); return; }
            Ui.message(this, "Alias’lar (" + al.size() + ")", android.text.TextUtils.join("\n", al));
        }));
    }

    // ---- imzalama ----

    private File pickKsForApk;

    private void signFlow(File ks) {
        if (pendingApk != null) { signWith(pendingApk, ks, false); return; }
        pickKsForApk = ks;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(i, PICK_APK); } catch (Exception e) { Ui.toast(this, "Dosya seçici açılamadı"); }
    }

    /** APK'yı Signer (apksig v1/v2/v3) ile imzalar; DMManager/Imzali altına <ad>-imzali.apk yazar. */
    private void signWith(File apk, File ks, boolean tempInput) {
        askPass("Keystore parolası", sp -> Ui.task(this, () -> {
            File dir = new File(Environment.getExternalStorageDirectory(), "DMManager/Imzali");
            dir.mkdirs();
            File src;
            if (tempInput) src = apk;                      // zaten Imzali'ye kopyalanmış SAF dosyası
            else { src = new File(dir, apk.getName()); copy(apk, src); }
            String base = baseName(src.getName());
            File out = new File(dir, base + "-imzali.apk");
            Signer.Key key = Signer.keystore(ks, sp.toCharArray());
            String report = Signer.sign(src, out, key, true, true, true);
            src.delete();                                   // imzasız kaynağı temizle
            return new Object[]{out, report};
        }, r -> {
            if (r == null) { Ui.message(this, "İmzalama başarısız", "Parola yanlış olabilir ya da APK bozuk olabilir. Keystore’da özel anahtar olduğundan emin ol."); return; }
            File out = (File) r[0];
            pendingApk = null;
            Ui.confirm(this, "İmzalandı ✓", out.getName() + "\n\nKonum: DMManager/Imzali\n\n" + r[1] + "\n\nPaylaşmak ister misin?", "Paylaş", () -> {
                try { startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("application/vnd.android.package-archive").putExtra(Intent.EXTRA_STREAM, FileShare.share(out)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Paylaş")); }
                catch (Exception e) { Ui.toast(this, "Paylaşılamadı"); }
            });
            refresh();
        }));
    }

    private static String baseName(String n) { int d = n.lastIndexOf('.'); return d < 0 ? n : n.substring(0, d); }

    // ---- üretme ----

    private void generateDialog() {
        LinearLayout form = Ui.column(this);
        Ui.pad(form, 22, 8, 22, 0);

        final String[] kind = {"JKS"};
        EditText file = Ui.field(this, "benim.jks", "dosya adı");

        LinearLayout seg = Ui.row(this);
        seg.setGravity(Gravity.CENTER_VERTICAL);
        TextView jks = segBtn("JKS", true), bks = segBtn("BKS", false);
        // Tür değişince dosya uzantısını da değiştir (BKS→.bks, JKS→.jks). İmzalama türü uzantıdan anladığı için şart.
        jks.setOnClickListener(v -> { kind[0] = "JKS"; style(jks, true); style(bks, false); setExt(file, ".jks"); });
        bks.setOnClickListener(v -> { kind[0] = "BKS"; style(jks, false); style(bks, true); setExt(file, ".bks"); });
        seg.addView(jks); seg.addView(bks);
        form.addView(label("Tür"));
        form.addView(seg);

        EditText pass = pwd("Parola");
        EditText alias = Ui.field(this, "release", "alias");
        EditText apass = pwd("Alias parolası");
        form.addView(label("Dosya adı")); form.addView(file);
        form.addView(label("Parola")); form.addView(pass);
        form.addView(label("Alias")); form.addView(alias);
        form.addView(label("Alias parolası")); form.addView(apass);

        // Daha fazla seçenek
        final LinearLayout more = Ui.column(this);
        more.setVisibility(View.GONE);
        EditText years = Ui.field(this, "30", "geçerlilik (yıl)");
        years.setInputType(InputType.TYPE_CLASS_NUMBER);
        EditText cn = Ui.field(this, "", "Ad / CN");
        EditText org = Ui.field(this, "", "Kuruluş (O)");
        EditText country = Ui.field(this, "", "Ülke (C, ör. TR)");
        more.addView(label("Geçerlilik (yıl)")); more.addView(years);
        more.addView(label("Ad / CN")); more.addView(cn);
        more.addView(label("Kuruluş (O)")); more.addView(org);
        more.addView(label("Ülke (C)")); more.addView(country);

        TextView toggle = Ui.text(this, "+ Daha fazla seçenek", 13.5f, Ui.themeTint(this));
        Ui.pad(toggle, 2, 16, 2, 4);
        toggle.setClickable(true);
        Ui.ripple(toggle);
        toggle.setOnClickListener(v -> {
            boolean show = more.getVisibility() == View.GONE;
            more.setVisibility(show ? View.VISIBLE : View.GONE);
            toggle.setText(show ? "– Daha az seçenek" : "+ Daha fazla seçenek");
        });
        form.addView(toggle);
        form.addView(more);

        ScrollView sv = new ScrollView(this);
        sv.addView(form);
        AlertDialog d = new AlertDialog.Builder(this).setTitle("Anahtar üret").setView(sv)
                .setNegativeButton("İptal", null)
                .setPositiveButton("Oluştur", null).create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String fn = file.getText().toString().trim();
            String sp = pass.getText().toString();
            String al = alias.getText().toString().trim();
            String ap = apass.getText().toString();
            if (fn.isEmpty() || sp.isEmpty() || al.isEmpty()) { Ui.toast(this, "Dosya adı, parola ve alias gerekli"); return; }
            if (sp.length() < 6) { Ui.toast(this, "Parola en az 6 karakter olmalı"); return; }
            if (ap.isEmpty()) ap = sp;
            // Uzantıyı türe göre zorla: BKS → .bks, JKS → .jks/.keystore/.p12 (asla .bks). İmzalama türü uzantıdan okur.
            int d2 = fn.lastIndexOf('.');
            String bn = d2 < 0 ? fn : fn.substring(0, d2);
            String lowExt = d2 < 0 ? "" : fn.substring(d2).toLowerCase(Locale.ROOT);
            if (kind[0].equals("BKS")) fn = bn + ".bks";
            else fn = bn + (lowExt.equals(".keystore") || lowExt.equals(".p12") || lowExt.equals(".pfx") ? lowExt : ".jks");
            int yrs = 30; try { yrs = Integer.parseInt(years.getText().toString().trim()); } catch (Exception ignored) { }
            final String fFn = fn, fAp = ap, fKind = kind[0]; final int fYrs = yrs;
            final String cnS = cn.getText().toString().trim(), orgS = org.getText().toString().trim(), cS = country.getText().toString().trim();
            d.dismiss();
            Ui.task(this, () -> Keys.generate(fFn, fKind, sp, al, fAp, fYrs, cnS, orgS, cS), out -> {
                if (out == null) { Ui.message(this, "Üretilemedi", "Anahtar üretilemedi. BKS seçtiysen JKS ile dene."); return; }
                Ui.toast(this, "Üretildi: " + out.getName());
                refresh();
            });
        }));
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        d.show();
    }

    // ---- içe aktar ----

    private void importKeystore() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(i, PICK_KS); } catch (Exception e) { Ui.toast(this, "Dosya seçici açılamadı"); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != android.app.Activity.RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri uri = data.getData();
        if (req == PICK_KS) {
            Ui.task(this, () -> { File out = new File(Keys.dir(), nameOf(uri)); copyUri(uri, out); return out; }, out -> {
                if (out == null) Ui.toast(this, "İçe aktarılamadı");
                else { Ui.toast(this, "İçe aktarıldı: " + out.getName()); refresh(); }
            });
        } else if (req == PICK_APK && pickKsForApk != null) {
            File ks = pickKsForApk; pickKsForApk = null;
            Ui.task(this, () -> {
                File dir = new File(Environment.getExternalStorageDirectory(), "DMManager/Imzali"); dir.mkdirs();
                File c = new File(dir, nameOf(uri)); copyUri(uri, c); return c;
            }, c -> { if (c == null) Ui.toast(this, "APK alınamadı"); else signWith(c, ks, true); });
        }
    }

    // ---- yardımcılar ----

    private void askPass(String title, java.util.function.Consumer<String> ok) {
        EditText e = pwd(title);
        AlertDialog d = new AlertDialog.Builder(this).setTitle(title).setView(Ui.boxed(this, e))
                .setNegativeButton("İptal", null).setPositiveButton("Tamam", (x, w) -> ok.accept(e.getText().toString())).create();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
        e.requestFocus();
    }

    private EditText pwd(String hint) {
        EditText e = Ui.field(this, "", hint);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return e;
    }

    private void setExt(EditText f, String ext) {
        String n = f.getText().toString().trim();
        int dot = n.lastIndexOf('.');
        String base = dot < 0 ? n : n.substring(0, dot);
        if (base.isEmpty()) base = "benim";
        f.setText(base + ext);
        f.setSelection(f.getText().length());
    }

    private TextView label(String s) {
        TextView t = Ui.text(this, s, 11.5f, Ui.themeTint(this));
        Ui.pad(t, 2, 12, 2, 2);
        return t;
    }

    private TextView segBtn(String s, boolean on) {
        TextView t = Ui.text(this, s, 13.5f, on ? Ui.bg(this) : Ui.mu(this));
        t.setGravity(Gravity.CENTER);
        Ui.pad(t, 20, 8, 20, 8);
        t.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.dp(this, 8);
        t.setLayoutParams(lp);
        style(t, on);
        return t;
    }

    private void style(TextView t, boolean on) {
        t.setBackground(Ui.round(on ? Ui.themeTint(this) : (Ui.dark(this) ? 0xff2a3339 : 0xffe9edf0), Ui.dp(this, 8)));
        t.setTextColor(on ? Ui.bg(this) : Ui.mu(this));
    }

    private String nameOf(android.net.Uri uri) {
        String name = "keystore";
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int ci = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (ci >= 0 && c.getString(ci) != null) name = c.getString(ci);
            }
        } catch (Exception ignored) { }
        return name;
    }

    private void copyUri(android.net.Uri uri, File out) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri); OutputStream os = new java.io.FileOutputStream(out)) {
            byte[] b = new byte[1 << 16]; int n; while ((n = in.read(b)) > 0) os.write(b, 0, n);
        }
    }

    private void copy(File a, File b) throws Exception {
        try (InputStream in = new java.io.FileInputStream(a); OutputStream os = new java.io.FileOutputStream(b)) {
            byte[] buf = new byte[1 << 16]; int n; while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
        }
    }
}
