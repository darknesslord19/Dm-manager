package com.darkneslord.dmmanager;

import android.app.AlertDialog;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Geri dönüşüm kutusu: panelde klasör gibi açılır. Diskteki düzen: kutu/data/dosya + kutu/from.txt. */
final class Bin {
    private Bin() { }

    /** Panelin yolu; diskte böyle bir klasör yoktur. */
    static final String PATH = "/.dmbin";
    static final String TITLE = "Geri dönüşüm Kutusu";

    static final class Entry {
        File box, data;
        String from;
        long when;
    }

    static final class Content {
        /** Listede görünen ad -> kayıt. Aynı adlılara " (n)" eklenir. */
        final Map<String, Entry> entries = new LinkedHashMap<>();
        final List<Engine.Item> items = new ArrayList<>();
        long size;
    }

    private static long deletedAt(File box) {
        try { return Long.parseLong(box.getName().split("_")[0]); }
        catch (NumberFormatException e) { return box.lastModified(); }
    }

    static Content load() {
        Content c = new Content();
        File[] boxes = new File(MainActivity.TRASH).listFiles();
        if (boxes == null) return c;
        for (File box : boxes) {
            File[] data = new File(box, "data").listFiles();
            if (data == null) continue;
            String from;
            try (FileInputStream in = new FileInputStream(new File(box, "from.txt"))) {
                from = new String(Engine.readUpTo(in, 4096), StandardCharsets.UTF_8);
            } catch (IOException e) { continue; }
            for (File f : data) {
                String name = f.getName(), shown = name;
                int dot = f.isDirectory() ? -1 : name.lastIndexOf('.');
                String stem = dot > 0 ? name.substring(0, dot) : name, end = dot > 0 ? name.substring(dot) : "";
                for (int n = 1; c.entries.containsKey(shown); n++) shown = stem + " (" + n + ")" + end;
                Entry e = new Entry();
                e.box = box;
                e.data = f;
                e.from = from;
                e.when = deletedAt(box);
                c.entries.put(shown, e);
                Engine.Item i = new Engine.Item();
                i.name = shown;
                i.path = f.getPath();
                i.dir = f.isDirectory();
                i.size = i.dir ? 0 : f.length();
                i.time = f.lastModified();
                c.items.add(i);
                c.size += Engine.size(f);
            }
        }
        return c;
    }

    static String group(long when) {
        long days = (System.currentTimeMillis() - when) / 86400000L;
        return days < 30 ? "30 gün içinde" : "30 günden önce";
    }

    static void restore(Entry e) throws IOException {
        File target = new File(e.from);
        if (!target.isDirectory() && !target.mkdirs()) throw new IOException("Klasör oluşturulamadı: " + e.from);
        Engine.transfer(e.data, target, true);
        drop(e.box);
    }

    static void erase(Entry e) throws IOException {
        Engine.delete(e.data);
        drop(e.box);
    }

    private static void drop(File box) throws IOException {
        String[] left = new File(box, "data").list();
        if (left == null || left.length == 0) Engine.delete(box);
    }

    private static final String[] AGES = {"Tüm dosyalar", "1 gün önce", "3 gün önce", "7 gün önce", "14 gün önce", "30 gün önce", "60 gün önce", "90 gün önce"};
    private static final int[] DAYS = {0, 1, 3, 7, 14, 30, 60, 90};

    /** "Temizle": aralık seç, onayla, ilerlemeyi göstererek sil. */
    static void clean(MainActivity a) {
        new AlertDialog.Builder(a).setTitle("Temizle").setSingleChoiceItems(AGES, -1, (d, k) -> {
            d.dismiss();
            Ui.confirm(a, "Uyarı", "Geri dönüşüm kutusu dosyalarını temizlemek istiyor musun? Dosyalar silindikten sonra kurtarılamaz!\n\nTemizleme aralığı: " + AGES[k],
                    "Tamam", () -> wipe(a, DAYS[k]));
        }).show();
    }

    private static void wipe(MainActivity a, int days) {
        LinearLayout box = Ui.column(a);
        Ui.pad(box, 24, 8, 24, 16);
        TextView name = Ui.text(a, "", 15, Ui.tx(a));
        name.setSingleLine(true);
        Ui.pad(name, 0, 0, 0, 10);
        box.addView(name);
        ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        box.addView(bar, -1, -2);
        AlertDialog wait = new AlertDialog.Builder(a).setTitle("Temizleniyor...").setView(box).setCancelable(false).show();
        long limit = System.currentTimeMillis() - days * 86400000L;
        Ui.WORK.execute(() -> {
            File[] all = new File(MainActivity.TRASH).listFiles();
            String problem = null;
            if (all != null) for (int i = 0; i < all.length; i++) {
                File entry = all[i];
                if (days > 0 && deletedAt(entry) > limit) continue;
                String[] inside = new File(entry, "data").list();
                String shown = inside == null || inside.length == 0 ? entry.getName() : inside[0];
                int done = i, total = all.length;
                Ui.MAIN.post(() -> {
                    name.setText(shown);
                    bar.setMax(total);
                    bar.setProgress(done);
                });
                try { Engine.delete(entry); }
                catch (IOException e) { problem = Ui.error(e); }
            }
            String m = problem;
            Ui.MAIN.post(() -> {
                if (a.isDestroyed()) return;
                wait.dismiss();
                if (m != null) Ui.toast(a, m);
                a.refresh();
            });
        });
    }
}
