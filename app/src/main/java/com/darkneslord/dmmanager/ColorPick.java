package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import java.util.function.Consumer;

/** Basit görsel renk seçici: canlı önizleme + hex alanı + R/G/B/A kaydırıcıları. */
final class ColorPick {
    private ColorPick() { }

    static int parse(String s) {
        String h = s.trim();
        if (h.startsWith("#")) h = h.substring(1);
        if (h.length() == 6) h = "FF" + h;
        if (h.length() == 3) h = "FF" + ("" + h.charAt(0) + h.charAt(0) + h.charAt(1) + h.charAt(1) + h.charAt(2) + h.charAt(2));
        try { return (int) Long.parseLong(h, 16); } catch (Exception e) { return 0xff000000; }
    }

    static boolean isColor(String s) {
        String t = s.trim();
        return t.matches("#(?:[0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})");
    }

    static String hex(int c) { return String.format("#%08X", c); }

    static void show(Activity a, int initial, Consumer<Integer> done) {
        LinearLayout box = Ui.column(a);
        Ui.pad(box, 22, 10, 22, 0);
        final int[] col = {Color.red(initial), Color.green(initial), Color.blue(initial), Color.alpha(initial)};
        final boolean[] guard = {false};

        View swatch = new View(a);
        setSwatch(a, swatch, initial);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, Ui.dp(a, 56));
        sl.bottomMargin = Ui.dp(a, 10);
        box.addView(swatch, sl);

        EditText hex = Ui.field(a, hex(initial), "#AARRGGBB");
        hex.setSingleLine(true);
        hex.setTypeface(android.graphics.Typeface.MONOSPACE);
        box.addView(hex);

        final SeekBar[] bars = new SeekBar[4];
        String[] lbl = {"Kırmızı", "Yeşil", "Mavi", "Saydamlık"};
        final Runnable sync = () -> {
            int c = Color.argb(col[3], col[0], col[1], col[2]);
            setSwatch(a, swatch, c);
            if (!guard[0]) { guard[0] = true; hex.setText(hex(c)); guard[0] = false; }
        };
        for (int i = 0; i < 4; i++) {
            final int k = i;
            box.addView(Ui.text(a, lbl[i], 12, Ui.mu(a)));
            SeekBar s = new SeekBar(a);
            s.setMax(255);
            s.setProgress(col[i]);
            bars[i] = s;
            s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar sb, int p, boolean u) { if (u) { col[k] = p; sync.run(); } }
                @Override public void onStartTrackingTouch(SeekBar sb) { }
                @Override public void onStopTrackingTouch(SeekBar sb) { }
            });
            box.addView(s);
        }
        hex.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int i, int j, int k) { }
            @Override public void onTextChanged(CharSequence s, int i, int j, int k) { }
            @Override public void afterTextChanged(Editable e) {
                if (guard[0]) return;
                String t = e.toString().trim();
                if (!isColor(t)) return;
                int c = parse(t);
                col[0] = Color.red(c); col[1] = Color.green(c); col[2] = Color.blue(c); col[3] = Color.alpha(c);
                guard[0] = true;
                for (int x = 0; x < 4; x++) bars[x].setProgress(col[x]);
                setSwatch(a, swatch, c);
                guard[0] = false;
            }
        });

        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        new AlertDialog.Builder(a).setTitle("Renk seç").setView(sv)
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> done.accept(Color.argb(col[3], col[0], col[1], col[2]))).show();
    }

    private static void setSwatch(Activity a, View v, int color) {
        GradientDrawable g = Ui.round(color, Ui.dp(a, 12));
        g.setStroke(Ui.dp(a, 1), Ui.dark(a) ? 0x33ffffff : 0x22000000);
        v.setBackground(g);
    }
}
