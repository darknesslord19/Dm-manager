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

        body.addView(statusCard());
        body.addView(spacer(18));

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

    /**
     * Üstteki durum kartı: uygulamanın kendi temasına (açık/koyu, vurgu rengi) uyar.
     * Aktifken verilen süreyi (sahip: Sonsuz), kalan süreyi ve bitişi; değilken sebebi gösterir.
     */
    private View statusCard() {
        boolean active = Premium.isActive(this);
        int accent = Ui.accent(this);
        int tone = active ? accent : Ui.mu(this);

        LinearLayout card = Ui.row(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.card(this));
        bg.setCornerRadius(Ui.dp(this, 14));
        bg.setStroke(Ui.dp(this, 1), active ? (accent & 0x00ffffff) | 0x55000000 : Ui.line(this));
        card.setBackground(bg);
        Ui.pad(card, 16, 16, 16, 16);

        ImageView icon = new ImageView(this);
        icon.setImageDrawable(Ui.icon(this, R.drawable.i_star, tone));
        icon.setBackground(Ui.round((tone & 0x00ffffff) | 0x22000000, Ui.dp(this, 22)));
        Ui.pad(icon, 11, 11, 11, 11);
        card.addView(icon, Ui.dp(this, 44), Ui.dp(this, 44));

        LinearLayout texts = Ui.column(this);
        Ui.pad(texts, 14, 0, 0, 0);
        TextView title = Ui.text(this, active ? "Premium aktif" : "Premium değil", 16, Ui.tx(this));
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        texts.addView(title);

        String sub;
        if (active) {
            String left = Premium.remaining(this);
            long end = Premium.expiry(this);
            sub = Premium.status(this)
                    + (left.isEmpty() ? "" : " · " + left + " kaldı")
                    + (end == 0 ? "" : "\nBitiş: " + new java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.US).format(new java.util.Date(end)));
        } else {
            String why = Premium.lastReason(this);
            sub = why.isEmpty() ? "Lisans anahtarını girip doğrulayarak tüm özellikleri aç." : why;
        }
        TextView subTx = Ui.text(this, sub, 13, active ? Ui.mu(this) : (Premium.lastReason(this).isEmpty() ? Ui.mu(this) : 0xffe4564a));
        Ui.pad(subTx, 0, 3, 0, 0);
        texts.addView(subTx);
        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));

        if (active) {
            TextView pill = Ui.text(this, "AKTİF", 10.5f, accent);
            pill.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            pill.setBackground(Ui.round((accent & 0x00ffffff) | 0x1f000000, Ui.dp(this, 10)));
            Ui.pad(pill, 9, 4, 9, 4);
            card.addView(pill);
        }
        return card;
    }
}
