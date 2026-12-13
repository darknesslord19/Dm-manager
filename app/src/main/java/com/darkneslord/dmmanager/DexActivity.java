package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/** Dex Editör: Gezgin (sınıf ağacı), Geçmiş, Ara ve Dize sekmeleri. */
public class DexActivity extends BaseActivity {
    private static final int FOLDER = 0, SECTION = 1, ACTION = 2, TEXT = 3, CLASS = 4;
    private static final int LIMIT = 2000;
    private static final String[] TABS = {"GEZGİN", "GEÇMİŞ", "ARA", "DİZE"};
    private static final String[] KINDS = {"Smali", "Metin", "Sınıf adı", "Metot adı", "Alan adı"};

    private static final class Row {
        int kind, depth, icon;
        /** text: görünen ad; key: paket öneki, sınıf türü ya da havuzdaki metin. */
        String text, key;
        Runnable run;
    }

    private DexEdit dex;
    private int tab;
    private final Set<String> open = new HashSet<>();
    /** Son aramanın sonucu; arama yapılmadıysa boş. */
    private List<String> found;
    private List<String> pool;
    private String filter = "";
    private final List<Row> rows = new ArrayList<>();
    private final TextView[] tabs = new TextView[4];
    private final View[] lines = new View[4];
    private TextView subtitle;
    private LinearLayout root;
    private ListView list;
    private BaseAdapter adapter;
    private PopupWindow popup;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        File source = new File(getIntent().getStringExtra("source"));
        List<String> pick = getIntent().getStringArrayListExtra("dexes");
        Set<String> wanted = pick == null ? new TreeSet<>() : new TreeSet<>(pick);
        String title = getIntent().getStringExtra("title");
        root = Ui.column(this);
        int on = Ui.onBar(this);
        LinearLayout h = Ui.row(this);
        h.setBackgroundColor(Ui.bar(this));
        h.setElevation(Ui.dp(this, 3));
        h.addView(button(R.drawable.i_menu, "Menü", this::drawer), Ui.dp(this, 54), Ui.dp(this, 56));
        LinearLayout names = Ui.column(this);
        Ui.pad(names, 4, 0, 0, 0);
        TextView t = Ui.text(this, title == null ? "Dex Editör" : title, 20, on);
        t.setSingleLine(true);
        names.addView(t);
        subtitle = Ui.text(this, source.getName(), 12, on);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        names.addView(subtitle);
        h.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        h.addView(button(R.drawable.e_hammer, "Oluştur", this::save), Ui.dp(this, 48), Ui.dp(this, 56));
        h.addView(button(R.drawable.i_more, "Seçenekler", this::more), Ui.dp(this, 48), Ui.dp(this, 56));
        root.addView(h);
        LinearLayout bar = Ui.row(this);
        for (int i = 0; i < TABS.length; i++) {
            int k = i;
            LinearLayout col = Ui.column(this);
            Ui.ripple(col);
            tabs[i] = Ui.text(this, TABS[i], 14, Ui.mu(this));
            tabs[i].setGravity(Gravity.CENTER);
            col.addView(tabs[i], new LinearLayout.LayoutParams(-1, 0, 1));
            lines[i] = new View(this);
            col.addView(lines[i], -1, Ui.dp(this, 2));
            col.setOnClickListener(v -> select(k));
            bar.addView(col, new LinearLayout.LayoutParams(0, -1, 1));
        }
        root.addView(bar, -1, Ui.dp(this, 46));
        list = new ListView(this);
        list.setDivider(null);
        list.setFastScrollEnabled(true);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return rows.size(); }
            @Override public Object getItem(int i) { return rows.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public int getViewTypeCount() { return 5; }
            @Override public int getItemViewType(int i) { return rows.get(i).kind; }
            @Override public boolean isEnabled(int i) { return rows.get(i).kind != SECTION; }
            @Override public View getView(int i, View v, ViewGroup parent) { return view(rows.get(i), v); }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> click(rows.get(i)));
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        select(0);
        if (DexEdit.current != null && DexEdit.current.source.equals(source) && DexEdit.current.selected.equals(wanted)) loaded(DexEdit.current);
        else Ui.task(this, () -> DexEdit.open(source, wanted), s -> {
            if (s == null) finish();
            else loaded(DexEdit.current = s);
        });
    }

    private ImageView button(int icon, String label, Runnable run) {
        ImageView v = Ui.button(this, icon, Ui.onBar(this), label, run);
        Ui.pad(v, 13, 17, 13, 17);
        return v;
    }

    private void loaded(DexEdit s) {
        dex = s;
        pool = null;
        found = null;
        subtitle.setText(s.dexNames());
        fill();
    }

    @Override protected void onResume() {
        super.onResume();
        if (dex != null) fill();
    }

    private void select(int k) {
        tab = k;
        for (int i = 0; i < TABS.length; i++) {
            tabs[i].setTextColor(i == k ? Ui.tx(this) : Ui.mu(this));
            lines[i].setBackgroundColor(i == k ? Ui.accent(this) : 0);
        }
        if (dex != null) fill();
        else if (adapter != null) adapter.notifyDataSetChanged();
    }

    // ---- satırlar ----

    private Row add(int kind, String text, String key) {
        Row r = new Row();
        r.kind = kind;
        r.text = text;
        r.key = key;
        rows.add(r);
        return r;
    }

    private void action(int icon, String text, Runnable run) {
        Row r = add(ACTION, text, null);
        r.icon = icon;
        r.run = run;
    }

    private void fill() {
        rows.clear();
        if (tab == 0) tree("", 0);
        else if (tab == 1) {
            add(SECTION, "İşlev", null);
            action(R.drawable.e_delete, "Geçmişi temizle", () -> { dex.opened.clear(); fill(); });
            add(SECTION, "Açılan sınıflar", null);
            List<String> history = new ArrayList<>(dex.opened);
            Collections.reverse(history);
            for (String type : history) add(CLASS, type.substring(1, type.length() - 1).replace('/', '.'), type);
        } else if (tab == 2) {
            add(SECTION, "İşlev", null);
            action(R.drawable.i_search, "Yeni bir arama başlat", this::search);
            if (found != null) {
                add(SECTION, "Sonuçlar (" + found.size() + (found.size() >= LIMIT ? "+" : "") + ")", null);
                for (String type : found) add(CLASS, type.substring(1, type.length() - 1).replace('/', '.'), type);
            }
        } else {
            add(SECTION, "İşlev", null);
            action(R.drawable.m_refresh, "Tekrar yükle", () -> { pool = null; filter = ""; fill(); });
            action(R.drawable.i_filter, filter.isEmpty() ? "Filtre" : "Filtre: " + filter,
                    () -> Ui.ask(this, "Filtre", filter, q -> { filter = q; fill(); }));
            action(R.drawable.e_replace, "Değiştir", this::replaceAll);
            add(SECTION, "Dize Havuzu", null);
            if (pool == null) pool = dex.pool();
            String q = filter.toLowerCase(Locale.ROOT);
            for (String s : pool) if (q.isEmpty() || s.toLowerCase(Locale.ROOT).contains(q)) add(TEXT, s, s);
        }
        adapter.notifyDataSetChanged();
    }

    /** prefix altındaki paketleri ve sınıfları, açık olanların içiyle birlikte ekler. */
    private void tree(String prefix, int depth) {
        Map<String, Boolean> folders = new TreeMap<>();
        List<String> classes = new ArrayList<>();
        for (String type : dex.where.tailMap("L" + prefix).keySet()) {
            if (!type.startsWith("L" + prefix)) break;
            String rest = type.substring(1 + prefix.length(), type.length() - 1);
            int slash = rest.indexOf('/');
            if (slash < 0) classes.add(type);
            else folders.put(rest.substring(0, slash), true);
        }
        for (String name : folders.keySet()) {
            // İçinde tek bir paket olan paketler birleştirilir: javax.annotation
            String path = prefix + name + "/", label = name, only;
            while ((only = onlyFolder(path)) != null) {
                path += only + "/";
                label += "." + only;
            }
            Row r = add(FOLDER, label, path);
            r.depth = depth;
            if (open.contains(path)) tree(path, depth + 1);
        }
        for (String type : classes) add(CLASS, type.substring(1 + prefix.length(), type.length() - 1), type).depth = depth;
    }

    private String onlyFolder(String prefix) {
        String only = null;
        for (String type : dex.where.tailMap("L" + prefix).keySet()) {
            if (!type.startsWith("L" + prefix)) break;
            int slash = type.indexOf('/', 1 + prefix.length());
            if (slash < 0) return null;
            String name = type.substring(1 + prefix.length(), slash);
            if (only == null) only = name;
            else if (!only.equals(name)) return null;
        }
        return only;
    }

    private View view(Row r, View v) {
        if (r.kind == SECTION) {
            if (v == null) {
                v = Ui.text(this, "", 14, Ui.mu(this));
                Ui.pad(v, 10, 5, 10, 5);
                v.setBackgroundColor(Ui.dark(this) ? 0xff3a3a3a : 0xffededed);
            }
            ((TextView) v).setText(r.text);
        } else if (r.kind == TEXT) {
            if (v == null) {
                TextView t = Ui.text(this, "", 14, Ui.tx(this));
                Ui.pad(t, 24, 8, 12, 8);
                t.setMaxLines(4);
                t.setMinHeight(Ui.dp(this, 36));
                LinearLayout box = Ui.column(this);
                box.addView(t, -1, -2);
                View line = new View(this);
                line.setBackgroundColor(Ui.line(this));
                box.addView(line, -1, 1);
                v = box;
            }
            ((TextView) ((ViewGroup) v).getChildAt(0)).setText((r.text.length() > 500 ? r.text.substring(0, 500) : r.text).replaceAll("[\\p{Cc}&&[^\\n\\t]]", "·"));
        } else if (r.kind == ACTION) {
            if (v == null) {
                LinearLayout line = Ui.row(this);
                Ui.pad(line, 12, 0, 12, 0);
                line.addView(new ImageView(this), Ui.dp(this, 20), Ui.dp(this, 20));
                TextView t = Ui.text(this, "", 14, Ui.tx(this));
                Ui.pad(t, 12, 0, 0, 0);
                line.addView(t);
                line.setMinimumHeight(Ui.dp(this, 40));
                v = line;
            }
            ((ImageView) ((ViewGroup) v).getChildAt(0)).setImageDrawable(Ui.icon(this, r.icon, Ui.tx(this)));
            ((TextView) ((ViewGroup) v).getChildAt(1)).setText(r.text);
        } else {
            // paket ve sınıf satırları: yön oku, ikon, ad
            if (v == null) {
                LinearLayout line = Ui.row(this);
                line.addView(new ImageView(this), Ui.dp(this, 16), Ui.dp(this, 16));
                line.addView(new Tile(this, 20), Ui.dp(this, 20), Ui.dp(this, 20));
                TextView t = Ui.text(this, "", 14, Ui.tx(this));
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.START);
                Ui.pad(t, 7, 0, 8, 0);
                line.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                line.setMinimumHeight(Ui.dp(this, 32));
                v = line;
            }
            ViewGroup line = (ViewGroup) v;
            line.setPadding(Ui.dp(this, 4 + 16 * r.depth), 0, 0, 0);
            ImageView arrow = (ImageView) line.getChildAt(0);
            Tile tile = (Tile) line.getChildAt(1);
            if (r.kind == FOLDER) {
                arrow.setImageDrawable(Ui.icon(this, R.drawable.e_chev, Ui.tx(this)));
                arrow.setRotation(open.contains(r.key) ? 90 : 0);
                tile.folder();
            } else {
                arrow.setImageDrawable(null);
                tile.code();
            }
            ((TextView) line.getChildAt(2)).setText(r.text + (r.kind == CLASS && dex.isChanged(r.key) ? "  •" : ""));
        }
        return v;
    }

    private void click(Row r) {
        if (r.kind == ACTION) r.run.run();
        else if (r.kind == FOLDER) {
            if (!open.remove(r.key)) open.add(r.key);
            fill();
        } else if (r.kind == CLASS) openClass(r.key);
        else if (r.kind == TEXT) editString(r.key);
    }

    private void openClass(String type) {
        dex.opened.remove(type);
        dex.opened.add(type);
        Ui.task(this, () -> {
            File dir = new File(getCacheDir(), "smali");
            dir.mkdirs();
            String full = type.substring(1, type.length() - 1);
            File out = new File(dir, full.substring(full.lastIndexOf('/') + 1) + ".smali");
            Engine.write(out, dex.smali(type), false);
            return out;
        }, out -> {
            if (out != null) startActivity(new Intent(this, EditorActivity.class)
                    .putExtra("path", out.getPath()).putExtra("dexType", type));
        });
    }

    // ---- dize havuzu ----

    private void editString(String s) {
        EditText e = Ui.field(this, s, null);
        e.setSingleLine(false);
        e.setMaxLines(8);
        new AlertDialog.Builder(this).setTitle("Dize").setView(Ui.boxed(this, e))
                .setNeutralButton("Kopyala", (d, w) -> {
                    getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("dize", s));
                    Ui.toast(this, "Kopyalandı");
                })
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    String now = e.getText().toString();
                    if (!now.equals(s)) change(s, now, true);
                }).show();
    }

    private void replaceAll() {
        EditText a = Ui.field(this, filter, "Bul"), b = Ui.field(this, "", "Yeni metin");
        new AlertDialog.Builder(this).setTitle("Değiştir").setView(Ui.boxed(this, a, b))
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    if (!a.getText().toString().isEmpty()) change(a.getText().toString(), b.getText().toString(), false);
                }).show();
    }

    private void change(String from, String to, boolean whole) {
        Ui.task(this, () -> dex.replace(from, to, whole, getCacheDir()), n -> {
            if (n == null) return;
            fill();
            Ui.message(this, "Değiştir", n == 0 ? "Bu metin kodda sabit olarak kullanılmıyor."
                    : n + " sınıf değiştirildi. APK için çekiç düğmesine bas; dize listesi ondan sonra yenilenir.");
        });
    }

    // ---- arama ----

    private void search() {
        if (dex == null) return;
        SharedPreferences p = Ui.prefs(this);
        LinearLayout box = Ui.column(this);
        Ui.pad(box, 20, 8, 20, 0);
        box.addView(Ui.text(this, "Metin içinde bul", 16, Ui.tx(this)));
        LinearLayout line = Ui.row(this);
        EditText query = Ui.field(this, p.getString("dexQuery", ""), null);
        query.setSelectAllOnFocus(true);
        line.addView(query, new LinearLayout.LayoutParams(0, -2, 1));
        TextView past = Ui.text(this, "▾", 20, Ui.mu(this));
        Ui.pad(past, 12, 8, 4, 8);
        past.setOnClickListener(v -> {
            PopupMenu menu = new PopupMenu(this, past);
            for (String s : p.getString("dexPast", "").split("\n")) if (!s.isEmpty()) menu.getMenu().add(s);
            menu.setOnMenuItemClickListener(i -> { query.setText(i.getTitle()); return true; });
            menu.show();
        });
        line.addView(past);
        box.addView(line);
        LinearLayout pathHead = Ui.row(this);
        pathHead.addView(Ui.text(this, "Yol", 16, Ui.tx(this)), new LinearLayout.LayoutParams(0, -2, 1));
        CheckBox exclude = check("Listeyi hariç tut", false);
        exclude.setTextColor(Ui.accent(this));
        pathHead.addView(exclude);
        box.addView(pathHead);
        EditText path = Ui.field(this, "/", null);
        box.addView(path);
        LinearLayout kinds = Ui.row(this);
        kinds.addView(Ui.text(this, "Arama Tipi", 16, Ui.tx(this)));
        Spinner kind = new Spinner(this);
        kind.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, KINDS));
        kind.setSelection(p.getInt("dexKind", 0));
        kinds.addView(kind, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(kinds);
        CheckBox deep = check("Alt dizinlerde ara", p.getBoolean("dexDeep", true));
        CheckBox matchCase = check("Karşılaştırma", p.getBoolean("dexCase", false));
        CheckBox regex = check("Düzenli", p.getBoolean("dexRegex", false));
        box.addView(deep);
        box.addView(matchCase);
        box.addView(regex);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        new AlertDialog.Builder(this).setTitle("Ara").setView(scroll)
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    String q = query.getText().toString();
                    if (q.isEmpty()) return;
                    StringBuilder history = new StringBuilder(q);
                    int n = 1;
                    for (String s : p.getString("dexPast", "").split("\n"))
                        if (!s.isEmpty() && !s.equals(q) && n++ < 10) history.append('\n').append(s);
                    p.edit().putString("dexQuery", q).putString("dexPast", history.toString()).putInt("dexKind", kind.getSelectedItemPosition())
                            .putBoolean("dexDeep", deep.isChecked()).putBoolean("dexCase", matchCase.isChecked())
                            .putBoolean("dexRegex", regex.isChecked()).apply();
                    run(q, path.getText().toString().trim(), exclude.isChecked(), kind.getSelectedItemPosition(),
                            deep.isChecked(), matchCase.isChecked(), regex.isChecked());
                }).show();
    }

    private CheckBox check(String label, boolean on) {
        CheckBox c = new CheckBox(this);
        c.setText(label);
        c.setChecked(on);
        return c;
    }

    private void run(String q, String path, boolean exclude, int kind, boolean deep, boolean matchCase, boolean regex) {
        Predicate<String> match;
        if (regex) {
            try {
                Pattern x = Pattern.compile(q, matchCase ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
                match = s -> x.matcher(s).find();
            } catch (Exception e) { Ui.toast(this, "Geçersiz düzenli ifade"); return; }
        } else if (matchCase) match = s -> s.contains(q);
        else {
            String low = q.toLowerCase(Locale.ROOT);
            match = s -> s.toLowerCase(Locale.ROOT).contains(low);
        }
        // Yol "/" ya da "/com/ornek" biçimindedir.
        String p = path.replace('.', '/').replaceAll("^/+|/+$", "");
        String prefix = "L" + (p.isEmpty() ? "" : p + "/");
        Ui.task(this, () -> {
            List<String> r = new ArrayList<>();
            for (String type : dex.where.keySet()) {
                boolean inside = type.startsWith(prefix) && (deep || type.indexOf('/', prefix.length()) < 0);
                if (inside == exclude) continue;
                boolean hit = false;
                if (kind == 0) hit = match.test(dex.smali(type));
                else if (kind == 1) { for (String s : dex.constants(type)) if (match.test(s)) { hit = true; break; } }
                else if (kind == 2) hit = match.test(type.substring(1, type.length() - 1).replace('/', '.'));
                else hit = dex.member(type, kind == 3, match);
                if (hit) r.add(type);
                if (r.size() >= LIMIT) break;
            }
            return r;
        }, r -> {
            if (r == null) return;
            found = r;
            select(2);
        });
    }

    // ---- kaydetme ve menüler ----

    private void save() {
        if (dex == null || dex.changes() == 0) { Ui.toast(this, "Değişiklik yok"); return; }
        Ui.task(this, () -> dex.save(getCacheDir()), out -> {
            if (out == null) return;
            DexEdit.current = null;
            if (out.getName().endsWith(".apk")) SignDialog.offer(this, out);
            else Ui.message(this, "Kaydedildi", out.getPath());
            // Sonraki değişiklikler yeni dosyanın üstüne yapılır.
            getIntent().putExtra("source", out.getPath());
            LinkedHashSet<String> history = new LinkedHashSet<>(dex.opened);
            Ui.task(this, () -> DexEdit.open(out, out.getName().endsWith(".apk") ? dex.selected : null), s -> {
                if (s == null) return;
                s.opened.addAll(history);
                loaded(DexEdit.current = s);
            });
        });
    }

    private void drawer() {
        List<String> labels = new ArrayList<>(Arrays.asList("Gezgin", "Geçmiş", "Ara", "Dize", "Kapat"));
        Ui.list(this, null, labels, i -> {
            if (i < 4) select(i);
            else close();
        });
    }

    private void more() {
        LinearLayout l = Ui.column(this);
        item(l, R.drawable.e_hammer, "Oluştur", this::save);
        item(l, R.drawable.i_search, "Ara", this::search);
        item(l, R.drawable.m_gear, "Tercihler", () -> startActivity(new Intent(this, PrefsActivity.class)));
        item(l, R.drawable.e_close, "Kapat", this::close);
        popup = new PopupWindow(l, Ui.dp(this, 204), -2, true);
        popup.setBackgroundDrawable(new ColorDrawable(Ui.card(this)));
        popup.setElevation(Ui.dp(this, 16));
        popup.showAtLocation(root, Gravity.TOP | Gravity.END, 0, Ui.dp(this, 39));
    }

    private void item(LinearLayout l, int icon, String label, Runnable run) {
        LinearLayout r = Ui.row(this);
        Ui.pad(r, 10, 0, 8, 0);
        Ui.ripple(r);
        ImageView v = new ImageView(this);
        v.setImageDrawable(Ui.icon(this, icon, Ui.tx(this)));
        r.addView(v, Ui.dp(this, 20), Ui.dp(this, 20));
        TextView t = Ui.text(this, label, 16, Ui.tx(this));
        Ui.pad(t, 10, 0, 0, 0);
        r.addView(t);
        r.setOnClickListener(x -> { popup.dismiss(); run.run(); });
        l.addView(r, -1, Ui.dp(this, 46));
    }

    private void close() {
        if (dex != null && dex.changes() > 0)
            Ui.confirm(this, "Kaydedilmemiş değişiklik var", "Çıkılsın mı?", "Çık", () -> { DexEdit.current = null; finish(); });
        else { DexEdit.current = null; finish(); }
    }

    @Override public void onBackPressed() {
        if (tab != 0) select(0);
        else close();
    }
}
