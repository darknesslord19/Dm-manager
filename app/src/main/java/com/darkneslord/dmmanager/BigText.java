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

/** Sanallaştırılmış, SATIR SARAN (word-wrap) metin görünümü: sadece görünen satırları çizer, satır bazlı düzenleme. */
class BigText extends View {
    interface Listener { void onLine(int line); void onLineLong(int line); }

    private String text = "";
    private int[] start = {0, 0};
    private int lineCount = 1;
    private int[] vstart = {0, 0};   // her mantıksal satırın başladığı görsel satır (sarma sonrası)
    private int totalRows = 1, cpr = 1, lastWidth = -1;
    private boolean wrapDirty = true;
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
                scrollTo(0, clamp(getScrollY() + (int) dy, maxY()));
                return true;
            }
            @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                scroller.fling(0, getScrollY(), 0, (int) -vy, 0, 0, 0, maxY());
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

    private void setTextSize(float px) {
        tp.setTextSize(px);
        np.setTextSize(px * 0.85f);
        Paint.FontMetrics fm = tp.getFontMetrics();
        lineH = (fm.descent - fm.ascent) * 1.12f;
        baseline = -fm.ascent + (lineH - (fm.descent - fm.ascent)) / 2f;
        charW = tp.measureText("m");
    }

    private int lineEnd(int i) {
        int e = start[i + 1];
        if (e > start[i] && text.charAt(e - 1) == '\n') e--;
        return e;
    }

    private void computeWrap(int width) {
        int avail = width - gutter - 2 * pad;
        cpr = Math.max(1, (int) (avail / charW));
        vstart = new int[lineCount + 1];
        int acc = 0;
        for (int i = 0; i < lineCount; i++) {
            vstart[i] = acc;
            int len = lineEnd(i) - start[i];
            acc += len <= 0 ? 1 : (len + cpr - 1) / cpr;
        }
        vstart[lineCount] = acc;
        totalRows = Math.max(1, acc);
    }

    /** Görsel satır -> mantıksal satır (vstart üzerinde ikili arama). */
    private int lineForRow(int row) {
        int lo = 0, hi = lineCount - 1, ans = 0;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (vstart[mid] <= row) { ans = mid; lo = mid + 1; } else hi = mid - 1;
        }
        return ans;
    }

    private int lineAt(float y) {
        int row = (int) ((getScrollY() + y) / lineH);
        row = Math.max(0, Math.min(totalRows - 1, row));
        return lineForRow(row);
    }

    void setData(String t) {
        text = t == null ? "" : t;
        int n = 1;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') n++;
        start = new int[n + 1];
        int k = 1;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') start[k++] = i + 1;
        start[k] = text.length();
        lineCount = n;
        if (sel >= lineCount) sel = lineCount - 1;
        gutter = (int) np.measureText(String.valueOf(lineCount)) + 2 * pad;
        wrapDirty = true;
        requestLayout();
        invalidate();
    }

    // ---- düzenleme ----
    String fullText() { return text; }
    int lineCount() { return lineCount; }
    int selected() { return sel; }

    String lineText(int i) {
        if (i < 0 || i >= lineCount) return "";
        return text.substring(start[i], lineEnd(i));
    }

    void replaceLine(int i, String s) {
        int st = start[i], e = start[i + 1];
        boolean nl = e > st && text.charAt(e - 1) == '\n';
        setData(text.substring(0, st) + s.replace("\n", " ") + (nl ? "\n" : "") + text.substring(e));
        sel = i;
    }

    void deleteLine(int i) {
        setData(text.substring(0, start[i]) + text.substring(start[i + 1]));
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
        int y = clamp((int) (vstart[i] * lineH - getHeight() / 2f + lineH), maxY());
        scrollTo(0, y);
        invalidate();
    }

    private int maxY() { return Math.max(0, (int) (totalRows * lineH + 2 * pad - getHeight())); }
    private static int clamp(int v, int max) { return v < 0 ? 0 : Math.min(v, max); }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int width = MeasureSpec.getSize(wSpec);
        if (width <= 0) width = lastWidth > 0 ? lastWidth : 1080;
        if (width != lastWidth || wrapDirty) { lastWidth = width; computeWrap(width); wrapDirty = false; }
        // Görünüm, kendisine verilen yüksekliği (viewport) kullanır; içerik sanal olarak kaydırılır.
        int height = MeasureSpec.getMode(hSpec) == MeasureSpec.UNSPECIFIED
                ? (int) (totalRows * lineH + 2 * pad) : MeasureSpec.getSize(hSpec);
        setMeasuredDimension(width, height);
    }

    @Override public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(0, clamp(scroller.getCurrY(), maxY()));
            postInvalidateOnAnimation();
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        getParent().requestDisallowInterceptTouchEvent(true);
        return gd.onTouchEvent(e) || super.onTouchEvent(e);
    }

    @Override protected void onDraw(Canvas c) {
        if (wrapDirty && getWidth() > 0) { computeWrap(getWidth()); wrapDirty = false; }
        int sy = getScrollY(), h = getHeight(), w = getWidth();
        int firstRow = Math.max(0, (int) (sy / lineH) - 1);
        int lastRow = Math.min(totalRows - 1, (int) ((sy + h) / lineH) + 1);
        float gx = gutter + pad;
        for (int r = firstRow; r <= lastRow; r++) {
            int line = lineForRow(r);
            int wrapIdx = r - vstart[line];
            if (line == sel) c.drawRect(0, r * lineH + pad, w, (r + 1) * lineH + pad, hl);
            int ls = start[line], le = lineEnd(line);
            int from = ls + wrapIdx * cpr;
            int to = Math.min(le, from + cpr);
            float y = r * lineH + baseline + pad;
            if (to > from) c.drawText(text, from, to, gx, y, tp);
        }
        // satır numarası oluğu (yalnız her mantıksal satırın ilk sarma satırında)
        c.drawRect(0, sy, gutter, sy + h, bg);
        for (int r = firstRow; r <= lastRow; r++) {
            int line = lineForRow(r);
            if (r != vstart[line]) continue;
            float y = r * lineH + baseline + pad;
            c.drawText(String.valueOf(line + 1), gutter - pad, y, np);
        }
    }
}
