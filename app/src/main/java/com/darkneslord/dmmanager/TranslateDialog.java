package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;

/** Seçili metni bir sağlayıcıyla çevirir / şifreler / çözer; sonuç seçim değiştikçe yenilenir. */
final class TranslateDialog {
    private final Activity a;
    private final String text;
    private final Consumer<String> replace;
    private final List<Translators.Translator> all;
    private Translators.Translator t;
    private List<String> sources = new ArrayList<>(), targets = new ArrayList<>();
    private String from, to, result;
    private TextView title, fromBox, toBox, out;
    private ImageView swap;
    private AlertDialog d;
    private int round;

    private TranslateDialog(Activity a, String text, Consumer<String> replace) {
        this.a = a;
        this.text = text;
        this.replace = replace;
        all = Translators.all(a);
    }

    static void show(Activity a, String text, Consumer<String> replace) {
        TranslateDialog dialog = new TranslateDialog(a, text, replace);
        if (dialog.all.isEmpty()) Translators.missing(a);
        else dialog.open();
    }

    private void open() {
        LinearLayout box = Ui.column(a);
        Ui.pad(box, 12, 16, 12, 0);

        title = Ui.text(a, "", 20, Ui.tx(a));
        title.setPaintFlags(title.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        title.setGravity(Gravity.CENTER);
        title.setContentDescription("Sağlayıcı");
        Ui.pad(title, 8, 4, 8, 14);
        title.setOnClickListener(v -> {
            List<String> names = new ArrayList<>();
            for (Translators.Translator x : all) names.add(x.name());
            Ui.list(a, "Sağlayıcı", names, i -> provider(all.get(i)));
        });
        box.addView(title, -1, -2);

        LinearLayout langs = Ui.row(a);
        fromBox = choice("Kaynak", () -> pick("Kaynak", sources, code -> {
            from = code;
            loadTargets();
            run();
        }));
        toBox = choice("Hedef", () -> pick("Hedef", targets, code -> {
            to = code;
            run();
        }));
        swap = Ui.button(a, R.drawable.i_swap, Ui.mu(a), "Dilleri değiştir", () -> {
            if (!swappable()) return;
            String old = from;
            from = to;
            to = old;
            loadTargets();
            run();
        });
        langs.addView(fromBox, new LinearLayout.LayoutParams(0, Ui.dp(a, 40), 1));
        langs.addView(swap, Ui.dp(a, 44), Ui.dp(a, 44));
        langs.addView(toBox, new LinearLayout.LayoutParams(0, Ui.dp(a, 40), 1));
        box.addView(langs);

        LinearLayout panel = Ui.column(a);
        panel.setBackgroundColor(Ui.dark(a) ? 0xff2e2e2e : 0xfff0f0f0);
        Ui.pad(panel, 10, 12, 10, 12);
        out = Ui.text(a, "", 18, Ui.accent(a));
        out.setTextIsSelectable(true);
        panel.addView(out, -1, -2);
        View line = new View(a);
        line.setBackgroundColor(Ui.line(a));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(a, 1)));
        lp.setMargins(0, Ui.dp(a, 10), 0, Ui.dp(a, 10));
        panel.addView(line, lp);
        TextView original = Ui.text(a, text, 14, Ui.mu(a));
        original.setTextIsSelectable(true);
        panel.addView(original, -1, -2);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1, -2);
        pp.setMargins(0, Ui.dp(a, 14), 0, 0);
        box.addView(panel, pp);

        ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        d = new AlertDialog.Builder(a).setView(scroll)
                .setNeutralButton("Daha fazla", null)
                .setNegativeButton("Yinele", null)
                .setPositiveButton("Kapat", null)
                .create();
        d.show();
        d.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> run());
        Button more = d.getButton(AlertDialog.BUTTON_NEUTRAL);
        more.setOnClickListener(v -> more(more));

        String last = Ui.prefs(a).getString("tr_provider", "");
        Translators.Translator start = all.get(0);
        for (Translators.Translator x : all) if (x.name().equals(last)) start = x;
        provider(start);
    }

    private TextView choice(String label, Runnable run) {
        TextView v = Ui.text(a, "", 16, Ui.tx(a));
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setSingleLine(true);
        v.setContentDescription(label);
        GradientDrawable border = Ui.round(0, Ui.dp(a, 3));
        border.setStroke(Ui.dp(a, 2), Ui.mu(a));
        v.setBackground(border);
        Ui.pad(v, 8, 0, 8, 0);
        v.setOnClickListener(x -> run.run());
        return v;
    }

    private void pick(String heading, List<String> codes, Consumer<String> chosen) {
        List<String> labels = new ArrayList<>();
        for (String code : codes) labels.add(t.label(code));
        if (!labels.isEmpty()) Ui.list(a, heading, labels, i -> chosen.accept(codes.get(i)));
    }

    private void provider(Translators.Translator chosen) {
        t = chosen;
        title.setText(t.name());
        try { sources = t.sources(); }
        catch (Exception | LinkageError e) { sources = new ArrayList<>(); }
        String saved = Ui.prefs(a).getString("tr_s_" + t.name(), "");
        from = sources.isEmpty() ? null : sources.contains(saved) ? saved : sources.get(0);
        to = Ui.prefs(a).getString("tr_t_" + t.name(), "tr");
        loadTargets();
        run();
    }

    private void loadTargets() {
        try { targets = from == null ? new ArrayList<>() : t.targets(from); }
        catch (Exception | LinkageError e) { targets = new ArrayList<>(); }
        if (!targets.contains(to)) to = targets.isEmpty() ? null : targets.get(0);
    }

    private boolean swappable() {
        if (from == null || to == null || from.equals(to) || !sources.contains(to)) return false;
        try { return t.targets(to).contains(from); }
        catch (Exception | LinkageError e) { return false; }
    }

    private void run() {
        fromBox.setText(from == null ? "—" : t.label(from));
        toBox.setText(to == null ? "—" : t.label(to));
        swap.setAlpha(swappable() ? 1f : 0.3f);
        result = null;
        int mine = ++round;
        if (from == null || to == null || text.isEmpty()) {
            out.setText("");
            return;
        }
        Ui.prefs(a).edit().putString("tr_provider", t.name()).putString("tr_s_" + t.name(), from).putString("tr_t_" + t.name(), to).apply();
        out.setText("…");
        Translators.Translator engine = t;
        String source = from, target = to;
        new Thread(() -> {
            String value = null, error = null;
            try {
                engine.start();
                value = engine.translate(text, source, target);
                engine.finish();
                if (value == null) error = "Yer tutucular korunamadı";
            } catch (Exception | LinkageError e) {
                error = Translators.error(e);
            }
            String r = value, m = error;
            a.runOnUiThread(() -> {
                if (mine != round || !d.isShowing()) return;
                result = r;
                out.setText(r != null ? r : m);
            });
        }).start();
    }

    private void more(View anchor) {
        LinearLayout l = Ui.column(a);
        PopupWindow menu = new PopupWindow(l, Ui.dp(a, 230), -2, true);
        item(menu, l, R.drawable.i_copy, "Sonucu kopyala", () -> {
            if (result == null) return;
            a.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("sonuç", result));
            Ui.toast(a, "Kopyalandı");
        });
        item(menu, l, R.drawable.i_pencil, "Orijinali değiştirin", () -> {
            if (result == null) return;
            replace.accept(result);
            d.dismiss();
        });
        item(menu, l, R.drawable.i_plugin, "Eklenti Yöneticisi", () -> {
            d.dismiss();
            a.startActivity(new Intent(a, PluginActivity.class));
        });
        menu.setBackgroundDrawable(new ColorDrawable(Ui.card(a)));
        menu.setElevation(Ui.dp(a, 16));
        menu.showAsDropDown(anchor);
    }

    private void item(PopupWindow menu, LinearLayout l, int icon, String label, Runnable run) {
        LinearLayout row = Ui.row(a);
        Ui.pad(row, 14, 0, 10, 0);
        Ui.ripple(row);
        ImageView v = new ImageView(a);
        v.setImageDrawable(Ui.icon(a, icon, Ui.tx(a)));
        row.addView(v, Ui.dp(a, 22), Ui.dp(a, 22));
        TextView t = Ui.text(a, label, 15, Ui.tx(a));
        Ui.pad(t, 12, 0, 0, 0);
        row.addView(t);
        row.setOnClickListener(x -> {
            menu.dismiss();
            run.run();
        });
        l.addView(row, -1, Ui.dp(a, 48));
    }
}
