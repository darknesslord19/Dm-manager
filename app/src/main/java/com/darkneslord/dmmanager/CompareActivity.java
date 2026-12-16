package com.darkneslord.dmmanager;

import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.zip.CRC32;

/**
 * İki panedeki klasörleri (tek seviye, yalnızca dosyalar) karşılaştırır: aynı / içerik farklı /
 * sadece solda / sadece sağda. Karşılaştırma CRC32 özetine dayanır — kriptografik güvenlik
 * gerektirmeyen, hızlı bir "değişmiş mi" kontrolü. Alt klasörlerin içine inmez (V1 kapsamı).
 */
public class CompareActivity extends BaseActivity {
    private static final int SAME = 0, DIFF = 1, ONLY_LEFT = 2, ONLY_RIGHT = 3;

    private static class Entry {
        String name;
        int cat;
        long leftSize = -1, rightSize = -1;
    }

    private String leftPath, rightPath;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        leftPath = getIntent().getStringExtra("left");
        rightPath = getIntent().getStringExtra("right");
        LinearLayout root = Ui.column(this);
        root.addView(header("Klasörleri Karşılaştır"));
        LinearLayout body = Ui.column(this);
        TextView loading = Ui.text(this, "Karşılaştırılıyor…", 13.5f, Ui.mu(this));
        Ui.pad(loading, 20, 20, 20, 20);
        body.addView(loading);
        ScrollView sv = new ScrollView(this);
        sv.addView(body);
        root.addView(sv);
        setContentView(root);

        Ui.task(this, () -> scan(new File(leftPath), new File(rightPath)), (List<Entry> list) -> {
            body.removeAllViews();
            if (list == null) return;
            render(body, list);
        });
    }

    private List<Entry> scan(File left, File right) {
        java.util.Map<String, File> leftFiles = new java.util.HashMap<>();
        java.util.Map<String, File> rightFiles = new java.util.HashMap<>();
        File[] lf = left.listFiles();
        File[] rf = right.listFiles();
        if (lf != null) for (File f : lf) if (f.isFile()) leftFiles.put(f.getName(), f);
        if (rf != null) for (File f : rf) if (f.isFile()) rightFiles.put(f.getName(), f);
        TreeSet<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.addAll(leftFiles.keySet());
        names.addAll(rightFiles.keySet());
        List<Entry> result = new ArrayList<>();
        for (String name : names) {
            Entry e = new Entry();
            e.name = name;
            File lFile = leftFiles.get(name), rFile = rightFiles.get(name);
            if (lFile != null) e.leftSize = lFile.length();
            if (rFile != null) e.rightSize = rFile.length();
            if (lFile != null && rFile == null) e.cat = ONLY_LEFT;
            else if (lFile == null && rFile != null) e.cat = ONLY_RIGHT;
            else {
                boolean same;
                try { same = lFile.length() == rFile.length() && crc(lFile) == crc(rFile); }
                catch (IOException ex) { same = false; }
                e.cat = same ? SAME : DIFF;
            }
            result.add(e);
        }
        return result;
    }

    private long crc(File f) throws IOException {
        CRC32 crc = new CRC32();
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) crc.update(buf, 0, n);
        }
        return crc.getValue();
    }

    private void render(LinearLayout body, List<Entry> list) {
        Ui.pad(body, 0, 8, 0, 20);
        int diffCount = 0, onlyLeftCount = 0, onlyRightCount = 0;
        for (Entry e : list) {
            if (e.cat == DIFF) diffCount++;
            else if (e.cat == ONLY_LEFT) onlyLeftCount++;
            else if (e.cat == ONLY_RIGHT) onlyRightCount++;
        }
        TextView summary = Ui.text(this, list.isEmpty() ? "İkisi de boş."
                : (diffCount + onlyLeftCount + onlyRightCount == 0 ? "Tüm dosyalar aynı."
                : diffCount + " farklı · " + onlyLeftCount + " sadece solda · " + onlyRightCount + " sadece sağda"),
                13, Ui.mu(this));
        Ui.pad(summary, 20, 0, 20, 12);
        body.addView(summary);

        for (Entry e : list) {
            LinearLayout row = Ui.row(this);
            Ui.pad(row, 20, 9, 20, 9);
            int bg = e.cat == DIFF ? 0x22d9a441 : e.cat == ONLY_LEFT ? 0x22e05350 : e.cat == ONLY_RIGHT ? 0x2243a047 : 0;
            row.setBackgroundColor(bg);
            TextView name = Ui.text(this, e.name, 14, Ui.tx(this));
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            String tag = e.cat == SAME ? "AYNI" : e.cat == DIFF ? "FARKLI" : e.cat == ONLY_LEFT ? "SOL" : "SAĞ";
            TextView tagView = Ui.bold(Ui.text(this, tag, 10.5f, Ui.mu(this)));
            row.addView(tagView);
            body.addView(row);
            if (e.cat != SAME) row.setOnClickListener(v -> offerSync(e));
        }
    }

    /** Tek bir farklı/eksik dosya için kopyalama yönünü sorar ve nio ile doğrudan kopyalar. */
    private void offerSync(Entry e) {
        File l = new File(leftPath, e.name), r = new File(rightPath, e.name);
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(e.name);
        if (e.cat == ONLY_LEFT || e.cat == DIFF)
            b.setPositiveButton("Sağa kopyala", (d, w) -> copy(l, r));
        if (e.cat == ONLY_RIGHT || e.cat == DIFF)
            b.setNegativeButton("Sola kopyala", (d, w) -> copy(r, l));
        b.setNeutralButton("İptal", null).show();
    }

    private void copy(File from, File to) {
        Ui.task(this, () -> {
            Files.copy(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return "Kopyalandı";
        }, (String msg) -> {
            if (msg != null) { Ui.toast(this, msg); recreate(); }
        });
    }
}
