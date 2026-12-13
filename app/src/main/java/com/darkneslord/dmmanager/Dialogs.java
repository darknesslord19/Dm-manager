package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.system.Os;
import android.system.StructStat;
import android.widget.*;
import java.io.File;
import java.util.*;

/** Sırala, gizli dosyalar ve özellik pencereleri. */
final class Dialogs {
    private Dialogs() { }

    // ---- sıralama ----

    /** Klasöre özel sıralama satırı: yol \t tür \t ters. */
    static int[] order(Context c, int side, String path) {
        SharedPreferences s = Ui.prefs(c);
        for (String x : s.getStringSet("folderSort", new HashSet<>())) {
            String[] p = x.split("\t");
            if (p.length == 3 && p[0].equals(path)) return new int[]{Integer.parseInt(p[1]), Integer.parseInt(p[2])};
        }
        return new int[]{s.getInt("sort" + side, s.getInt("sort", 0)), s.getBoolean("desc" + side, s.getBoolean("desc", false)) ? 1 : 0};
    }

    private static Set<String> without(Context c, String path) {
        Set<String> r = new HashSet<>();
        for (String x : Ui.prefs(c).getStringSet("folderSort", new HashSet<>()))
            if (!x.startsWith(path + "\t")) r.add(x);
        return r;
    }

    static void sort(Activity a, int side, String path, Runnable changed) {
        int[] now = order(a, side, path);
        boolean own = without(a, path).size() != Ui.prefs(a).getStringSet("folderSort", new HashSet<>()).size();
        LinearLayout box = Ui.column(a);
        Ui.pad(box, 20, 10, 20, 0);
        String[] names = {"İsme göre", "Boyuta göre", "Tarihe göre", "Türe göre"};
        RadioButton[] radios = new RadioButton[4];
        GridLayout grid = new GridLayout(a);
        grid.setColumnCount(2);
        for (int i = 0; i < 4; i++) {
            int k = i;
            radios[i] = new RadioButton(a);
            radios[i].setText(names[i]);
            radios[i].setTextSize(15);
            radios[i].setChecked(now[0] == i);
            radios[i].setOnClickListener(v -> { for (int j = 0; j < 4; j++) radios[j].setChecked(j == k); });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.height = Ui.dp(a, 40);
            // Orijinaldeki sıra: isim, boyut / tarih, tür.
            grid.addView(radios[i], lp);
        }
        box.addView(grid);
        CheckBox only = new CheckBox(a), reverse = new CheckBox(a);
        only.setText("Sadece bu klasöre uygula");
        only.setChecked(own);
        reverse.setText("Ters sıralama");
        reverse.setChecked(now[1] == 1);
        only.setTextSize(15);
        reverse.setTextSize(15);
        box.addView(only);
        box.addView(reverse);
        new AlertDialog.Builder(a).setTitle("Sırala - " + (side == 0 ? "Sol Pencere" : "Sağ Pencere")).setView(box)
                .setNeutralButton("Yönetim", (d, w) -> manageSorts(a, changed))
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    int type = 0;
                    for (int i = 0; i < 4; i++) if (radios[i].isChecked()) type = i;
                    Set<String> folders = without(a, path);
                    SharedPreferences.Editor e = Ui.prefs(a).edit();
                    if (only.isChecked()) folders.add(path + "\t" + type + "\t" + (reverse.isChecked() ? 1 : 0));
                    else e.putInt("sort" + side, type).putBoolean("desc" + side, reverse.isChecked());
                    e.putStringSet("folderSort", folders).apply();
                    changed.run();
                }).show();
    }

    private static void manageSorts(Activity a, Runnable changed) {
        List<String> all = new ArrayList<>(Ui.prefs(a).getStringSet("folderSort", new HashSet<>()));
        Collections.sort(all);
        if (all.isEmpty()) { Ui.message(a, "Yönetim", "Klasöre özel sıralama yok."); return; }
        List<String> labels = new ArrayList<>();
        for (String x : all) labels.add(x.split("\t")[0]);
        Ui.list(a, "Kaldırmak için dokun", labels, i -> {
            Ui.prefs(a).edit().putStringSet("folderSort", without(a, labels.get(i))).apply();
            changed.run();
        });
    }

    // ---- elle gizlenenler ----

    static Set<String> manualHidden(Context c) {
        return new HashSet<>(Ui.prefs(c).getStringSet("manualHidden", new HashSet<>()));
    }

    static void editHidden(Activity a, Runnable changed) {
        List<String> all = new ArrayList<>(manualHidden(a));
        Collections.sort(all);
        if (all.isEmpty()) { Ui.message(a, "Gizli dosyalar", "Elle gizlenen dosya yok."); return; }
        boolean[] keep = new boolean[all.size()];
        Arrays.fill(keep, true);
        new AlertDialog.Builder(a).setTitle("Gizli dosyaları düzenle")
                .setMultiChoiceItems(all.toArray(new String[0]), keep, (d, i, on) -> keep[i] = on)
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    Set<String> r = new HashSet<>();
                    for (int i = 0; i < keep.length; i++) if (keep[i]) r.add(all.get(i));
                    Ui.prefs(a).edit().putStringSet("manualHidden", r).apply();
                    changed.run();
                }).show();
    }

    // ---- özellik ----

    private static String user(int id) {
        if (id >= 10000 && id < 20000) return "u0_a" + (id - 10000);
        if (id == 0) return "root";
        if (id == 1000) return "system";
        if (id == 1015) return "sdcard_rw";
        if (id == 1023) return "media_rw";
        if (id == 1078) return "ext_data_rw";
        if (id == 2000) return "shell";
        if (id == 9997) return "everybody";
        return String.valueOf(id);
    }

    static void properties(Activity a, Engine.Item i, String parent, Runnable changed) {
        LinearLayout box = Ui.column(a);
        Ui.pad(box, 24, 10, 24, 6);
        row(a, box, "Adı", i.name);
        row(a, box, "Üstöğe", parent.endsWith("/") ? parent : parent + "/");
        row(a, box, "Tür", i.dir ? "Klasör" : "Dosya");
        TextView size = row(a, box, "Boyut", i.dir ? "Hesaplanıyor…" : Ui.mt(i.size) + " (" + i.size + ")");
        row(a, box, "Değiştirilen", new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(i.time)));
        try {
            StructStat s = Os.stat(i.path);
            StringBuilder mode = new StringBuilder(i.dir ? "d" : "-");
            for (int bit = 8; bit >= 0; bit--) mode.append((s.st_mode & (1 << bit)) != 0 ? "rwx".charAt((8 - bit) % 3) : '-');
            row(a, box, "İzinler", mode + "(" + Integer.toOctalString(s.st_mode & 0777) + ")");
            row(a, box, "Sahip", user(s.st_uid));
            row(a, box, "Grup", user(s.st_gid));
        } catch (Exception ignored) { }
        if (i.dir && !i.archived) Ui.IO.execute(() -> {
            long n = Engine.size(new File(i.path));
            Ui.MAIN.post(() -> size.setText(Ui.mt(n) + " (" + n + ")"));
        });
        ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle("Özellik").setView(scroll).setPositiveButton("Kapat", null);
        if (!i.dir) b.setNegativeButton("Sağlama toplamı", (d, w) -> Ui.task(a, () -> Engine.hashes(new File(i.path)), h -> {
            if (h == null) return;
            LinearLayout l = Ui.column(a);
            Ui.pad(l, 24, 10, 24, 6);
            h.forEach((k, v) -> row(a, l, k, v));
            new AlertDialog.Builder(a).setTitle("Sağlama toplamı").setView(l).setPositiveButton("Kapat", null).show();
        }));
        b.setNeutralButton("Daha fazla", (d, w) -> {
            List<String> more = new ArrayList<>(Arrays.asList("Adı kopyala", "Yolu kopyala"));
            if (!i.archived) more.add("Değiştirilme zamanını şimdi yap");
            Ui.list(a, "Daha fazla", more, k -> {
                if (k == 2) {
                    Ui.toast(a, new File(i.path).setLastModified(System.currentTimeMillis()) ? "Güncellendi" : "Değiştirilemedi");
                    changed.run();
                } else copy(a, k == 0 ? "Ad" : "Yol", k == 0 ? i.name : i.path);
            });
        });
        b.show();
    }

    static void copy(Context a, String what, CharSequence value) {
        a.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(what, value));
        Ui.toast(a, what + " kopyalandı");
    }

    private static TextView row(Activity a, LinearLayout box, String name, String value) {
        LinearLayout r = new LinearLayout(a);
        Ui.pad(r, 0, 3, 0, 3);
        Ui.ripple(r);
        r.addView(Ui.text(a, name, 15, Ui.tx(a)), new LinearLayout.LayoutParams(Ui.dp(a, 96), -2));
        TextView v = Ui.text(a, value, 15, Ui.tx(a));
        r.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
        r.setOnClickListener(x -> copy(a, name, v.getText()));
        box.addView(r);
        return v;
    }
}
