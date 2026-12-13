package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
/** Hakkında penceresi: 3B ikon ve açılır kullanıcı bilgisi. */
final class About {
    private About() { }

    private static final String[] KEYS = {"Kullanıcı adı", "Rumuz", "E-posta", "VIP", "Kayıt"};
    private static final String[] DEFAULTS = {"kullanici", "kullanici", "ornek@eposta.com", "Ömür boyu", "-"};

    static void show(Activity a) {
        LinearLayout root = Ui.column(a);
        LinearLayout hero = Ui.row(a);
        hero.setBackgroundColor(Ui.dark(a) ? 0xff4a4a4a : 0xffd7dbe0);
        Ui.pad(hero, 10, 8, 10, 8);
        LogoView logo = new LogoView(a);
        hero.addView(logo, Ui.dp(a, 120), Ui.dp(a, 120));
        LinearLayout name = Ui.column(a);
        Ui.pad(name, 10, 0, 0, 0);
        name.addView(Ui.bold(Ui.text(a, "DM Manager", 20, Ui.tx(a))));
        name.addView(Ui.text(a, "2.0", 13, Ui.mu(a)));
        hero.addView(name);
        root.addView(hero);

        LinearLayout user = Ui.column(a);
        Ui.pad(user, 40, 0, 20, 4);
        Runnable fill = () -> {
            user.removeAllViews();
            for (int i = 0; i < KEYS.length; i++)
                user.addView(Ui.text(a, KEYS[i] + ":  " + Ui.prefs(a).getString("user" + i, DEFAULTS[i]), 13, Ui.tx(a)));
            TextView more = Ui.bold(Ui.text(a, "Daha fazla", 13, 0xff1e88e5));
            Ui.pad(more, 0, 8, 0, 8);
            user.addView(more);
            more.setOnClickListener(v -> edit(a));
        };
        TextView about = Ui.text(a, "Üretici: DM\nÇift panelli dosya yöneticisi.", 13, Ui.tx(a));
        Ui.pad(about, 40, 0, 20, 8);
        user.setVisibility(View.GONE);
        about.setVisibility(View.GONE);
        root.addView(Ui.entry(a, "Kullanıcı Bilgisi", () -> {
            boolean open = user.getVisibility() != View.VISIBLE;
            fill.run();
            user.setVisibility(open ? View.VISIBLE : View.GONE);
            logo.tap(open, false);
        }));
        root.addView(user);
        root.addView(Ui.entry(a, "Resmî kılavuz", () -> Ui.message(a, "Kılavuz", "Dokun: aç\nSatırı yana kaydır: seç\nBasılı tut: menü\nMenüde • işaretli öğeye basılı tut: onaysız yap")));
        root.addView(Ui.entry(a, "Sürüm notları", () -> Ui.message(a, "Sürüm 2.0", "Arayüz Android'in kendi bileşenleriyle yeniden yazıldı.")));
        root.addView(Ui.entry(a, "Hakkında", () -> {
            boolean open = about.getVisibility() != View.VISIBLE;
            about.setVisibility(open ? View.VISIBLE : View.GONE);
            logo.tap(open, open);
        }));
        root.addView(about);
        ScrollView sv = new ScrollView(a);
        sv.addView(root);
        new AlertDialog.Builder(a).setView(sv).show();
    }

    private static void edit(Activity a) {
        EditText[] fields = new EditText[KEYS.length];
        for (int i = 0; i < KEYS.length; i++) fields[i] = Ui.field(a, Ui.prefs(a).getString("user" + i, DEFAULTS[i]), KEYS[i]);
        new AlertDialog.Builder(a).setTitle("Bilgileri düzenle").setView(Ui.boxed(a, fields))
                .setNegativeButton("İptal", null).setPositiveButton("Kaydet", (d, w) -> {
                    SharedPreferences.Editor e = Ui.prefs(a).edit();
                    for (int i = 0; i < KEYS.length; i++) e.putString("user" + i, fields[i].getText().toString().trim());
                    e.apply();
                }).show();
    }
}
