package com.darkneslord.dmmanager;

import android.app.*;
import android.graphics.drawable.ColorDrawable;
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
    }

    static void show(Activity a, Source source) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(a);
        LinearLayout bar = Ui.row(a);
        LinearLayout body = Ui.column(a);
        EditText query = new EditText(a);
        query.setHint("Ara");
        query.setSingleLine(true);
        query.setTextSize(15);
        query.setVisibility(View.GONE);
        boolean[] history = {false};
        TextView[] tabs = new TextView[2];
        View[] lines = new View[2];
        Runnable[] fill = new Runnable[1];

        fill[0] = () -> {
            for (int i = 0; i < 2; i++) {
                boolean on = history[0] == (i == 0);
                tabs[i].setTextColor(on ? Ui.tx(a) : Ui.mu(a));
                lines[i].setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            }
            body.removeAllViews();
            String q = query.getText().toString().toLowerCase(Locale.ROOT);
            boolean h = history[0];
            for (String path : source.list(h)) {
                if (!q.isEmpty() && !path.toLowerCase(Locale.ROOT).contains(q)) continue;
                LinearLayout r = Ui.row(a);
                Ui.pad(r, 10, 8, 10, 8);
                Ui.ripple(r);
                ImageView tile = new ImageView(a);
                tile.setImageDrawable(Ui.icon(a, R.drawable.i_folder, 0xffffffff));
                tile.setBackground(Ui.round(Ui.tileColor(a), Ui.dp(a, 5)));
                Ui.pad(tile, 6, 6, 6, 6);
                r.addView(tile, Ui.dp(a, 30), Ui.dp(a, 30));
                LinearLayout col = Ui.column(a);
                Ui.pad(col, 10, 0, 0, 0);
                String name = new File(path).getName();
                col.addView(Ui.text(a, name.isEmpty() ? "/" : name, 15, Ui.tx(a)));
                col.addView(Ui.text(a, path, 11, Ui.mu(a)));
                r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
                r.setOnClickListener(v -> { d.dismiss(); source.open(path); });
                r.setOnLongClickListener(v -> {
                    Ui.confirm(a, h ? "Geçmişten silinsin mi?" : "Yer imi silinsin mi?", path, "Sil",
                            () -> { source.remove(h, path); fill[0].run(); });
                    return true;
                });
                body.addView(r);
            }
        };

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
        bar.addView(Ui.button(a, R.drawable.i_more, Ui.mu(a), "Panel seçenekleri", () -> {
            boolean h = history[0];
            Ui.list(a, null, java.util.Arrays.asList("Geçerli klasörü yer imine ekle", h ? "Geçmişi temizle" : "Tüm yer imlerini sil"), k -> {
                if (k == 0) { source.addCurrent(); fill[0].run(); }
                else Ui.confirm(a, "Emin misin?", h ? "Geçmiş temizlenecek." : "Bütün yer imleri silinecek.", "Sil",
                        () -> { source.clear(h); fill[0].run(); });
            });
        }), Ui.dp(a, 46), Ui.dp(a, 46));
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
        ImageView close = Ui.button(a, R.drawable.i_chev, Ui.mu(a), "Paneli kapat", d::dismiss);
        close.setRotation(180);
        Ui.pad(close, 0, 17, 0, 17);
        box.addView(close, -1, Ui.dp(a, 56));
        fill[0].run();
        d.setContentView(box);

        Window w = d.getWindow();
        float r = Ui.dp(a, 14);
        GradientDrawable back = new GradientDrawable();
        back.setColor(Ui.bg(a));
        back.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        w.setBackgroundDrawable(back);
        w.setGravity(Gravity.BOTTOM);
        w.setWindowAnimations(android.R.style.Animation_InputMethod);
        d.show();
        w.setLayout(-1, Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.56f));
    }
}
