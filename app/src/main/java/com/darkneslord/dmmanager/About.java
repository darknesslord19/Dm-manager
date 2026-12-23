package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;
/** Hakkında penceresi: 3B ikon ve açılır kullanıcı bilgisi. */
final class About {
    private About() { }

    // "VIP" artık burada düzenlenmiyor: Premium sınıfı tarafından gerçek lisans durumundan hesaplanıyor.
    private static final String[] KEYS = {"Kullanıcı adı", "Rumuz", "E-posta", "Kayıt"};
    private static final String[] DEFAULTS = {"kullanici", "kullanici", "ornek@eposta.com", "-"};

    static void show(Activity a) {
        LinearLayout root = Ui.column(a);
        LinearLayout hero = Ui.row(a);
        // Orijinaldeki gibi iki temada da koyu, bulanık geçiş ve beyaz yazı.
        hero.setBackground(new GradientDrawable(GradientDrawable.Orientation.BL_TR,
                new int[]{0xff555555, 0xff62646c, 0xff8a7a74}));
        Ui.pad(hero, 10, 0, 10, 0);
        LogoView logo = new LogoView(a);
        hero.addView(logo, Ui.dp(a, 96), Ui.dp(a, 96));
        LinearLayout name = Ui.column(a);
        Ui.pad(name, 12, 0, 0, 0);
        name.addView(Ui.text(a, "DM Manager", 24, Color.WHITE));
        name.addView(Ui.text(a, version(a), 13, 0xffe0e0e0));
        hero.addView(name);
        root.addView(hero, new LinearLayout.LayoutParams(-1, Ui.dp(a, 115)));

        LinearLayout user = Ui.column(a);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            user.removeAllViews();
            View line = new View(a);
            line.setBackgroundColor(Ui.line(a));
            user.addView(line, new LinearLayout.LayoutParams(-1, 1));
            LinearLayout pairs = Ui.column(a);
            Ui.pad(pairs, 24, 10, 24, 14);
            for (int i = 0; i < KEYS.length - 1; i++) {
                LinearLayout r = Ui.row(a);
                Ui.pad(r, 0, 5, 0, 5);
                r.addView(Ui.text(a, KEYS[i], 16, Ui.tx(a)), new LinearLayout.LayoutParams(0, -2, 1));
                r.addView(Ui.text(a, Ui.prefs(a).getString("user" + i, DEFAULTS[i]), 16, Ui.tx(a)));
                pairs.addView(r);
            }
            // VIP: artık elle yazılmıyor, Premium sınıfından (gerçek lisans durumu) geliyor.
            LinearLayout vip = Ui.row(a);
            Ui.pad(vip, 0, 5, 0, 5);
            vip.addView(Ui.text(a, "VIP", 16, Ui.tx(a)), new LinearLayout.LayoutParams(0, -2, 1));
            boolean vipOn = Premium.effectiveActive(a);
            vip.addView(Ui.bold(Ui.text(a, Premium.status(a), 16, vipOn ? 0xffc98a12 : Ui.mu(a))));
            pairs.addView(vip);
            // Kayıt: KEYS'in son elemanı.
            LinearLayout kayit = Ui.row(a);
            Ui.pad(kayit, 0, 5, 0, 5);
            kayit.addView(Ui.text(a, KEYS[KEYS.length - 1], 16, Ui.tx(a)), new LinearLayout.LayoutParams(0, -2, 1));
            kayit.addView(Ui.text(a, Ui.prefs(a).getString("user" + (KEYS.length - 1), DEFAULTS[KEYS.length - 1]), 16, Ui.tx(a)));
            pairs.addView(kayit);
            LinearLayout buttons = Ui.row(a);
            Ui.pad(buttons, 0, 10, 0, 0);
            buttons.addView(link(a, "DAHA FAZLA", () -> edit(a, fill[0])), new LinearLayout.LayoutParams(-2, -2));
            buttons.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1));
            // Premium değilken lisans ekranına geçiş; butonlar arasında boşluk (önceden "GEÇYİNELE" diye yapışıyordu).
            if (!Premium.isActive(a)) {
                TextView go = link(a, "PREMIUM'A GEÇ", () -> a.startActivity(new Intent(a, LoginActivity.class)));
                Ui.pad(go, 0, 8, 22, 8);
                buttons.addView(go, new LinearLayout.LayoutParams(-2, -2));
            }
            buttons.addView(link(a, "YİNELE", () -> { fill[0].run(); Ui.toast(a, "Bilgiler yenilendi"); }));
            pairs.addView(buttons);
            user.addView(pairs);
        };
        LinearLayout about = Ui.column(a);
        View top = new View(a);
        top.setBackgroundColor(Ui.line(a));
        about.addView(top, new LinearLayout.LayoutParams(-1, 1));
        LinearLayout info = Ui.column(a);
        Ui.pad(info, 24, 12, 24, 18);
        line(a, info, "Üretici: Darknes Lord", null, 0);
        line(a, info, "Email: ", "darknes.plus19@gmail.com", 0);
        line(a, info, "Telegram: ", "https://t.me/darknes_lord", 0);
        line(a, info, "Yazılım", null, 10);
        line(a, info, "Geliştirme", null, 0);
        line(a, info, "Özellik ekleme", null, 0);
        about.addView(info);
        user.setVisibility(View.GONE);
        about.setVisibility(View.GONE);

        entry(a, root, R.drawable.f_user, "Kullanıcı Bilgisi", user, open -> { fill[0].run(); logo.tap(open, false); });
        entry(a, root, R.drawable.f_book, "Resmî kılavuz", null, open ->
                Ui.message(a, "Kılavuz", "Dokun: aç\nSatırı yana kaydır: seç\nEşitle düğmesine basılı tut: filtre\nÜst klasör düğmesine basılı tut: yola git\nAlt çubuktan yukarı kaydır: yer imleri\nBasılı tut: menü\nMenüde • işaretli öğeye basılı tut: onaysız yap"));
        entry(a, root, R.drawable.f_thumb, "Önerilen eğitimler", null, open -> Ui.message(a, "Eğitimler", "Sonraki aşamada eklenecek."));
        entry(a, root, R.drawable.f_trend, "Sürüm notları", null, open -> changelog(a));
        entry(a, root, R.drawable.f_rocket, "Güncellemeleri kontrol edin", null, open -> Ui.message(a, "Güncelleme", "Güncelleme denetimi henüz yok."));
        entry(a, root, R.drawable.f_info, "Hakkında", about, open -> logo.tap(open, open));

        ScrollView sv = new ScrollView(a);
        sv.addView(root);
        new AlertDialog.Builder(a).setView(sv).show();
    }

    /** Sürüm notlarını assets/changelog.html içinden şık biçimde gösterir. */
    private static void changelog(Activity a) {
        android.webkit.WebView w = new android.webkit.WebView(a);
        w.setBackgroundColor(0x00000000);
        w.getSettings().setJavaScriptEnabled(true);
        w.loadUrl("file:///android_asset/changelog.html" + (Ui.dark(a) ? "?dark=1" : ""));
        AlertDialog d = new AlertDialog.Builder(a).setTitle("Sürüm " + version(a)).setView(w)
                .setPositiveButton("Kapat", null).create();
        d.show();
        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        if (d.getWindow() != null)
            d.getWindow().setLayout(Math.min(Ui.dp(a, 520), dm.widthPixels - Ui.dp(a, 24)), (int) (dm.heightPixels * 0.85f));
    }

    private static TextView link(Activity a, String text, Runnable run) {
        TextView t = Ui.text(a, text, 14, Ui.accent(a));
        Ui.pad(t, 0, 8, 0, 8);
        t.setOnClickListener(v -> run.run());
        return t;
    }

    /** Hakkında satırı; bağlantı verilirse tema renginde ve dokunulabilir. */
    private static void line(Activity a, LinearLayout box, String text, String link, int gapDp) {
        SpannableString s = new SpannableString(link == null ? text : text + link);
        if (link != null) s.setSpan(new ForegroundColorSpan(Ui.accent(a)), text.length(), s.length(), 0);
        TextView t = Ui.text(a, s, 16, Ui.tx(a));
        Ui.pad(t, 0, 2 + gapDp, 0, 2);
        if (link != null) t.setOnClickListener(v -> {
            try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link.startsWith("https://") ? link : "mailto:" + link))); }
            catch (ActivityNotFoundException e) { Ui.toast(a, "Açacak uygulama bulunamadı"); }
        });
        box.addView(t);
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
        r.addView(v, Ui.dp(a, 25), Ui.dp(a, 25));
        TextView t = Ui.text(a, name, 15, Ui.tx(a));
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
            // Bir bölüm açıkken orijinaldeki gibi yalnız o bölüm görünür (üstteki resim kalır).
            for (int i = 1; i < root.getChildCount(); i++) {
                View other = root.getChildAt(i);
                if (other == r || other == panel) continue;
                if (open) {
                    other.setTag(other.getVisibility());
                    other.setVisibility(View.GONE);
                } else if (other.getTag() instanceof Integer) other.setVisibility((Integer) other.getTag());
            }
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

    private static String version(android.app.Activity a) {
        try {
            android.content.pm.PackageInfo p = a.getPackageManager().getPackageInfo(a.getPackageName(), 0);
            return p.versionName + " (" + p.versionCode + ")";
        } catch (android.content.pm.PackageManager.NameNotFoundException e) { return ""; }
    }
}
