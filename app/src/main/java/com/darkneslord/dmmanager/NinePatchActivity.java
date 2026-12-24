package com.darkneslord.dmmanager;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;

/** Basit 9-patch düzenleyici: kenar piksellerine dokunarak esneme (üst/sol) ve içerik (sağ/alt) işaretleri koyar. */
public class NinePatchActivity extends BaseActivity {
    @Override protected void onCreate(Bundle st) {
        super.onCreate(st);
        String path = getIntent().getStringExtra("path");
        Bitmap src = null;
        try { src = BitmapFactory.decodeFile(path); } catch (Exception ignore) { }
        if (src == null) { Ui.toast(this, "Resim okunamadı"); finish(); return; }
        boolean hasBorder = new File(path).getName().toLowerCase().contains(".9.");

        LinearLayout root = Ui.column(this);
        LinearLayout head = header("9-patch · " + new File(path).getName());
        TextView save = Ui.text(this, "KAYDET", 14, Ui.accent(this));
        Ui.pad(save, 14, 10, 16, 10);
        Ui.ripple(save);
        head.addView(save);

        NineView view = new NineView(this, src, hasBorder);
        ScrollView sv = new ScrollView(this);
        sv.addView(view);
        root.addView(head);
        TextView hint = Ui.text(this, "Üst/sol kenar = esneyen bölge · sağ/alt kenar = içerik kutusu. Kenar hücresine dokun.", 12, Ui.mu(this));
        Ui.pad(hint, 14, 8, 14, 8);
        root.addView(hint);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        File srcFile = new File(path);
        String base = srcFile.getName().replaceAll("(?i)\\.9\\.png$", "").replaceAll("(?i)\\.png$", "");
        File out = new File(srcFile.getParentFile(), base + ".9.png");
        save.setOnClickListener(x -> Ui.confirm(this, "Kaydet", out.getName() + " olarak kaydedilsin mi?", "Kaydet", () -> {
            try (FileOutputStream fo = new FileOutputStream(out)) {
                view.result().compress(Bitmap.CompressFormat.PNG, 100, fo);
                Ui.toast(this, "Kaydedildi: " + out.getName());
            } catch (Exception e) { Ui.message(this, "Kaydedilemedi", Ui.error(e)); }
        }));
    }

    /** Kenarları düzenlenebilir 9-patch tuvali. */
    static class NineView extends View {
        private final Bitmap bmp;
        private final int w, h;
        private float cell;
        private final Paint img = new Paint();
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int lastX = -1, lastY = -1;

        NineView(Context c, Bitmap src, boolean hasBorder) {
            super(c);
            if (hasBorder) {
                bmp = src.copy(Bitmap.Config.ARGB_8888, true);
            } else {
                bmp = Bitmap.createBitmap(src.getWidth() + 2, src.getHeight() + 2, Bitmap.Config.ARGB_8888);
                new Canvas(bmp).drawBitmap(src, 1, 1, null);
            }
            w = bmp.getWidth();
            h = bmp.getHeight();
            img.setFilterBitmap(false);
            edge.setStyle(Paint.Style.STROKE);
            edge.setColor(Ui.dark(c) ? 0x44ffffff : 0x33000000);
            edge.setStrokeWidth(1f);
            mark.setColor(0xff000000);
        }

        Bitmap result() { return bmp; }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int width = MeasureSpec.getSize(wSpec);
            if (width <= 0) width = w;
            cell = width / (float) w;
            setMeasuredDimension(width, Math.round(cell * h));
        }

        private boolean editable(int sx, int sy) {
            boolean topBottom = (sy == 0 || sy == h - 1) && sx > 0 && sx < w - 1;
            boolean leftRight = (sx == 0 || sx == w - 1) && sy > 0 && sy < h - 1;
            return topBottom || leftRight;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getAction();
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
                getParent().requestDisallowInterceptTouchEvent(true);
                int sx = (int) (e.getX() / cell), sy = (int) (e.getY() / cell);
                if (sx < 0 || sy < 0 || sx >= w || sy >= h) return true;
                if ((sx != lastX || sy != lastY) && editable(sx, sy)) {
                    int cur = bmp.getPixel(sx, sy);
                    boolean black = (cur >>> 24) > 0x7f && (cur & 0xffffff) == 0;
                    bmp.setPixel(sx, sy, black ? 0x00000000 : 0xff000000);
                    lastX = sx; lastY = sy;
                    invalidate();
                }
                return true;
            }
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { lastX = lastY = -1; }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            c.drawBitmap(bmp, null, new RectF(0, 0, w * cell, h * cell), img);
            // kenar hücrelerini belirginleştir + siyah işaretleri büyük çiz
            for (int sx = 0; sx < w; sx++) {
                for (int sy = 0; sy < h; sy++) {
                    if (!editable(sx, sy)) continue;
                    float l = sx * cell, t = sy * cell;
                    int px = bmp.getPixel(sx, sy);
                    boolean black = (px >>> 24) > 0x7f && (px & 0xffffff) == 0;
                    if (black) c.drawRect(l, t, l + cell, t + cell, mark);
                    else c.drawRect(l + 0.5f, t + 0.5f, l + cell - 0.5f, t + cell - 0.5f, edge);
                }
            }
        }
    }
}
