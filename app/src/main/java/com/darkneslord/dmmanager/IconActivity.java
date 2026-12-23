package com.darkneslord.dmmanager;

import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Simge çıkar: yüklü bir uygulamanın ya da bir APK'nın simgesini PNG olarak kaydeder.
 * Kare, yuvarlak ve (varsa) tek renk (monochrome) biçimlerini verir.
 * Fikir: Lemkinator/GetIcon ve Yanndroid/GetIcon (Apache-2.0); kod bu projeye yeniden yazıldı.
 */
public class IconActivity extends BaseActivity {

    private final List<Engine.App> all = new ArrayList<>(), shown = new ArrayList<>();
    private String query = "";
    private BaseAdapter adapter;
    private int[] SIZES = {192, 256, 512, 1024};

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.bg(this));
        LinearLayout h = header("Simge çıkar");
        action(h, R.drawable.i_search, "Ara", () -> Ui.ask(this, "Uygulama ara", query, v -> { query = v; filter(); }));
        root.addView(h);

        // Bir APK yolu ile açıldıysa doğrudan onun simgesini göster.
        String apk = getIntent().getStringExtra("apk");
        if (apk != null) {
            PackageManager pm = getPackageManager();
            PackageInfo pi = pm.getPackageArchiveInfo(apk, 0);
            if (pi != null && pi.applicationInfo != null) {
                pi.applicationInfo.sourceDir = pi.applicationInfo.publicSourceDir = apk;
                setContentView(root);
                preview(String.valueOf(pi.applicationInfo.loadLabel(pm)), pi.packageName, pi.applicationInfo.loadIcon(pm));
                return;
            }
            Ui.toast(this, "APK okunamadı");
        }

        ListView list = new ListView(this);
        list.setDivider(null);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup p) { return row(shown.get(i), v); }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> {
            Engine.App a = shown.get(i);
            Drawable d;
            try { d = getPackageManager().getApplicationIcon(a.pkg); } catch (Exception e) { Ui.toast(this, "Simge alınamadı"); return; }
            preview(a.name, a.pkg, d);
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        Ui.task(this, () -> {
            List<Engine.App> apps = Engine.apps(this);
            Collections.sort(apps, (x, y) -> x.name.compareToIgnoreCase(y.name));
            return apps;
        }, apps -> {
            if (apps != null) { all.clear(); all.addAll(apps); filter(); }
        });
    }

    private void filter() {
        shown.clear();
        String q = query.toLowerCase(Locale.ROOT);
        for (Engine.App a : all)
            if (q.isEmpty() || a.name.toLowerCase(Locale.ROOT).contains(q) || a.pkg.toLowerCase(Locale.ROOT).contains(q)) shown.add(a);
        adapter.notifyDataSetChanged();
    }

    private View row(Engine.App a, View v) {
        LinearLayout r = v instanceof LinearLayout ? (LinearLayout) v : null;
        if (r == null) {
            r = Ui.row(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            Ui.pad(r, 16, 10, 16, 10);
            ImageView ic = new ImageView(this);
            r.addView(ic, Ui.dp(this, 44), Ui.dp(this, 44));
            LinearLayout col = Ui.column(this);
            Ui.pad(col, 14, 0, 0, 0);
            col.addView(Ui.text(this, "", 16, Ui.tx(this)));
            col.addView(Ui.text(this, "", 12, Ui.mu(this)));
            r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        }
        ImageView ic = (ImageView) r.getChildAt(0);
        LinearLayout col = (LinearLayout) r.getChildAt(1);
        ((TextView) col.getChildAt(0)).setText(a.name);
        ((TextView) col.getChildAt(1)).setText(a.pkg);
        Ui.image(ic, "icon:" + a.pkg, () -> Ui.bitmap(getPackageManager().getApplicationIcon(a.pkg), Ui.dp(this, 44)));
        return r;
    }

    // ---- önizleme ve kaydetme ----

    private int variant, sizeIdx = 2;

    private void preview(String label, String pkg, Drawable icon) {
        LinearLayout box = Ui.column(this);
        Ui.pad(box, 20, 12, 20, 4);

        ImageView big = new ImageView(this);
        int side = Ui.dp(this, 160);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(side, side);
        blp.gravity = Gravity.CENTER;
        blp.bottomMargin = Ui.dp(this, 12);
        box.addView(big, blp);

        boolean mono = Build.VERSION.SDK_INT >= 33 && icon instanceof AdaptiveIconDrawable && ((AdaptiveIconDrawable) icon).getMonochrome() != null;
        List<String> labels = new ArrayList<>();
        labels.add("Kare");
        labels.add("Yuvarlak");
        if (mono) labels.add("Tek renk");

        LinearLayout tabs = Ui.row(this);
        TextView[] tv = new TextView[labels.size()];
        Runnable[] draw = new Runnable[1];
        for (int i = 0; i < labels.size(); i++) {
            int k = i;
            TextView t = Ui.text(this, labels.get(i), 14, Ui.tx(this));
            t.setGravity(Gravity.CENTER);
            Ui.pad(t, 10, 8, 10, 8);
            t.setOnClickListener(v -> { variant = k; draw[0].run(); });
            tv[i] = t;
            tabs.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        box.addView(tabs);

        TextView sizeRow = Ui.text(this, "", 14, Ui.accent(this));
        sizeRow.setGravity(Gravity.CENTER);
        Ui.pad(sizeRow, 10, 10, 10, 6);
        Ui.ripple(sizeRow);
        sizeRow.setOnClickListener(v -> { sizeIdx = (sizeIdx + 1) % SIZES.length; draw[0].run(); });
        box.addView(sizeRow);

        draw[0] = () -> {
            for (int i = 0; i < tv.length; i++) {
                boolean on = i == variant;
                tv[i].setTextColor(on ? Ui.accent(this) : Ui.mu(this));
                tv[i].setTypeface(null, on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            }
            sizeRow.setText("Boyut: " + SIZES[sizeIdx] + " px  (değiştirmek için dokun)");
            big.setImageBitmap(render(icon, Ui.dp(this, 160), variant, mono));
        };
        draw[0].run();

        new android.app.AlertDialog.Builder(this)
                .setTitle(label)
                .setView(box)
                .setNegativeButton("Kapat", null)
                .setNeutralButton("Paylaş", (d, w) -> saveAndShare(label, pkg, icon, mono, true))
                .setPositiveButton("Kaydet", (d, w) -> saveAndShare(label, pkg, icon, mono, false))
                .show();
    }

    private Bitmap render(Drawable d, int size, int variant, boolean monoAvailable) {
        if (variant == 2 && monoAvailable) {
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawColor(0xff1565c0);
            Drawable m = ((AdaptiveIconDrawable) d).getMonochrome().mutate();
            m.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
            int pad = size / 6;
            m.setBounds(pad, pad, size - pad, size - pad);
            m.draw(c);
            return b;
        }
        Bitmap full = Ui.bitmap(d, size);
        if (variant == 1) {
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            Path p = new Path();
            p.addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW);
            c.clipPath(p);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(full, 0, 0, paint);
            return b;
        }
        return full;
    }

    private void saveAndShare(String label, String pkg, Drawable icon, boolean mono, boolean share) {
        Ui.task(this, () -> {
            File dir = new File(android.os.Environment.getExternalStorageDirectory(), "DMManager/Icons");
            dir.mkdirs();
            String clean = label.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
            if (clean.isEmpty()) clean = pkg;
            String suffix = variant == 1 ? "_yuvarlak" : variant == 2 ? "_tekrenk" : "";
            File out = Engine.unique(dir, clean + suffix + "_" + SIZES[sizeIdx] + ".png");
            Bitmap b = render(icon, SIZES[sizeIdx], variant, mono);
            try (FileOutputStream os = new FileOutputStream(out)) { b.compress(Bitmap.CompressFormat.PNG, 100, os); }
            return out;
        }, out -> {
            if (out == null) { Ui.toast(this, "Kaydedilemedi"); return; }
            if (share) {
                Uri u = FileShare.share(out);
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("image/png")
                        .putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Simgeyi paylaş"));
            } else {
                Ui.message(this, "Kaydedildi", out.getPath());
            }
        });
    }
}
