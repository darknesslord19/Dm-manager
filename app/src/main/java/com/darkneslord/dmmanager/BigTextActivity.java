package com.darkneslord.dmmanager;

import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

/** Büyük düz-metin için sanallaştırılmış, DÜZENLENEBİLİR editör — normal editörle aynı düzende (araç çubuğu + ⋮ menü). */
public class BigTextActivity extends BaseActivity {
    private BigText view;
    private File file;
    private boolean dirty, writable, readOnly;
    private String lastFind = "";
    private TextView position;
    private ImageView undoB, redoB, penB, moreB;
    private final Deque<String> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private static final int MAX_UNDO = 12;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String path = getIntent().getStringExtra("path");
        file = new File(path);
        writable = file.canWrite() || (file.getParentFile() != null && file.getParentFile().canWrite());
        int on = Ui.onBar(this);
        LinearLayout root = Ui.column(this);

        LinearLayout h = Ui.row(this);
        h.setBackgroundColor(Ui.bar(this));
        h.addView(Ui.button(this, R.drawable.i_left, on, "Geri", this::onBackPressed), Ui.dp(this, 54), Ui.dp(this, 52));
        h.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        h.addView(Ui.button(this, R.drawable.e_pin, on, "Satıra atla", this::goToLine), Ui.dp(this, 46), Ui.dp(this, 52));
        undoB = (ImageView) Ui.button(this, R.drawable.i_undo, on, "Geri al", this::doUndo);
        h.addView(undoB, Ui.dp(this, 46), Ui.dp(this, 52));
        redoB = (ImageView) Ui.button(this, R.drawable.i_redo, on, "Yinele", this::doRedo);
        h.addView(redoB, Ui.dp(this, 46), Ui.dp(this, 52));
        if (writable) {
            h.addView(Ui.button(this, R.drawable.e_save, on, "Kaydet", this::save), Ui.dp(this, 46), Ui.dp(this, 52));
            penB = Ui.button(this, R.drawable.e_pencil, on, "Düzenle", this::editSelected);
            h.addView(penB, Ui.dp(this, 46), Ui.dp(this, 52));
        }
        moreB = Ui.button(this, R.drawable.i_more, on, "Seçenekler", this::more);
        h.addView(moreB, Ui.dp(this, 46), Ui.dp(this, 52));
        root.addView(h, -1, Ui.dp(this, 52));
        View divider = new View(this);
        divider.setBackgroundColor(0x33ffffff);
        root.addView(divider, -1, 1);

        LinearLayout info = Ui.row(this);
        info.setBackgroundColor(Ui.bar(this));
        Ui.pad(info, 14, 0, 14, 0);
        TextView name = Ui.text(this, file.getName(), 12, on);
        name.setSingleLine(true);
        position = Ui.text(this, "—", 12, on);
        info.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        info.addView(position);
        root.addView(info, -1, Ui.dp(this, 20));

        view = new BigText(this);
        view.listener = new BigText.Listener() {
            @Override public void onLine(int line) { position.setText((line + 1) + " / " + view.lineCount()); }
            @Override public void onLineLong(int line) {
                if (readOnly || !writable) { Ui.toast(BigTextActivity.this, "Salt okunur"); return; }
                lineMenu(line);
            }
        };
        root.addView(view, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        refreshUndo();

        Ui.task(this, () -> {
            try (InputStream in = Engine.open(file)) {
                byte[] d = Engine.readUpTo(in, 48 * 1024 * 1024);
                return new String(d, StandardCharsets.UTF_8);
            }
        }, s -> {
            if (s == null) return;
            view.setData(s);
            position.setText("1 / " + view.lineCount());
            if (writable) Ui.toast(this, "Düzenlemek için satıra uzun bas");
        });
    }

    private void snapshot() {
        undo.push(view.fullText());
        if (undo.size() > MAX_UNDO) undo.removeLast();
        redo.clear();
        dirty = true;
        refreshUndo();
    }

    private void doUndo() {
        if (undo.isEmpty()) return;
        redo.push(view.fullText());
        view.setData(undo.pop());
        dirty = true;
        refreshUndo();
    }

    private void doRedo() {
        if (redo.isEmpty()) return;
        undo.push(view.fullText());
        view.setData(redo.pop());
        dirty = true;
        refreshUndo();
    }

    private void refreshUndo() {
        undoB.setAlpha(undo.isEmpty() ? 0.35f : 1f);
        redoB.setAlpha(redo.isEmpty() ? 0.35f : 1f);
    }

    private void editSelected() {
        int line = view.selected();
        if (line < 0) { Ui.toast(this, "Önce bir satıra dokun"); return; }
        lineMenu(line);
    }

    private void editLine(int line) {
        Ui.ask(this, "Satır " + (line + 1), view.lineText(line), v -> {
            if (v == null) return;
            snapshot();
            view.replaceLine(line, v);
        });
    }

    private void lineMenu(int line) {
        java.util.Locale tr = new java.util.Locale("tr");
        String[] labels = {"Düzenle", "Satırı kopyala", "Satırı kes", "Satırı sil",
                "Üstüne boş satır", "Altına boş satır", "Satırı yinele",
                "Büyük harfe dönüştür", "Küçük harfe dönüştür"};
        int[] icons = {R.drawable.g_edit, R.drawable.g_copy, R.drawable.g_cut, R.drawable.g_delete,
                R.drawable.g_add, R.drawable.g_add, R.drawable.i_down, R.drawable.i_text, R.drawable.i_text};
        iconPopup(penB != null ? penB : moreB, labels, icons, k -> {
            switch (k) {
                case 0: editLine(line); break;
                case 1: Ui.copy(this, "Satır", view.lineText(line)); break;
                case 2: Ui.copy(this, "Satır", view.lineText(line)); snapshot(); view.deleteLine(line); break;
                case 3: snapshot(); view.deleteLine(line); break;
                case 4: snapshot(); view.insertLine(line, "", false); break;
                case 5: snapshot(); view.insertLine(line, "", true); break;
                case 6: snapshot(); view.insertLine(line, view.lineText(line), true); break;
                case 7: snapshot(); view.replaceLine(line, view.lineText(line).toUpperCase(tr)); break;
                case 8: snapshot(); view.replaceLine(line, view.lineText(line).toLowerCase(tr)); break;
            }
        });
    }

    /** MT gibi: anchor'a (⋮/kalem) yapışık, ikonlu açılır menü. */
    private void iconPopup(View anchor, String[] labels, int[] icons, java.util.function.Consumer<Integer> onPick) {
        android.widget.PopupMenu pm = new android.widget.PopupMenu(this, anchor, android.view.Gravity.END);
        for (int i = 0; i < labels.length; i++) {
            android.view.MenuItem mi = pm.getMenu().add(0, i, i, labels[i]);
            mi.setIcon(Ui.icon(this, icons[i], Ui.tx(this)));
        }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 29) pm.setForceShowIcon(true);
            else {
                java.lang.reflect.Field f = android.widget.PopupMenu.class.getDeclaredField("mPopup");
                f.setAccessible(true);
                Object helper = f.get(pm);
                helper.getClass().getMethod("setForceShowIcon", boolean.class).invoke(helper, true);
            }
        } catch (Throwable ignore) { }
        pm.setOnMenuItemClickListener(mi -> { onPick.accept(mi.getItemId()); return true; });
        pm.show();
    }

    private void goToLine() {
        Ui.ask(this, "Satıra atla", String.valueOf(view.selected() + 1), v -> {
            try { view.goToLine(Integer.parseInt(v.trim()) - 1); position.setText(v.trim() + " / " + view.lineCount()); }
            catch (Exception e) { Ui.toast(this, "Sayı gir"); }
        });
    }

    private void search() {
        Ui.ask(this, "Ara", lastFind, term -> {
            if (term == null || term.isEmpty()) return;
            lastFind = term;
            int found = view.findNext(term, view.selected() + 1);
            if (found < 0) Ui.toast(this, "Bulunamadı");
            else { view.goToLine(found); position.setText((found + 1) + " / " + view.lineCount()); }
        });
    }

    private void more() {
        String[] labels = {"Ara", "Satıra atla", readOnly ? "Düzenlemeyi aç" : "Salt-okunur mod",
                "Kaydet", "Dosyayı kapat"};
        int[] icons = {R.drawable.g_search, R.drawable.e_pin, R.drawable.g_eye, R.drawable.i_save, R.drawable.e_close};
        iconPopup(moreB, labels, icons, k -> {
            switch (k) {
                case 0: search(); break;
                case 1: goToLine(); break;
                case 2: readOnly = !readOnly; Ui.toast(this, readOnly ? "Salt-okunur açık" : "Düzenleme açık"); break;
                case 3: if (writable) save(); else Ui.toast(this, "Salt okunur"); break;
                case 4: onBackPressed(); break;
            }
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
