package com.darkneslord.dmmanager;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** "Premium'a Geç": giriş bilgileri + lisans anahtarı aktivasyon ekranı. */
public class LoginActivity extends BaseActivity {
    private EditText adEdit, rumuzEdit, epostaEdit, anahtarEdit;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        build();
    }

    private void build() {
        SharedPreferences p = Ui.prefs(this);
        LinearLayout root = Ui.column(this);
        root.addView(header("Premium'a Geç"));

        LinearLayout body = Ui.column(this);
        Ui.pad(body, 20, 10, 20, 24);

        boolean active = Premium.isActive(this);
        boolean trial = Premium.isTrialActive(this);
        if (active) {
            LinearLayout banner = Ui.row(this);
            banner.setBackground(Ui.round(0x22d4a017, Ui.dp(this, 12)));
            Ui.pad(banner, 16, 14, 16, 14);
            banner.addView(Ui.text(this, "Premium zaten aktif — " + Premium.status(this), 13.5f, Ui.tx(this)),
                    new LinearLayout.LayoutParams(0, -2, 1));
            body.addView(banner);
            body.addView(spacer(16));
        } else if (trial) {
            int left = Premium.trialDaysLeft(this);
            int pct = Math.max(3, Math.min(100, 100 - (int) Math.round(left * 100.0 / Premium.TRIAL_DAYS)));
            LinearLayout banner = Ui.column(this);
            banner.setBackground(Ui.round(0xff2b2d31, Ui.dp(this, 14)));
            Ui.pad(banner, 16, 14, 16, 14);
            LinearLayout titleRow = Ui.row(this);
            ImageView star = new ImageView(this);
            star.setImageDrawable(Ui.icon(this, R.drawable.i_star, 0xfff2c14e));
            titleRow.addView(star, Ui.dp(this, 16), Ui.dp(this, 16));
            TextView titleTx = Ui.bold(Ui.text(this, "  Ücretsiz Deneme", 13, Color.WHITE));
            titleRow.addView(titleTx);
            banner.addView(titleRow);
            TextView days = Ui.bold(Ui.text(this, left + " gün kaldı", 22, 0xfff2c14e));
            Ui.pad(days, 0, 8, 0, 2);
            banner.addView(days);
            banner.addView(Ui.text(this, "Tüm premium özellikler açık. Süre dolunca otomatik olarak ücretsiz sürüme döner.",
                    11.5f, 0xffc7c9ce));
            LinearLayout track = Ui.row(this);
            track.setBackground(Ui.round(0xff55585e, Ui.dp(this, 3)));
            View fill = new View(this);
            fill.setBackground(Ui.round(0xfff2c14e, Ui.dp(this, 3)));
            track.addView(fill, new LinearLayout.LayoutParams(0, Ui.dp(this, 5), pct));
            track.addView(new View(this), new LinearLayout.LayoutParams(0, Ui.dp(this, 5), 100 - pct));
            Ui.pad(track, 0, 10, 0, 0);
            banner.addView(track, new LinearLayout.LayoutParams(-1, -2));
            body.addView(banner);
            body.addView(spacer(16));
        } else if (!Premium.lastReason(this).isEmpty()) {
            // Lisans iptal/yasak/süre dolumu ya da uzun süre çevrimdışı kalma yüzünden kapandıysa sebebini göster.
            LinearLayout banner = Ui.row(this);
            banner.setBackground(Ui.round(0x22e4564a, Ui.dp(this, 12)));
            Ui.pad(banner, 16, 14, 16, 14);
            banner.addView(Ui.text(this, "Premium kapalı — " + Premium.lastReason(this), 13.5f, 0xffe4564a),
                    new LinearLayout.LayoutParams(0, -2, 1));
            body.addView(banner);
            body.addView(spacer(16));
        }

        label(body, "Kullanıcı adı");
        adEdit = field(body, p.getString("user0", ""), "Adın Soyadın");

        label(body, "Rumuz");
        rumuzEdit = field(body, p.getString("user1", ""), "Herkese görünecek takma ad");
        hint(body, "Boş bırakırsan kullanıcı adınla aynı görünür; istersen başka bir takma ad yazabilirsin.");

        label(body, "E-posta");
        epostaEdit = field(body, p.getString("user2", ""), "ornek@gmail.com");

        label(body, "Lisans anahtarı");
        anahtarEdit = field(body, p.getString("lisansAnahtari", ""), "DM-XXXX-XXXX-XXXX");
        hint(body, "Satın alma sonrası e-postana gelen anahtarı buraya yapıştır.");

        label(body, "Cihaz ID (değiştirilemez)");
        String deviceId = Premium.deviceId(this);
        LinearLayout idRow = Ui.row(this);
        idRow.setBackground(roundedOutline());
        Ui.pad(idRow, 13, 11, 10, 11);
        TextView idText = Ui.text(this, deviceId, 13.5f, Ui.tx(this));
        idRow.addView(idText, new LinearLayout.LayoutParams(0, -2, 1));
        TextView copy = Ui.text(this, "KOPYALA", 11, Ui.accent(this));
        Ui.bold(copy);
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Cihaz ID", deviceId));
            Ui.toast(this, "Cihaz ID kopyalandı");
        });
        idRow.addView(copy);
        body.addView(idRow);

        body.addView(spacer(16));
        LinearLayout ghBox = Ui.row(this);
        ghBox.setBackground(Ui.round(0x1a2d6cdf, Ui.dp(this, 12)));
        Ui.pad(ghBox, 14, 12, 14, 12);
        TextView ghText = Ui.text(this, "Doğrulama GitHub üzerinden kontrol edilir: anahtar + cihaz ID eşleşmesi " +
                "sunucudaki listeyle karşılaştırılır, internet olmadan yeni cihazda ilk açılış çalışmaz.", 12, Ui.mu(this));
        ghBox.addView(ghText, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(ghBox);

        body.addView(spacer(22));
        LinearLayout cta = Ui.row(this);
        cta.setGravity(Gravity.CENTER);
        Ui.pad(cta, 14, 14, 14, 14);
        Ui.rippleOver(cta, Ui.round(Ui.accent(this), Ui.dp(this, 12)));
        TextView ctaText = Ui.text(this, "Doğrula ve Aktifleştir", 14.5f, Color.WHITE);
        Ui.bold(ctaText);
        cta.addView(ctaText);
        cta.setOnClickListener(v -> {
            // Kimlik alanlarını Kullanıcı Bilgisi ile senkronize et.
            SharedPreferences.Editor e = p.edit();
            if (!TextUtils.isEmpty(adEdit.getText())) e.putString("user0", adEdit.getText().toString().trim());
            e.putString("user1", TextUtils.isEmpty(rumuzEdit.getText()) ? adEdit.getText().toString().trim() : rumuzEdit.getText().toString().trim());
            if (!TextUtils.isEmpty(epostaEdit.getText())) e.putString("user2", epostaEdit.getText().toString().trim());
            e.apply();
            Premium.verify(this, anahtarEdit.getText().toString(), () -> { build(); });
        });
        body.addView(cta);

        body.addView(spacer(14));
        TextView alt = Ui.text(this, "Hesabın yok mu? Satın Al", 12, Ui.mu(this));
        alt.setGravity(Gravity.CENTER);
        body.addView(alt);

        ScrollView sv = new ScrollView(this);
        sv.addView(body);
        root.addView(sv);
        setContentView(root);
    }

    private View spacer(int dp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(-1, Ui.dp(this, dp)));
        return v;
    }

    private void label(LinearLayout parent, String text) {
        TextView t = Ui.text(this, text, 12, Ui.mu(this));
        Ui.pad(t, 0, 14, 0, 6);
        parent.addView(t);
    }

    private void hint(LinearLayout parent, String text) {
        TextView t = Ui.text(this, text, 11.5f, Ui.mu(this));
        Ui.pad(t, 0, 5, 0, 0);
        parent.addView(t);
    }

    private GradientDrawable roundedOutline() {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(Ui.dp(this, 11));
        d.setColor(Ui.card(this));
        d.setStroke(Math.max(1, Ui.dp(this, 1)), Ui.line(this));
        return d;
    }

    private EditText field(LinearLayout parent, String value, String hint) {
        EditText e = Ui.field(this, value, hint);
        e.setBackground(roundedOutline());
        Ui.pad(e, 13, 11, 13, 11);
        parent.addView(e);
        return e;
    }
}
