package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/** "APK imzala" penceresi, adlandırılmış anahtar yönetimi ve şema seçimi. Parolalar saklanmaz. */
final class SignDialog {
    private SignDialog() { }

    /** Değiştirilen APK kurulabilmek için yeniden imzalanmalı. */
    static void offer(Activity a, File apk) { offer(a, apk, () -> { }); }

    /** later: imzalama ertelenirse çalışır. */
    static void offer(Activity a, File apk, Runnable later) {
        new AlertDialog.Builder(a).setTitle("Kaydedildi: " + apk.getName())
                .setMessage("Kurulabilmesi için imzalanmalı. İmza aynı dosyaya yazılır.")
                .setCancelable(false)
                .setNegativeButton("Sonra", (d, w) -> later.run())
                .setPositiveButton("İmzala", (d, w) -> open(a, apk, true, () -> { })).show();
    }

    static void open(Activity a, File apk, Runnable done) { open(a, apk, false, done); }

    /** "Oto imzalama": son seçilen (ya da pakete hatırlanan) anahtarla aynı dosyayı imzalar.
     *  Anahtar deposu parola istediği için o durumda pencere açılır. */
    static void auto(Activity a, File apk, Runnable done) {
        SharedPreferences p = Ui.prefs(a);
        String pkg = packageName(a, apk);
        JSONObject r = pkg == null ? null : remembered(p, pkg);
        String key = r != null ? r.optString("key", "") : p.getString("sign_key", "");
        int scheme = r != null ? r.optInt("scheme", 0) : p.getInt("sign_scheme", 0);
        String signer = r != null ? r.optString("v1name", "CERT") : p.getString("sign_v1name", "CERT");
        String keyName = key == null || key.isEmpty() ? null : key;
        if (keyName != null && type(p, keyName) == 2) { offer(a, apk, done); return; }
        boolean[] bits = BITS[scheme];
        Ui.task(a, () -> {
            File tmp = Engine.unique(apk.getParentFile(), "." + apk.getName() + ".imza");
            try {
                Signer.sign(apk, tmp, resolveKey(p, keyName, null), bits[0], bits[1], bits[2], signer);
                java.nio.file.Files.move(tmp.toPath(), apk.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } finally {
                tmp.delete();
            }
            return keyName == null ? "test anahtarı" : keyName;
        }, used -> {
            if (used != null) Ui.toast(a, "İmzalandı: " + used);
            done.run();
        });
    }

    private static final String[] SCHEMES = {
            "V1 + V2 + V3", "V1 + V2", "V1 + V3", "V1",
            "V2 + V3 (Android 7.0+)", "V2 (Android 7.0+)", "V3 (Android 9.0+)"};
    private static final boolean[][] BITS = {
            {true, true, true}, {true, true, false}, {true, false, true}, {true, false, false},
            {false, true, true}, {false, true, false}, {false, false, true}};

    /** same: öneri olarak dosyanın kendi adı gelir; ad aynı kalırsa imzalı hali onun yerine geçer. */
    private static void open(Activity a, File apk, boolean same, Runnable done) {
        SharedPreferences p = Ui.prefs(a);
        String pkg = packageName(a, apk);
        JSONObject remembered = pkg == null ? null : remembered(p, pkg);

        String[] keyName = {remembered != null ? remembered.optString("key", null) : p.getString("sign_key", null)};
        int[] scheme = {remembered != null ? remembered.optInt("scheme", 0) : p.getInt("sign_scheme", 0)};
        boolean[] v1custom = {remembered != null ? remembered.has("v1name") : p.contains("sign_v1name")};
        String[] v1name = {remembered != null ? remembered.optString("v1name", "CERT") : p.getString("sign_v1name", "CERT")};
        if ("".equals(keyName[0])) keyName[0] = null;

        LinearLayout box = Ui.column(a);
        Ui.pad(box, 22, 8, 22, 0);
        EditText name = Ui.field(a, same ? apk.getName() : apk.getName().replaceAll("(?i)\\.apk$", "") + "_sign.apk", "Çıktı adı");
        box.addView(name);

        // İmza Anahtarı: etiket solda, değer ortada, ▾ sağda (MT düzeni)
        TextView keyVal = Ui.text(a, "", 16, Ui.accent(a));
        LinearLayout keyRow = labeled(a, "İmza Anahtarı", keyVal);
        box.addView(keyRow);
        // Şema
        TextView schemeVal = Ui.text(a, "", 16, Ui.accent(a));
        LinearLayout schemeRow = labeled(a, "Şema", schemeVal);
        box.addView(schemeRow);

        // V1 dosya adını özelleştir — switch
        android.widget.Switch v1Sw = new android.widget.Switch(a);
        box.addView(toggleRow(a, "V1 imza verisi dosya adını özelleştirin", Ui.tx(a), v1Sw));
        EditText v1Field = Ui.field(a, v1name[0], "Dosya adı (ör. CERT)");
        box.addView(v1Field);

        // Hatırla — switch
        android.widget.Switch[] rememberRef = {null};
        if (pkg != null) {
            android.widget.Switch rememberSw = new android.widget.Switch(a);
            rememberSw.setChecked(remembered != null);
            box.addView(toggleRow(a, "Bu paket adı için imzalama seçeneklerini hatırla: " + pkg, Ui.accent(a), rememberSw));
            rememberRef[0] = rememberSw;
        }

        Runnable showKey = () -> keyVal.setText(keyName[0] == null ? "Varsayılan (test anahtarı)" : keyName[0]);
        Runnable showScheme = () -> schemeVal.setText(SCHEMES[scheme[0]]);
        showKey.run();
        showScheme.run();
        v1Sw.setChecked(v1custom[0]);
        v1Field.setVisibility(v1custom[0] ? View.VISIBLE : View.GONE);
        v1Sw.setOnCheckedChangeListener((b, on) -> v1Field.setVisibility(on ? View.VISIBLE : View.GONE));

        keyRow.setOnClickListener(x -> pickKeyQuick(a, picked -> { keyName[0] = picked; showKey.run(); }));
        schemeRow.setOnClickListener(x -> Ui.list(a, "Şema", Arrays.asList(SCHEMES), i -> { scheme[0] = i; showScheme.run(); }));

        AlertDialog d = new AlertDialog.Builder(a).setTitle("APK imzala").setView(box)
                .setNeutralButton("Yönet", null)
                .setNegativeButton("İptal", null).setPositiveButton("Tamam", null).show();
        AlertDialog finalD = d;
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(x -> manageKeys(a, showKey));
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> {
            String out = name.getText().toString().trim();
            if (out.isEmpty() || out.contains("/")) { Ui.toast(a, "Geçersiz ad"); return; }
            boolean[] bits = BITS[scheme[0]];
            if (!bits[0] && !bits[1] && !bits[2]) { Ui.toast(a, "En az bir şema seç"); return; }
            String signerName = v1Sw.isChecked() ? v1Field.getText().toString().trim() : "CERT";
            if (signerName.isEmpty() || !signerName.matches("[A-Za-z0-9_-]+")) { Ui.toast(a, "Geçersiz dosya adı"); return; }
            p.edit().putString("sign_key", keyName[0] == null ? "" : keyName[0]).putInt("sign_scheme", scheme[0]).apply();
            if (v1Sw.isChecked()) p.edit().putString("sign_v1name", signerName).apply(); else p.edit().remove("sign_v1name").apply();
            if (pkg != null) {
                if (rememberRef[0] != null && rememberRef[0].isChecked()) {
                    try {
                        JSONObject o = new JSONObject().put("key", keyName[0] == null ? "" : keyName[0]).put("scheme", scheme[0]);
                        if (v1Sw.isChecked()) o.put("v1name", signerName);
                        p.edit().putString("remember_" + pkg, o.toString()).apply();
                    } catch (Exception ignored) { }
                } else p.edit().remove("remember_" + pkg).apply();
            }
            finalD.dismiss();
            Consumer<char[]> go = password -> Ui.task(a, () -> {
                Signer.Key k = resolveKey(p, keyName[0], password);
                if (same && out.equals(apk.getName())) {
                    File tmp = Engine.unique(apk.getParentFile(), "." + apk.getName() + ".imza");
                    try {
                        String report = Signer.sign(apk, tmp, k, bits[0], bits[1], bits[2], signerName);
                        java.nio.file.Files.move(tmp.toPath(), apk.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        return apk.getName() + "\n\n" + report;
                    } finally {
                        tmp.delete();
                    }
                }
                File target = Engine.unique(apk.getParentFile(), out);
                return target.getName() + "\n\n" + Signer.sign(apk, target, k, bits[0], bits[1], bits[2], signerName);
            }, report -> {
                if (report == null) return;
                done.run();
                Ui.message(a, "İmzalandı", report);
            });
            if (keyName[0] != null && type(p, keyName[0]) == 2) {
                EditText pw = Ui.field(a, "", "Anahtar deposu parolası");
                pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                new AlertDialog.Builder(a).setTitle("Parola").setView(Ui.boxed(a, pw)).setNegativeButton("İptal", null)
                        .setPositiveButton("Tamam", (y, w) -> go.accept(pw.getText().toString().toCharArray())).show();
            } else go.accept(null);
        });
    }

    /** MT tarzı satır: [etiket] [değer] ——— [▾], tümü tıklanabilir. */
    private static LinearLayout labeled(Activity a, String label, TextView value) {
        LinearLayout row = Ui.row(a);
        Ui.pad(row, 2, 13, 2, 7);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        Ui.ripple(row);
        row.addView(Ui.text(a, label, 16, Ui.tx(a)));
        Ui.pad(value, 12, 0, 0, 0);
        row.addView(value);
        View spacer = new View(a);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        TextView arrow = Ui.text(a, "▾", 16, Ui.mu(a));
        row.addView(arrow);
        return row;
    }

    /** Metin solda (büyür), Switch sağda. */
    private static LinearLayout toggleRow(Activity a, String label, int color, android.widget.Switch sw) {
        LinearLayout row = Ui.row(a);
        Ui.pad(row, 2, 10, 2, 2);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(a, label, 15, color);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(sw);
        row.setOnClickListener(x -> sw.toggle());
        return row;
    }

    private static String packageName(Activity a, File apk) {
        try {
            PackageInfo info = a.getPackageManager().getPackageArchiveInfo(apk.getPath(), 0);
            return info == null ? null : info.packageName;
        } catch (Exception e) {
            return null;
        }
    }

    private static JSONObject remembered(SharedPreferences p, String pkg) {
        String s = p.getString("remember_" + pkg, null);
        if (s == null) return null;
        try { return new JSONObject(s); } catch (Exception e) { return null; }
    }

    // ---- adlandırılmış anahtarlar ----

    private static JSONArray keys(SharedPreferences p) {
        try { return new JSONArray(p.getString("signKeys", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    private static JSONObject find(SharedPreferences p, String name) {
        if (name == null) return null;
        JSONArray a = keys(p);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && name.equals(o.optString("name"))) return o;
        }
        return null;
    }

    /** 0: test anahtarı, 1: pk8+sertifika, 2: anahtar deposu. */
    private static int type(SharedPreferences p, String name) {
        JSONObject o = find(p, name);
        return o == null ? 0 : o.optInt("type", 0);
    }

    private static Signer.Key resolveKey(SharedPreferences p, String name, char[] password) throws Exception {
        JSONObject o = find(p, name);
        if (o == null) return Signer.testKey();
        if (o.optInt("type") == 1) return Signer.pk8(new File(o.getString("keyFile")), new File(o.getString("certFile")));
        return Signer.keystore(new File(o.getString("keyFile")), password);
    }

    private static void pickKeyQuick(Activity a, Consumer<String> picked) {
        SharedPreferences p = Ui.prefs(a);
        JSONArray saved = keys(p);
        List<String> labels = new ArrayList<>();
        labels.add("Varsayılan (test anahtarı)");
        for (int i = 0; i < saved.length(); i++) labels.add(saved.optJSONObject(i).optString("name"));
        Ui.list(a, "İmza anahtarı", labels, i -> picked.accept(i == 0 ? null : labels.get(i)));
    }

    /** "Yönet": kayıtlı anahtarları listeler, siler ve yenisini içe aktarır. */
    private static void manageKeys(Activity a, Runnable changed) {
        SharedPreferences p = Ui.prefs(a);
        LinearLayout box = Ui.column(a);
        Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            box.removeAllViews();
            JSONArray saved = keys(p);
            for (int i = 0; i < saved.length(); i++) {
                JSONObject o = saved.optJSONObject(i);
                String keyName = o.optString("name");
                LinearLayout row = Ui.row(a);
                Ui.pad(row, 18, 4, 8, 4);
                TextView t = Ui.text(a, keyName, 16, Ui.tx(a));
                row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                TextView del = Ui.text(a, "Sil", 14, Ui.mu(a));
                Ui.pad(del, 14, 8, 6, 8);
                Ui.ripple(del);
                int idx = i;
                del.setOnClickListener(v -> {
                    JSONArray now = keys(p), out = new JSONArray();
                    for (int k = 0; k < now.length(); k++) if (k != idx) out.put(now.opt(k));
                    p.edit().putString("signKeys", out.toString()).apply();
                    if (keyName.equals(p.getString("sign_key", null))) p.edit().remove("sign_key").apply();
                    rebuild[0].run();
                    changed.run();
                });
                row.addView(del);
                box.addView(row);
            }
            TextView add = Ui.text(a, "+  Anahtar içe aktar", 16, Ui.accent(a));
            Ui.pad(add, 18, 14, 18, 14);
            Ui.ripple(add);
            add.setOnClickListener(v -> importKey(a, () -> { rebuild[0].run(); changed.run(); }));
            box.addView(add);
        };
        rebuild[0].run();
        ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        new AlertDialog.Builder(a).setTitle("İmza Anahtarı").setView(scroll).setPositiveButton("Kapat", null).show();
    }

    private static void importKey(Activity a, Runnable done) {
        EditText nameField = Ui.field(a, "", "Ad (ör. darkneslord+)");
        new AlertDialog.Builder(a).setTitle("Anahtar adı").setView(Ui.boxed(a, nameField))
                .setNegativeButton("İptal", null)
                .setPositiveButton("Devam", (d, w) -> {
                    String keyName = nameField.getText().toString().trim();
                    if (keyName.isEmpty()) { Ui.toast(a, "Ad gerekli"); return; }
                    if (find(Ui.prefs(a), keyName) != null) { Ui.toast(a, "Bu ad zaten var"); return; }
                    Ui.list(a, "Anahtar türü", Arrays.asList("pk8 + x509.pem seç", "Anahtar deposu seç (.p12, .bks)"), i -> {
                        if (i == 0) pick(a, start(a), "Özel anahtar (.pk8)", ".pk8", k ->
                                pick(a, k.getParentFile(), "Sertifika (.x509.pem)", ".pem", c -> save(a, keyName, 1, k, c, done)));
                        else pick(a, start(a), "Anahtar deposu", ".p12|.pfx|.bks", k -> save(a, keyName, 2, k, null, done));
                    });
                }).show();
    }

    private static void save(Activity a, String keyName, int type, File keyFile, File certFile, Runnable done) {
        SharedPreferences p = Ui.prefs(a);
        try {
            JSONObject o = new JSONObject().put("name", keyName).put("type", type).put("keyFile", keyFile.getPath());
            if (certFile != null) o.put("certFile", certFile.getPath());
            JSONArray all = keys(p);
            all.put(o);
            p.edit().putString("signKeys", all.toString()).apply();
            done.run();
            Ui.toast(a, keyName + " eklendi");
        } catch (Exception e) {
            Ui.toast(a, Ui.error(e));
        }
    }

    private static File start(Activity a) {
        File last = new File(Ui.prefs(a).getString("keyFile", "/storage/emulated/0/Download/x")).getParentFile();
        return last != null && last.isDirectory() ? last : new File("/storage/emulated/0");
    }

    /** Klasörler arasında gezip uzantısı uyan bir dosya seçtirir. */
    private static void pick(Activity a, File dir, String title, String extensions, Consumer<File> chosen) {
        List<File> files = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        if (dir.getParentFile() != null && !dir.getPath().equals("/storage/emulated/0")) {
            files.add(dir.getParentFile());
            labels.add("..");
        }
        File[] all = dir.listFiles();
        if (all != null) {
            Arrays.sort(all, (x, y) -> x.isDirectory() != y.isDirectory() ? (x.isDirectory() ? -1 : 1) : x.getName().compareToIgnoreCase(y.getName()));
            for (File f : all) {
                boolean match = f.isDirectory();
                for (String e : extensions.split("\\|")) match |= f.getName().toLowerCase(Locale.ROOT).endsWith(e);
                if (!match) continue;
                files.add(f);
                labels.add(f.isDirectory() ? f.getName() + "/" : f.getName());
            }
        }
        Ui.list(a, title, labels, i -> {
            File f = files.get(i);
            if (f.isDirectory()) pick(a, f, title, extensions, chosen);
            else {
                Ui.prefs(a).edit().putString("keyFile", f.getPath()).apply();
                chosen.accept(f);
            }
        });
    }
}
