package com.darkneslord.dmmanager;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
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

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.column(this);
        LinearLayout h = header("Eklenti Yöneticisi");
        action(h, R.drawable.i_plus, "Eklenti yükle", () -> Chooser.pick(this, new File(MainActivity.STORAGE), "Eklenti (.mtp ya da .zip) seç",
                f -> f.getName().toLowerCase(Locale.ROOT).matches(".*\\.(mtp|zip)"), f -> install(this, f, this::fill)));
        root.addView(h);
        list = Ui.column(this);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        fill();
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
        List<Plugins.Info> all = Plugins.installed(this);
        if (all.isEmpty()) {
            TextView t = Ui.text(this, "Kurulu eklenti yok.\n+ ile bir .mtp dosyası yükle.", 14, Ui.mu(this));
            Ui.pad(t, 20, 30, 20, 0);
            list.addView(t);
        }
        for (Plugins.Info i : all) {
            LinearLayout r = Ui.row(this);
            Ui.pad(r, 14, 10, 14, 10);
            Ui.ripple(r);
            ImageView icon = new ImageView(this);
            File png = new File(i.dir, "icon.png");
            if (png.isFile()) icon.setImageBitmap(BitmapFactory.decodeFile(png.getPath()));
            else icon.setImageDrawable(Ui.icon(this, R.drawable.i_plugin, Ui.tx(this)));
            r.addView(icon, Ui.dp(this, 38), Ui.dp(this, 38));
            LinearLayout col = Ui.column(this);
            Ui.pad(col, 12, 0, 0, 0);
            col.addView(Ui.text(this, i.name + "  " + i.version, 16, Ui.tx(this)));
            TextView d = Ui.text(this, i.description, 12, Ui.mu(this));
            d.setMaxLines(3);
            col.addView(d);
            r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            r.setOnClickListener(v -> {
                List<String> items = new ArrayList<>();
                if (!i.preference.isEmpty()) items.add("Ayarlar");
                items.add("Kaldır");
                Ui.list(this, i.name, items, k -> {
                    if (items.get(k).equals("Ayarlar")) settings(i);
                    else Ui.confirm(this, i.name + " kaldırılsın mı?", "", "Kaldır", () -> {
                        try { Plugins.remove(this, i); } catch (Exception e) { Ui.toast(this, Ui.error(e)); }
                        fill();
                    });
                });
            });
            list.addView(r);
        }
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
