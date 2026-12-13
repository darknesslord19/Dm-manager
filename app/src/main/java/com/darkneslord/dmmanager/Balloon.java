package com.darkneslord.dmmanager;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Liste en üstteyken aşağı çekilince panelin tepesinden sarkan "balon". */
final class Balloon extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private float depth, touchX = 0.5f;
    private ValueAnimator back;

    Balloon(Context c) {
        super(c);
        paint.setColor(Ui.bar(c));
    }

    /** distance: parmağın aşağı çekildiği yol; x: parmağın yatay yeri. */
    void pull(float distance, float x) {
        if (back != null) back.cancel();
        depth = Math.min(distance / 2, Ui.dp(getContext(), 64));
        touchX = getWidth() == 0 ? 0.5f : Math.max(0.2f, Math.min(0.8f, x / getWidth()));
        invalidate();
    }

    /** Yenilemeye yetecek kadar çekildi mi? */
    boolean full() { return depth >= Ui.dp(getContext(), 48); }

    void release() {
        back = ValueAnimator.ofFloat(depth, 0);
        back.setDuration(220);
        back.addUpdateListener(a -> {
            depth = (float) a.getAnimatedValue();
            invalidate();
        });
        back.start();
    }

    @Override protected void onDraw(Canvas c) {
        if (depth <= 0) return;
        shape.reset();
        shape.moveTo(0, 0);
        shape.quadTo(getWidth() * touchX, depth * 2, getWidth(), 0);
        shape.close();
        c.drawPath(shape, paint);
    }
}
