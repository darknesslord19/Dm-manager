package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.function.Consumer;

/** Soldan açılan "Geçici proje" çekmecesi: düzenleyiciler ve açık sınıflar. */
final class Project {
    private Project() { }

    /** Düzenleyici açıkken projeye verilen ad. */
    static String title = "Geçici proje";

    static Dialog show(Activity a, Runnable dexHome, Runnable arsc, Collection<String> classes, String current, Consumer<String> open, Runnable close) {
        Dialog d = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        int width = a.getResources().getDisplayMetrics().widthPixels * 69 / 100;
        WindowInsets insets = a.getWindow().getDecorView().getRootWindowInsets();
        int top = insets == null ? 0 : insets.getSystemWindowInsetTop();

        FrameLayout root = new FrameLayout(a);
        View dim = new View(a);
        dim.setBackgroundColor(0x99000000);
        root.addView(dim, -1, -1);
        LinearLayout box = Ui.column(a);
        box.setBackgroundColor(Ui.bg(a));
        box.setElevation(Ui.dp(a, 16));
        box.setClickable(true);
        // Soldan kayarak kapanır, sonra pencere atılır.
        Runnable slide = () -> {
            dim.animate().alpha(0).setDuration(180).start();
            box.animate().translationX(-width).setDuration(180).withEndAction(d::dismiss).start();
        };
        dim.setOnClickListener(v -> slide.run());

        LinearLayout head = Ui.row(a);
        head.setBackgroundColor(Ui.bar(a));
        Ui.pad(head, 0, 0, 0, 0);
        head.setPadding(0, top, 0, 0);
        TextView name = Ui.text(a, title, 20, Ui.onBar(a));
        name.setSingleLine(true);
        Ui.pad(name, 16, 0, 0, 0);
        head.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(Ui.button(a, R.drawable.g_edit, Ui.onBar(a), "Proje adı", () -> Ui.ask(a, "Proje adı", title, value -> {
            if (value.trim().isEmpty()) return;
            title = value.trim();
            name.setText(title);
        })), Ui.dp(a, 48), Ui.dp(a, 56));
        View[] more = new View[1];
        more[0] = Ui.button(a, R.drawable.i_more, Ui.onBar(a), "Proje seçenekleri", () -> {
            PopupMenu menu = new PopupMenu(a, more[0]);
            menu.getMenu().add("Kapat");
            menu.setOnMenuItemClickListener(x -> { d.dismiss(); close.run(); return true; });
            menu.show();
        });
        head.addView(more[0], Ui.dp(a, 48), Ui.dp(a, 56));
        box.addView(head, -1, Ui.dp(a, 56) + top);

        LinearLayout body = Ui.column(a);
        Ui.pad(body, 4, 6, 4, 6);
        if (dexHome != null) row(a, d, body, R.drawable.m_home, "Dex Editör plus", null, current == null, dexHome);
        if (arsc != null) row(a, d, body, R.drawable.m_home, "Arsc Editör plus", null, false, arsc);
        for (String type : classes) {
            String full = type.substring(1, type.length() - 1);
            row(a, d, body, R.drawable.i_pencil, full.substring(full.lastIndexOf('/') + 1), full, type.equals(current), () -> open.accept(type));
        }
        ScrollView scroll = new ScrollView(a);
        scroll.addView(body);
        box.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(box, new FrameLayout.LayoutParams(width, -1));

        d.setContentView(root);
        d.setOnKeyListener((x, code, event) -> {
            if (code != KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() == KeyEvent.ACTION_UP) slide.run();
            return true;
        });
        Window w = d.getWindow();
        w.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(0);
        w.setNavigationBarColor(a.getWindow().getNavigationBarColor());
        // Durum çubuğunun arkasına kadar uzanır; gezinme çubuğu düzenleyicideki gibi kalır.
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | (a.getWindow().getDecorView().getSystemUiVisibility() & View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR));
        w.setWindowAnimations(0);
        w.setLayout(-1, -1);
        box.setTranslationX(-width);
        dim.setAlpha(0);
        d.show();
        box.animate().translationX(0).setDuration(220).start();
        dim.animate().alpha(1).setDuration(220).start();
        return d;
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
