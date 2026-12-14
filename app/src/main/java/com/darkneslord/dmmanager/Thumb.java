package com.darkneslord.dmmanager;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/**
 * Orijinaldeki gibi kaydırma tutamacı: şerit yok, kayarken görünür, yalnız tutamaçtan sürüklenir.
 * Konumlar 0..1 arasında bir oranla anlatılır.
 */
final class Thumb {
    interface Target { void scrollTo(float fraction); }

    private final View view;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float width, height, grabSide, grabExtra;
    private float fraction, grab;
    private long shownUntil;
    private int last = Integer.MIN_VALUE;
    private boolean dragging;

    Thumb(View view) {
        this.view = view;
        Context c = view.getContext();
        width = Ui.dp(c, 8);
        height = Ui.dp(c, 48);
        grabSide = Ui.dp(c, 28);
        grabExtra = Ui.dp(c, 12);
        paint.setColor(Ui.dark(c) ? 0xff808080 : 0xff9e9e9e);
    }

    private boolean visible() { return dragging || SystemClock.uptimeMillis() < shownUntil; }

    /** offset/range/extent: görünümün kaydırma ölçüleri; top: görünümün kendi kaydırması. */
    void draw(Canvas canvas, int offset, int range, int extent, int left, int top) {
        if (extent <= 0 || range < extent * 3L / 2) { shownUntil = 0; return; }
        if (!dragging) fraction = Math.max(0, Math.min(1, offset / (float) (range - extent)));
        if (offset != last) {
            if (last != Integer.MIN_VALUE) {
                shownUntil = SystemClock.uptimeMillis() + 1500;
                view.postInvalidateDelayed(1520);
            }
            last = offset;
        }
        if (!visible()) return;
        float y = top + fraction * (view.getHeight() - height), x = left + view.getWidth() - width - 1;
        canvas.drawRoundRect(x, y, x + width, y + height, width / 2, width / 2, paint);
    }

    /** Dokunuş tutamaca aitse true. */
    boolean touch(MotionEvent e, Target target) {
        float y = e.getY();
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            float thumb = fraction * (view.getHeight() - height);
            // fraction==0 iken tutamaç da en üstte olur; bu bölge aşağı çekme (pull to refresh)
            // ile çakışır, o yüzden listenin en üstündeyken tutamaç tutuşu devre dışı bırakılır.
            dragging = visible() && fraction > 0 && e.getX() > view.getWidth() - grabSide && y > thumb - grabExtra && y < thumb + height + grabExtra;
            if (dragging) {
                grab = y - thumb;
                view.getParent().requestDisallowInterceptTouchEvent(true);
                view.invalidate();
            }
            return dragging;
        }
        if (!dragging) return false;
        if (action == MotionEvent.ACTION_MOVE) {
            fraction = Math.max(0, Math.min(1, (y - grab) / (view.getHeight() - height)));
            target.scrollTo(fraction);
            view.invalidate();
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            shownUntil = SystemClock.uptimeMillis() + 1500;
            view.postInvalidateDelayed(1520);
        }
        return true;
    }
}
