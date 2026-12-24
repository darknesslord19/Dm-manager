package com.darkneslord.dmmanager;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** Dize dönüştürücü: Base64, Hex, ROT13, Caesar, Vigenere, Morse, XOR, AES, hash'ler… */
public class ConverterActivity extends BaseActivity {
    private String codec = Codec.NAMES[0];

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        boolean dk = Ui.dark(this);
        int tint = Ui.themeTint(this);
        LinearLayout root = Ui.column(this);
        root.addView(header("Dize dönüştürücü"));
        LinearLayout l = Ui.column(this);
        Ui.pad(l, 16, 10, 16, 28);

        EditText in = Ui.field(this, "", "Metin gir…");
        in.setMinLines(3);
        in.setGravity(Gravity.TOP);
        l.addView(in);

        // codec seçici
        TextView codecRow = Ui.text(this, "", 15, Ui.tx(this));
        GradientDrawable cbg = Ui.round(dk ? 0xff1c242a : 0xfff5f6f8, Ui.dp(this, 12));
        cbg.setStroke(Ui.dp(this, 1), dk ? 0xff2a333a : 0xffe6e8ec);
        codecRow.setBackground(cbg);
        Ui.pad(codecRow, 14, 13, 14, 13);
        LinearLayout.LayoutParams crp = new LinearLayout.LayoutParams(-1, -2);
        crp.topMargin = Ui.dp(this, 10);
        l.addView(codecRow, crp);

        EditText key = Ui.field(this, "", "Anahtar (Caesar=sayı, Vigenere/XOR/AES=metin)");
        LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(-1, -2);
        kp.topMargin = Ui.dp(this, 8);
        l.addView(key, kp);

        Runnable showCodec = () -> {
            codecRow.setText("Kodlayıcı:  " + codec + "   ▾");
            key.setVisibility(Codec.needsKey(codec) ? View.VISIBLE : View.GONE);
        };
        showCodec.run();
        codecRow.setOnClickListener(v -> Ui.list(this, "Kodlayıcı", Codec.names(), i -> { codec = Codec.NAMES[i]; showCodec.run(); }));

        // çıktı
        TextView out = Ui.text(this, "", 14, Ui.tx(this));
        out.setTypeface(Typeface.MONOSPACE);
        GradientDrawable obg = Ui.round(dk ? 0xff10181d : 0xffffffff, Ui.dp(this, 12));
        obg.setStroke(Ui.dp(this, 1), dk ? 0xff2a333a : 0xffe6e8ec);
        out.setBackground(obg);
        Ui.pad(out, 14, 13, 14, 13);
        out.setMinLines(3);
        Ui.ripple(out);
        out.setOnClickListener(v -> { if (out.getText().length() > 0) Ui.copy(this, "Sonuç", out.getText().toString()); });

        // butonlar
        LinearLayout btns = Ui.row(this);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = Ui.dp(this, 10);
        TextView enc = tbtn("Kodla ▸", true, tint, () -> run(in, key, out, true));
        TextView dec = tbtn("◂ Çöz", false, tint, () -> run(in, key, out, false));
        LinearLayout.LayoutParams e1 = new LinearLayout.LayoutParams(0, -2, 1); e1.rightMargin = Ui.dp(this, 6);
        LinearLayout.LayoutParams e2 = new LinearLayout.LayoutParams(0, -2, 1);
        btns.addView(enc, e1);
        btns.addView(dec, e2);
        l.addView(btns, bp);

        TextView hint = Ui.text(this, "Çıktıya dokun → kopyala. Hash'ler (MD5/SHA) tek yönlüdür, çözülemez.", 12, Ui.mu(this));
        Ui.pad(hint, 2, 12, 2, 10);
        l.addView(hint);

        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-1, -2);
        olp.topMargin = Ui.dp(this, 12);
        l.addView(Ui.text(this, "SONUÇ", 11, Ui.mu(this)), olp);
        l.addView(out);

        ScrollView s = new ScrollView(this);
        s.addView(l);
        root.addView(s);
        setContentView(root);
    }

    private void run(EditText in, EditText key, TextView out, boolean enc) {
        String text = in.getText().toString();
        if (text.isEmpty()) { Ui.toast(this, "Önce metin gir"); return; }
        if (!enc && !Codec.reversible(codec)) { Ui.toast(this, codec + " tek yönlü, çözülemez"); return; }
        try {
            out.setText(enc ? Codec.encode(codec, text, key.getText().toString())
                            : Codec.decode(codec, text, key.getText().toString()));
        } catch (Exception e) {
            out.setText("");
            Ui.toast(this, "Hata: " + e.getMessage());
        }
    }

    private TextView tbtn(String label, boolean filled, int color, Runnable run) {
        boolean dk = Ui.dark(this);
        int txt = filled ? (dk ? 0xff10140f : 0xffffffff) : color;
        TextView b = Ui.text(this, label, 15, txt);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setGravity(Gravity.CENTER);
        Ui.pad(b, 12, 13, 12, 13);
        GradientDrawable bg = Ui.round(filled ? color : 0x00000000, Ui.dp(this, 12));
        if (!filled) bg.setStroke(Ui.dp(this, 1), color);
        Ui.rippleOver(b, bg);
        b.setOnClickListener(v -> run.run());
        return b;
    }
}
