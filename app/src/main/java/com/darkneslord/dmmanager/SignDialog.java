package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.text.InputType;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.function.Consumer;

/** "APK imzala" penceresi ve anahtar seçimi. Parolalar saklanmaz. */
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

    /** same: öneri olarak dosyanın kendi adı gelir; ad aynı kalırsa imzalı hali onun yerine geçer. */
    private static void open(Activity a, File apk, boolean same, Runnable done) {
        SharedPreferences p = Ui.prefs(a);
        LinearLayout box = Ui.column(a);
        Ui.pad(box, 20, 8, 20, 0);
        EditText name = Ui.field(a, same ? apk.getName() : apk.getName().replaceAll("(?i)\\.apk$", "") + "_sign.apk", "Çıktı adı");
        box.addView(name);
        CheckBox[] v = new CheckBox[3];
        for (int i = 0; i < 3; i++) {
            v[i] = new CheckBox(a);
            v[i].setText("v" + (i + 1) + " imza şeması");
            v[i].setChecked(p.getBoolean("sign_v" + (i + 1), true));
            box.addView(v[i]);
        }
        TextView key = Ui.entry(a, keyLabel(p), () -> { });
        Ui.pad(key, 4, 14, 4, 14);
        key.setTextColor(Ui.accent(a));
        key.setOnClickListener(x -> chooseKey(a, () -> key.setText(keyLabel(p))));
        box.addView(key);
        AlertDialog d = new AlertDialog.Builder(a).setTitle("APK imzala").setView(box)
                .setNegativeButton("İptal", null).setPositiveButton("Tamam", null).show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> {
            String out = name.getText().toString().trim();
            if (out.isEmpty() || out.contains("/")) { Ui.toast(a, "Geçersiz ad"); return; }
            boolean a1 = v[0].isChecked(), a2 = v[1].isChecked(), a3 = v[2].isChecked();
            if (!a1 && !a2 && !a3) { Ui.toast(a, "En az bir şema seç"); return; }
            p.edit().putBoolean("sign_v1", a1).putBoolean("sign_v2", a2).putBoolean("sign_v3", a3).apply();
            d.dismiss();
            int type = p.getInt("keyType", 0);
            Consumer<char[]> go = password -> Ui.task(a, () -> {
                Signer.Key k = type == 1 ? Signer.pk8(new File(p.getString("keyFile", "")), new File(p.getString("certFile", "")))
                        : type == 2 ? Signer.keystore(new File(p.getString("keyFile", "")), password) : Signer.testKey();
                if (same && out.equals(apk.getName())) {
                    File tmp = Engine.unique(apk.getParentFile(), "." + apk.getName() + ".imza");
                    try {
                        String report = Signer.sign(apk, tmp, k, a1, a2, a3);
                        java.nio.file.Files.move(tmp.toPath(), apk.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        return apk.getName() + "\n\n" + report;
                    } finally {
                        tmp.delete();
                    }
                }
                File target = Engine.unique(apk.getParentFile(), out);
                return target.getName() + "\n\n" + Signer.sign(apk, target, k, a1, a2, a3);
            }, report -> {
                if (report == null) return;
                done.run();
                Ui.message(a, "İmzalandı", report);
            });
            if (type != 2) { go.accept(null); return; }
            EditText pw = Ui.field(a, "", "Anahtar deposu parolası");
            pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            new AlertDialog.Builder(a).setTitle("Parola").setView(Ui.boxed(a, pw)).setNegativeButton("İptal", null)
                    .setPositiveButton("Tamam", (y, w) -> go.accept(pw.getText().toString().toCharArray())).show();
        });
    }

    private static String keyLabel(SharedPreferences p) {
        int type = p.getInt("keyType", 0);
        return "Anahtar: " + (type == 0 ? "Test anahtarı" : new File(p.getString("keyFile", "")).getName()) + "  ▾";
    }

    private static void chooseKey(Activity a, Runnable changed) {
        SharedPreferences p = Ui.prefs(a);
        Ui.list(a, "İmza anahtarı", Arrays.asList("Test anahtarı", "pk8 + x509.pem seç", "Anahtar deposu seç (.p12, .bks)"), i -> {
            if (i == 0) { p.edit().putInt("keyType", 0).apply(); changed.run(); }
            else if (i == 1) pick(a, start(p), "Özel anahtar (.pk8)", ".pk8", k ->
                    pick(a, k.getParentFile(), "Sertifika (.x509.pem)", ".pem", c -> {
                        p.edit().putInt("keyType", 1).putString("keyFile", k.getPath()).putString("certFile", c.getPath()).apply();
                        changed.run();
                    }));
            else pick(a, start(p), "Anahtar deposu", ".p12|.pfx|.bks", k -> {
                p.edit().putInt("keyType", 2).putString("keyFile", k.getPath()).apply();
                changed.run();
            });
        });
    }

    private static File start(SharedPreferences p) {
        File last = new File(p.getString("keyFile", "/storage/emulated/0/Download/x")).getParentFile();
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
            else chosen.accept(f);
        });
    }
}
