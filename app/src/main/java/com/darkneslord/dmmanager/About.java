package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;
/** Hakkında penceresi: 3B ikon ve açılır kullanıcı bilgisi. */
final class About {
    private About() { }

    private static final String[] KEYS = {"Kullanıcı adı", "Rumuz", "E-posta", "VIP", "Kayıt"};
    private static final String[] DEFAULTS = {"kullanici", "kullanici", "ornek@eposta.com", "Ömür boyu", "-"};

    static void show(Activity a) {
        LinearLayout root = Ui.column(a);
        LinearLayout hero = Ui.row(a);
        boolean dark = Ui.dark(a);
        hero.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, dark
                ? new int[]{0xff4a4a4a, 0xff5a5262, 0xff3f4652} : new int[]{0xffd7dbe0, 0xffd9cfd6, 0xffc7cedb}));
        Ui.pad(hero, 14, 10, 14, 10);
        LogoView logo = new LogoView(a);
        hero.addView(logo, Ui.dp(a, 116), Ui.dp(a, 116));
        LinearLayout name = Ui.column(a);
        Ui.pad(name, 12, 0, 0, 0);
        name.addView(Ui.text(a, "DM Manager", 24, Ui.tx(a)));
        name.addView(Ui.text(a, "2.1", 13, Ui.mu(a)));
        hero.addView(name);
        root.addView(hero);

        LinearLayout user = Ui.column(a);
        Ui.pad(user, 56, 4, 20, 8);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            user.removeAllViews();
            for (int i = 0; i < KEYS.length; i++) {
                LinearLayout r = Ui.row(a);
                Ui.pad(r, 0, 4, 0, 4);
                r.addView(Ui.text(a, KEYS[i], 13, Ui.mu(a)), new LinearLayout.LayoutParams(0, -2, 1));
                r.addView(Ui.text(a, Ui.prefs(a).getString("user" + i, DEFAULTS[i]), 13, Ui.tx(a)));
                user.addView(r);
            }
            LinearLayout buttons = Ui.row(a);
            buttons.setGravity(Gravity.END);
            buttons.addView(link(a, "Daha fazla", () -> edit(a, fill[0])));
            buttons.addView(link(a, "Yinele", () -> { fill[0].run(); Ui.toast(a, "Bilgiler yenilendi"); }));
            user.addView(buttons);
        };
        TextView about = Ui.text(a, "Üretici: DM\nÇift panelli dosya yöneticisi.", 13, Ui.tx(a));
        Ui.pad(about, 56, 6, 20, 14);
        user.setVisibility(View.GONE);
        about.setVisibility(View.GONE);

        entry(a, root, R.drawable.f_user, "Kullanıcı Bilgisi", user, open -> { fill[0].run(); logo.tap(open, false); });
        entry(a, root, R.drawable.f_book, "Resmî kılavuz", null, open ->
                Ui.message(a, "Kılavuz", "Dokun: aç\nSatırı yana kaydır: seç\nBasılı tut: menü\nMenüde • işaretli öğeye basılı tut: onaysız yap"));
        entry(a, root, R.drawable.f_thumb, "Önerilen eğitimler", null, open -> Ui.message(a, "Eğitimler", "Sonraki aşamada eklenecek."));
        entry(a, root, R.drawable.f_trend, "Sürüm notları", null, open ->
                Ui.message(a, "Sürüm 2.1", "Tema rengi klasörlere de uygulanır. Yazılar kalınlaştırıldı. Bu pencere yenilendi."));
        entry(a, root, R.drawable.f_rocket, "Güncellemeleri kontrol edin", null, open -> Ui.message(a, "Güncelleme", "Güncelleme denetimi henüz yok."));
        entry(a, root, R.drawable.f_info, "Hakkında", about, open -> logo.tap(open, open));

        ScrollView sv = new ScrollView(a);
        sv.addView(root);
        new AlertDialog.Builder(a).setView(sv).show();
    }

    private static TextView link(Activity a, String text, Runnable run) {
        TextView t = Ui.bold(Ui.text(a, text, 13, Ui.accent(a)));
        Ui.pad(t, 12, 8, 0, 8);
        t.setOnClickListener(v -> run.run());
        return t;
    }

    /** İkon, ad ve ok; panel verilirse satır onu açıp kapatır. */
    private static void entry(Activity a, LinearLayout root, int icon, String name, View panel, Consumer<Boolean> click) {
        if (root.getChildCount() > 1) {
            View line = new View(a);
            line.setBackgroundColor(Ui.line(a));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 1);
            lp.setMarginStart(Ui.dp(a, 56));
            root.addView(line, lp);
        }
        LinearLayout r = Ui.row(a);
        Ui.pad(r, 15, 15, 14, 15);
        Ui.ripple(r);
        ImageView v = new ImageView(a);
        v.setImageDrawable(Ui.icon(a, icon, Ui.tx(a)));
        r.addView(v, Ui.dp(a, 26), Ui.dp(a, 26));
        TextView t = Ui.text(a, name, 16, Ui.tx(a));
        Ui.pad(t, 15, 0, 0, 0);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView arrow = new ImageView(a);
        arrow.setImageDrawable(Ui.icon(a, R.drawable.i_right, Ui.mu(a)));
        r.addView(arrow, Ui.dp(a, 18), Ui.dp(a, 18));
        root.addView(r);
        if (panel != null) root.addView(panel);
        r.setOnClickListener(x -> {
            boolean open = panel != null && panel.getVisibility() != View.VISIBLE;
            click.accept(open);
            if (panel == null) return;
            panel.setVisibility(open ? View.VISIBLE : View.GONE);
            arrow.animate().rotation(open ? 90 : 0).setDuration(150).start();
        });
    }

    private static void edit(Activity a, Runnable done) {
        EditText[] fields = new EditText[KEYS.length];
        for (int i = 0; i < KEYS.length; i++) fields[i] = Ui.field(a, Ui.prefs(a).getString("user" + i, DEFAULTS[i]), KEYS[i]);
        new AlertDialog.Builder(a).setTitle("Bilgileri düzenle").setView(Ui.boxed(a, fields))
                .setNegativeButton("İptal", null).setPositiveButton("Kaydet", (d, w) -> {
                    SharedPreferences.Editor e = Ui.prefs(a).edit();
                    for (int i = 0; i < KEYS.length; i++) e.putString("user" + i, fields[i].getText().toString().trim());
                    e.apply();
                    done.run();
                }).show();
    }
}
