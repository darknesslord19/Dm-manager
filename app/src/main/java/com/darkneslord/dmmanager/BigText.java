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

/** Sanallaştırılmış metin görünümü: sadece görünen satırları çizer. Satır bazlı düzenleme destekler. */
class BigText extends View {
    interface Listener { void onLine(int line); void onLineLong(int line); }

    private String text = "";
    private int[] start = {0, 0};
    private int lineCount = 1, maxChars = 1;
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG), np = new Paint(Paint.ANTI_ALIAS_FLAG), bg = new Paint(), hl = new Paint();
    private float lineH, baseline, charW;
    private int gutter, pad;
    private final OverScroller scroller;
    private final GestureDetector gd;
    private int sel = -1;
    Listener listener;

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
        hl.setColor(dark ? 0x33ffffff : 0x1a000000);
        setTextSize(15 * dm.scaledDensity);
        setFocusable(true);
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
            @Override public boolean onSingleTapUp(MotionEvent e) {
                int line = lineAt(e.getY());
                sel = line; invalidate();
                if (listener != null) listener.onLine(line);
                return true;
            }
            @Override public void onLongPress(MotionEvent e) {
                int line = lineAt(e.getY());
                sel = line; invalidate();
                if (listener != null) listener.onLineLong(line);
            }
        });
    }

    private int lineAt(float y) {
        int l = (int) ((getScrollY() + y) / lineH);
        return Math.max(0, Math.min(lineCount - 1, l));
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
        if (sel >= lineCount) sel = lineCount - 1;
        maxChars = Math.max(1, max);
        gutter = (int) np.measureText(String.valueOf(lineCount)) + 2 * pad;
        requestLayout();
        invalidate();
    }

    // ---- düzenleme ----
    String fullText() { return text; }
    int lineCount() { return lineCount; }
    int selected() { return sel; }

    String lineText(int i) {
        if (i < 0 || i >= lineCount) return "";
        int s = start[i], e = start[i + 1];
        if (e > s && text.charAt(e - 1) == '\n') e--;
        return text.substring(s, e);
    }

    void replaceLine(int i, String s) {
        int st = start[i], e = start[i + 1];
        boolean nl = e > st && text.charAt(e - 1) == '\n';
        String tail = nl ? "\n" : "";
        setData(text.substring(0, st) + s.replace("\n", " ") + tail + text.substring(e));
        sel = i;
    }

    void deleteLine(int i) {
        int st = start[i], e = start[i + 1];
        setData(text.substring(0, st) + text.substring(e));
        sel = Math.min(i, lineCount - 1);
    }

    void insertLine(int i, String s, boolean after) {
        int at = after ? start[i + 1] : start[i];
        setData(text.substring(0, at) + s.replace("\n", " ") + "\n" + text.substring(at));
        sel = after ? i + 1 : i;
    }

    int findNext(String term, int fromLine) {
        if (term == null || term.isEmpty()) return -1;
        String low = term.toLowerCase();
        for (int i = Math.max(0, fromLine); i < lineCount; i++)
            if (lineText(i).toLowerCase().contains(low)) return i;
        for (int i = 0; i < Math.max(0, fromLine) && i < lineCount; i++)
            if (lineText(i).toLowerCase().contains(low)) return i;
        return -1;
    }

    void goToLine(int i) {
        if (i < 0 || i >= lineCount) return;
        sel = i;
        int y = clamp((int) (i * lineH - getHeight() / 2f + lineH), maxY());
        scrollTo(getScrollX(), y);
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
        getParent().requestDisallowInterceptTouchEvent(true);
        return gd.onTouchEvent(e) || super.onTouchEvent(e);
    }

    @Override protected void onDraw(Canvas c) {
        int sx = getScrollX(), sy = getScrollY(), h = getHeight();
        int first = Math.max(0, (int) (sy / lineH) - 1);
        int last = Math.min(lineCount - 1, (int) ((sy + h) / lineH) + 1);
        if (sel >= first && sel <= last)
            c.drawRect(sx, sel * lineH + pad, sx + getWidth(), (sel + 1) * lineH + pad, hl);
        float x = gutter + pad;
        for (int i = first; i <= last; i++) {
            int s = start[i], e = start[i + 1];
            if (e > s && text.charAt(e - 1) == '\n') e--;
            float y = i * lineH + baseline + pad;
            if (e > s) c.drawText(text, s, e, x, y, tp);
        }
        c.drawRect(sx, sy, sx + gutter, sy + h, bg);
        for (int i = first; i <= last; i++) {
            float y = i * lineH + baseline + pad;
            c.drawText(String.valueOf(i + 1), sx + gutter - pad, y, np);
        }
    }
}
