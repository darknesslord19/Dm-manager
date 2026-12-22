package com.darkneslord.dmmanager;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Geçerli etkinlik: kayan pencereyi açar/kapatır, görülen etkinliklerin geçmişini gösterir. */
public class CurrentActivityActivity extends BaseActivity {
    private LinearLayout list;
    private TextView toggle, state;

    @Override protected void onCreate(Bundle s) {
        super.onCreate(s);
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.bg(this));
        LinearLayout h = header("Geçerli etkinlik");
        action(h, R.drawable.i_trash, "Geçmişi temizle", () -> Ui.confirm(this, "Geçmişi temizle", "Görülen tüm etkinlikler silinsin mi?", "Temizle", () -> { CurrentActivity.clear(this); fill(); }));
        root.addView(h);

        LinearLayout top = Ui.column(this);
        Ui.pad(top, 16, 12, 16, 8);
        state = Ui.text(this, "", 13, Ui.mu(this));
        top.addView(state);
        toggle = Ui.text(this, "", 15, 0xffffffff);
        toggle.setGravity(android.view.Gravity.CENTER);
        Ui.pad(toggle, 0, 12, 0, 12);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = Ui.dp(this, 10);
        top.addView(toggle, tp);
        toggle.setOnClickListener(v -> flip());
        root.addView(top);

        TextView t = Ui.text(this, "GEÇMİŞ", 12, Ui.mu(this));
        Ui.pad(t, 16, 10, 16, 4);
        root.addView(t);
        ScrollView sv = new ScrollView(this);
        list = Ui.column(this);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume();
        boolean service = InspectorService.running != null, on = CurrentActivity.enabled(this);
        state.setText(service
                ? "Öndeki uygulamanın paket ve etkinlik adı kayan bir pencerede gösterilir. Satıra dokununca kopyalanır; pencere sürüklenebilir."
                : "Çalışması için erişilebilirlik ayarlarında \"DM Düzen inceleyici\" hizmetini açman gerekiyor. Ekrandan bilgi okunmaz, sadece hangi etkinliğin açıldığı alınır; bilgiler cihazdan çıkmaz.");
        boolean showing = service && on;
        toggle.setText(!service ? "Erişilebilirlik ayarlarını aç" : showing ? "Kayan pencereyi kapat" : "Kayan pencereyi aç");
        toggle.setBackground(Ui.round(showing ? 0xffe53935 : 0xff1e88e5, Ui.dp(this, 10)));
        fill();
    }

    private void flip() {
        InspectorService s = InspectorService.running;
        if (s == null) {
            CurrentActivity.setEnabled(this, true);
            // inceleme düğmesi bu özellik için gerekmiyor
            Ui.prefs(this).edit().putBoolean("inspOn", false).apply();
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            return;
        }
        boolean on = !CurrentActivity.enabled(this);
        CurrentActivity.setEnabled(this, on);
        if (on) s.current.show(); else s.current.hide();
        onResume();
    }

    private void fill() {
        list.removeAllViews();
        JSONArray h = CurrentActivity.history(this);
        if (h.length() == 0) {
            TextView e = Ui.text(this, "Henüz kayıt yok. Kayan pencere açıkken başka uygulamalara geçtikçe burada listelenir.", 14, Ui.mu(this));
            Ui.pad(e, 16, 16, 16, 16);
            list.addView(e);
            return;
        }
        PackageManager pm = getPackageManager();
        SimpleDateFormat time = new SimpleDateFormat("dd.MM HH:mm:ss", Locale.US);
        Map<String, String> labels = new HashMap<>();
        for (int i = 0; i < h.length(); i++) {
            JSONObject o = h.optJSONObject(i);
            if (o == null) continue;
            String p = o.optString("p"), c = o.optString("c");
            String label = labels.get(p);
            if (label == null) {
                try { label = pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString(); } catch (Exception x) { label = p; }
                labels.put(p, label);
            }
            LinearLayout row = Ui.column(this);
            Ui.pad(row, 16, 10, 16, 10);
            Ui.ripple(row);
            LinearLayout first = Ui.row(this);
            first.addView(Ui.text(this, label, 15, Ui.tx(this)), new LinearLayout.LayoutParams(0, -2, 1));
            first.addView(Ui.text(this, time.format(new Date(o.optLong("t"))), 11, Ui.mu(this)));
            row.addView(first);
            TextView pk = Ui.text(this, p, 12, Ui.mu(this));
            row.addView(pk);
            TextView cl = Ui.text(this, CurrentActivity.shortName(p, c), 13, 0xff1e88e5);
            cl.setTypeface(android.graphics.Typeface.MONOSPACE);
            row.addView(cl);
            row.setOnClickListener(v -> menu(p, c));
            list.addView(row);
        }
    }

    private void menu(String p, String c) {
        List<String> items = new ArrayList<>(Arrays.asList("Etkinlik adını kopyala", "Paket adını kopyala",
                "am start komutunu kopyala", "Bu etkinliği başlat", "APK'yı DM Manager'da göster", "Uygulama bilgisi (sistem)"));
        Ui.list(this, CurrentActivity.shortName(p, c), items, k -> {
            switch (k) {
                case 0: Dialogs.copy(this, "Etkinlik", c); break;
                case 1: Dialogs.copy(this, "Paket", p); break;
                case 2: Dialogs.copy(this, "Komut", "am start -n " + p + "/" + CurrentActivity.shortName(p, c)); break;
                case 3: launch(p, c); break;
                case 4: showApk(p); break;
                case 5: startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + p))); break;
            }
        });
    }

    private void launch(String p, String c) {
        try {
            ActivityInfo a = getPackageManager().getActivityInfo(new ComponentName(p, c), 0);
            if (!a.exported) { Ui.message(this, "Başlatılamıyor", "Bu etkinlik dışa açık değil (exported=false); başka uygulamalar başlatamaz."); return; }
            startActivity(new Intent().setComponent(new ComponentName(p, c)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            Ui.message(this, "Başlatılamadı", Ui.error(e));
        }
    }

    private void showApk(String p) {
        try {
            String apk = getPackageManager().getApplicationInfo(p, 0).sourceDir;
            MainActivity.pendingGoto = new java.io.File(apk).getParent();
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        } catch (Exception e) {
            Ui.message(this, "Bulunamadı", Ui.error(e));
        }
    }
}
