package com.darkneslord.dmmanager;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.DisplayMetrics;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.widget.OverScroller;

/** Sanallaştırılmış salt-okunur metin görüntüleyici: sadece görünen satırları çizer, dev dosyalar anında açılır. */
class BigText extends View {
    private String text = "";
    private int[] start = {0, 0};
    private int lineCount = 1, maxChars = 1;
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG), np = new Paint(Paint.ANTI_ALIAS_FLAG), bg = new Paint();
    private float lineH, baseline, charW;
    private int gutter, pad;
    private final OverScroller scroller;
    private final GestureDetector gd;

    BigText(Context c) {
        super(c);
        boolean dark = Ui.dark(c);
        scroller = new OverScroller(c);
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        pad = (int) (8 * dm.density);
        tp.setTypeface(Typeface.MONOSPACE);
        tp.setColor(dark ? 0xffd4d4d4 : 0xff111111);
        np.setTypeface(Typeface.MONOSPACE);
        np.setColor(dark ? 0xff7a7a7a : 0xff9a9a9a);
        np.setTextAlign(Paint.Align.RIGHT);
        bg.setColor(dark ? 0xff1b1b1b : 0xfff3f3f3);
        setTextSize(15 * dm.scaledDensity);
        setFocusable(true);
        setVerticalScrollBarEnabled(true);
        gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { scroller.forceFinished(true); return true; }
            @Override public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                scrollTo(clamp(getScrollX() + (int) dx, maxX()), clamp(getScrollY() + (int) dy, maxY()));
                return true;
            }
            @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                scroller.fling(getScrollX(), getScrollY(), (int) -vx, (int) -vy, 0, maxX(), 0, maxY());
                postInvalidateOnAnimation();
                return true;
            }
        });
    }

    private void setTextSize(float px) {
        tp.setTextSize(px);
        np.setTextSize(px * 0.85f);
        Paint.FontMetrics fm = tp.getFontMetrics();
        lineH = (fm.descent - fm.ascent) * 1.12f;
        baseline = -fm.ascent + (lineH - (fm.descent - fm.ascent)) / 2f;
        charW = tp.measureText("m");
    }

    void setData(String t) {
        text = t == null ? "" : t;
        int n = 1;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') n++;
        start = new int[n + 1];
        int k = 1, ls = 0, max = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') { start[k++] = i + 1; if (i - ls > max) max = i - ls; ls = i + 1; }
        }
        if (text.length() - ls > max) max = text.length() - ls;
        start[k] = text.length();
        lineCount = n;
        maxChars = Math.max(1, max);
        gutter = (int) np.measureText(String.valueOf(lineCount)) + 2 * pad;
        scrollTo(0, 0);
        requestLayout();
        invalidate();
    }

    private int maxY() { return Math.max(0, (int) (lineCount * lineH + 2 * pad - getHeight())); }
    private int maxX() { return Math.max(0, (int) (gutter + 2 * pad + maxChars * charW - getWidth())); }
    private static int clamp(int v, int max) { return v < 0 ? 0 : Math.min(v, max); }

    @Override public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(clamp(scroller.getCurrX(), maxX()), clamp(scroller.getCurrY(), maxY()));
            postInvalidateOnAnimation();
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        boolean r = gd.onTouchEvent(e);
        if (e.getAction() == MotionEvent.ACTION_DOWN) { getParent().requestDisallowInterceptTouchEvent(true); }
        return r || super.onTouchEvent(e);
    }

    @Override protected void onDraw(Canvas c) {
        int sx = getScrollX(), sy = getScrollY(), h = getHeight();
        int first = Math.max(0, (int) (sy / lineH) - 1);
        int last = Math.min(lineCount - 1, (int) ((sy + h) / lineH) + 1);
        float x = gutter + pad;
        for (int i = first; i <= last; i++) {
            int s = start[i], e = start[i + 1];
            if (e > s && text.charAt(e - 1) == '\n') e--;
            float y = i * lineH + baseline + pad;
            if (e > s) c.drawText(text, s, e, x, y, tp);
        }
        c.drawRect(sx, sy, sx + gutter, sy + h, bg); // satır numarası oluğu (yatayda sabit)
        for (int i = first; i <= last; i++) {
            float y = i * lineH + baseline + pad;
            c.drawText(String.valueOf(i + 1), sx + gutter - pad, y, np);
        }
    }

    int lines() { return lineCount; }
}
