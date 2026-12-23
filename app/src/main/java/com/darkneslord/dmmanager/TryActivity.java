package com.darkneslord.dmmanager;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.File;
import java.security.Permission;

/**
 * Enjekte bir mod'u (dialog/toast) yalıtılmış, şeffaf bir ekranda çalıştırır.
 * Böylece modun finish()/System.exit() çağrısı ana Dex editörünü değil bu geçici ekranı kapatır.
 */
public class TryActivity extends Activity {

    private SecurityManager prev;
    private boolean guarded;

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
        hint.setText("Çalıştırılıyor… (boş alana dokun → kapat)");
        hint.setTextColor(Color.WHITE);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint, new FrameLayout.LayoutParams(-1, -1));
        root.setOnClickListener(v -> finish());
        setContentView(root);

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
                    hint.setText(r + "\n\n(boş alana dokun → kapat)");
                } catch (Throwable t) { fail(t); }
            });
        }).start();
    }

    private void post(Runnable r) { runOnUiThread(r); }

    private void fail(Throwable t) {
        Ui.message(this, "Dene", "HATA: " + Inject.rootMsg(t)
                + "\n\nBu mod kendi uygulamasının kaynağına/sınıfına bağlıysa tek başına çalıştırılamaz.");
    }

    @Override protected void onDestroy() {
        if (guarded) { try { System.setSecurityManager(prev); } catch (Throwable ignore) { } }
        super.onDestroy();
    }
}
