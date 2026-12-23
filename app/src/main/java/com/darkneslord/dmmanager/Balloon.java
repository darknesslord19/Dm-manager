package com.darkneslord.dmmanager;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

/**
 * Liste en üstteyken aşağı çekilince panelin tepesinden sarkan "jöle" yenileme balonu.
 * Çekme sönümlüdür (aşırı uzamaz), eşiğe gelince ok yukarı döner, bırakınca kısa bir
 * spinner dönüp gerçek yenileme yapılır.
 */
final class Balloon extends View {
    private static final int IDLE = 0, PULLING = 1, REFRESHING = 2;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final RectF arc = new RectF();

    private final int max, trigger, headH, rad;
    private float depth, touchX = 0.5f, progress, spin;
    private int state = IDLE;
    private long shownAt;
    private ValueAnimator anim, spinner;

    Balloon(Context c) {
        super(c);
        fill.setColor(Ui.bar(c));
        int on = Ui.onBar(c);
        ink.setColor(on);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(Ui.dp(c, 2));
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
        label.setColor(on);
        label.setTextSize(Ui.dp(c, 11));
        label.setTextAlign(Paint.Align.CENTER);
        max = Ui.dp(c, 92);
        trigger = Ui.dp(c, 58);
        headH = Ui.dp(c, 48);
        rad = Ui.dp(c, 9);
    }

    /** distance: parmağın aşağı çekildiği yol; x: parmağın yatay yeri. */
    void pull(float distance, float x) {
        if (state == REFRESHING) return;
        if (anim != null) anim.cancel();
        state = PULLING;
        float d = Math.max(0, distance);
        // Sönümlü: ne kadar çekersen o kadar yavaşlar, en çok max'a yaklaşır (sünmez).
        depth = max * (1 - (float) Math.exp(-d / (max * 1.7f)));
        progress = Math.min(1f, depth / trigger);
        touchX = getWidth() == 0 ? 0.5f : Math.max(0.25f, Math.min(0.75f, x / getWidth()));
        invalidate();
    }

    /** Yenilemeye yetecek kadar çekildi mi? */
    boolean full() { return depth >= trigger; }

    /** Bırakıldı: eşiği geçmediyse geri toplanır. */
    void release() {
        if (state == REFRESHING) return;
        state = IDLE;
        animateTo(0, null);
    }

    /** Eşik geçildi: başlığı açık tut ve spinner döndür. */
    void startRefresh() {
        state = REFRESHING;
        shownAt = System.currentTimeMillis();
        animateTo(headH, null);
        if (spinner != null) spinner.cancel();
        spinner = ValueAnimator.ofFloat(0, 360);
        spinner.setDuration(650);
        spinner.setRepeatCount(ValueAnimator.INFINITE);
        spinner.setInterpolator(new LinearInterpolator());
        spinner.addUpdateListener(a -> { spin = (float) a.getAnimatedValue(); invalidate(); });
        spinner.start();
    }

    /** Yenileme bitti: spinner en az 450 ms göründükten sonra geri toplanır. */
    void finishRefresh() {
        long wait = Math.max(0, 450 - (System.currentTimeMillis() - shownAt));
        postDelayed(() -> {
            if (spinner != null) spinner.cancel();
            state = IDLE;
            animateTo(0, null);
        }, wait);
    }

    private void animateTo(float target, Runnable end) {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(depth, target);
        anim.setDuration(240);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> { depth = (float) a.getAnimatedValue(); invalidate(); });
        if (end != null) anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) { end.run(); }
        });
        anim.start();
    }

    @Override protected void onDraw(Canvas c) {
        if (depth <= 0.5f) return;
        int w = getWidth();
        // Jöle: tepe noktası depth'te; pürüzsüz eğri, sünme yok.
        shape.reset();
        shape.moveTo(0, 0);
        shape.cubicTo(w * 0.22f, 0, w * touchX - w * 0.14f, depth, w * touchX, depth);
        shape.cubicTo(w * touchX + w * 0.14f, depth, w * 0.78f, 0, w, 0);
        shape.close();
        c.drawPath(shape, fill);

        float cx = w * touchX, cy = depth * 0.62f;
        c.save();
        c.translate(cx, cy);
        if (state == REFRESHING) {
            c.rotate(spin);
            arc.set(-rad, -rad, rad, rad);
            c.drawArc(arc, 0, 270, false, ink);
            c.drawLine(rad, 0, rad - Ui.dp(getContext(), 3), -Ui.dp(getContext(), 4), ink);
        } else {
            // Ok: aşağı bakar; eşikte yukarı döner.
            c.rotate(progress * 180);
            c.drawLine(0, -rad, 0, rad, ink);
            c.drawLine(0, rad, -rad * 0.62f, rad * 0.38f, ink);
            c.drawLine(0, rad, rad * 0.62f, rad * 0.38f, ink);
        }
        c.restore();

        // Yazı: yeterince sarktıysa göster.
        if (depth > trigger * 0.5f) {
            String t = state == REFRESHING ? "Yenileniyor…" : full() ? "Bırak, yenile" : "Yenile";
            float ty = cy + rad + Ui.dp(getContext(), 15);
            if (ty < depth + Ui.dp(getContext(), 18)) c.drawText(t, cx, ty, label);
        }
    }
}
