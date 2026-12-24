package com.darkneslord.dmmanager;

import android.os.Bundle;
import android.widget.LinearLayout;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Büyük düz-metin dosyaları için sanallaştırılmış, DÜZENLENEBİLİR görüntüleyici (satır bazlı). */
public class BigTextActivity extends BaseActivity {
    private BigText view;
    private File file;
    private boolean dirty, writable;
    private String lastFind = "";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String path = getIntent().getStringExtra("path");
        file = new File(path);
        writable = file.canWrite() || (file.getParentFile() != null && file.getParentFile().canWrite());
        LinearLayout root = Ui.column(this);
        LinearLayout head = header(file.getName());
        action(head, R.drawable.g_search, "Ara", this::search);
        if (writable) action(head, R.drawable.i_save, "Kaydet", this::save);
        root.addView(head);
        view = new BigText(this);
        view.listener = new BigText.Listener() {
            @Override public void onLine(int line) { } // tek dokunuş sadece satırı seçer
            @Override public void onLineLong(int line) { if (writable) lineMenu(line); else Ui.toast(BigTextActivity.this, "Salt okunur"); }
        };
        root.addView(view, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        Ui.task(this, () -> {
            try (InputStream in = Engine.open(file)) {
                byte[] d = Engine.readUpTo(in, 48 * 1024 * 1024);
                return new String(d, StandardCharsets.UTF_8);
            }
        }, s -> { if (s != null) view.setData(s); });
    }

    private void editLine(int line) {
        Ui.ask(this, "Satır " + (line + 1), view.lineText(line), v -> {
            if (v == null) return;
            view.replaceLine(line, v);
            dirty = true;
        });
    }

    private void lineMenu(int line) {
        Ui.list(this, "Satır " + (line + 1), Arrays.asList("Düzenle", "Sil", "Üstüne satır ekle", "Altına satır ekle", "Kopyala"), k -> {
            switch (k) {
                case 0: editLine(line); break;
                case 1: Ui.confirm(this, "Sil", "Satır " + (line + 1) + " silinsin mi?", "Sil", () -> { view.deleteLine(line); dirty = true; }); break;
                case 2: Ui.ask(this, "Üstüne ekle", "", v -> { if (v != null) { view.insertLine(line, v, false); dirty = true; } }); break;
                case 3: Ui.ask(this, "Altına ekle", "", v -> { if (v != null) { view.insertLine(line, v, true); dirty = true; } }); break;
                case 4: Ui.copy(this, "Satır", view.lineText(line)); break;
            }
        });
    }

    private void search() {
        Ui.ask(this, "Ara", lastFind, term -> {
            if (term == null || term.isEmpty()) return;
            lastFind = term;
            int found = view.findNext(term, view.selected() + 1);
            if (found < 0) Ui.toast(this, "Bulunamadı");
            else view.goToLine(found);
        });
    }

    private void save() { save(null); }

    private void save(Runnable after) {
        Ui.task(this, () -> {
            try (FileOutputStream fo = new FileOutputStream(file)) {
                fo.write(view.fullText().getBytes(StandardCharsets.UTF_8));
            }
            return Boolean.TRUE;
        }, ok -> {
            if (Boolean.TRUE.equals(ok)) { dirty = false; Ui.toast(this, "Kaydedildi"); if (after != null) after.run(); }
            else Ui.toast(this, "Kaydedilemedi");
        });
    }

    @Override public void onBackPressed() {
        if (!dirty) { super.onBackPressed(); return; }
        Ui.list(this, "Kaydedilmedi", Arrays.asList("Kaydet ve çık", "Kaydetmeden çık"), k -> {
            if (k == 0) save(BigTextActivity.super::onBackPressed);
            else BigTextActivity.super.onBackPressed();
        });
    }
}
