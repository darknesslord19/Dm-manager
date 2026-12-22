package com.darkneslord.dmmanager;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;

/** Renk seçici için gereken izinleri sırayla ister, sonra hizmeti başlatır. */
public class ColorPickerActivity extends Activity {
    private boolean asked;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        asked = state != null;
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
    }

    @Override protected void onResume() {
        super.onResume();
        if (asked) return;
        if (!Settings.canDrawOverlays(this)) {
            Ui.toast(this, "Diğer uygulamaların üzerinde gösterme iznini ver, sonra geri dön");
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            return;
        }
        asked = true;
        MediaProjectionManager m = getSystemService(MediaProjectionManager.class);
        // Android 14+: tek uygulama değil tüm ekran paylaşılmalı.
        startActivityForResult(Build.VERSION.SDK_INT >= 34
                ? m.createScreenCaptureIntent(android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay())
                : m.createScreenCaptureIntent(), 1);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (!asked) out.clear();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (result == RESULT_OK && data != null) {
            // İkisi aynı anda ekran yakalayamaz: diğerini kapat.
            boolean lens = getIntent().getBooleanExtra("lens", false);
            stopService(new Intent(this, lens ? ColorPickerService.class : LensPickerService.class));
            startForegroundService(new Intent(this, lens ? LensPickerService.class : ColorPickerService.class).putExtra("code", result).putExtra("data", data));
            moveTaskToBack(true);
        }
        finish();
    }
}
