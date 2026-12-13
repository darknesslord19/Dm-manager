package com.darkneslord.dmmanager;

import android.app.*;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.*;
import android.widget.*;

/** Başlatıcı simgesi: 6 renk, açık / koyu / arka plansız. */
final class LauncherIcon {
    private LauncherIcon() { }

    private static final String[] KEYS = {"blue", "ocean", "emerald", "crimson", "violet", "amber"};
    private static final String[] NAMES = {"Varsayılan", "Okyanus", "Zümrüt", "Kızıl", "Menekşe", "Kehribar"};
    private static final int[] SHADES = {0xff2f3e55, 0xff17497a, 0xff175e48, 0xff8b2030, 0xff452a7a, 0xff96480f};
    private static final String[] BACKS = {"light", "dark", "none"};
    private static final String[] BACK_NAMES = {"Açık arka plan (uyarlanabilir)", "Koyu arka plan (uyarlanabilir)", "Arka plan yok (sistemden etkilenir)"};

    static String current(Context c) {
        SharedPreferences p = Ui.prefs(c);
        return NAMES[p.getInt("iconColor", 0)] + (p.getBoolean("iconFollow", false) ? " · temayı takip eder" : "");
    }

    private static int drawable(Context c, int color, int back) {
        return c.getResources().getIdentifier("icon_" + KEYS[color] + "_" + BACKS[back], "drawable", R.class.getPackage().getName());
    }

    /** "Temayı takip et" açıksa tema değiştiğinde simgeyi de değiştirir. */
    static void follow(Context c) {
        SharedPreferences p = Ui.prefs(c);
        if (p.getBoolean("iconFollow", false)) apply(c, p.getInt("iconColor", 0), Ui.dark(c) ? 1 : 0);
    }

    private static void apply(Context c, int color, int back) {
        PackageManager pm = c.getPackageManager();
        // Klonlanmış kopyada paket adı değişir, sınıf adları değişmez.
        String classes = R.class.getPackage().getName() + ".Icon_";
        ComponentName wanted = new ComponentName(c.getPackageName(), classes + KEYS[color] + "_" + BACKS[back]);
        if (pm.getComponentEnabledSetting(wanted) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return;
        // Önce yenisi açılır ki başlatıcıda hiç simgesiz kalınmasın.
        pm.setComponentEnabledSetting(wanted, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
        for (String k : KEYS) for (String b : BACKS) {
            ComponentName other = new ComponentName(c.getPackageName(), classes + k + "_" + b);
            if (!other.equals(wanted))
                pm.setComponentEnabledSetting(other, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        }
    }

    static void show(Activity a, Runnable done) {
        SharedPreferences p = Ui.prefs(a);
        int[] color = {p.getInt("iconColor", 0)}, back = {p.getInt("iconBack", 2)};

        LinearLayout box = Ui.column(a);
        Ui.pad(box, 24, 8, 24, 0);
        FrameLayout stage = new FrameLayout(a);
        stage.setBackground(Ui.round(Ui.dark(a) ? 0xff2a2a2a : 0xffe7ecf0, Ui.dp(a, 4)));
        ImageView preview = new ImageView(a);
        stage.addView(preview, new FrameLayout.LayoutParams(Ui.dp(a, 72), Ui.dp(a, 72), Gravity.CENTER));
        box.addView(stage, -1, Ui.dp(a, 100));

        Switch follow = new Switch(a);
        follow.setText("Uygulama temasını takip et");
        follow.setChecked(p.getBoolean("iconFollow", false));
        box.addView(follow, -1, Ui.dp(a, 48));
        View line = new View(a);
        line.setBackgroundColor(Ui.line(a));
        box.addView(line, -1, 1);

        box.addView(heading(a, "Arka plan stili"));
        RadioGroup group = new RadioGroup(a);
        for (int i = 0; i < BACKS.length; i++) {
            RadioButton r = new RadioButton(a);
            r.setId(i + 1);
            r.setText(BACK_NAMES[i]);
            group.addView(r, -1, Ui.dp(a, 38));
        }
        box.addView(group);
        box.addView(heading(a, "Simge rengi"));
        GridLayout grid = new GridLayout(a);
        grid.setColumnCount(3);
        TextView[] chips = new TextView[KEYS.length];

        Runnable update = () -> {
            int b = follow.isChecked() ? (Ui.dark(a) ? 1 : 0) : back[0];
            preview.setImageResource(drawable(a, color[0], b));
            preview.setAlpha(0.3f);
            preview.animate().alpha(1f).setDuration(220).start();
            for (int i = 0; i < group.getChildCount(); i++) group.getChildAt(i).setEnabled(!follow.isChecked());
            for (int i = 0; i < chips.length; i++) chips[i].setText((i == color[0] ? "✓ " : "") + NAMES[i]);
        };

        for (int i = 0; i < KEYS.length; i++) {
            int k = i;
            chips[i] = Ui.text(a, NAMES[i], 13, Color.WHITE);
            chips[i].setGravity(Gravity.CENTER);
            chips[i].setBackground(Ui.round(SHADES[i], Ui.dp(a, 2)));
            chips[i].setOnClickListener(v -> { color[0] = k; update.run(); });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.height = Ui.dp(a, 34);
            lp.setMargins(Ui.dp(a, 2), Ui.dp(a, 2), Ui.dp(a, 2), Ui.dp(a, 2));
            grid.addView(chips[i], lp);
        }
        box.addView(grid);
        group.check(back[0] + 1);
        group.setOnCheckedChangeListener((g, id) -> { back[0] = id - 1; update.run(); });
        follow.setOnCheckedChangeListener((v, on) -> update.run());
        update.run();

        ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        new AlertDialog.Builder(a).setTitle("Başlatıcı simgesi").setView(scroll)
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    boolean on = follow.isChecked();
                    p.edit().putInt("iconColor", color[0]).putInt("iconBack", back[0]).putBoolean("iconFollow", on).apply();
                    apply(a, color[0], on ? (Ui.dark(a) ? 1 : 0) : back[0]);
                    Ui.toast(a, "Simge değişti. Ana ekrana gelmesi birkaç saniye sürebilir.");
                    done.run();
                }).show();
    }

    private static TextView heading(Activity a, String text) {
        TextView t = Ui.text(a, text, 13, Ui.mu(a));
        Ui.pad(t, 0, 10, 0, 4);
        return t;
    }
}
