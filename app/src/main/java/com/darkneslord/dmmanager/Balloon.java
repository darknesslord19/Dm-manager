package com.darkneslord.dmmanager;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Liste en üstteyken aşağı çekilince panelin tepesinden hafifçe sarkan "jöle".
 * İçinde gösterge yoktur; yenilendiğini listenin kısa solup canlanması belli eder.
 */
final class Balloon extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final int max, trigger;
    private float depth, touchX = 0.5f;
    private ValueAnimator anim;

    Balloon(Context c) {
        super(c);
        fill.setColor(Ui.bar(c));
        max = Ui.dp(c, 46);     // az sarkar
        trigger = Ui.dp(c, 34);
    }

    /** distance: parmağın aşağı çekildiği yol; x: parmağın yatay yeri. */
    void pull(float distance, float x) {
        if (anim != null) anim.cancel();
        float d = Math.max(0, distance);
        // Sönümlü: ne kadar çekersen o kadar yavaşlar, en çok max'a yaklaşır.
        depth = max * (1 - (float) Math.exp(-d / (max * 1.8f)));
        touchX = getWidth() == 0 ? 0.5f : Math.max(0.3f, Math.min(0.7f, x / getWidth()));
        invalidate();
    }

    boolean full() { return depth >= trigger; }

    void release() {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(depth, 0);
        anim.setDuration(220);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> { depth = (float) a.getAnimatedValue(); invalidate(); });
        anim.start();
    }

    @Override protected void onDraw(Canvas c) {
        if (depth <= 0.5f) return;
        int w = getWidth();
        shape.reset();
        shape.moveTo(0, 0);
        shape.cubicTo(w * 0.24f, 0, w * touchX - w * 0.14f, depth, w * touchX, depth);
        shape.cubicTo(w * touchX + w * 0.14f, depth, w * 0.76f, 0, w, 0);
        shape.close();
        c.drawPath(shape, fill);
    }
}
