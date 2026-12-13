package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public class EditorActivity extends BaseActivity {
    static final int LIMIT = 512 * 1024;

    private static final class Change {
        int at;
        String before, after;
        long time;
    }

    private CodeView code;
    private TextView name, position;
    private File file;
    /** Doluysa dosya bir APK'nın manifest metnidir; kaydetme yeni APK üretir. */
    private String apk;
    /** Doluysa dosya açık DEX oturumundaki bir sınıfın smali metnidir. */
    private String dexType;
    private String saved = "";
    private boolean loaded, replaying, readOnly;
    private final ArrayDeque<Change> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        file = new File(getIntent().getStringExtra("path"));
        apk = getIntent().getStringExtra("apk");
        dexType = getIntent().getStringExtra("dexType");
        LinearLayout root = Ui.column(this);
        LinearLayout h = header(file.getName());
        action(h, R.drawable.i_undo, "Geri al", () -> replay(undo, redo, true));
        action(h, R.drawable.i_redo, "Yinele", () -> replay(redo, undo, false));
        action(h, R.drawable.i_save, "Kaydet", this::save);
        action(h, R.drawable.i_more, "Seçenekler", this::more);
        root.addView(h);
        LinearLayout info = Ui.row(this);
        info.setBackgroundColor(Ui.bar(this));
        Ui.pad(info, 8, 0, 8, 2);
        int on = Ui.onBar(this);
        name = Ui.text(this, file.getName(), 12, on);
        name.setSingleLine(true);
        position = Ui.text(this, "1:1   UTF-8", 12, on);
        info.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        info.addView(position);
        root.addView(info, -1, Ui.dp(this, 22));
        code = new CodeView(this) {
            @Override protected void onSelectionChanged(int a, int b) {
                super.onSelectionChanged(a, b);
                cursor();
            }
        };
        root.addView(code, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        code.setTextSize(Ui.prefs(this).getInt("font", 12));
        code.wrap(Ui.prefs(this).getBoolean("wrap", false));
        code.addTextChangedListener(new TextWatcher() {
            private String before;
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { before = s.subSequence(start, start + count).toString(); }
            @Override public void onTextChanged(CharSequence s, int start, int b, int count) {
                if (!loaded || replaying) return;
                Change c = new Change();
                c.at = start;
                c.before = before;
                c.after = s.subSequence(start, start + count).toString();
                c.time = SystemClock.uptimeMillis();
                if (c.before.equals(c.after)) return;
                undo.push(c);
                if (undo.size() > 300) undo.removeLast();
                redo.clear();
            }
            @Override public void afterTextChanged(Editable e) { if (loaded) { code.changed(); dirtyMark(); } }
        });
        load();
    }

    private void load() {
        Ui.task(this, () -> {
            try (InputStream in = Engine.open(file)) {
                byte[] d = Engine.readUpTo(in, 4 * LIMIT + 1);
                if (d.length > (apk == null && dexType == null ? LIMIT : 4 * LIMIT)) throw new java.io.IOException("Dosya düzenlemek için çok büyük");
                String s = new String(d, StandardCharsets.UTF_8);
                // UTF-8 olmayan dosya kaydedilirse bozulur; salt okunur açılır.
                readOnly = !file.isFile() || !Arrays.equals(s.getBytes(StandardCharsets.UTF_8), d);
                return s;
            }
        }, s -> {
            if (s == null) { finish(); return; }
            saved = s;
            code.setText(s);
            code.setSelection(0);
            loaded = true;
            code.changed();
            if (readOnly) Ui.toast(this, "Salt okunur");
        });
    }

    private boolean dirty() { return loaded && !saved.contentEquals(code.getText()); }

    private void dirtyMark() { name.setText((dirty() ? "*" : "") + file.getName()); }

    private void cursor() {
        if (position == null || code == null) return;
        int at = Math.max(0, code.getSelectionStart()), line = 1, start = 0;
        CharSequence t = code.getText();
        for (int i = 0; i < at && i < t.length(); i++) if (t.charAt(i) == '\n') { line++; start = i + 1; }
        position.setText(line + ":" + (at - start + 1) + "   UTF-8");
    }

    private void replay(ArrayDeque<Change> from, ArrayDeque<Change> to, boolean backwards) {
        if (from.isEmpty()) return;
        Change c = from.pop();
        to.push(c);
        replaying = true;
        String old = backwards ? c.after : c.before, now = backwards ? c.before : c.after;
        code.getText().replace(c.at, c.at + old.length(), now);
        code.setSelection(c.at + now.length());
        replaying = false;
    }

    private boolean save() {
        if (!loaded) return false;
        if (readOnly) { Ui.toast(this, "Salt okunur"); return false; }
        if (apk != null) { build(); return false; }
        if (dexType != null) { compile(); return false; }
        try {
            String text = code.getText().toString();
            Engine.write(file, text, Ui.prefs(this).getBoolean("backup", true) && !file.getName().endsWith(".bak"));
            saved = text;
            dirtyMark();
            Ui.toast(this, "Kaydedildi");
            return true;
        } catch (Exception e) {
            Ui.toast(this, Ui.error(e));
            return false;
        }
    }

    private void compile() {
        DexEdit dex = DexEdit.current;
        if (dex == null) { Ui.toast(this, "DEX oturumu kapandı, sınıfı yeniden aç"); return; }
        String text = code.getText().toString();
        Ui.task(this, () -> {
            try {
                dex.compile(dexType, text, getCacheDir());
                return "";
            } catch (Exception x) {
                return Ui.error(x);
            }
        }, error -> {
            if (error == null) return;
            if (!error.isEmpty()) { Ui.message(this, "Derlenemedi", error); return; }
            saved = text;
            dirtyMark();
            Ui.toast(this, "Derlendi. APK için sınıf listesinde Kaydet'e bas.");
        });
    }

    private void build() {
        String text = code.getText().toString();
        File source = new File(apk);
        Ui.task(this, () -> {
            File out = ApkEdit.target(source);
            ApkEdit.saveManifest(source, text, out);
            return out;
        }, out -> {
            if (out == null) return;
            saved = text;
            apk = out.getPath();
            dirtyMark();
            SignDialog.offer(this, out);
        });
    }

    private void more() {
        boolean wrap = Ui.prefs(this).getBoolean("wrap", false);
        int font = Ui.prefs(this).getInt("font", 12);
        Ui.list(this, null, Arrays.asList((wrap ? "☑ " : "☐ ") + "Satır kaydırma", "Bul ve değiştir", "Satıra git", "Yazıyı büyüt", "Yazıyı küçült"), i -> {
            if (i == 0) { Ui.prefs(this).edit().putBoolean("wrap", !wrap).apply(); code.wrap(!wrap); }
            else if (i == 1) find();
            else if (i == 2) Ui.ask(this, "Satır no", "1", this::line);
            else {
                int f = Math.max(9, Math.min(22, font + (i == 3 ? 1 : -1)));
                Ui.prefs(this).edit().putInt("font", f).apply();
                code.setTextSize(f);
                code.changed();
            }
        });
    }

    private void line(String v) {
        int n;
        try { n = Integer.parseInt(v); } catch (NumberFormatException e) { return; }
        CharSequence t = code.getText();
        int at = 0;
        for (int i = 0, line = 1; i < t.length() && line < n; i++) if (t.charAt(i) == '\n') { line++; at = i + 1; }
        code.requestFocus();
        code.setSelection(at);
        code.bringPointIntoView(at);
    }

    private void find() {
        EditText a = Ui.field(this, "", "Bul"), b = Ui.field(this, "", "Değiştir");
        new AlertDialog.Builder(this).setTitle("Bul ve değiştir").setView(Ui.boxed(this, a, b))
                .setNeutralButton("Tümünü değiştir", (d, w) -> {
                    String q = a.getText().toString(), r = b.getText().toString();
                    if (q.isEmpty() || readOnly) return;
                    String t = code.getText().toString(), out = t.replace(q, r);
                    if (!out.equals(t)) code.getText().replace(0, code.length(), out);
                })
                .setNegativeButton("Kapat", null)
                .setPositiveButton("Sonrakini bul", (d, w) -> {
                    String q = a.getText().toString(), t = code.getText().toString();
                    if (q.isEmpty()) return;
                    int at = t.indexOf(q, Math.max(0, code.getSelectionEnd()));
                    if (at < 0) at = t.indexOf(q);
                    if (at < 0) { Ui.toast(this, "Bulunamadı"); return; }
                    code.requestFocus();
                    code.setSelection(at, at + q.length());
                    code.bringPointIntoView(at);
                }).show();
    }

    @Override public void onBackPressed() {
        if (!dirty()) { super.onBackPressed(); return; }
        new AlertDialog.Builder(this).setTitle("Değişiklikler kaydedilsin mi?")
                .setNeutralButton("Vazgeç", null)
                .setNegativeButton("Kaydetme", (d, w) -> finish())
                .setPositiveButton("Kaydet", (d, w) -> { if (save()) finish(); }).show();
    }
}
