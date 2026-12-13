package com.darkneslord.dmmanager;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Seçili pencerenin kenarlarından içeri doğru düşen gölge. */
final class Shadow extends Drawable {
    private final Paint paint = new Paint();
    private final int size, from;

    Shadow(int size, boolean dark) {
        this.size = size;
        from = dark ? 0x99000000 : 0x4d000000;
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        side(c, b.left, b.top, b.left + size, b.bottom, b.left, 0, b.left + size, 0);
        side(c, b.right - size, b.top, b.right, b.bottom, b.right, 0, b.right - size, 0);
        side(c, b.left, b.top, b.right, b.top + size, 0, b.top, 0, b.top + size);
        side(c, b.left, b.bottom - size, b.right, b.bottom, 0, b.bottom, 0, b.bottom - size);
    }

    /** x0,y0 koyu kenar; x1,y1 saydam taraf. */
    private void side(Canvas c, int l, int t, int r, int b, int x0, int y0, int x1, int y1) {
        paint.setShader(new LinearGradient(x0, y0, x1, y1,
                new int[]{from, from >>> 2 & 0xff000000, 0}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(l, t, r, b, paint);
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
