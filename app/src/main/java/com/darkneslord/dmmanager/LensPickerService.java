/*
 * Büyüteçli renk seçici — ScreenColorPicker'dan Java'ya uyarlanmıştır.
 * https://github.com/codehasan/ScreenColorPicker
 *
 * Copyright (c) 2026 Ratul Hasan
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package com.darkneslord.dmmanager;

import android.annotation.SuppressLint;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.FrameLayout;

/**
 * İki pencere: sürüklenen hedef halkası ve yanında dolaşan dairesel büyüteç.
 * Büyüteçte ızgaralı yakın görüntü, çevresinde renk kodu ve koordinat (dokununca kopyalanır), × kapatır.
 * Büyütecin üstünde sürüklemek hedefi 10 kat yavaş (piksel piksel) kaydırır.
 */
public class LensPickerService extends Service {
    static boolean running;
    private WindowManager windows;
    private FrameLayout targetLayout, lensLayout;
    private WindowManager.LayoutParams targetParams, lensParams;
    private Target target;
    private Lens lens;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean capturing;
    private Bitmap screen;
    private int scanX, scanY, screenW, screenH;
    private static final int MIN_GAP = 50, MAX_GAP = 100, TARGET_DP = 40;
    private long delay;

    // ---- Ayarlar (DM tercihleri) ----
    static int lensDp(Context c) { return new int[]{150, 200, 250}[Ui.prefs(c).getInt("lensSize", 0)]; }
    static long delayMs(Context c) { return new long[]{25, 50, 100}[Ui.prefs(c).getInt("lensSpeed", 1)]; }
    static int range(Context c) { return Ui.prefs(c).getInt("lensRange", 0); }
    static boolean grid(Context c) { return Ui.prefs(c).getBoolean("lensGrid", true); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null || "stop".equals(intent.getAction()) || !intent.hasExtra("data")) { stopSelf(); return START_NOT_STICKY; }
        NotificationManager n = getSystemService(NotificationManager.class);
        n.createNotificationChannel(new NotificationChannel("picker", "Renk seçici", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, LensPickerService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        Notification note = new Notification.Builder(this, "picker").setSmallIcon(R.drawable.g_palette)
                .setContentTitle("Büyüteçli renk seçici açık").setContentText("Kapatmak için dokun").setContentIntent(stop).build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(32, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(32, note);
        if (projection != null) return START_NOT_STICKY;
        windows = getSystemService(WindowManager.class);
        delay = delayMs(this);
        setupWindows();
        startCapture(intent.getIntExtra("code", 0), intent.getParcelableExtra("data"));
        running = true;
        return START_NOT_STICKY;
    }

    private WindowManager.LayoutParams params() {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        return p;
    }

    private void setupWindows() {
        DisplayMetrics m = new DisplayMetrics();
        windows.getDefaultDisplay().getRealMetrics(m);
        screenW = m.widthPixels;
        screenH = m.heightPixels;
        int tSize = Ui.dp(this, TARGET_DP), mSize = Ui.dp(this, lensDp(this));

        targetLayout = new FrameLayout(this);
        target = new Target(this);
        target.setRange(range(this));
        targetLayout.addView(target, -1, -1);
        targetParams = params();
        targetParams.width = targetParams.height = tSize;
        targetParams.x = (screenW - tSize) / 2;
        targetParams.y = (screenH - tSize) / 2;

        lensLayout = new FrameLayout(this);
        lens = new Lens(this);
        lens.grid = grid(this);
        lensLayout.addView(lens, new FrameLayout.LayoutParams(mSize, mSize));
        lensParams = params();
        lensParams.x = (screenW - mSize) / 2;
        lensParams.y = targetParams.y - MIN_GAP;

        dragTarget();
        fineTune();
        windows.addView(targetLayout, targetParams);
        windows.addView(lensLayout, lensParams);
        target.post(() -> {
            updateScan();
            float r = tSize / 2f;
            reposition(targetParams.x + r, targetParams.y + r, r, mSize);
            windows.updateViewLayout(lensLayout, lensParams);
        });
    }

    @SuppressLint("ClickableViewAccessibility")
    private void dragTarget() {
        float[] touch = new float[2];
        int[] init = new int[2];
        targetLayout.setOnTouchListener((v, e) -> {
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    init[0] = targetParams.x; init[1] = targetParams.y;
                    touch[0] = e.getRawX(); touch[1] = e.getRawY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    targetParams.x = init[0] + (int) (e.getRawX() - touch[0]);
                    targetParams.y = init[1] + (int) (e.getRawY() - touch[1]);
                    boolean moved = rules();
                    windows.updateViewLayout(targetLayout, targetParams);
                    if (moved) windows.updateViewLayout(lensLayout, lensParams);
                    updateScan();
                    return true;
                default:
                    return false;
            }
        });
    }

    @SuppressLint("ClickableViewAccessibility")
    private void fineTune() {
        float[] touch = new float[2], acc = new float[2];
        lens.setOnTouchListener((v, e) -> {
            v.onTouchEvent(e);
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    touch[0] = e.getRawX(); touch[1] = e.getRawY();
                    acc[0] = acc[1] = 0;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    acc[0] += (e.getRawX() - touch[0]) * 0.1f;
                    acc[1] += (e.getRawY() - touch[1]) * 0.1f;
                    int mx = (int) acc[0], my = (int) acc[1];
                    acc[0] -= mx; acc[1] -= my;
                    targetParams.x += mx;
                    targetParams.y += my;
                    boolean moved = rules();
                    windows.updateViewLayout(targetLayout, targetParams);
                    if (moved) windows.updateViewLayout(lensLayout, lensParams);
                    updateScan();
                    touch[0] = e.getRawX(); touch[1] = e.getRawY();
                    return true;
                default:
                    return true;
            }
        });
    }

    /** Büyüteç hedeften çok uzaklaşırsa çekilir, çok yaklaşırsa uygun bir yana atlar. */
    private boolean rules() {
        int tSize = targetLayout.getWidth(), mSize = lensLayout.getWidth();
        float tx = targetParams.x + tSize / 2f, ty = targetParams.y + tSize / 2f;
        float mx = lensParams.x + mSize / 2f, my = lensParams.y + mSize / 2f;
        float dx = mx - tx, dy = my - ty;
        float tr = tSize / 2f, mr = mSize / 2f;
        float gap = (float) Math.sqrt(dx * dx + dy * dy) - tr - mr;
        int ox = lensParams.x, oy = lensParams.y;
        if (gap > MAX_GAP) {
            double angle = Math.atan2(dy, dx);
            float allowed = tr + mr + MAX_GAP;
            lensParams.x = (int) (tx + Math.cos(angle) * allowed - mr);
            lensParams.y = (int) (ty + Math.sin(angle) * allowed - mr);
        }
        if (gap < MIN_GAP) reposition(tx, ty, tr, mSize);
        return lensParams.x != ox || lensParams.y != oy;
    }

    private void reposition(float tx, float ty, float tr, int mSize) {
        float mr = mSize / 2f;
        int[][] dirs = {{-1, 0}, {0, -1}, {1, 0}, {0, 1}};
        for (int gap : new int[]{MAX_GAP, MIN_GAP}) {
            float dist = tr + gap + mr;
            for (int[] d : dirs) {
                int left, top;
                if (d[0] != 0) {
                    left = (int) (tx + d[0] * dist - mr);
                    top = Math.max(0, Math.min(screenH - mSize, (int) (ty - mr)));
                } else {
                    top = (int) (ty + d[1] * dist - mr);
                    left = Math.max(0, Math.min(screenW - mSize, (int) (tx - mr)));
                }
                if (left >= 0 && left + mSize <= screenW && top >= 0 && top + mSize <= screenH) {
                    lensParams.x = left;
                    lensParams.y = top;
                    return;
                }
            }
        }
    }

    private void updateScan() {
        int[] at = new int[2];
        target.getLocationOnScreen(at);
        scanX = at[0] + target.getWidth() / 2;
        scanY = at[1] + target.getHeight() / 2;
    }

    private void startCapture(int code, Intent data) {
        projection = getSystemService(MediaProjectionManager.class).getMediaProjection(code, data);
        projection.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() { stopSelf(); }
        }, handler);
        reader = ImageReader.newInstance(screenW, screenH, PixelFormat.RGBA_8888, 2);
        display = projection.createVirtualDisplay("DMLens", screenW, screenH, getResources().getDisplayMetrics().densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, null);
        capturing = true;
        loop();
    }

    private void loop() {
        if (!capturing) return;
        try {
            Image img = reader.acquireLatestImage();
            if (img != null) process(img);
        } catch (Exception ignored) { }
        handler.postDelayed(this::loop, delay);
    }

    private void process(Image img) {
        try {
            Image.Plane p = img.getPlanes()[0];
            int stride = p.getPixelStride(), pad = p.getRowStride() - stride * img.getWidth();
            int w = img.getWidth() + pad / stride, h = img.getHeight();
            if (screen == null || screen.getWidth() != w || screen.getHeight() != h) {
                if (screen != null) screen.recycle();
                screen = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            }
            screen.copyPixelsFromBuffer(p.getBuffer());
            int x = Math.max(0, Math.min(screen.getWidth() - 1, scanX)), y = Math.max(0, Math.min(screen.getHeight() - 1, scanY));
            String hex = String.format("#%06X", 0xFFFFFF & screen.getPixel(x, y));
            int crop = target.safeCrop();
            int cx = Math.max(0, Math.min(screen.getWidth() - crop, x - crop / 2)), cy = Math.max(0, Math.min(screen.getHeight() - crop, y - crop / 2));
            Bitmap part = Bitmap.createBitmap(screen, cx, cy, crop, crop);
            handler.post(() -> lens.update(part, hex, x, y));
        } finally {
            img.close();
        }
    }

    void copy(String label, String text) {
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(label, text));
        Ui.toast(this, label + " kopyalandı: " + text);
    }

    @Override public void onDestroy() {
        super.onDestroy();
        capturing = false;
        running = false;
        handler.removeCallbacksAndMessages(null);
        if (display != null) display.release();
        if (projection != null) projection.stop();
        if (screen != null) screen.recycle();
        screen = null;
        try { if (targetLayout != null) windows.removeView(targetLayout); } catch (Exception ignored) { }
        try { if (lensLayout != null) windows.removeView(lensLayout); } catch (Exception ignored) { }
    }

    // ---- Hedef halkası ----
    static final class Target extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float hole = 0.13f, main = 0.28f;

        Target(Context c) {
            super(c);
            if (Build.VERSION.SDK_INT >= 29) setForceDarkAllowed(false);
        }

        void setRange(int r) {
            hole = new float[]{0.13f, 0.16f, 0.19f}[r];
            main = new float[]{0.28f, 0.25f, 0.22f}[r];
            invalidate();
        }

        int safeCrop() {
            float size = Math.min(getWidth(), getHeight());
            return Math.max(8, (int) (size * hole * 2 * 0.5f));
        }

        @Override protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, size = Math.min(getWidth(), getHeight());
            float holeR = size * hole, thin = size * 0.02f, mainW = size * main, outer = size * 0.05f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0xB4A9A9A9); paint.setStrokeWidth(thin);
            c.drawCircle(cx, cy, holeR + thin / 2f, paint);
            paint.setColor(0xC8535353); paint.setStrokeWidth(mainW);
            c.drawCircle(cx, cy, holeR + thin + mainW / 2f, paint);
            paint.setColor(0xE6A9A9A9); paint.setStrokeWidth(outer);
            c.drawCircle(cx, cy, holeR + thin + mainW + outer / 2f, paint);
        }
    }

    // ---- Dairesel büyüteç ----
    final class Lens extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path(), textPath = new Path();
        private final RectF dest = new RectF(), hexHit = new RectF(), coordHit = new RectF(), closeHit = new RectF();
        private Bitmap zoom;
        private String hex = "#000000", coords = "0, 0";
        boolean grid = true;
        private float lastX, lastY;
        private boolean click;

        Lens(Context c) {
            super(c);
            if (Build.VERSION.SDK_INT >= 29) setForceDarkAllowed(false);
        }

        void update(Bitmap b, String color, int x, int y) {
            Bitmap old = zoom;
            zoom = b;
            if (old != null && old != b) old.recycle();
            hex = color;
            coords = x + ", " + y;
            invalidate();
        }

        @Override protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (zoom != null) zoom.recycle();
            zoom = null;
        }

        @Override protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, size = Math.min(getWidth(), getHeight());
            float bezel = size * 0.11f, rOuter = size / 2f * 0.96f, rInner = rOuter - bezel, rCenter = rInner + bezel / 2f;
            int color;
            try { color = Color.parseColor(hex); } catch (Exception e) { color = Color.BLACK; }
            double lum = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255;
            int textColor = lum > 0.6 ? 0xFF0F0F10 : 0xFFF2F2F4;

            c.save();
            clip.reset();
            clip.addCircle(cx, cy, rInner, Path.Direction.CW);
            c.clipPath(clip);
            c.drawColor(Color.BLACK);
            if (zoom != null && !zoom.isRecycled()) {
                paint.setFilterBitmap(false);
                float px = zoom.getWidth() > 1 ? rInner * 2 / (zoom.getWidth() - 1f) : rInner * 2;
                float total = px * zoom.getWidth(), off = zoom.getWidth() % 2 == 0 ? px / 2f : 0;
                float sx = cx - total / 2f - off, sy = cy - total / 2f - off;
                dest.set(sx, sy, sx + total, sy + total);
                c.drawBitmap(zoom, null, dest, paint);
                if (grid) {
                    paint.setStyle(Paint.Style.STROKE);
                    float gw = size * 0.005f;
                    paint.setColor(0x40000000); paint.setStrokeWidth(gw * 1.5f);
                    gridLines(c, sx, sy, px, cx, cy, rInner);
                    paint.setColor(0x80FFFFFF); paint.setStrokeWidth(gw);
                    gridLines(c, sx, sy, px, cx, cy, rInner);
                }
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(textColor);
                paint.setStrokeWidth(size * 0.01f);
                c.drawRect(cx - px / 2f, cy - px / 2f, cx + px / 2f, cy + px / 2f, paint);
            }
            c.restore();

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(bezel);
            paint.setColor(color);
            c.drawCircle(cx, cy, rCenter, paint);
            float bw = size * 0.005f, inset = bw * 0.5f;
            paint.setColor(0xFF666666); paint.setStrokeWidth(bw * 2);
            c.drawCircle(cx, cy, rInner - bw - inset, paint);
            paint.setColor(0xFF999999); paint.setStrokeWidth(bw);
            c.drawCircle(cx, cy, rInner - bw / 2f - inset, paint);
            paint.setColor(0xFF666666); paint.setStrokeWidth(bw * 2);
            c.drawCircle(cx, cy, rOuter + bw, paint);
            paint.setColor(0xFF999999); paint.setStrokeWidth(bw);
            c.drawCircle(cx, cy, rOuter + bw * 1.5f, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(textColor);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(size * 0.09f);
            textAt(c, hex, cx, cy, rCenter, 45, -145, hexHit);
            textAt(c, coords, cx, cy, rCenter, 135, -50, coordHit);
            paint.setTextSize(size * 0.16f);
            textAt(c, "×", cx, cy + bezel / 12, rCenter, -90, 90, closeHit);
        }

        private void gridLines(Canvas c, float sx, float sy, float px, float cx, float cy, float r) {
            float r2 = r * r;
            for (float x = sx + px; x < dest.right - 0.1f; x += px) {
                float dx = x - cx;
                if (dx * dx < r2) { float h = (float) Math.sqrt(r2 - dx * dx); c.drawLine(x, cy - h, x, cy + h, paint); }
            }
            for (float y = sy + px; y < dest.bottom - 0.1f; y += px) {
                float dy = y - cy;
                if (dy * dy < r2) { float h = (float) Math.sqrt(r2 - dy * dy); c.drawLine(cx - h, y, cx + h, y, paint); }
            }
        }

        private void textAt(Canvas c, String text, float cx, float cy, float r, double textDeg, double touchDeg, RectF hit) {
            textPath.reset();
            textPath.addCircle(cx, cy, r, Path.Direction.CW);
            float w = paint.measureText(text), circ = (float) (2 * Math.PI * r);
            if (w > circ) return;
            Paint.FontMetrics fm = paint.getFontMetrics();
            c.drawTextOnPath(text, textPath, (float) (textDeg / 360.0 * circ), -(fm.ascent + fm.descent) / 2f, paint);
            double mid = Math.toRadians(touchDeg) + w / r / 2.0;
            float th = fm.descent - fm.ascent, pad = paint.getTextSize() * 0.5f;
            float minR = r - th / 2f - pad, maxR = r + th / 2f + pad;
            float x1 = cx + (float) (minR * Math.cos(mid)), y1 = cy + (float) (minR * Math.sin(mid));
            float x2 = cx + (float) (maxR * Math.cos(mid)), y2 = cy + (float) (maxR * Math.sin(mid));
            float grow = pad + w / 4f;
            hit.set(Math.min(x1, x2) - grow, Math.min(y1, y2) - grow, Math.max(x1, x2) + grow, Math.max(y1, y2) + grow);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN: click = true; lastX = e.getX(); lastY = e.getY(); return true;
                case MotionEvent.ACTION_MOVE: if (Math.hypot(e.getX() - lastX, e.getY() - lastY) > 10) click = false; break;
                case MotionEvent.ACTION_UP:
                    if (!click) break;
                    if (closeHit.contains(e.getX(), e.getY())) stopSelf();
                    else if (hexHit.contains(e.getX(), e.getY())) copy("Renk", hex);
                    else if (coordHit.contains(e.getX(), e.getY())) copy("Koordinat", coords);
                    break;
            }
            return true;
        }
    }
}
