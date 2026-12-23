package com.darkneslord.dmmanager;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import java.io.File;
import java.security.Permission;

/**
 * Enjekte bir mod'u (dialog/toast) yalıtılmış, şeffaf bir ekranda çalıştırır.
 * Böylece modun finish()/System.exit() çağrısı ana Dex editörünü değil bu geçici ekranı kapatır.
 * Modun kendi dialogu tüm ekranı kaplasa bile her zaman üstte duran bir X kapatma düğmesi eklenir.
 */
public class TryActivity extends Activity {

    private SecurityManager prev;
    private boolean guarded;
    private View closeBtn;
    private View closeFallback;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        // Modun System.exit() ile uygulamayı öldürmesini engelle (mümkünse; API 34+ desteklemeyebilir).
        try {
            prev = System.getSecurityManager();
            System.setSecurityManager(new SecurityManager() {
                @Override public void checkPermission(Permission p) { }
                @Override public void checkPermission(Permission p, Object ctx) { }
                @Override public void checkExit(int status) { throw new SecurityException("exit engellendi (Dene)"); }
            });
            guarded = true;
        } catch (Throwable ignore) { }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x33000000);
        TextView hint = new TextView(this);
        hint.setText("Çalıştırılıyor… (sağ üstteki X ile kapat)");
        hint.setTextColor(Color.WHITE);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint, new FrameLayout.LayoutParams(-1, -1));
        root.setOnClickListener(v -> finish());
        setContentView(root);

        // X düğmesi: pencere eklenince, modun dialogunun üstünde.
        root.post(this::addCloseButton);

        String source = getIntent().getStringExtra("source");
        String type = getIntent().getStringExtra("type");
        String entry = getIntent().getStringExtra("entry");
        if (source == null || type == null) { finish(); return; }

        new Thread(() -> {
            Class<?> cls;
            try { cls = Inject.load(this, new File(source), type); }
            catch (Throwable t) { post(() -> fail(t)); return; }
            post(() -> {
                try {
                    String r = Inject.invokeEntry(this, cls, entry);
                    hint.setText(r + "\n\n(sağ üstteki X ile kapat)");
                    addCloseButton();   // mod dialogu açıldıktan sonra tekrar en üste al
                } catch (Throwable t) { fail(t); }
            });
        }).start();
    }

    /** Her zaman üstte duran, modun dialogunu da kapatabilen X düğmesi. */
    private void addCloseButton() {
        if (closeBtn != null) return;
        ImageView x = new ImageView(this);
        x.setImageDrawable(Ui.icon(this, R.drawable.g_x, 0xffffffff));
        int p = Ui.dp(this, 9);
        x.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xd9000000);
        bg.setStroke(Ui.dp(this, 1), 0x66ffffff);
        x.setBackground(bg);
        x.setOnClickListener(v -> finish());
        int sz = Ui.dp(this, 44), m = Ui.dp(this, 10);
        try {
            // Modun dialogu "attached dialog" (FIRST_SUB_WINDOW+3) katmanında; X'i onun ÜSTÜNE,
            // FIRST_SUB_WINDOW+5 (above sub panel) katmanına koyuyoruz ki hep görünür olsun.
            // Odaklanabilir + NOT_TOUCH_MODAL: X'e dokunuş tıklanır, X dışındaki dokunuşlar mod'a geçer,
            // ayrıca geri tuşu da bu pencereye gelip ekranı kapatır.
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(sz, sz,
                    WindowManager.LayoutParams.FIRST_SUB_WINDOW + 5,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.END;
            lp.x = m;
            lp.y = m + statusBar();
            lp.token = getWindow().getDecorView().getWindowToken();
            if (lp.token == null) return;   // pencere henüz hazır değil; sonraki çağrıda eklenir
            getWindowManager().addView(x, lp);
            closeBtn = x;
        } catch (Throwable t) {
            // Panel eklenemezse: en azından aktivitenin kendi katmanına koy (dialog tam ekran değilse çalışır).
            if (closeFallback == null && getWindow() != null) {
                FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(sz, sz);
                fl.gravity = Gravity.TOP | Gravity.END;
                fl.topMargin = m + statusBar();
                fl.rightMargin = m;
                try { addContentView(x, fl); closeFallback = x; } catch (Throwable ignore) { }
            }
        }
    }

    private int statusBar() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : Ui.dp(this, 24);
    }

    private void post(Runnable r) { runOnUiThread(r); }

    private void fail(Throwable t) {
        Ui.message(this, "Dene", "HATA: " + Inject.rootMsg(t)
                + "\n\nBu mod kendi uygulamasının kaynağına/sınıfına bağlıysa tek başına çalıştırılamaz.");
    }

    @Override protected void onDestroy() {
        if (closeBtn != null) { try { getWindowManager().removeViewImmediate(closeBtn); } catch (Throwable ignore) { } closeBtn = null; }
        if (guarded) { try { System.setSecurityManager(prev); } catch (Throwable ignore) { } }
        super.onDestroy();
    }
}
