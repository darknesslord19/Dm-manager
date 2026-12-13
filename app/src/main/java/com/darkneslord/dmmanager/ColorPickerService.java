package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;
import java.nio.ByteBuffer;

/** Ekranda sürüklenen hedefin altındaki pikselin rengini gösterir (MediaProjection). */
public class ColorPickerService extends Service {
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private WindowManager windows;
    private View target, panel;
    private Bitmap frame;
    private TextView hex, place;
    private View swatch;
    private ImageView zoom;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager.LayoutParams at;
    private int width, height;
    private String colour = "#000000", point = "0, 0";

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null || "stop".equals(intent.getAction()) || !intent.hasExtra("data")) {
            stopSelf();
            return START_NOT_STICKY;
        }
        NotificationManager n = getSystemService(NotificationManager.class);
        n.createNotificationChannel(new NotificationChannel("picker", "Renk seçici", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 0, new Intent(this, ColorPickerService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        Notification note = new Notification.Builder(this, "picker").setSmallIcon(R.drawable.g_palette)
                .setContentTitle("Renk seçici açık").setContentText("Kapatmak için dokun").setContentIntent(stop).build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(31, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(31, note);
        if (projection != null) return START_NOT_STICKY;

        windows = getSystemService(WindowManager.class);
        DisplayMetrics m = new DisplayMetrics();
        windows.getDefaultDisplay().getRealMetrics(m);
        width = m.widthPixels;
        height = m.heightPixels;
        projection = getSystemService(MediaProjectionManager.class).getMediaProjection(intent.getIntExtra("code", 0), intent.getParcelableExtra("data"));
        projection.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() { stopSelf(); }
        }, handler);
        reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
        reader.setOnImageAvailableListener(r -> grab(), handler);
        display = projection.createVirtualDisplay("renk", width, height, m.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, handler);
        overlay();
        return START_NOT_STICKY;
    }

    private void grab() {
        try (Image image = reader.acquireLatestImage()) {
            if (image == null) return;
            Image.Plane plane = image.getPlanes()[0];
            int row = plane.getRowStride() / plane.getPixelStride();
            ByteBuffer data = plane.getBuffer();
            if (frame == null || frame.getWidth() != row) frame = Bitmap.createBitmap(row, height, Bitmap.Config.ARGB_8888);
            frame.copyPixelsFromBuffer(data);
            read();
        } catch (RuntimeException ignored) { }
    }

    private int size() { return Ui.dp(this, 96); }

    private void read() {
        if (frame == null || at == null) return;
        int[] where = new int[2];
        target.getLocationOnScreen(where);
        int x = Math.max(0, Math.min(width - 1, where[0] + size() / 2));
        int y = Math.max(0, Math.min(height - 1, where[1] + size() / 2));
        // Ölçüm noktası hedefin ortasındaki boşluktadır; üzerine bir şey çizilmez.
        int c = frame.getPixel(x, y);
        colour = String.format("#%06X", c & 0xffffff);
        point = x + ", " + y;
        hex.setText(colour + "  •  " + Color.red(c) + " " + Color.green(c) + " " + Color.blue(c));
        place.setText(point);
        swatch.setBackgroundColor(0xff000000 | c);
        int r = 6, left = Math.max(0, Math.min(width - 2 * r - 1, x - r)), top = Math.max(0, Math.min(height - 2 * r - 1, y - r));
        Bitmap crop = Bitmap.createBitmap(frame, left, top, 2 * r + 1, 2 * r + 1);
        zoom.setImageBitmap(Bitmap.createScaledBitmap(crop, Ui.dp(this, 52), Ui.dp(this, 52), false));
    }

    private WindowManager.LayoutParams params(int w, int h) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        return p;
    }

    private void overlay() {
        int size = size();
        target = new View(this) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override protected void onDraw(Canvas c) {
                float m = getWidth() / 2f;
                paint.setStyle(Paint.Style.STROKE);
                for (int pass = 0; pass < 2; pass++) {
                    paint.setColor(pass == 0 ? 0xff000000 : 0xffffffff);
                    paint.setStrokeWidth(Ui.dp(getContext(), pass == 0 ? 4 : 2));
                    c.drawCircle(m, m, m * 0.6f, paint);
                    float gap = Ui.dp(getContext(), 5);
                    c.drawLine(m, 0, m, m - gap, paint);
                    c.drawLine(m, m + gap, m, 2 * m, paint);
                    c.drawLine(0, m, m - gap, m, paint);
                    c.drawLine(m + gap, m, 2 * m, m, paint);
                }
            }
        };
        at = params(size, size);
        at.x = width / 2 - size / 2;
        at.y = height / 2 - size / 2;
        target.setOnTouchListener(new View.OnTouchListener() {
            private float x0, y0;
            private int left, top;

            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    x0 = e.getRawX();
                    y0 = e.getRawY();
                    left = at.x;
                    top = at.y;
                } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    at.x = left + Math.round(e.getRawX() - x0);
                    at.y = top + Math.round(e.getRawY() - y0);
                    windows.updateViewLayout(target, at);
                    handler.post(ColorPickerService.this::read);
                }
                return true;
            }
        });

        LinearLayout box = Ui.row(this);
        GradientDrawable bg = Ui.round(0xee202020, Ui.dp(this, 10));
        box.setBackground(bg);
        Ui.pad(box, 8, 8, 4, 8);
        zoom = new ImageView(this);
        box.addView(zoom, Ui.dp(this, 52), Ui.dp(this, 52));
        swatch = new View(this);
        LinearLayout.LayoutParams sw = new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 52));
        sw.leftMargin = Ui.dp(this, 6);
        box.addView(swatch, sw);
        LinearLayout texts = Ui.column(this);
        Ui.pad(texts, 8, 0, 8, 0);
        hex = Ui.text(this, "Hedefi sürükle", 14, 0xffffffff);
        place = Ui.text(this, "", 12, 0xffbbbbbb);
        texts.addView(hex);
        texts.addView(place);
        texts.setOnClickListener(v -> Dialogs.copy(this, "Renk", colour));
        place.setOnClickListener(v -> Dialogs.copy(this, "Koordinat", point));
        box.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        TextView close = Ui.text(this, "✕", 18, 0xffffffff);
        Ui.pad(close, 12, 12, 12, 12);
        close.setOnClickListener(v -> stopSelf());
        box.addView(close);
        panel = box;
        WindowManager.LayoutParams p = params(width - Ui.dp(this, 24), -2);
        p.x = Ui.dp(this, 12);
        p.y = Ui.dp(this, 40);
        windows.addView(panel, p);
        windows.addView(target, at);
    }

    @Override public void onDestroy() {
        if (target != null) windows.removeView(target);
        if (panel != null) windows.removeView(panel);
        if (display != null) display.release();
        if (reader != null) reader.close();
        if (projection != null) projection.stop();
        target = null;
        panel = null;
        super.onDestroy();
    }
}
