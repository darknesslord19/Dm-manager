package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Environment;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.function.Consumer;

/** Yerleşik MDI ikon kütüphanesi: ara, önizle, PNG/Vektör/SVG olarak dışa aktar veya kopyala. */
public class IconLibActivity extends BaseActivity {
    /** Doluysa ekran "seçim modu": ikona dokununca bunu çağırıp kapanır (dışa aktarma yerine). */
    static Consumer<String> picker;
    private List<String> shown;
    private BaseAdapter adapter;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.column(this);
        root.addView(header(picker != null ? "İkon seç (değiştir)" : "İkon kütüphanesi"));

        IconLib.load(this);
        shown = IconLib.filter("");

        LinearLayout bar = Ui.row(this);
        Ui.pad(bar, 14, 10, 14, 6);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        EditText search = Ui.field(this, "", "Ara: code, weather, account…");
        bar.addView(search, new LinearLayout.LayoutParams(0, -2, 1));
        TextView count = Ui.text(this, shown.size() + "", 12, Ui.mu(this));
        Ui.pad(count, 10, 0, 2, 0);
        bar.addView(count);
        root.addView(bar);

        GridView grid = new GridView(this);
        grid.setNumColumns(4);
        grid.setVerticalSpacing(Ui.dp(this, 2));
        Ui.pad(grid, 6, 4, 6, 20);
        grid.setClipToPadding(false);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup p) { return cell(shown.get(i), v); }
        };
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, i, id) -> {
            if (picker != null) { Consumer<String> cb = picker; picker = null; cb.accept(shown.get(i)); finish(); }
            else exportDialog(shown.get(i));
        });
        root.addView(grid, -1, -1);

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                shown = IconLib.filter(s.toString());
                count.setText(shown.size() + "");
                adapter.notifyDataSetChanged();
            }
        });
        setContentView(root);
    }

    private View cell(String name, View reuse) {
        LinearLayout box;
        ImageView ic;
        TextView tv;
        if (reuse instanceof LinearLayout) {
            box = (LinearLayout) reuse;
            ic = (ImageView) box.getChildAt(0);
            tv = (TextView) box.getChildAt(1);
        } else {
            box = Ui.column(this);
            box.setGravity(Gravity.CENTER_HORIZONTAL);
            Ui.pad(box, 4, 12, 4, 12);
            ic = new ImageView(this);
            box.addView(ic, Ui.dp(this, 40), Ui.dp(this, 40));
            tv = Ui.text(this, "", 11, Ui.mu(this));
            tv.setGravity(Gravity.CENTER);
            tv.setMaxLines(2);
            tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
            tp.topMargin = Ui.dp(this, 5);
            box.addView(tv, tp);
        }
        tv.setText(name);
        int px = Ui.dp(this, 40);
        int col = Ui.tx(this);
        String d = IconLib.pathData(name);
        ic.setImageBitmap(null);
        if (d != null) Ui.image(ic, "mdi:" + name + ":" + px + ":" + col, () -> IconLib.render(d, px, col));
        return box;
    }

    // ---- dışa aktar ----

    private void exportDialog(String name) {
        String d = IconLib.pathData(name);
        if (d == null) return;
        boolean dk = Ui.dark(this);
        int tint = Ui.themeTint(this);

        LinearLayout box = Ui.column(this);
        Ui.pad(box, 22, 10, 22, 4);

        // büyük önizleme
        ImageView prev = new ImageView(this);
        int pv = Ui.dp(this, 72);
        Ui.image(prev, "mdiBig:" + name + ":" + Ui.tx(this), () -> IconLib.render(d, pv, Ui.tx(this)));
        LinearLayout.LayoutParams pvp = new LinearLayout.LayoutParams(pv, pv);
        pvp.gravity = Gravity.CENTER_HORIZONTAL;
        pvp.bottomMargin = Ui.dp(this, 8);
        box.addView(prev, pvp);

        final EditText nameF = labeled(box, "İkon adı", name);
        LinearLayout sizeRow = Ui.row(this);
        final EditText wF = sized(sizeRow, "Genişlik (px)", "96");
        final EditText hF = sized(sizeRow, "Yükseklik (px)", "96");
        box.addView(sizeRow);

        final int[] color = { 0xff000000 };
        final boolean[] tintOn = { false };
        LinearLayout colorRow = Ui.row(this);
        colorRow.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(colorRow, 0, 10, 0, 0);
        final TextView swatch = Ui.text(this, "#FF000000", 14, Ui.tx(this));
        GradientDrawable sw = Ui.round(dk ? 0xff20282e : 0xffeef0f3, Ui.dp(this, 8));
        sw.setStroke(Ui.dp(this, 1), Ui.line(this));
        swatch.setBackground(sw);
        Ui.pad(swatch, 12, 10, 12, 10);
        Ui.ripple(swatch);
        swatch.setOnClickListener(v -> ColorPick.show(this, color[0], picked -> {
            color[0] = picked; tintOn[0] = true;
            swatch.setText(String.format("#%08X", picked));
        }));
        colorRow.addView(swatch, new LinearLayout.LayoutParams(0, -2, 1));
        CheckBox useTint = new CheckBox(this);
        useTint.setText("Renk kullan");
        useTint.setTextColor(Ui.tx(this));
        useTint.setOnCheckedChangeListener((b, on) -> tintOn[0] = on);
        colorRow.addView(useTint);
        box.addView(colorRow);

        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "MaterialIcons");
        final EditText pathF = labeled(box, "Dışa aktarma klasörü", dir.getAbsolutePath());

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("Dışa aktar").setView(sv).create();
        dlg.show();

        // alt düğmeler
        LinearLayout btns = Ui.row(this);
        Ui.pad(btns, 0, 14, 0, 10);
        btns.addView(tbtn("SVG kopyala", false, tint, () -> {
            int c = tintOn[0] ? color[0] : 0xff000000;
            Ui.copy(this, "SVG", IconLib.svg(d, c));
            Ui.toast(this, "SVG kopyalandı");
        }), gap(1));
        btns.addView(tbtn("Vektör", false, tint, () -> {
            int c = tintOn[0] ? color[0] : 0xff000000;
            File f = write(pathF, nameF, ".xml", IconLib.vectorXml(d, intv(wF, 96) / density(), intv(hF, 96) / density(), c));
            done(f, dlg);
        }), gap(1));
        btns.addView(tbtn("PNG", true, tint, () -> {
            int c = tintOn[0] ? color[0] : 0xff000000;
            File f = exportPng(pathF, nameF, d, intv(wF, 96), intv(hF, 96), c);
            done(f, dlg);
        }), gap(0));
        box.addView(btns);
    }

    private void done(File f, AlertDialog dlg) {
        if (f == null) { Ui.toast(this, "Yazılamadı"); return; }
        dlg.dismiss();
        Ui.message(this, "Kaydedildi", f.getAbsolutePath());
    }

    private File exportPng(EditText pathF, EditText nameF, String d, int w, int h, int color) {
        try {
            int size = Math.max(w, h);
            if (size < 1) size = 96;
            Bitmap b = IconLib.render(d, size, color);
            File dir = new File(pathF.getText().toString().trim());
            dir.mkdirs();
            File f = unique(dir, safe(nameF), ".png");
            try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
            return f;
        } catch (Exception e) { return null; }
    }

    private File write(EditText pathF, EditText nameF, String ext, String content) {
        try {
            File dir = new File(pathF.getText().toString().trim());
            dir.mkdirs();
            File f = unique(dir, safe(nameF), ext);
            try (FileOutputStream o = new FileOutputStream(f)) { o.write(content.getBytes("UTF-8")); }
            return f;
        } catch (Exception e) { return null; }
    }

    private static File unique(File dir, String base, String ext) {
        File f = new File(dir, base + ext);
        int n = 1;
        while (f.exists()) f = new File(dir, base + "-" + (n++) + ext);
        return f;
    }

    private String safe(EditText e) {
        String s = e.getText().toString().trim().replaceAll("[\\\\/:*?\"<>|]", "_");
        return s.isEmpty() ? "icon" : s;
    }

    private int density() { int d = Math.round(getResources().getDisplayMetrics().density); return d < 1 ? 1 : d; }
    private static int intv(EditText e, int def) { try { return Integer.parseInt(e.getText().toString().trim()); } catch (Exception x) { return def; } }

    // ---- küçük UI yardımcıları ----

    private EditText labeled(LinearLayout box, String label, String value) {
        TextView t = Ui.text(this, label, 11, Ui.themeTint(this));
        Ui.pad(t, 2, 12, 0, 2);
        box.addView(t);
        EditText e = Ui.field(this, value, label);
        box.addView(e);
        return e;
    }

    private EditText sized(LinearLayout row, String label, String value) {
        LinearLayout c = Ui.column(this);
        TextView t = Ui.text(this, label, 11, Ui.themeTint(this));
        Ui.pad(t, 2, 12, 0, 2);
        c.addView(t);
        EditText e = Ui.field(this, value, label);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        c.addView(e);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.rightMargin = Ui.dp(this, 8);
        row.addView(c, lp);
        return e;
    }

    private LinearLayout.LayoutParams gap(int rightDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.rightMargin = Ui.dp(this, rightDp == 0 ? 0 : 6);
        return lp;
    }

    private TextView tbtn(String label, boolean filled, int color, Runnable run) {
        boolean dk = Ui.dark(this);
        int txt = filled ? (dk ? 0xff10140f : 0xffffffff) : color;
        TextView b = Ui.text(this, label, 14, txt);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setGravity(Gravity.CENTER);
        Ui.pad(b, 8, 12, 8, 12);
        GradientDrawable bg = Ui.round(filled ? color : 0x00000000, Ui.dp(this, 11));
        if (!filled) bg.setStroke(Ui.dp(this, 1), color);
        Ui.rippleOver(b, bg);
        b.setOnClickListener(v -> run.run());
        return b;
    }

    /** Başka ekranlar MDI'dan ikon seçmek için çağırır. */
    static void pick(Activity a, Consumer<String> onPick) {
        IconLib.load(a);
        List<String> list = IconLib.names;
        Ui.list(a, "İkon seç", list, i -> onPick.accept(list.get(i)));
    }
}
