package com.darkneslord.dmmanager;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import bin.mt.plugin.api.LocalString;
import bin.mt.plugin.api.preference.PluginPreference;
import java.io.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Eklenti Yöneticisi. */
public class PluginActivity extends BaseActivity {
    private LinearLayout list;

    private int tab;
    private final TextView[] tabs = new TextView[2];
    private final View[] lines = new View[2];
    /** GitHub listesi; null: henüz alınmadı. */
    private List<Store.Item> remote;
    private String problem, loaded = "";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.column(this);
        LinearLayout h = header("Eklenti Yöneticisi");
        action(h, R.drawable.m_refresh, "Yenile", this::reload);
        action(h, R.drawable.i_plus, "Eklenti yükle", () -> Premium.run(this, "Eklenti yükleme", () -> Chooser.pick(this, new File(MainActivity.STORAGE), "Eklenti (.mtp ya da .zip) seç",
                f -> f.getName().toLowerCase(Locale.ROOT).matches(".*\\.(mtp|zip)"), f -> install(this, f, this::fill))));
        root.addView(h);
        LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(Ui.bar(this));
        String[] names = {"KURULU", "PLUGIN"};
        for (int i = 0; i < 2; i++) {
            int k = i;
            LinearLayout col = Ui.column(this);
            Ui.ripple(col);
            tabs[i] = Ui.text(this, names[i], 14, Ui.onBar(this));
            tabs[i].setGravity(Gravity.CENTER);
            col.addView(tabs[i], new LinearLayout.LayoutParams(-1, 0, 1));
            lines[i] = new View(this);
            col.addView(lines[i], -1, Ui.dp(this, 2));
            col.setOnClickListener(v -> {
                tab = k;
                if (k == 1 && remote == null && problem == null) reload();
                fill();
            });
            bar.addView(col, new LinearLayout.LayoutParams(0, -1, 1));
        }
        root.addView(bar, -1, Ui.dp(this, 44));
        list = Ui.column(this);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        fill();
    }

    private void reload() {
        if (tab == 0) { fill(); return; }
        remote = null;
        problem = null;
        String link = loaded = Store.link(this);
        Context app = getApplicationContext();
        fill();
        Ui.IO.execute(() -> {
            List<Store.Item> result = null;
            String error = null;
            try { result = Store.list(app); } catch (Exception e) { error = Ui.error(e); }
            List<Store.Item> r = result;
            String m = error;
            Ui.MAIN.post(() -> {
                if (isDestroyed() || !link.equals(loaded)) return;
                remote = r;
                problem = m;
                fill();
            });
        });
    }

    /** Uyarır, derler ve kurar; .zip verilirse içindeki bütün .mtp dosyalarını. */
    static void install(android.app.Activity a, File mtp, Runnable after) {
        if (mtp.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
            installAll(a, mtp, after);
            return;
        }
        Ui.confirm(a, "Eklenti yüklensin mi?", mtp.getName()
                + "\n\nEklenti, uygulamanın bütün izinleriyle çalışır (dosyaların ve internet dahil). Yalnız güvendiğin eklentileri yükle.", "Yükle",
                () -> {
                    Context app = a.getApplicationContext();
                    Ui.task(a, () -> Plugins.install(app, mtp), i -> {
                        if (i == null) return;
                        Ui.toast(a, i.name + " yüklendi");
                        after.run();
                    });
                });
    }

    private static void installAll(android.app.Activity a, File archive, Runnable after) {
        Ui.confirm(a, "Eklentiler yüklensin mi?", archive.getName()
                + "\n\nİçindeki bütün .mtp dosyaları yüklenir; her biri uygulamanın bütün izinleriyle çalışır. Yalnız güvendiğin eklentileri yükle. Birkaç dakika sürebilir.", "Yükle",
                () -> {
                    Context app = a.getApplicationContext();
                    Ui.task(a, () -> {
                        int done = 0;
                        List<String> failed = new ArrayList<>();
                        File one = new File(app.getCacheDir(), "toplu.mtp");
                        try (ZipFile zip = new ZipFile(archive)) {
                            for (ZipEntry e : Collections.list(zip.entries())) {
                                if (e.isDirectory() || !e.getName().toLowerCase(Locale.ROOT).endsWith(".mtp")) continue;
                                try {
                                    try (InputStream in = zip.getInputStream(e); OutputStream out = new FileOutputStream(one)) {
                                        out.write(Engine.readUpTo(in, 20 << 20));
                                    }
                                    Plugins.install(app, one);
                                    done++;
                                } catch (Exception | LinkageError x) {
                                    failed.add(e.getName() + ": " + x.getMessage());
                                }
                            }
                        } finally {
                            one.delete();
                        }
                        if (done == 0 && failed.isEmpty()) throw new IOException("Zip içinde .mtp yok");
                        return done + " eklenti yüklendi" + (failed.isEmpty() ? "" : "\n\nYüklenemeyen:\n" + String.join("\n", failed));
                    }, message -> {
                        if (message == null) return;
                        Ui.message(a, "Eklenti", message);
                        after.run();
                    });
                });
    }

    private void fill() {
        list.removeAllViews();
        for (int i = 0; i < 2; i++) {
            tabs[i].setAlpha(i == tab ? 1f : 0.65f);
            lines[i].setBackgroundColor(i == tab ? Ui.accent(this) : 0);
        }
        if (tab == 0) installed();
        else github();
    }

    private void note(String s) {
        TextView t = Ui.text(this, s, 14, Ui.mu(this));
        Ui.pad(t, 20, 24, 20, 0);
        list.addView(t);
    }

    /** MT'deki gibi kart: simge, ad ve sürüm, açıklama, sağda anahtar ya da düğme. */
    private LinearLayout card(File png, String name, String version, String description, View right) {
        LinearLayout r = Ui.row(this);
        Ui.pad(r, 14, 12, 10, 12);
        r.setBackground(Ui.round(Ui.card(this), Ui.dp(this, 4)));
        r.setElevation(Ui.dp(this, 2));
        ImageView icon = new ImageView(this);
        if (png != null && png.isFile()) icon.setImageBitmap(BitmapFactory.decodeFile(png.getPath()));
        else icon.setImageResource(R.drawable.icon); // simgesi olmayan eklentide DM logosu
        r.addView(icon, Ui.dp(this, 36), Ui.dp(this, 36));
        LinearLayout col = Ui.column(this);
        Ui.pad(col, 12, 0, 8, 0);
        col.addView(Ui.text(this, name + (version.isEmpty() ? "" : "  " + version), 16, Ui.tx(this)));
        if (!description.isEmpty()) {
            TextView d = Ui.text(this, description, 12, Ui.mu(this));
            d.setMaxLines(3);
            col.addView(d);
        }
        r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(right);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), 0);
        list.addView(r, p);
        return r;
    }

    /** Üst çubuğun rengini izleyen düğme. */
    private TextView button(String text) {
        TextView b = Ui.text(this, text.toUpperCase(new Locale("tr")), 14, Ui.onBar(this));
        b.setContentDescription(text);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setMinWidth(Ui.dp(this, 84));
        b.setMinHeight(Ui.dp(this, 36));
        Ui.pad(b, 14, 6, 14, 6);
        android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
        shape.setColor(Ui.bar(this));
        shape.setCornerRadius(Ui.dp(this, 6));
        shape.setStroke(Ui.dp(this, 1), 0x66999999); // koyu temada zeminden ayrılsın
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x44888888),
                shape, null));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    private void installed() {
        ensureRemote(); // rozetler için arka planda depo listesini de (sessizce) getir
        Map<String, Store.Item> byId = new HashMap<>();
        if (remote != null) for (Store.Item it : remote) if (!it.id.isEmpty()) byId.put(it.id, it);
        List<Plugins.Info> all = Plugins.installed(this);
        boolean pro = Premium.effectiveActive(this);
        if (!pro) note("⭐ Eklentiler Premium özelliğidir. Kurulu eklentiler Premium olmadan çalışmaz, yeni eklenti kurulamaz.");
        if (all.isEmpty()) note("Kurulu eklenti yok.\n+ ile .mtp ya da .zip dosyası yükle, ya da PLUGIN sekmesinden kur.");
        for (Plugins.Info i : all) {
            android.widget.Switch on = new android.widget.Switch(this);
            on.setChecked(pro && Store.enabled(this, i.id));
            on.setContentDescription(i.name + " açık");
            on.setOnCheckedChangeListener((v, checked) -> {
                if (checked && !Premium.gate(this, "Eklentiler")) { v.setChecked(false); return; }
                if (Premium.effectiveActive(this)) Store.enable(this, i.id, checked);
            });
            LinearLayout row = card(new File(i.dir, "icon.png"), i.name, i.version, i.description, on);
            Store.Item match = byId.get(i.id);
            if (match != null && Store.outdated(this, match)) badge(row, "GÜNCELLEME VAR", 0xfff2c14e, 0xff241900);
            else if (match != null) badge(row, "DEPO", 0xff43a047, Color.WHITE);
            else badge(row, "HARİCİ", Ui.line(this), Ui.mu(this));
            row.setOnClickListener(v -> {
                List<String> items = new ArrayList<>();
                if (match != null && Store.outdated(this, match)) items.add("Güncelle");
                if (!i.preference.isEmpty()) items.add("Ayarlar");
                items.add("Kaldır");
                Ui.list(this, i.name, items, k -> {
                    String picked = items.get(k);
                    if (picked.equals("Güncelle")) fetch(Collections.singletonList(match));
                    else if (picked.equals("Ayarlar")) settings(i);
                    else remove(i);
                });
            });
        }
    }

    /** Eklenti kartına küçük bir durum rozeti ekler: güncelleme var / depo (kataloğumuzda bilinen
     *  bir kaynaktan) / harici (bu cihaza elle/dosyadan yüklenmiş, kataloğumuzda kaydı yok). */
    private void badge(LinearLayout row, String text, int bg, int fg) {
        TextView t = Ui.text(this, text, 9.5f, fg);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        Ui.pad(t, 7, 3, 7, 3);
        t.setBackground(Ui.round(bg, Ui.dp(this, 7)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.gravity = Gravity.CENTER_VERTICAL;
        p.setMargins(Ui.dp(this, 8), 0, 0, 0);
        row.addView(t, p);
    }

    /** "Kurulu" sekmesinde rozetler görünsün diye, PLUGIN sekmesine hiç girilmemiş olsa bile
     *  depo listesini sessizce (bir kez) arka planda getirir. */
    private void ensureRemote() {
        if (remote != null || problem != null || !loaded.isEmpty()) return;
        String link = loaded = Store.link(this);
        Context app = getApplicationContext();
        Ui.IO.execute(() -> {
            List<Store.Item> result = null;
            String error = null;
            try { result = Store.list(app); } catch (Exception e) { error = Ui.error(e); }
            List<Store.Item> r = result;
            String m = error;
            Ui.MAIN.post(() -> {
                if (isDestroyed() || !link.equals(loaded)) return;
                remote = r;
                problem = m;
                if (tab == 0) fill();
            });
        });
    }

    private void remove(Plugins.Info i) {
        Ui.confirm(this, i.name + " kaldırılsın mı?", "Yalnız telefondan kaldırılır.", "Kaldır", () -> {
            try { Plugins.remove(this, i); } catch (Exception e) { Ui.toast(this, Ui.error(e)); }
            fill();
        });
    }

    private void github() {
        if (problem != null) { note(problem + "\n\nAdresi Tercihler > Eklentiler bölümünden değiştirebilirsin."); return; }
        if (remote == null) { note("Liste alınıyor…"); return; }
        if (remote.isEmpty()) { note("Bu klasörde .mtp dosyası yok."); return; }
        Map<String, Plugins.Info> have = new HashMap<>();
        for (Plugins.Info i : Plugins.installed(this)) have.put(i.id, i);
        List<Store.Item> missing = new ArrayList<>();
        for (Store.Item item : remote) if (!have.containsKey(item.id)) missing.add(item);
        if (missing.size() > 1) {
            TextView all = button("Tümünü kur (" + missing.size() + ")");
            all.setOnClickListener(v -> fetch(missing));
            LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(-1, Ui.dp(this, 44));
            wide.setMargins(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), 0);
            list.addView(all, wide);
        }
        for (Store.Item item : remote) {
            Plugins.Info mine = have.get(item.id);
            boolean update = mine != null && Store.outdated(this, item);
            TextView b = button(mine == null ? "Kur" : update ? "Güncelle" : "Kaldır");
            b.setContentDescription(item.name + " " + b.getText());
            b.setOnClickListener(v -> {
                if (mine != null && !update) remove(mine);
                else fetch(Collections.singletonList(item));
            });
            card(mine == null ? null : new File(mine.dir, "icon.png"), item.name, item.version, item.description, b);
        }
    }

    /** İndirip kurar; her seferinde uyarır. */
    private void fetch(List<Store.Item> items) {
        if (!Premium.gate(this, "Eklenti kurma ve güncelleme")) return;
        String what = items.size() == 1 ? items.get(0).name : items.size() + " eklenti";
        Ui.confirm(this, "Eklenti yüklensin mi?", what
                + "\n\nEklentiler uygulamanın bütün izinleriyle çalışır. Yalnız güvendiğin eklentileri yükle.", "Yükle", () -> {
            Context app = getApplicationContext();
            Ui.task(this, () -> {
                List<String> failed = new ArrayList<>();
                int done = 0;
                for (Store.Item item : items) {
                    try {
                        Store.install(app, item);
                        done++;
                    } catch (Exception | LinkageError e) {
                        failed.add(item.name + ": " + e.getMessage());
                    }
                }
                return done + " eklenti yüklendi" + (failed.isEmpty() ? "" : "\n\nYüklenemeyen:\n" + String.join("\n", failed));
            }, message -> {
                if (message == null) return;
                Ui.message(this, "Eklenti", message);
                reload();
            });
        });
    }

    private void settings(Plugins.Info info) {
        LinearLayout box = Ui.boxed(this);
        SharedPreferences p = getSharedPreferences("plugin_" + info.id, 0);
        try {
            PluginPreference screen = (PluginPreference) Plugins.create(this, info, info.preference);
            screen.onBuild(Plugins.context(this, info), new Form(box, p));
        } catch (Exception | LinkageError e) {
            Ui.message(this, info.name, Ui.error(e));
            return;
        }
        if (box.getChildCount() == 0) box.addView(Ui.text(this, "Bu eklentinin ayarı yok.", 14, Ui.mu(this)));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        new AlertDialog.Builder(this).setTitle(info.name).setView(scroll).setPositiveButton("Kapat", null).show();
    }

    /** Eklentinin tarif ettiği ayar ekranını kurar. */
    private final class Form implements PluginPreference.Builder {
        private final LinearLayout box;
        private final SharedPreferences p;

        Form(LinearLayout box, SharedPreferences p) {
            this.box = box;
            this.p = p;
        }

        private TextView label(String s, float size, int color) {
            TextView t = Ui.text(PluginActivity.this, s, size, color);
            Ui.pad(t, 0, 8, 0, 2);
            box.addView(t);
            return t;
        }

        /** Başlığın altındaki açıklama satırı; boşken gizli. */
        private TextView note() {
            TextView t = label("", 12, Ui.mu(PluginActivity.this));
            t.setVisibility(View.GONE);
            return t;
        }

        private void set(TextView t, String s) {
            t.setText(s);
            t.setVisibility(View.VISIBLE);
        }

        @Override public PluginPreference.Builder setLocalString(LocalString string) { return this; }

        @Override public PluginPreference.Text addHeader(String title) { return text(label(title, 14, Ui.accent(PluginActivity.this))); }

        @Override public PluginPreference.Text addText(String title) { return text(label(title, 15, Ui.tx(PluginActivity.this))); }

        private PluginPreference.Text text(TextView title) {
            TextView note = note();
            return new PluginPreference.Text() {
                @Override public PluginPreference.Text summary(String s) { set(note, s); return this; }
                @Override public PluginPreference.Text url(String url) {
                    if (url.startsWith("http")) title.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))));
                    return this;
                }
            };
        }

        @Override public PluginPreference.Input addInput(String title, String key) {
            label(title, 15, Ui.tx(PluginActivity.this));
            TextView note = note();
            EditText e = Ui.field(PluginActivity.this, p.getString(key, ""), null);
            box.addView(e);
            e.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void afterTextChanged(Editable s) { p.edit().putString(key, s.toString()).apply(); }
            });
            return new PluginPreference.Input() {
                @Override public PluginPreference.Input defaultValue(String v) { if (!p.contains(key)) e.setHint(v); return this; }
                @Override public PluginPreference.Input summary(String s) { set(note, s); return this; }
                @Override public PluginPreference.Input hint(String s) { e.setHint(s); return this; }
                @Override public PluginPreference.Input inputType(int type) { e.setInputType(type); return this; }
            };
        }

        @Override public PluginPreference.Switch addSwitch(String title, String key) {
            android.widget.Switch s = new android.widget.Switch(PluginActivity.this);
            s.setText(title);
            s.setTextColor(Ui.tx(PluginActivity.this));
            s.setChecked(p.getBoolean(key, false));
            s.setOnCheckedChangeListener((v, on) -> p.edit().putBoolean(key, on).apply());
            box.addView(s);
            TextView note = note();
            return new PluginPreference.Switch() {
                @Override public PluginPreference.Switch defaultValue(boolean v) {
                    if (!p.contains(key)) {
                        s.setChecked(v);
                        p.edit().remove(key).apply();
                    }
                    return this;
                }
                @Override public PluginPreference.Switch summary(String t) { set(note, t); return this; }
                @Override public PluginPreference.Switch summaryOn(String t) { if (s.isChecked()) set(note, t); return this; }
                @Override public PluginPreference.Switch summaryOff(String t) { if (!s.isChecked()) set(note, t); return this; }
            };
        }

        @Override public PluginPreference.Options addList(String title, String key) {
            TextView head = label(title, 15, Ui.tx(PluginActivity.this));
            TextView note = note(), value = label("", 14, Ui.accent(PluginActivity.this));
            List<String> names = new ArrayList<>(), values = new ArrayList<>();
            String[] fallback = {null};
            Runnable show = () -> {
                int i = values.indexOf(p.getString(key, fallback[0]));
                value.setText(i < 0 ? "Seç ▾" : names.get(i) + " ▾");
            };
            View.OnClickListener choose = v -> Ui.list(PluginActivity.this, title, names, i -> {
                p.edit().putString(key, values.get(i)).apply();
                show.run();
            });
            head.setOnClickListener(choose);
            value.setOnClickListener(choose);
            show.run();
            return new PluginPreference.Options() {
                @Override public PluginPreference.Options defaultValue(String v) { fallback[0] = v; show.run(); return this; }
                @Override public PluginPreference.Options summary(String s) { set(note, s); return this; }
                @Override public PluginPreference.Options addItem(String name, String v) { names.add(name); values.add(v); show.run(); return this; }
            };
        }
    }
}
