package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.function.Consumer;

/** Soldan açılan "Geçici proje" çekmecesi: düzenleyiciler ve açık sınıflar. */
final class Project {
    private Project() { }

    static void show(Activity a, Runnable dexHome, Runnable arsc, Collection<String> classes, String current, Consumer<String> open, Runnable close) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(a);
        box.setBackgroundColor(Ui.bg(a));
        LinearLayout head = Ui.row(a);
        head.setBackgroundColor(Ui.bar(a));
        TextView title = Ui.text(a, "Geçici proje", 20, Ui.onBar(a));
        Ui.pad(title, 16, 0, 0, 0);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(Ui.button(a, R.drawable.i_exit, Ui.onBar(a), "Kapat", () -> { d.dismiss(); close.run(); }), Ui.dp(a, 52), Ui.dp(a, 56));
        box.addView(head, -1, Ui.dp(a, 56));
        LinearLayout body = Ui.column(a);
        Ui.pad(body, 4, 6, 4, 6);
        if (dexHome != null) row(a, d, body, R.drawable.m_home, "Dex Editör plus", null, false, dexHome);
        if (arsc != null) row(a, d, body, R.drawable.m_home, "Arsc Editör plus", null, false, arsc);
        for (String type : classes) {
            String full = type.substring(1, type.length() - 1);
            row(a, d, body, R.drawable.i_pencil, full.substring(full.lastIndexOf('/') + 1), full, type.equals(current), () -> open.accept(type));
        }
        ScrollView scroll = new ScrollView(a);
        scroll.addView(body);
        box.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        d.setContentView(box);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Ui.bg(a)));
        w.setGravity(Gravity.START | Gravity.TOP);
        WindowManager.LayoutParams p = w.getAttributes();
        p.windowAnimations = android.R.style.Animation_Translucent;
        w.setAttributes(p);
        d.show();
        w.getDecorView().setPadding(0, 0, 0, 0);
        w.setLayout(a.getResources().getDisplayMetrics().widthPixels * 69 / 100, -1);
    }

    private static void row(Activity a, Dialog d, LinearLayout body, int icon, String name, String sub, boolean on, Runnable run) {
        LinearLayout r = Ui.row(a);
        Ui.pad(r, 10, 8, 10, 8);
        r.setMinimumHeight(Ui.dp(a, 54));
        Ui.ripple(r);
        if (on) r.setBackground(Ui.round(Ui.accent(a) & 0x00ffffff | 0x22000000, Ui.dp(a, 4)));
        ImageView v = new ImageView(a);
        v.setImageDrawable(Ui.icon(a, icon, on ? Ui.accent(a) : Ui.tx(a)));
        r.addView(v, Ui.dp(a, 22), Ui.dp(a, 22));
        LinearLayout col = Ui.column(a);
        Ui.pad(col, 12, 0, 0, 0);
        col.addView(Ui.text(a, name, 16, on ? Ui.accent(a) : Ui.tx(a)));
        if (sub != null) col.addView(Ui.text(a, sub, 11, Ui.mu(a)));
        r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        r.setOnClickListener(x -> { d.dismiss(); run.run(); });
        body.addView(r);
    }
}
