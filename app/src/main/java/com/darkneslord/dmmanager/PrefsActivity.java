package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.text.SimpleDateFormat;

/** Tercihler: yalnızca gerçekten çalışan ayarlar. */
public class PrefsActivity extends BaseActivity {
    private static final int[] COLORS = {0xff303030, 0xff000000, 0xffececec, 0xff039be5, 0xff1e88e5, 0xff3949ab,
            0xffea967a, 0xffec7098, 0xff6e57b0, 0xff8dc158, 0xff43a047, 0xff00897b};
    private static final int[] MONET = {0xff816ca8, 0xff958da5, 0xffb58392};

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        build();
    }

    private void build() {
        SharedPreferences s = Ui.prefs(this);
        LinearLayout root = Ui.column(this);
        root.addView(header("Tercihler"));
        LinearLayout l = Ui.column(this);

        category(l, "Görünüm");
        String[] themes = {"Sistemi takip et", "Açık", "Koyu"};
        option(l, "Tema", themes[s.getInt("theme", 1)], () -> Ui.list(this, "Tema", Arrays.asList(themes), i -> {
            s.edit().putInt("theme", i).apply();
            recreate();
        }));
        option(l, "Tema rengi", String.format("#%06X", Ui.bar(this) & 0xffffff), this::colors);
        option(l, "Başlatıcı simgesi", LauncherIcon.current(this), () -> LauncherIcon.show(this, this::build));
        option(l, "Gizli dosyalar", s.getBoolean("hidden", true) ? "Gösteriliyor" : "Gizli", () -> {
            s.edit().putBoolean("hidden", !s.getBoolean("hidden", true)).apply();
            build();
        });
        option(l, "Tarih saat biçimi", Ui.DATES[s.getInt("date", 0)], () -> Ui.list(this, "Tarih saat biçimi", Arrays.asList(Ui.DATES), i -> {
            s.edit().putInt("date", i).apply();
            recreate();
        }));

        category(l, "Genel");
        Switch backup = new Switch(this);
        backup.setText("Yedek dosya oluştur\nDosyayı kaydederken eski hâli .bak olarak saklanır.");
        backup.setTextSize(15);
        backup.setTextColor(Ui.tx(this));
        backup.setChecked(s.getBoolean("backup", true));
        backup.setOnCheckedChangeListener((v, on) -> s.edit().putBoolean("backup", on).apply());
        Ui.pad(backup, 20, 12, 20, 12);
        l.addView(backup, -1, -2);

        ScrollView sv = new ScrollView(this);
        sv.addView(l);
        root.addView(sv);
        setContentView(root);
    }

    private void category(LinearLayout l, String name) {
        TextView t = Ui.bold(Ui.text(this, name, 14, Ui.accent(this)));
        Ui.pad(t, 20, 18, 20, 4);
        l.addView(t);
    }

    private void option(LinearLayout l, String name, String value, Runnable run) {
        LinearLayout r = Ui.column(this);
        Ui.pad(r, 20, 12, 20, 12);
        Ui.ripple(r);
        r.addView(Ui.text(this, name, 16, Ui.tx(this)));
        r.addView(Ui.text(this, value, 13, Ui.mu(this)));
        r.setOnClickListener(v -> run.run());
        l.addView(r);
    }

    private void colors() {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(this);
        Ui.pad(box, 20, 20, 20, 18);
        TextView title = Ui.text(this, "Tema rengi", 20, Ui.tx(this));
        Ui.pad(title, 0, 0, 0, 12);
        box.addView(title);
        box.addView(grid(d, COLORS));
        TextView m = Ui.text(this, "———   İzlenimci Renkler   ———", 13, Ui.mu(this));
        m.setGravity(Gravity.CENTER);
        Ui.pad(m, 0, 8, 0, 8);
        box.addView(m);
        box.addView(grid(d, MONET));
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        d.setContentView(sv);
        d.show();
        d.getWindow().setLayout(Math.min(Ui.dp(this, 340), getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 32)), -2);
    }

    private GridLayout grid(Dialog d, int[] colors) {
        GridLayout g = new GridLayout(this);
        g.setColumnCount(3);
        for (int color : colors) {
            boolean on = color == Ui.bar(this);
            TextView t = Ui.text(this, on ? "✓" : "", 26, Color.luminance(color) > 0.5 ? 0xff222222 : 0xffffffff);
            t.setGravity(Gravity.CENTER);
            GradientDrawable bg = Ui.round(color, Ui.dp(this, 22));
            bg.setStroke(1, 0xff999999);
            t.setBackground(bg);
            t.setContentDescription(String.format("#%06X", color & 0xffffff));
            t.setOnClickListener(v -> {
                Ui.prefs(this).edit().putInt("color", color).apply();
                d.dismiss();
                recreate();
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.height = Ui.dp(this, 52);
            lp.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
            g.addView(t, lp);
        }
        return g;
    }
}
