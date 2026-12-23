package com.darkneslord.dmmanager;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Düzenleyicinin altından kayarak açılan Bul / Değiştir paneli. */
final class FindBar extends LinearLayout {
    interface Host {
        CharSequence text();
        int selectionStart();
        int selectionEnd();
        void select(int from, int to);
        boolean editable();
        void replace(int from, int to, String with);
    }

    private final Host host;
    private final EditText find, with;
    private final TextView count;
    private TextView allButton;
    private View withRow;
    private final boolean[] option = new boolean[3]; // büyük/küçük harf, tam sözcük, düzenli ifade

    FindBar(EditorActivity c, Host host) {
        super(c);
        this.host = host;
        setOrientation(VERTICAL);
        setBackgroundColor(Ui.bg(c));
        setElevation(Ui.dp(c, 6));
        LinearLayout top = Ui.row(c);
        Ui.pad(top, 8, 0, 4, 0);
        count = Ui.text(c, "Sonuçları: 0", 13, 0xfff59e0b);
        top.addView(count, new LayoutParams(0, -2, 1));
        String[] names = {"Cc", "W", ".*"};
        for (int i = 0; i < 3; i++) {
            int k = i;
            TextView t = Ui.text(c, names[i], 15, Ui.tx(c));
            t.setGravity(Gravity.CENTER);
            t.setOnClickListener(v -> {
                option[k] = !option[k];
                t.setBackgroundColor(option[k] ? Ui.accent(c) & 0x00ffffff | 0x55000000 : 0);
                recount();
            });
            top.addView(t, Ui.dp(c, 36), Ui.dp(c, 28));
        }
        addView(top);
        find = field(c, "Bul", "edFind");
        with = field(c, "Rep", "edWith");
        android.widget.ImageView lib = new android.widget.ImageView(c);
        lib.setImageDrawable(Ui.icon(c, R.drawable.g_regex_lib, Ui.accent(c)));
        lib.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        Ui.pad(lib, 0, 3, 0, 3);
        Ui.ripple(lib);
        lib.setContentDescription("Hazır Regexler");
        lib.setOnClickListener(v -> RegexLib.pick(c, "Kullan", items -> {
            if (items == null || items.isEmpty()) return;
            RegexLib.Item it = items.get(0);                 // bulma çubuğu tek ifade kullanır
            find.setText(it.find);
            with.setText(it.repl);
            if (!option[2]) top.getChildAt(3).performClick(); // .* (düzenli ifade) aç
            if (withRow.getVisibility() != VISIBLE) rep();
        }));
        top.addView(lib, Ui.dp(c, 36), Ui.dp(c, 28));
        find.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int n) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int n) { }
            @Override public void afterTextChanged(Editable e) { recount(); }
        });
        withRow = (View) with.getParent();
        withRow.setVisibility(GONE);
        LinearLayout buttons = Ui.row(c);
        button(buttons, "ÖNCEKİ", () -> move(false));
        button(buttons, "SONRAKİ", () -> move(true));
        button(buttons, "REP", this::rep);
        allButton = button(buttons, "TÜMÜ", this::replaceAll);
        showAll(false);
        button(buttons, "×", this::close);
        addView(buttons);
        setVisibility(GONE);
    }

    private EditText field(EditorActivity c, String label, String key) {
        LinearLayout row = Ui.row(c);
        Ui.pad(row, 8, 0, 4, 0);
        row.addView(Ui.text(c, label, 14, Ui.tx(c)), Ui.dp(c, 32), -2);
        EditText e = Ui.field(c, "", null);
        e.setTextSize(16);
        row.addView(e, new LayoutParams(0, -2, 1));
        TextView past = Ui.text(c, "▾", 18, Ui.mu(c));
        Ui.pad(past, 10, 6, 6, 6);
        past.setOnClickListener(v -> {
            PopupMenu menu = new PopupMenu(c, past);
            for (String s : Ui.prefs(c).getString(key, "").split("\n")) if (!s.isEmpty()) menu.getMenu().add(s);
            menu.setOnMenuItemClickListener(i -> { e.setText(i.getTitle()); return true; });
            menu.show();
        });
        row.addView(past);
        addView(row);
        return e;
    }

    private TextView button(LinearLayout row, String label, Runnable run) {
        TextView t = Ui.text(getContext(), label, 14, Ui.accent(getContext()));
        t.setGravity(Gravity.CENTER);
        t.setContentDescription(label);
        Ui.ripple(t);
        t.setOnClickListener(v -> run.run());
        row.addView(t, new LayoutParams(0, Ui.dp(getContext(), 40), label.equals("×") ? 0.5f : 1));
        return t;
    }

    private void showAll(boolean on) {
        allButton.setEnabled(on);
        allButton.setAlpha(on ? 1f : 0.35f);
    }

    /** İlk basış değiştirme kutusunu açar; sonrakiler değiştirir. */
    private void rep() {
        if (withRow.getVisibility() == VISIBLE) { replaceOne(); return; }
        if (!host.editable()) return;
        withRow.setVisibility(VISIBLE);
        withRow.setAlpha(0);
        withRow.setTranslationY(Ui.dp(getContext(), 30));
        withRow.animate().alpha(1).translationY(0).setDuration(200).start();
        showAll(true);
        with.requestFocus();
    }

    private void remember(String key, String value) {
        if (value.isEmpty() || value.contains("\n")) return;
        List<String> past = new ArrayList<>();
        past.add(value);
        for (String s : Ui.prefs(getContext()).getString(key, "").split("\n")) if (!s.isEmpty() && !s.equals(value) && past.size() < 12) past.add(s);
        Ui.prefs(getContext()).edit().putString(key, String.join("\n", past)).apply();
    }

    void open() {
        if (getVisibility() == VISIBLE) return;
        setVisibility(VISIBLE);
        withRow.setVisibility(GONE);
        showAll(false);
        CharSequence selected = host.text().subSequence(host.selectionStart(), host.selectionEnd());
        if (selected.length() > 0 && selected.length() < 200 && selected.toString().indexOf('\n') < 0) find.setText(selected);
        find.selectAll();
        setTranslationY(Ui.dp(getContext(), 180));
        animate().translationY(0).setDuration(240).withEndAction(null).start();
        find.requestFocus();
        recount();
    }

    boolean shown() { return getVisibility() == VISIBLE; }

    void close() {
        animate().translationY(getHeight()).setDuration(200).withEndAction(() -> setVisibility(GONE)).start();
    }

    /** Geçersiz düzenli ifadede null. */
    private Pattern pattern() {
        String q = find.getText().toString();
        if (q.isEmpty()) return null;
        if (!option[2]) q = Pattern.quote(q);
        if (option[1]) q = "(?<![\\p{L}\\p{N}_])(?:" + q + ")(?![\\p{L}\\p{N}_])";
        try {
            return Pattern.compile(q, option[0] ? Pattern.MULTILINE : Pattern.MULTILINE | Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        } catch (java.util.regex.PatternSyntaxException e) {
            return null;
        }
    }

    private List<int[]> matches() {
        List<int[]> r = new ArrayList<>();
        Pattern p = pattern();
        if (p == null) return r;
        Matcher m = p.matcher(host.text());
        while (m.find() && r.size() < 20000) if (m.end() > m.start()) r.add(new int[]{m.start(), m.end()});
        return r;
    }

    private void recount() { count.setText("Sonuçları: " + matches().size()); }

    private void move(boolean forward) {
        remember("edFind", find.getText().toString());
        List<int[]> all = matches();
        count.setText("Sonuçları: " + all.size());
        if (all.isEmpty()) {
            if (find.length() > 0) Ui.toast(getContext(), "Metin bulunamıyor");
            return;
        }
        int[] go = null;
        if (forward) {
            for (int[] m : all) if (m[0] >= host.selectionEnd()) { go = m; break; }
            if (go == null) go = all.get(0);
        } else {
            for (int[] m : all) if (m[1] <= host.selectionStart()) go = m;
            if (go == null) go = all.get(all.size() - 1);
        }
        host.select(go[0], go[1]);
        count.setText("Sonuçları: " + (all.indexOf(go) + 1) + "/" + all.size());
    }

    private String replacement(Matcher m, String found) {
        String r = with.getText().toString();
        if (!option[2]) return r;
        // $1 gibi grup başvuruları yalnız düzenli ifade kipinde.
        Matcher one = m.pattern().matcher(found);
        try { return one.matches() ? one.replaceFirst(r) : r; }
        catch (RuntimeException e) { return r; }
    }

    private void replaceOne() {
        Pattern p = pattern();
        if (p == null || !host.editable()) return;
        remember("edWith", with.getText().toString());
        int a = host.selectionStart(), b = host.selectionEnd();
        for (int[] m : matches())
            if (m[0] == a && m[1] == b) {
                String found = host.text().subSequence(a, b).toString();
                host.replace(a, b, replacement(p.matcher(found), found));
                break;
            }
        move(true);
    }

    private void replaceAll() {
        Pattern p = pattern();
        if (p == null || !host.editable()) return;
        remember("edFind", find.getText().toString());
        remember("edWith", with.getText().toString());
        String text = host.text().toString(), r = with.getText().toString();
        Matcher m = p.matcher(text);
        String out;
        try { out = m.replaceAll(option[2] ? r : Matcher.quoteReplacement(r)); }
        catch (RuntimeException e) { Ui.toast(getContext(), "Geçersiz değiştirme metni"); return; }
        if (!out.equals(text)) host.replace(0, text.length(), out);
        recount();
    }
}
