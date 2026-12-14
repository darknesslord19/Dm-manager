package com.darkneslord.dmmanager;

import android.app.*;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.List;
import java.util.Locale;

/** Alttan açılan Geçmiş / Yerimleri paneli. */
final class Sheet {
    private Sheet() { }

    interface Source {
        List<String> list(boolean history);
        void open(String path);
        void remove(boolean history, String path);
        void clear(boolean history);
        void addCurrent();
        void save(boolean history, List<String> paths);
    }

    /** Yer imi listesinde grup başlığı bu karakterle başlar. */
    static final String GROUP = "§";

    /** Açık ya da açılmakta olan panel. */
    static final class Panel {
        private final View scrim;
        private final LinearLayout box;
        private final FrameLayout host;
        private int height;
        private boolean closed;

        private Panel(Activity a, LinearLayout box) {
            this.box = box;
            host = a.findViewById(android.R.id.content);
            height = Math.round(host.getHeight() * Ui.prefs(a).getInt("sheetHeight", 60) / 100f);
            scrim = new View(a);
            scrim.setBackgroundColor(0x88000000);
            scrim.setElevation(Ui.dp(a, 14));
            scrim.setOnClickListener(v -> close());
            host.addView(scrim, -1, -1);
            box.setElevation(Ui.dp(a, 16));
            box.setClickable(true);
            host.addView(box, new FrameLayout.LayoutParams(-1, height, Gravity.BOTTOM));
            at(0);
        }

        void resize(int percent) {
            height = Math.round(host.getHeight() * percent / 100f);
            box.getLayoutParams().height = height;
            box.requestLayout();
        }

        /** 0: kapalı, 1: tam açık. */
        private void at(float open) {
            box.setTranslationY(height * (1 - open));
            scrim.setAlpha(open);
        }

        /** Parmağın aldığı yol kadar açar. */
        void drag(float up) { at(Math.max(0, Math.min(1, up / height))); }

        /** Parmak kalkınca: hıza, yoksa konuma göre açılır ya da kapanır. velocity: yukarı artı. */
        void release(float velocity) {
            float open = 1 - box.getTranslationY() / height;
            float fling = Ui.dp(box.getContext(), 400);
            if (velocity > fling || velocity > -fling && open > 0.4f) open();
            else close();
        }

        void open() {
            box.animate().translationY(0).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
            scrim.animate().alpha(1).setDuration(220).start();
        }

        boolean isOpen() { return !closed; }

        void close() {
            if (closed) return;
            closed = true;
            scrim.animate().alpha(0).setDuration(200).start();
            box.animate().translationY(height).setDuration(200).setInterpolator(new android.view.animation.AccelerateInterpolator())
                    .withEndAction(() -> { host.removeView(box); host.removeView(scrim); }).start();
        }
    }

    static Panel show(Activity a, Source source) {
        Panel[] d = new Panel[1];
        // Başlıktan aşağı sürükleyince kapanır.
        float[] startY = new float[1];
        LinearLayout box = Ui.column(a);
        LinearLayout bar = new LinearLayout(a) {
            private android.view.VelocityTracker speed;

            @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) startY[0] = e.getRawY();
                return e.getActionMasked() == MotionEvent.ACTION_MOVE && e.getRawY() - startY[0] > Ui.dp(getContext(), 12);
            }

            @Override public boolean onTouchEvent(MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) startY[0] = e.getRawY();
                if (speed == null) speed = android.view.VelocityTracker.obtain();
                MotionEvent raw = MotionEvent.obtain(e);
                raw.setLocation(e.getRawX(), e.getRawY());
                speed.addMovement(raw);
                raw.recycle();
                float down = Math.max(0, e.getRawY() - startY[0]);
                if (e.getActionMasked() == MotionEvent.ACTION_MOVE) d[0].drag(d[0].height - down);
                else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    speed.computeCurrentVelocity(1000);
                    d[0].release(-speed.getYVelocity());
                    speed.recycle();
                    speed = null;
                }
                return true;
            }
        };
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout body = Ui.column(a);
        EditText query = new EditText(a);
        query.setHint("Ara");
        query.setSingleLine(true);
        query.setTextSize(15);
        query.setVisibility(View.GONE);
        boolean[] history = {false};
        // Toplu işlem kipi: seçili satırlar.
        boolean[] batch = {false};
        java.util.Set<String> picked = new java.util.HashSet<>();
        TextView[] tabs = new TextView[2];
        View[] lines = new View[2];
        Runnable[] fill = new Runnable[1];
        LinearLayout actions = Ui.row(a);
        ImageView close = Ui.button(a, R.drawable.i_chev, Ui.mu(a), "Paneli kapat", () -> d[0].close());

        fill[0] = () -> {
            for (int i = 0; i < 2; i++) {
                boolean on = history[0] == (i == 0);
                tabs[i].setTextColor(on ? Ui.tx(a) : Ui.mu(a));
                lines[i].setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            }
            actions.setVisibility(batch[0] ? View.VISIBLE : View.GONE);
            close.setVisibility(batch[0] ? View.GONE : View.VISIBLE);
            body.removeAllViews();
            String q = query.getText().toString().toLowerCase(Locale.ROOT);
            boolean h = history[0], grouped = false, hidden = false;
            java.util.Set<String> shut = Ui.prefs(a).getStringSet("shutGroups", new java.util.HashSet<>());
            for (String path : source.list(h)) {
                boolean group = !h && path.startsWith(GROUP);
                if (group) {
                    grouped = true;
                    hidden = shut.contains(path);
                } else if (hidden && q.isEmpty()) continue;
                if (!q.isEmpty() && (group || !path.toLowerCase(Locale.ROOT).contains(q))) continue;
                LinearLayout r = Ui.row(a);
                Ui.pad(r, grouped && !group ? 34 : 10, 8, 10, 8);
                Ui.ripple(r);
                ImageView tile = new ImageView(a);
                if (group) {
                    tile.setImageDrawable(Ui.icon(a, R.drawable.i_chev, Ui.tx(a)));
                    tile.setRotation(hidden ? 90 : 180);
                    Ui.pad(tile, 8, 8, 8, 8);
                } else {
                    tile.setImageDrawable(Ui.icon(a, R.drawable.i_folder, 0xffffffff));
                    tile.setBackground(Ui.round(Ui.tileColor(a), Ui.dp(a, 5)));
                    Ui.pad(tile, 6, 6, 6, 6);
                }
                r.addView(tile, Ui.dp(a, 30), Ui.dp(a, 30));
                LinearLayout col = Ui.column(a);
                Ui.pad(col, 10, 0, 0, 0);
                if (group) col.addView(Ui.text(a, path.substring(1), 15, Ui.tx(a)));
                else {
                    String name = new File(path).getName();
                    col.addView(Ui.text(a, name.isEmpty() ? "/" : name, 15, Ui.tx(a)));
                    col.addView(Ui.text(a, path, 11, Ui.mu(a)));
                }
                r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
                if (batch[0]) {
                    CheckBox box2 = new CheckBox(a);
                    box2.setChecked(picked.contains(path));
                    box2.setClickable(false);
                    box2.setFocusable(false);
                    r.addView(box2);
                }
                r.setOnClickListener(v -> {
                    if (batch[0]) {
                        if (!picked.remove(path)) picked.add(path);
                        fill[0].run();
                    } else if (group) {
                        java.util.Set<String> now = new java.util.HashSet<>(shut);
                        if (!now.remove(path)) now.add(path);
                        Ui.prefs(a).edit().putStringSet("shutGroups", now).apply();
                        fill[0].run();
                    } else {
                        d[0].close();
                        source.open(path);
                    }
                });
                r.setOnLongClickListener(v -> {
                    hold(a, source, h, path, fill[0]);
                    return true;
                });
                body.addView(r);
            }
        };

        String[] batchNames = {"Hepsini seç", "Sil", "Bitti"};
        Runnable[] batchRuns = {
                () -> { picked.addAll(source.list(history[0])); fill[0].run(); },
                () -> {
                    if (picked.isEmpty()) return;
                    Ui.confirm(a, picked.size() + " öğe silinsin mi?", "", "Sil", () -> {
                        List<String> left = source.list(history[0]);
                        left.removeAll(picked);
                        source.save(history[0], left);
                        picked.clear();
                        batch[0] = false;
                        fill[0].run();
                    });
                },
                () -> { batch[0] = false; picked.clear(); fill[0].run(); }};
        for (int i = 0; i < 3; i++) {
            int k = i;
            TextView t = Ui.text(a, batchNames[i], 15, Ui.accent(a));
            t.setGravity(Gravity.CENTER);
            Ui.ripple(t);
            t.setOnClickListener(v -> batchRuns[k].run());
            actions.addView(t, new LinearLayout.LayoutParams(0, -1, 1));
        }

        String[] names = {"Geçmiş", "Yerimleri"};
        for (int i = 0; i < 2; i++) {
            int n = i;
            LinearLayout tab = Ui.column(a);
            tabs[i] = Ui.text(a, names[i], 15, Ui.tx(a));
            tabs[i].setGravity(Gravity.CENTER);
            tab.addView(tabs[i], -1, 0);
            ((LinearLayout.LayoutParams) tabs[i].getLayoutParams()).weight = 1;
            lines[i] = new View(a);
            lines[i].setBackgroundColor(Ui.accent(a));
            tab.addView(lines[i], -1, Ui.dp(a, 2));
            Ui.ripple(tab);
            tab.setOnClickListener(v -> { history[0] = n == 0; fill[0].run(); });
            bar.addView(tab, Ui.dp(a, i == 0 ? 72 : 82), Ui.dp(a, 48));
        }
        bar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1));
        bar.addView(Ui.button(a, R.drawable.g_search, Ui.mu(a), "Yer imlerinde ara", () -> {
            boolean show = query.getVisibility() != View.VISIBLE;
            query.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) query.requestFocus(); else query.setText("");
        }), Ui.dp(a, 46), Ui.dp(a, 46));
        ImageView[] dots = new ImageView[1];
        dots[0] = Ui.button(a, R.drawable.i_more, Ui.mu(a), "Panel seçenekleri", () -> {
            boolean h = history[0];
            PopupWindow[] popup = new PopupWindow[1];
            LinearLayout menu = Ui.column(a);
            GradientDrawable paper = new GradientDrawable();
            paper.setColor(Ui.card(a));
            paper.setCornerRadius(Ui.dp(a, 3));
            menu.setBackground(paper);
            Ui.pad(menu, 0, 6, 0, 6);
            if (!h) entry(a, menu, popup, R.drawable.i_plus, "Grup ekle", () -> Ui.ask(a, "Grup adı", "", name -> {
                List<String> l = source.list(false);
                String g = GROUP + name.trim().replace("\n", " ");
                if (g.length() > 1 && !l.contains(g)) l.add(g);
                source.save(false, l);
                fill[0].run();
            }));
            entry(a, menu, popup, R.drawable.i_updown, "Yüksekliği ayarla", () -> height(a, d[0]));
            View rule = new View(a);
            rule.setBackgroundColor(Ui.line(a));
            menu.addView(rule, -1, Math.max(1, Ui.dp(a, 1)));
            entry(a, menu, popup, R.drawable.i_menu, "Toplu işlemler", () -> { batch[0] = true; picked.clear(); fill[0].run(); });
            if (h) entry(a, menu, popup, R.drawable.e_delete, "Geçmişi temizle", () ->
                    Ui.confirm(a, "Emin misin?", "Geçmiş temizlenecek.", "Sil", () -> { source.clear(true); fill[0].run(); }));
            else entry(a, menu, popup, R.drawable.i_save, "Yedekle / geri yükle", () -> backup(a, source, fill[0]));
            popup[0] = new PopupWindow(menu, Ui.dp(a, 210), -2, true);
            popup[0].setElevation(Ui.dp(a, 12));
            popup[0].setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            popup[0].showAsDropDown(dots[0], 0, -Ui.dp(a, 4), Gravity.END);
        });
        bar.addView(dots[0], Ui.dp(a, 46), Ui.dp(a, 46));
        box.addView(bar);
        box.addView(query);
        query.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int b, int c, int n) { }
            @Override public void onTextChanged(CharSequence s, int b, int c, int n) { fill[0].run(); }
            @Override public void afterTextChanged(Editable e) { }
        });

        ScrollView scroll = new ScrollView(a);
        scroll.addView(body);
        box.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        View line = new View(a);
        line.setBackgroundColor(Ui.line(a));
        box.addView(line, -1, Math.max(1, Ui.dp(a, 1)));
        close.setRotation(180);
        Ui.pad(close, 0, 17, 0, 17);
        box.addView(close, -1, Ui.dp(a, 56));
        box.addView(actions, -1, Ui.dp(a, 56));
        fill[0].run();
        float r = Ui.dp(a, 14);
        GradientDrawable back = new GradientDrawable();
        back.setColor(Ui.bg(a));
        back.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(back);
        box.setClipToOutline(true);
        d[0] = new Panel(a, box);
        return d[0];
    }

    private static void entry(Activity a, LinearLayout menu, PopupWindow[] popup, int icon, String label, Runnable run) {
        LinearLayout r = Ui.row(a);
        Ui.pad(r, 14, 0, 14, 0);
        Ui.ripple(r);
        ImageView v = new ImageView(a);
        v.setImageDrawable(Ui.icon(a, icon, Ui.tx(a)));
        r.addView(v, Ui.dp(a, 20), Ui.dp(a, 20));
        TextView t = Ui.text(a, label, 16, Ui.tx(a));
        Ui.pad(t, 14, 0, 0, 0);
        r.addView(t);
        r.setOnClickListener(x -> { popup[0].dismiss(); run.run(); });
        menu.addView(r, -1, Ui.dp(a, 48));
    }

    /** Uzun basma: yer imini gruba taşı ya da sil; grubu sil. */
    private static void hold(Activity a, Source source, boolean history, String path, Runnable fill) {
        List<String> l = source.list(history);
        boolean group = !history && path.startsWith(GROUP);
        List<String> groups = new java.util.ArrayList<>();
        if (!history && !group) for (String x : l) if (x.startsWith(GROUP)) groups.add(x);
        if (groups.isEmpty()) {
            Ui.confirm(a, group ? "Grup silinsin mi? (yer imleri kalır)" : history ? "Geçmişten silinsin mi?" : "Yer imi silinsin mi?",
                    group ? path.substring(1) : path, "Sil", () -> { source.remove(history, path); fill.run(); });
            return;
        }
        List<String> labels = new java.util.ArrayList<>();
        for (String g : groups) labels.add("Taşı: " + g.substring(1));
        labels.add("Gruptan çıkar");
        labels.add("Sil");
        Ui.list(a, path, labels, i -> {
            List<String> now = source.list(false);
            now.remove(path);
            if (i < groups.size()) now.add(now.indexOf(groups.get(i)) + 1, path);
            else if (i == groups.size()) now.add(0, path);
            source.save(false, now);
            fill.run();
        });
    }

    private static void height(Activity a, Panel panel) {
        SeekBar bar = new SeekBar(a);
        bar.setMax(55);
        bar.setProgress(Ui.prefs(a).getInt("sheetHeight", 60) - 35);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                Ui.prefs(a).edit().putInt("sheetHeight", p + 35).apply();
                panel.resize(p + 35);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        new AlertDialog.Builder(a).setTitle("Yüksekliği ayarla").setView(Ui.boxed(a, bar)).setPositiveButton("Tamam", null).show();
    }

    private static void backup(Activity a, Source source, Runnable fill) {
        File file = new File("/storage/emulated/0/Download/dm_yerimleri.txt");
        Ui.list(a, file.getPath(), java.util.Arrays.asList("Dosyaya yedekle", "Yedekten geri yükle"), i -> {
            try {
                if (i == 0) {
                    Engine.write(file, android.text.TextUtils.join("\n", source.list(false)), false);
                    Ui.toast(a, "Yedeklendi");
                } else {
                    List<String> now = source.list(false);
                    try (java.io.InputStream in = new java.io.FileInputStream(file)) {
                        for (String x : new String(Engine.readUpTo(in, 1 << 20), java.nio.charset.StandardCharsets.UTF_8).split("\n"))
                            if ((x.startsWith("/") || x.startsWith(GROUP)) && !now.contains(x)) now.add(x);
                    }
                    source.save(false, now);
                    fill.run();
                    Ui.toast(a, "Geri yüklendi");
                }
            } catch (Exception e) {
                Ui.toast(a, Ui.error(e));
            }
        });
    }
}
