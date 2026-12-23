package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.security.Permission;

/**
 * Enjekte bir mod'u (dialog/toast) OPAK boş bir sayfada, yalıtılmış (ayrı işlem/görev) çalıştırır.
 * Sayfa kapanınca (geri tuşu, dialog dışına dokunma, ya da sağ üstteki X) her şey kapanır;
 * modun System.exit()'i yalnız bu geçici işlemi öldürür, ana editör ayakta kalır.
 */
public class TryActivity extends Activity {

    private SecurityManager prev;
    private boolean guarded;
    private View closeBtn;

    /**
     * Dene'yi başlatır. Modun dialog penceresi ayrı bir uygulama penceresi olduğundan, kapatma
     * katmanının onun ÜSTÜNDE durabilmesi için "diğer uygulamaların üzerinde göster" (overlay) izni
     * gerekir. İzin yoksa önce onu ister; verilince kullanıcı tekrar Dene'ye basar.
     */
    static void launch(Activity a, String source, String type, String entry) {
        if (android.os.Build.VERSION.SDK_INT >= 23 && !canDraw(a)) {
            Ui.confirm(a, "İzin gerekli",
                    "Dene ekranının modun üstünde durup kapanabilmesi için \u201Cdiğer uygulamaların üzerinde göster\u201D iznini aç, sonra tekrar Dene'ye bas.",
                    "Ayarı aç", () -> {
                        try {
                            a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    android.net.Uri.parse("package:" + a.getPackageName())));
                        } catch (Throwable ignore) { Ui.toast(a, "Ayar açılamadı"); }
                    });
            return;
        }
        a.startActivity(new Intent(a, TryActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                .putExtra("source", source).putExtra("type", type).putExtra("entry", entry));
    }

    private static boolean canDraw(Activity a) {
        try { return android.provider.Settings.canDrawOverlays(a); } catch (Throwable t) { return false; }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            prev = System.getSecurityManager();
            System.setSecurityManager(new SecurityManager() {
                @Override public void checkPermission(Permission p) { }
                @Override public void checkPermission(Permission p, Object ctx) { }
                @Override public void checkExit(int status) { throw new SecurityException("exit engellendi (Dene)"); }
            });
            guarded = true;
        } catch (Throwable ignore) { }

        getWindow().setStatusBarColor(Ui.bar(this));
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.bg(this));              // opak boş sayfa
        root.setOnClickListener(v -> finish());

        LinearLayout col = Ui.column(this);
        col.setGravity(Gravity.CENTER);
        Ui.pad(col, 30, 0, 30, 0);
        ImageView ic = new ImageView(this);
        ic.setImageDrawable(Ui.icon(this, R.drawable.g_play, Ui.themeTint(this)));
        col.addView(ic, Ui.dp(this, 40), Ui.dp(this, 40));
        TextView hint = Ui.text(this, "Mod önizleme çalışıyor", 16, Ui.tx(this));
        hint.setGravity(Gravity.CENTER);
        Ui.pad(hint, 0, 14, 0, 0);
        col.addView(hint);
        TextView sub = Ui.text(this, "Kapatmak için ekrana dokun, sağ üstteki X ya da geri tuşu.", 13, Ui.mu(this));
        sub.setGravity(Gravity.CENTER);
        Ui.pad(sub, 0, 6, 0, 0);
        col.addView(sub);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        this.hint = hint;
        setContentView(root);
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
                    String r = Inject.invokeEntry(this, cls, entry, this::hookDialog);
                    hint.setText(r);
                    addCloseButton();
                    // Mod penceresini geç gösterirse katmanı tekrar en üste al.
                    View dv = getWindow().getDecorView();
                    dv.postDelayed(this::addCloseButton, 350);
                    dv.postDelayed(this::addCloseButton, 900);
                    dv.postDelayed(this::addCloseButton, 1800);
                } catch (Throwable t) { fail(t); }
            });
        }).start();
    }

    private TextView hint;

    /** Mod'un Dialog'unu yakala: dışına dokununca / geri ile kapanabilsin ve kapandığında sayfa da çıksın. */
    private void hookDialog(Dialog d) {
        try {
            d.setCancelable(true);
            d.setCanceledOnTouchOutside(true);
            d.setOnDismissListener(x -> { if (!isFinishing()) finish(); });
        } catch (Throwable ignore) { }
    }

    /**
     * Tam ekran şeffaf kapatma katmanı. Modun penceresi sistem overlay'i (katman ~2038) de olabilir,
     * normal dialog da; bu yüzden izin varsa katmanı OVERLAY olarak modun ÜSTÜNE ekleriz (overlay'ler
     * eklenme sırasına göre üst üste gelir, o yüzden modtan SONRA ekleyip birkaç kez yukarı alırız),
     * izin yoksa alt-pencere (1005) olarak. Her iki halde: ekrana/X'e dokun ya da geri → kapanır.
     */
    private View buildLayer() {
        int m = Ui.dp(this, 10), sz = Ui.dp(this, 44);
        FrameLayout layer = new FrameLayout(this);
        layer.setClickable(true);
        layer.setFocusableInTouchMode(true);
        layer.setOnClickListener(v -> finish());               // her yere dokun → kapat
        layer.setOnKeyListener((v, k, e) -> {
            if (k == android.view.KeyEvent.KEYCODE_BACK && e.getAction() == android.view.KeyEvent.ACTION_UP) { finish(); return true; }
            return false;
        });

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
        FrameLayout.LayoutParams xp = new FrameLayout.LayoutParams(sz, sz);
        xp.gravity = Gravity.TOP | Gravity.END;
        xp.topMargin = m + statusBar();
        xp.rightMargin = m;
        layer.addView(x, xp);

        TextView tip = Ui.text(this, "Kapatmak için dokun", 12.5f, 0xccffffff);
        tip.setGravity(Gravity.CENTER);
        GradientDrawable tb = new GradientDrawable();
        tb.setCornerRadius(Ui.dp(this, 18));
        tb.setColor(0xb3000000);
        tip.setBackground(tb);
        Ui.pad(tip, 16, 8, 16, 8);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-2, -2);
        tp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        tp.bottomMargin = Ui.dp(this, 28);
        layer.addView(tip, tp);
        return layer;
    }

    private boolean canOverlay() {
        try { return android.provider.Settings.canDrawOverlays(this); } catch (Throwable t) { return false; }
    }

    private boolean usingOverlay;

    /** Katmanı kaldırıp modun üstüne yeniden ekler (overlay sırası en sona gelsin diye). */
    private void addCloseButton() {
        boolean overlay = canOverlay();
        if (closeBtn != null) {
            if (!overlay && !usingOverlay) return;              // alt-pencere zaten eklendi, tekrar gerekmez
            try { getWindowManager().removeViewImmediate(closeBtn); } catch (Throwable ignore) { }
            closeBtn = null;
        }
        if (overlay && tryAdd(true)) return;
        tryAdd(false);                                          // overlay yoksa / patlarsa alt-pencere
    }

    private boolean tryAdd(boolean overlay) {
        try {
            View layer = buildLayer();
            WindowManager.LayoutParams lp;
            if (overlay) {
                lp = new WindowManager.LayoutParams(-1, -1,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT);
            } else {
                lp = new WindowManager.LayoutParams(-1, -1,
                        WindowManager.LayoutParams.FIRST_SUB_WINDOW + 5,
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT);
                lp.token = getWindow().getDecorView().getWindowToken();
                if (lp.token == null) return false;
            }
            getWindowManager().addView(layer, lp);
            layer.requestFocus();
            closeBtn = layer;
            usingOverlay = overlay;
            return true;
        } catch (Throwable t) { return false; }
    }

    private int statusBar() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : Ui.dp(this, 24);
    }

    private void post(Runnable r) { runOnUiThread(r); }

    private void fail(Throwable t) {
        if (hint != null) hint.setText("HATA");
        Ui.message(this, "Dene", "HATA: " + Inject.rootMsg(t)
                + "\n\nBu mod kendi uygulamasının kaynağına/sınıfına bağlıysa tek başına çalıştırılamaz.");
    }

    @Override protected void onDestroy() {
        if (closeBtn != null) { try { getWindowManager().removeViewImmediate(closeBtn); } catch (Throwable ignore) { } closeBtn = null; }
        if (guarded) { try { System.setSecurityManager(prev); } catch (Throwable ignore) { } }
        super.onDestroy();
    }
}
