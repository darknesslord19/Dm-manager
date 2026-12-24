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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/** Dex Editör: Gezgin (sınıf ağacı), Geçmiş, Ara ve Dize sekmeleri. */
public class DexActivity extends BaseActivity {
    private static final int FOLDER = 0, SECTION = 1, ACTION = 2, TEXT = 3, CLASS = 4, MATCH = 5, HEADER = 6, GRID = 7;
    private static final int LIMIT = 2000;
    private static final String[] TABS = {"GEZGİN", "GEÇMİŞ", "ARA", "DİZE"};
    private static final String[] KINDS = {"Smali", "Metin", "Class adı", "Metot adı", "Alan adı", "Tamsayı"};

    /** Bulunan sınıf ve eşleşen satırları. */
    private static final class Hit {
        String type;
        final List<Integer> lines = new ArrayList<>();
        final List<String> texts = new ArrayList<>();
    }

    private static final class Row {
        int kind, depth, icon;
        /** text: görünen ad; key: paket öneki, sınıf türü ya da havuzdaki metin. */
        String text, key;
        Runnable run;
        int line;
        boolean badge;
        int[] gIcons;
        String[] gLabels;
        Runnable[] gRuns;
    }

    private DexEdit dex;
    private int tab;
    private final Set<String> open = new HashSet<>();
    /** Son aramanın sonucu; arama yapılmadıysa boş. */
    private List<Hit> found;
    private String query = "";
    private Pattern mark;
    private int foundKind;
    private final Set<String> folded = new HashSet<>();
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
        subtitle = Ui.text(this, Project.title, 12, on);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        names.addView(subtitle);
        h.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView build = button(R.drawable.e_box, "Oluştur", this::save);
        Ui.pad(build, 11, 15, 11, 15);
        h.addView(build, Ui.dp(this, 48), Ui.dp(this, 56));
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
        list = new ThumbList(this);
        list.setDivider(null);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return rows.size(); }
            @Override public Object getItem(int i) { return rows.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public int getViewTypeCount() { return 8; }
            @Override public int getItemViewType(int i) { return rows.get(i).kind; }
            @Override public boolean isEnabled(int i) { int k = rows.get(i).kind; return k != SECTION && k != GRID; }
            @Override public View getView(int i, View v, ViewGroup parent) { return view(rows.get(i), v); }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> click(rows.get(i)));
        list.setOnItemLongClickListener((p, v, i, id) -> {
            Row r = rows.get(i);
            if (tab != 0 || batch || r.kind != FOLDER && r.kind != CLASS) return false;
            rowMenu(v, r);
            return true;
        });
        FrameLayout body = new FrameLayout(this);
        body.addView(list, new FrameLayout.LayoutParams(-1, -1));
        fabs = Ui.column(this);
        fab(R.drawable.i_selall, "Tümünü seç", 0xff78909c, () -> { checked.addAll(dex.where.keySet()); fill(); });
        fab(R.drawable.i_swap, "Seçimi ters çevir", 0xff78909c, () -> {
            for (String type : dex.where.keySet()) if (!checked.remove(type)) checked.add(type);
            fill();
        });
        fab(R.drawable.e_export, "Dışa aktar", 0xff42a5f5, () -> export(new ArrayList<>(checked)));
        fab(R.drawable.e_delete, "Seçilenleri sil", 0xffe53935, () -> delete(new ArrayList<>(checked), checked.size() + " sınıf"));
        fabs.setVisibility(View.GONE);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        at.setMargins(0, 0, Ui.dp(this, 14), Ui.dp(this, 10));
        body.addView(fabs, at);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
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
        fill();
    }

    @Override protected void onResume() {
        super.onResume();
        if (dex == null) return;
        if (dex.request != null) {
            String[] q = dex.request;
            dex.request = null;
            find(q[0], q[1], q[2]);
        } else fill();
    }

    private void select(int k) {
        if (k != 0) batch(false);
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

    /** Yatay ikon gridi: ikon üstte, altında kısa yazı. */
    private void gridRow(int[] icons, String[] labels, Runnable[] runs) {
        Row r = add(GRID, null, null);
        r.gIcons = icons;
        r.gLabels = labels;
        r.gRuns = runs;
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
            action(R.drawable.i_search, "Yeni bir arama başlat", () -> search(false));
            action(R.drawable.g_scan, "Reklamsız + Premium (otomatik)", this::autoPatch);
            action(R.drawable.g_lock, "Tüm string'leri şifrele (koru)", this::encryptStrings);
            action(R.drawable.g_shield, "Koruma araçları (hardening)", this::protectMenu);
            gridRow(new int[]{R.drawable.g_regex, R.drawable.g_scan, R.drawable.g_inject},
                    new String[]{"Hazır Regex", "Anahtar kelime", "Eklenen sınıf"},
                    new Runnable[]{this::library, this::scanFlow, this::injectFlow});
            // Analiz araçları alttan çekmece (bottom sheet) ile açılır — bölüm genişlemesin diye.
            action(R.drawable.i_chart, "Analiz araçları (çekmece)", this::analyzeSheet);
            if (found != null) results();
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

    private void results() {
        action(R.drawable.i_search, "Mevcut sonuçlarda ara", () -> search(true));
        action(R.drawable.e_replace, "Mevcut sonuçlarda değiştir", this::replaceFound);
        action(R.drawable.e_close, "Arama sonuçlarını temizle", () -> { found = null; fill(); });
        int total = 0;
        for (Hit h : found) total += Math.max(1, h.lines.size());
        add(HEADER, "Arama Sonuçları (" + total + (found.size() >= LIMIT || total >= 4 * LIMIT ? "+" : "") + ") - " + query, null);
        String pkg = null;
        for (Hit h : found) {
            String full = h.type.substring(1, h.type.length() - 1);
            int slash = full.lastIndexOf('/');
            String now = slash < 0 ? "" : full.substring(0, slash).replace('/', '.');
            if (!now.equals(pkg)) {
                pkg = now;
                add(FOLDER, pkg.isEmpty() ? "(kök)" : pkg, "r:" + pkg);
            }
            if (folded.contains("r:" + pkg)) continue;
            Row c = add(CLASS, full.substring(slash + 1), h.type);
            c.depth = 1;
            c.badge = true;
            for (int i = 0; i < h.lines.size(); i++) {
                Row m = add(MATCH, h.texts.get(i), h.type);
                m.line = h.lines.get(i);
            }
        }
    }

    private void resultMenu() {
        Ui.list(this, null, Arrays.asList("Tümünü genişlet", "Tümünü daralt", "Sonuçları kopyala"), i -> {
            if (i == 0) folded.clear();
            else if (i == 1) for (Hit h : found) {
                int slash = h.type.lastIndexOf('/');
                folded.add("r:" + (slash < 0 ? "" : h.type.substring(1, slash).replace('/', '.')));
            } else {
                StringBuilder b = new StringBuilder();
                for (Hit h : found) {
                    b.append(h.type).append('\n');
                    for (int k = 0; k < h.lines.size() && b.length() < 200000; k++) b.append("  ").append(h.lines.get(k)).append(": ").append(h.texts.get(k)).append('\n');
                }
                getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("sonuçlar", b));
                Ui.toast(this, "Kopyalandı");
            }
            fill();
        });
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
        for (String type : classes) {
            Row c = add(CLASS, type.substring(1 + prefix.length(), type.length() - 1), type);
            c.depth = depth;
            c.badge = true;
        }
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
        } else if (r.kind == HEADER) {
            if (v == null) {
                LinearLayout line = Ui.row(this);
                Ui.pad(line, 10, 5, 12, 5);
                line.setBackgroundColor(Ui.dark(this) ? 0xff3a3a3a : 0xffededed);
                line.addView(Ui.text(this, "", 14, Ui.mu(this)), new LinearLayout.LayoutParams(0, -2, 1));
                line.addView(Ui.text(this, "⋮", 16, Ui.mu(this)));
                v = line;
            }
            ((TextView) ((ViewGroup) v).getChildAt(0)).setText(r.text);
        } else if (r.kind == MATCH) {
            if (v == null) {
                LinearLayout box = Ui.column(this);
                Ui.pad(box, 42, 0, 0, 0);
                View line = new View(this);
                line.setBackgroundColor(Ui.line(this));
                box.addView(line, -1, 1);
                TextView t = Ui.text(this, "", 13, Ui.tx(this));
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.END);
                Ui.pad(t, 5, 6, 6, 6);
                box.addView(t, -1, -2);
                v = box;
            }
            android.text.SpannableString s = new android.text.SpannableString(r.text);
            if (mark != null) {
                java.util.regex.Matcher m = mark.matcher(r.text);
                for (int n = 0; n < 5 && m.find() && m.end() > m.start(); n++)
                    s.setSpan(new android.text.style.BackgroundColorSpan(Ui.dark(this) ? 0xff1e5a8a : 0xff90caf9), m.start(), m.end(), 0);
            }
            ((TextView) ((ViewGroup) v).getChildAt(1)).setText(s);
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
            ((TextView) ((ViewGroup) v).getChildAt(0)).setText((r.text.length() > 500 ? r.text.substring(0, 500) : r.text).replaceAll("[\\p{Cc}\\p{Cs}&&[^\\n\\t]]", "·"));
        } else if (r.kind == GRID) {
            boolean dk = Ui.dark(this);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            Ui.pad(row, 12, 10, 12, 6);
            for (int k = 0; k < r.gIcons.length; k++) {
                final Runnable run = r.gRuns[k];
                LinearLayout tile = Ui.column(this);
                tile.setGravity(Gravity.CENTER);
                Ui.pad(tile, 6, 16, 6, 16);
                android.graphics.drawable.GradientDrawable bg = Ui.round(dk ? 0xff2b2b2b : 0xfff5f6f8, Ui.dp(this, 16));
                bg.setStroke(Ui.dp(this, 1), dk ? 0xff3a3a3a : 0xffe8eaed);
                tile.setBackground(new android.graphics.drawable.RippleDrawable(
                        android.content.res.ColorStateList.valueOf(Ui.sel(this)), bg, null));
                tile.setClickable(true);
                tile.setOnClickListener(x -> run.run());
                ImageView iv = new ImageView(this);
                iv.setImageDrawable(Ui.icon(this, r.gIcons[k], Ui.themeTint(this)));
                tile.addView(iv, Ui.dp(this, 28), Ui.dp(this, 28));
                TextView lb = Ui.text(this, r.gLabels[k], 12.5f, Ui.tx(this));
                lb.setGravity(Gravity.CENTER);
                Ui.pad(lb, 0, 9, 0, 0);
                tile.addView(lb);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
                if (k > 0) lp.leftMargin = Ui.dp(this, 12);
                row.addView(tile, lp);
            }
            return row;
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
                ImageView box = new ImageView(this);
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18));
                bp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 10), 0);
                line.addView(box, bp);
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
            ImageView box = (ImageView) line.getChildAt(1);
            Tile tile = (Tile) line.getChildAt(2);
            box.setVisibility(batch && tab == 0 ? View.VISIBLE : View.GONE);
            if (batch && tab == 0) mark(box, r);
            if (r.kind == FOLDER) {
                arrow.setImageDrawable(Ui.icon(this, R.drawable.e_chev, Ui.tx(this)));
                arrow.setRotation((r.key.startsWith("r:") ? !folded.contains(r.key) : open.contains(r.key)) ? 90 : 0);
                tile.folder();
            } else {
                arrow.setImageDrawable(null);
                if (r.badge) tile.badge("C", 0xff3961ac);
                else tile.code();
            }
            ((TextView) line.getChildAt(3)).setText(r.text + (r.kind == CLASS && dex.isChanged(r.key) ? "  •" : ""));
        }
        return v;
    }

    private void click(Row r) {
        if (r.kind == ACTION) r.run.run();
        else if (r.kind == HEADER) resultMenu();
        else if (r.kind == FOLDER) {
            Set<String> set = r.key.startsWith("r:") ? folded : open;
            if (!set.remove(r.key)) set.add(r.key);
            fill();
        } else if (r.kind == CLASS && batch) toggle(r.key);
        else if (r.kind == CLASS) openClass(r.key, 0);
        else if (r.kind == MATCH) openClass(r.key, r.line);
        else if (r.kind == TEXT) editString(r.key);
    }

    private void openClass(String type, int line) {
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
                    .putExtra("path", out.getPath()).putExtra("dexType", type).putExtra("line", line));
        });
    }

    // ---- paket ve sınıf işlemleri ----

    private void rowMenu(View anchor, Row r) {
        LinearLayout l = Ui.column(this);
        PopupWindow menu = new PopupWindow(l, Ui.dp(this, 200), -2, true);
        boolean folder = r.kind == FOLDER;
        String path = folder ? r.key.substring(0, r.key.length() - 1) : r.key.substring(1, r.key.length() - 1);
        String parent = folder ? path : path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : "";
        String[] names = {"Ara", "Ekle", "İçe al", "Sil", "Adlandır", "Günlük Ekle", "Toplu işlemler"};
        Runnable[] runs = {
                () -> { searchPath = "/" + path; search(false); },
                () -> addClass(parent.replace('/', '.')),
                this::importClass,
                () -> delete(dex.under(r.key), path.replace('/', '.')),
                () -> rename(r.key, path.replace('/', '.')),
                () -> addLogging(dex.under(r.key)),
                () -> { checked.clear(); checked.addAll(dex.under(r.key)); batch(true); }};
        for (int i = 0; i < names.length; i++) {
            Runnable run = runs[i];
            TextView t = Ui.text(this, names[i], 16, Ui.tx(this));
            Ui.pad(t, 18, 0, 18, 0);
            t.setGravity(Gravity.CENTER_VERTICAL);
            Ui.ripple(t);
            t.setOnClickListener(v -> { menu.dismiss(); run.run(); });
            l.addView(t, -1, Ui.dp(this, 48));
        }
        menu.setBackgroundDrawable(new ColorDrawable(Ui.card(this)));
        menu.setElevation(Ui.dp(this, 12));
        menu.showAsDropDown(anchor);
    }

    private void toggle(String key) {
        List<String> types = dex.under(key);
        if (checked.containsAll(types)) checked.removeAll(types);
        else checked.addAll(types);
        adapter.notifyDataSetChanged();
    }

    /** Boş, seçili ya da (pakette bir kısmı seçiliyse) kısmi onay kutusu. */
    private void mark(ImageView box, Row r) {
        List<String> types = dex.under(r.key);
        int n = 0;
        for (String type : types) if (checked.contains(type)) n++;
        android.graphics.drawable.GradientDrawable back = Ui.round(n == 0 ? 0 : Ui.accent(this), Ui.dp(this, 2));
        if (n == 0) back.setStroke(Ui.dp(this, 2), Ui.tx(this));
        box.setBackground(back);
        box.setImageDrawable(n == 0 ? null : n == types.size() ? Ui.icon(this, R.drawable.i_check, 0xffffffff)
                : new android.graphics.drawable.InsetDrawable(new ColorDrawable(0xffffffff), Ui.dp(this, 3), Ui.dp(this, 8), Ui.dp(this, 3), Ui.dp(this, 8)));
        box.setOnClickListener(v -> toggle(r.key));
        box.setFocusable(false);
    }

    private void fab(int icon, String label, int color, Runnable run) {
        ImageView v = Ui.button(this, icon, 0xffffffff, label, () -> { if (dex != null) run.run(); });
        Ui.pad(v, 14, 14, 14, 14);
        v.setBackground(Ui.round(color, Ui.dp(this, 26)));
        v.setElevation(Ui.dp(this, 5));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52));
        p.setMargins(0, Ui.dp(this, 10), 0, 0);
        fabs.addView(v, p);
    }

    private void batch(boolean on) {
        if (fabs == null || batch == on) return;
        batch = on;
        if (!on) checked.clear();
        fabs.setVisibility(on ? View.VISIBLE : View.GONE);
        fill();
    }

    private void restructured(String message) {
        pool = null;
        found = null;
        checked.clear();
        batch(false);
        fill();
        Ui.toast(this, message);
    }

    private interface DexPick { void use(String name); }

    private void pickDex(DexPick then) {
        List<String> names = dex.dexList();
        if (names.size() == 1) then.use(names.get(0));
        else Ui.list(this, "Ekleyin", names, i -> then.use(names.get(i)));
    }

    private void addClass(String pkg) {
        EditText a = Ui.field(this, pkg, null), b = Ui.field(this, "", null);
        Spinner target = new Spinner(this);
        List<String> names = dex.dexList();
        target.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
        LinearLayout where = Ui.row(this);
        where.addView(Ui.text(this, "Ekleyin", 15, Ui.tx(this)));
        where.addView(target, new LinearLayout.LayoutParams(0, -2, 1));
        new AlertDialog.Builder(this).setTitle("Ekle")
                .setView(Ui.boxed(this, Ui.text(this, "Paket ismi", 15, Ui.tx(this)), a, Ui.text(this, "Class adı", 15, Ui.tx(this)), b, where))
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    String p = a.getText().toString().trim(), n = b.getText().toString().trim();
                    if (!p.isEmpty() && !PACKAGE.matcher(p).matches() || !NAME.matcher(n).matches()) { Ui.toast(this, "Geçersiz ad"); return; }
                    String type = "L" + (p.isEmpty() ? "" : p.replace('.', '/') + "/") + n + ";";
                    String name = names.get(target.getSelectedItemPosition());
                    Ui.task(this, () -> { dex.create(type, name, getCacheDir()); return true; },
                            ok -> { if (ok != null) { reveal(type); restructured("Eklendi"); } });
                }).show();
    }

    /** Sınıfın bulunduğu paketleri ağaçta açar. */
    private void reveal(String type) {
        for (int i = type.indexOf('/'); i > 0; i = type.indexOf('/', i + 1)) open.add(type.substring(1, i + 1));
    }

    private void importClass() {
        File start = new File(Ui.prefs(this).getString("dexImport", "/storage/emulated/0"));
        if (!start.isDirectory()) start = new File("/storage/emulated/0");
        Ui.toast(this, "Birden fazla dosya için önce zip yapın");
        Chooser.pick(this, start, "İçe al", f -> f.getName().toLowerCase(Locale.ROOT).matches(".*\\.(smali|zip)"), f -> {
            Ui.prefs(this).edit().putString("dexImport", f.getParent()).apply();
            pickDex(name -> Ui.task(this, () -> dex.importSmali(f, name, getCacheDir()),
                    n -> { if (n != null) restructured(n + " sınıf içe alındı"); }));
        });
    }

    private void delete(List<String> types, String what) {
        if (types.isEmpty()) { Ui.toast(this, "Seçim yok"); return; }
        Ui.confirm(this, "Silinsin mi?", what + " (" + types.size() + " sınıf)", "Sil",
                () -> Ui.task(this, () -> { dex.delete(types, getCacheDir()); return true; },
                        ok -> { if (ok != null) restructured("Silindi"); }));
    }

    private void rename(String key, String old) {
        boolean folder = !key.endsWith(";");
        Ui.ask(this, "Adlandır", old, now -> {
            String name = now.trim();
            if (name.equals(old)) return;
            if (!PACKAGE.matcher(name).matches()) { Ui.toast(this, "Geçersiz ad"); return; }
            String to = name.replace('.', '/');
            Map<String, String> map = new HashMap<>();
            if (folder) for (String type : dex.under(key)) map.put(type, "L" + to + "/" + type.substring(1 + key.length()));
            else {
                // İç sınıflar (Ad$1, Ad$Alt) da birlikte adlandırılır.
                String base = key.substring(0, key.length() - 1);
                map.put(key, "L" + to + ";");
                for (String type : dex.under(base.substring(1) + "$")) map.put(type, "L" + to + type.substring(base.length()));
            }
            Ui.task(this, () -> { dex.rename(map, getCacheDir()); return true; }, ok -> {
                if (ok == null) return;
                reveal("L" + to + (folder ? "/x;" : ";"));
                restructured("Adlandırıldı. Manifest ve XML'deki adlar değişmez.");
            });
        });
    }

    private void addLogging(List<String> types) {
        if (types.isEmpty()) { Ui.toast(this, "Seçim yok"); return; }
        Ui.confirm(this, "Günlük Ekle", "Seçilen sınıfların (" + types.size() + ") her metodunun başına Log.d çağrısı eklenir.", "Ekle",
                () -> Ui.task(this, () -> dex.addLogging(types, getCacheDir()), n -> {
                    if (n == null) return;
                    if (n == 0) { Ui.toast(this, "Eklenecek metot bulunamadı"); return; }
                    restructured(n + " sınıfa günlük eklendi");
                }));
    }

    private void export(List<String> types) {
        if (types.isEmpty()) { Ui.toast(this, "Seçim yok"); return; }
        Ui.task(this, () -> {
            File out = Engine.unique(new File("/storage/emulated/0/Download"), "DM_smali");
            dex.export(types, out);
            return out;
        }, out -> {
            if (out == null) return;
            batch(false);
            Ui.message(this, "Dışa aktarıldı", types.size() + " sınıf\n" + out.getPath());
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
                    : n + " sınıf değiştirildi. APK için kutu düğmesine bas; dize listesi ondan sonra yenilenir.");
        });
    }

    // ---- arama ----

    private void search(boolean within) {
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
            PopupMenu menu = new PopupMenu(this, query, Gravity.START);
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
        EditText path = Ui.field(this, searchPath, null);
        searchPath = "/";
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
        CheckBox exact = check("Tam eşleşme", p.getBoolean("dexExact", false));
        CheckBox hex = check("Hex", p.getBoolean("dexHex", false));
        box.addView(exact);
        box.addView(hex);
        // Seçenekler arama tipine göre değişir.
        kind.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> a, View v, int k, long id) {
                matchCase.setVisibility(k == 5 ? View.GONE : View.VISIBLE);
                regex.setVisibility(k == 5 ? View.GONE : View.VISIBLE);
                exact.setVisibility(k >= 2 && k <= 4 ? View.VISIBLE : View.GONE);
                hex.setVisibility(k == 5 ? View.VISIBLE : View.GONE);
            }
            @Override public void onNothingSelected(AdapterView<?> a) { }
        });
        new AlertDialog.Builder(this).setTitle(within ? "Sonuçlarda ara" : "Ara").setView(scroll)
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
                            .putBoolean("dexRegex", regex.isChecked()).putBoolean("dexExact", exact.isChecked()).putBoolean("dexHex", hex.isChecked()).apply();
                    run(q, path.getText().toString().trim(), exclude.isChecked(), kind.getSelectedItemPosition(),
                            deep.isChecked(), matchCase.isChecked(), regex.isChecked(), exact.isChecked(), hex.isChecked(), within);
                }).show();
    }

    private CheckBox check(String label, boolean on) {
        CheckBox c = new CheckBox(this);
        c.setText(label);
        c.setChecked(on);
        return c;
    }

    private static final Pattern PACKAGE = Pattern.compile("[\\p{L}\\p{N}_$-]+([./][\\p{L}\\p{N}_$-]+)*");
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N}_$-]+");
    private final TreeSet<String> checked = new TreeSet<>();
    private boolean batch;
    private String searchPath = "/";
    private LinearLayout fabs;

    private static final Pattern NUMBER = Pattern.compile("(?<![\\w])-?0x[0-9a-f]+");

    private void run(String q, String path, boolean exclude, int kind, boolean deep, boolean matchCase, boolean regex,
                     boolean exact, boolean hex, boolean within) {
        Pattern pattern = null;
        long number = 0;
        try {
            if (kind == 5) {
                String n = q.trim();
                if (hex) number = Long.parseUnsignedLong(n.replaceFirst("^0[xX]", ""), 16);
                else number = Long.decode(n);
            } else pattern = Pattern.compile(regex ? q : Pattern.quote(q), matchCase ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        } catch (Exception e) { Ui.toast(this, kind == 5 ? "Geçersiz sayı" : "Geçersiz düzenli ifade"); return; }
        Pattern x = pattern;
        long value = number;
        Predicate<String> match = x == null ? null : exact && kind >= 2 ? s -> x.matcher(s).matches() : s -> x.matcher(s).find();
        // Yol "/" ya da "/com/ornek" biçimindedir.
        String p = path.replace('.', '/').replaceAll("^/+|/+$", "");
        String prefix = "L" + (p.isEmpty() ? "" : p + "/");
        List<String> scope = new ArrayList<>();
        if (within && found != null) for (Hit h : found) scope.add(h.type);
        else scope.addAll(dex.where.keySet());
        // Düz bir ad aranıyorsa önce sınıfın başvurduğu adlara bakılır; çoğu sınıf hiç smali'ye çevrilmez.
        boolean quick = kind == 0 && !regex && DexSearch.selective(q);
        AtomicInteger total = new AtomicInteger();
        DexSearch.run(this, scope, LIMIT, type -> {
            boolean inside = type.startsWith(prefix) && (deep || type.indexOf('/', prefix.length()) < 0) || type.equals("L" + p + ";");
            if (inside == exclude) return null;
            String full = type.substring(1, type.length() - 1).replace('/', '.');
            String text = null;
            boolean hit;
            if (kind == 0) {
                if (quick && !dex.refers(type, match)) return null;
                text = dex.smali(type);
                hit = match.test(text);
            } else if (kind == 1) { hit = false; for (String s : dex.constants(type)) if (match.test(s)) { hit = true; break; } }
            else if (kind == 2) hit = match.test(full) || match.test(full.substring(full.lastIndexOf('.') + 1));
            else if (kind == 5) hit = dex.literal(type, value);
            else hit = dex.member(type, kind == 3, match);
            if (!hit) return null;
            Hit h = new Hit();
            h.type = type;
            if (kind != 2 && total.get() < 4 * LIMIT) lines(h, text != null ? text : dex.smali(type), kind, x, match, value);
            total.addAndGet(Math.max(1, h.lines.size()));
            return h;
        }, h -> Math.max(1, h.lines.size()), r -> show(r, q, x, kind));
    }

    /** Sınıfın smali metninde eşleşen satırları toplar. */
    private static void lines(Hit h, String text, int kind, Pattern x, Predicate<String> match, long value) {
        String[] rows = text.split("\n");
        for (int i = 0; i < rows.length && h.lines.size() < 200; i++) {
            String row = rows[i].trim();
            int at = -1;
            if (kind == 0) {
                if (match.test(row)) { java.util.regex.Matcher m = x.matcher(row); at = m.find() ? m.start() : 0; }
            } else if (kind == 1) {
                int quote = row.indexOf('"');
                if (row.startsWith("const-string") && quote > 0 && match.test(DexEdit.unescape(row.substring(quote + 1, row.length() - 1)))) at = quote;
            } else if (kind == 5) {
                if (row.startsWith(".line")) continue;
                java.util.regex.Matcher m = NUMBER.matcher(row);
                while (m.find() && at < 0) {
                    try { if (Long.decode(m.group()) == value) at = m.start(); } catch (NumberFormatException ignored) { }
                }
            } else if (row.startsWith(kind == 3 ? ".method " : ".field ")) {
                String s = row.split(" = ")[0];
                s = s.substring(s.lastIndexOf(' ') + 1);
                int end = s.indexOf(kind == 3 ? '(' : ':');
                if (end > 0 && match.test(s.substring(0, end))) at = row.indexOf(s);
            }
            if (at < 0) continue;
            h.lines.add(i + 1);
            h.texts.add(at > 28 ? "…" + row.substring(at - 24) : row);
        }
    }

    private void show(List<Hit> r, String q, Pattern highlight, int kind) {
        found = r;
        query = q;
        mark = highlight;
        foundKind = kind;
        folded.clear();
        select(2);
    }

    /** Düzenleyicideki "Kullanımları bulun" ve benzerleri. */
    private void find(String what, String type, String member) {
        String ref = member.isEmpty() ? type : type + "->" + member;
        String needle = member.isEmpty() ? type : member.split("[(:]", 2)[0];
        Ui.task(this, () -> {
            List<Hit> r = new ArrayList<>();
            boolean usages = what.equals("usages");
            for (String t : usages ? new ArrayList<>(dex.where.keySet()) : dex.subtypes(type)) {
                if (usages && member.isEmpty() && t.equals(type)) continue;
                if (what.equals("subclasses")) { Hit h = new Hit(); h.type = t; r.add(h); continue; }
                if (usages && !dex.refers(t, x -> x.contains(needle))) continue;
                String text = dex.smali(t);
                String want = usages ? ref : member;
                if (!text.contains(want)) continue;
                Hit h = new Hit();
                h.type = t;
                String[] rows = text.split("\n");
                for (int i = 0; i < rows.length && h.lines.size() < 200; i++) {
                    String row = rows[i].trim();
                    int at = row.indexOf(want);
                    if (at < 0 || (!usages && !(row.startsWith(".method ") && row.endsWith(" " + want)))) continue;
                    h.lines.add(i + 1);
                    h.texts.add(at > 28 ? "…" + row.substring(at - 24) : row);
                }
                if (!h.lines.isEmpty()) r.add(h);
                if (r.size() >= LIMIT) break;
            }
            return r;
        }, r -> {
            if (r == null) return;
            String label = member.isEmpty() ? type : member;
            show(r, label, Pattern.compile(Pattern.quote(label)), 0);
        });
    }

    /** Sonradan eklenen (dialog/toast/overlay) sınıfları bulur; açma, pasif yapma, kaldırma, deneme. */
    private void injectFlow() {
        if (dex == null) return;
        Map<String, Integer> pkgCount = new java.util.HashMap<>();
        for (String t : dex.where.keySet()) {
            String k = Inject.pkg2(t);
            pkgCount.put(k, (pkgCount.containsKey(k) ? pkgCount.get(k) : 0) + 1);
        }
        List<String> scope = new ArrayList<>(dex.where.keySet());
        DexSearch.run(this, scope, LIMIT, type -> Inject.detect(dex, type, pkgCount), f -> 1, results -> {
            if (results == null) return;
            List<Inject.Finding> all = new ArrayList<>();
            for (Inject.Finding f : results) if (f != null) all.add(f);
            if (all.isEmpty()) {
                Ui.message(this, "Eklenen sınıflar", "Ekrana dialog/toast/overlay çıkaran, sonradan eklenmiş gibi görünen bir sınıf bulunamadı.");
                return;
            }
            Collections.sort(all, (x, y) -> y.score - x.score);
            // Aynı dış sınıfın parçalarını (iç sınıflar) tek kartta grupla
            java.util.LinkedHashMap<String, Inject.Finding> groups = new java.util.LinkedHashMap<>();
            for (Inject.Finding f : all) {
                String outer = Inject.outer(f.type);
                if (groups.containsKey(outer)) continue;
                String base = outer.substring(0, outer.length() - 1);
                List<String> mem = new ArrayList<>();
                for (String t : dex.where.keySet()) if (t.equals(outer) || t.startsWith(base + "$")) mem.add(t);
                f.type = outer;
                f.members = mem;
                f.title = Inject.simpleName(outer);
                if (mem.size() > 1) f.sub = f.sub + "  ·  " + mem.size() + " parça";
                groups.put(outer, f);
            }
            List<Inject.Finding> grouped = new ArrayList<>(groups.values());
            if (grouped.size() > 50) grouped = grouped.subList(0, 50);  // ekranı ve main thread'i yormamak için
            Inject.show(this, grouped, new Inject.Callbacks() {
                @Override public void open(Inject.Finding f) { openClass(f.type, 1); }
                @Override public void callers(Inject.Finding f) {
                    Ui.task(DexActivity.this, () -> Inject.callSites(dex, f.members), sites -> {
                        if (sites == null) return;
                        if (sites.isEmpty()) { Ui.message(DexActivity.this, f.title, "Bu mod'a yapılan bir invoke çağrısı bulunamadı (yetim olabilir ya da yalnızca başka sınıflarca örneklenmiş olabilir)."); return; }
                        List<String> names = new ArrayList<>();
                        for (String[] s : sites) {
                            String cls = Inject.simpleName(s[0].endsWith(";") ? s[0] : s[0] + ";");
                            names.add(cls + " : " + s[1] + "\n" + s[2]);
                        }
                        Ui.list(DexActivity.this, "invoke çağrıları (" + names.size() + ")", names, w -> {
                            String[] s = sites.get(w);
                            android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(DexActivity.this)
                                    .setTitle(Inject.simpleName(s[0].endsWith(";") ? s[0] : s[0] + ";") + " : " + s[1])
                                    .setMessage(s[2])
                                    .setNeutralButton("Kopyala", (d, x) -> Ui.copy(DexActivity.this, "invoke", s[2]))
                                    .setPositiveButton("Sınıfı aç", (d, x) -> openClass(s[0], Integer.parseInt(s[1])))
                                    .setNegativeButton("Kapat", null).create();
                            dlg.show();
                            android.widget.TextView mv = dlg.findViewById(android.R.id.message);
                            if (mv != null) mv.setTextIsSelectable(true);
                        });
                    });
                }
                @Override public void disable(Inject.Finding f) {
                    Ui.confirm(DexActivity.this, "Pasif yap", f.title + " (" + f.members.size() + " parça) çağrıları kaldırılsın mı? (Kaydedene kadar dosyaya yazılmaz.)", "Pasif yap", () ->
                        Ui.task(DexActivity.this, () -> {
                            int cls = 0, calls = 0;
                            for (String m : f.members) { int[] r = Inject.disableCalls(dex, m, getCacheDir()); cls += r[0]; calls += r[1]; }
                            return new int[]{cls, calls};
                        }, r -> {
                            if (r != null) Ui.message(DexActivity.this, "Pasif yapıldı", r[1] + " çağrı kaldırıldı.\n\nAPK\u2019ye yazmak için Kaydet (kutu) düğmesine bas.");
                        }));
                }
                @Override public void remove(Inject.Finding f) {
                    Ui.confirm(DexActivity.this, "Kaldır", f.title + " ve " + f.members.size() + " parçası silinsin mi? Önce çağrıları kaldırılır, sonra sınıflar dex\u2019ten çıkarılır.", "Kaldır", () ->
                        Ui.task(DexActivity.this, () -> {
                            int calls = 0;
                            for (String m : f.members) calls += Inject.disableCalls(dex, m, getCacheDir())[1];
                            dex.delete(new java.util.HashSet<>(f.members), getCacheDir());
                            return calls;
                        }, calls -> {
                            if (calls != null) Ui.message(DexActivity.this, "Kaldırıldı", f.title + " (" + f.members.size() + " parça) silindi, " + calls + " çağrı temizlendi.\n\nKaydet (kutu) düğmesine bas.");
                        }));
                }
                @Override public void run(Inject.Finding f) {
                    Ui.confirm(DexActivity.this, "Dene (dikkat)", f.title + " gerçekten çalıştırılsın mı? Mod yalıtılmış bir ekranda çalışır; EXIT\u2019i editörü kapatmaz. Kendi kaynağına bağlıysa hata verebilir.", "Çalıştır", () ->
                        Ui.task(DexActivity.this, () -> Inject.injectedEntry(dex, f.members), entry ->
                            TryActivity.launch(DexActivity.this, dex.source.getAbsolutePath(), f.type, entry != null ? entry : f.entry)));
                }
            });
        });
    }

    /** Anahtar kelime taraması: premium/VIP kontrollerini bulur, ne yaptığını açıklar, hedefli yama önerir. */
    private void scanFlow() {
        if (dex == null) return;
        Pattern kw = Scan.pattern(Scan.keywords());
        Predicate<String> p = x -> kw.matcher(x).find();
        List<String> scope = new ArrayList<>(dex.where.keySet());
        DexSearch.run(this, scope, LIMIT, type -> {
            if (!dex.refers(type, p)) return null;
            List<Scan.Finding> fs = Scan.inClass(type, dex.smali(type), kw);
            return fs.isEmpty() ? null : fs;
        }, List::size, results -> {
            if (results == null) return;
            List<Scan.Finding> all = new ArrayList<>();
            for (List<Scan.Finding> l : results) all.addAll(l);
            if (all.isEmpty()) {
                Ui.message(this, "Anahtar kelime tara",
                        "Aradığın kelimelere uyan metot, alan ya da dize bulunamadı.\n\nKelime listesini düzenleyip yeniden dene.");
                return;
            }
            Collections.sort(all, (x, y) -> y.score - x.score);
            Scan.show(this, all, new Scan.Callbacks() {
                @Override public void open(Scan.Finding f) { openClass(f.type, f.line); }
                @Override public void patch(Scan.Finding f) {
                    Ui.task(DexActivity.this, () -> dex.forceReturn(f.type, f.member, 1, getCacheDir()), n -> {
                        if (n != null) Ui.toast(DexActivity.this, "Yamalandı: hep TRUE. APK\u2019ye yazmak için kutu (Kaydet) düğmesine bas.");
                    });
                }
                @Override public void usages(Scan.Finding f) {
                    if (f.kind == Scan.STRING) run(f.member, "", false, 1, true, true, false, true, false, false);
                    else find("usages", f.type, f.member);
                }
                @Override public void keywords() { Scan.editKeywords(DexActivity.this, DexActivity.this::scanFlow); }
            });
        });
    }

    /** Tek dokunuş: boolean premium/VIP kapılarını TRUE yapar ve riskli olmayan reklam regexlerini uygular. */
    private void autoPatch() {
        if (dex == null) return;
        Ui.confirm(this, "Reklamsız + Premium (otomatik)",
                "Boolean premium/VIP kontrollerini TRUE yapar ve riskli olmayan reklam regexlerini uygular. Kaydedene kadar APK\u2019ya yazılmaz.", "Başlat", () -> {
            Pattern kw = Scan.pattern(Scan.keywords());
            Predicate<String> p = x -> kw.matcher(x).find();
            List<String> scope = new ArrayList<>(dex.where.keySet());
            DexSearch.run(this, scope, LIMIT, type -> {
                if (!dex.refers(type, p)) return null;
                List<Scan.Finding> fs = Scan.inClass(type, dex.smali(type), kw);
                return fs.isEmpty() ? null : fs;
            }, List::size, results -> {
                List<Scan.Finding> gates = new ArrayList<>();
                if (results != null) for (List<Scan.Finding> l : results) for (Scan.Finding f : l) if (f.booleanGate()) gates.add(f);
                Ui.task(this, () -> {
                    int patched = 0;
                    for (Scan.Finding f : gates) {
                        try { if (dex.forceReturn(f.type, f.member, 1, getCacheDir()) > 0) patched++; } catch (Exception ignored) { }
                    }
                    int adClasses = 0, adHits = 0, adRules = 0;
                    List<String> types = dex.classes();
                    for (RegexLib.Item it : RegexLib.builtins()) {
                        if (!"Reklam".equals(it.cat) || it.risky) continue;
                        adRules++;
                        try {
                            Object[] r = dex.replaceRegex(types, Pattern.compile(it.find), it.repl, false, getCacheDir(), null);
                            adClasses += (int) r[0];
                            adHits += (int) r[1];
                        } catch (Exception ignored) { }
                    }
                    return new int[]{patched, gates.size(), adClasses, adHits, adRules};
                }, r -> {
                    if (r == null) return;
                    found = null;
                    fill();
                    Ui.message(this, "Reklamsız + Premium",
                            "Premium kapı: " + r[0] + " / " + r[1] + " adet TRUE yapıldı.\n"
                          + "Reklam regexleri (" + r[4] + " kural): " + r[3] + " eşleşme, " + r[2] + " sınıf.\n\n"
                          + (r[0] + r[2] > 0 ? "APK\u2019ya yazmak için kutu (Kaydet) düğmesine bas." : "Değişiklik olmadı; bu uygulamada uyan kod bulunamadı."));
                });
            });
        });
    }

    /** Tüm const-string literalini şifreler + çalışma anında çözen sınıfı enjekte eder. */
    private void encryptStrings() {
        if (dex == null) return;
        String[] labels = {"XOR + Base64", "AES-128", "Base64", "Base64 + Ters", "Hex"};
        String[] subs = {"önerilen yöntem", "güçlü şifreleme", "basit kodlama", "ters çevirmeli", "onaltılık"};
        int[] icons = {R.drawable.g_key, R.drawable.g_shield, R.drawable.g_code, R.drawable.v_swap, R.drawable.v_hex};
        int[] colors = {0xFF7C6FE0, 0xFF1FA98C, 0xFF3B8ADD, 0xFFE0952A, 0xFFE2693C};
        String[] badges = {"önerilen", null, null, null, null};
        Ui.cardList(this, "Şifreleme yöntemi", labels, subs, icons, colors, badges, i -> {
            String method = DexTools.METHODS[i];
            Ui.confirm(this, method,
                    "Tüm metin sabitleri bu yöntemle şifrelenir ve çalışma anında çözen kod eklenir; decompile edince linkler/metinler görünmez. Kaydedene kadar APK'ya yazılmaz.\n\nBüyük uygulamada yavaş olabilir; imza/bütünlük kontrolü yapan bazı uygulamaları bozabilir. Önce yedek al.",
                    "Başlat", () -> doEncrypt(method));
        });
    }

    private void doEncrypt(String method) {
        Ui.task(this, () -> DexTools.encryptStrings(dex, getCacheDir(), method), n -> {
            if (n == null) return;
            found = null;
            fill();
            String msg = n == 0 ? "Şifrelenecek metin sabiti bulunamadı."
                    : n + " metin şifrelendi, çözücü sınıf eklendi.\n\nAPK'ya yazmak için Kaydet (kutu) düğmesine bas, sonra imzala.";
            Ui.message(this, "String şifreleme", msg);
        });
    }

    /** Analiz araçlarını alttan çekmecede ikon kartlarıyla gösterir (ileride genişletilebilir). */
    private void analyzeSheet() {
        if (dex == null) return;
        String[] labels = {"URL avcısı", "Ad SDK", "Manifest"};
        String[] subs = {"link/endpoint tara", "reklam kütüphaneleri", "izin & bileşenler"};
        int[] icons = {R.drawable.g_link, R.drawable.g_scan, R.drawable.g_info_line};
        int[] colors = {0xFF3B8ADD, 0xFFE0952A, 0xFF1FA98C};
        Ui.cardSheet(this, "Analiz araçları", labels, subs, icons, colors, null, i -> {
            if (i == 0) Analyze.urlHunt(this, dex);
            else if (i == 1) Analyze.adSdk(this, dex);
            else if (i == 2) Analyze.manifest(this, dex, dex.source);
        });
    }

    private void protectMenu() {
        if (dex == null) return;
        if (dex.source == null || !dex.source.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".apk")) {
            Ui.message(this, "Koruma", "Bu araçlar yalnızca APK açıkken çalışır (AndroidManifest + imza gerektirir).");
            return;
        }
        String[] labels = {"İmza kilidi", "Assets HTML şifrele", "İsim karıştırma", "Anti-decompile"};
        String[] subs = {"anti-tamper", "çalışır kalır", "obfuscation", "decompiler kirletme"};
        int[] icons = {R.drawable.g_lock, R.drawable.g_file, R.drawable.v_shuffle, R.drawable.g_block};
        int[] colors = {0xFF1FA98C, 0xFF3B8ADD, 0xFF7C6FE0, 0xFFE2693C};
        Ui.cardList(this, "Koruma araçları", labels, subs, icons, colors, null, i -> {
            if (i == 0) signatureLock();
            else if (i == 1) htmlEncrypt();
            else if (i == 2) obfuscate();
            else if (i == 3) antiDecompile();
        });
    }

    private void obfuscate() {
        Ui.confirm(this, "İsim karıştırma",
                "Uygulama paketindeki sınıf adları anlamsız adlara (o0/a, o0/b…) çevrilir. Manifest'te, yansımada (Class.forName), kaynaklarda (layout/arsc) ya da native (JNI) kullanılan sınıflar GÜVENLİK için atlanır.\n\nYine de çok dinamik uygulamalarda nadiren sorun çıkabilir. Mutlaka önce yedek al ve bir APK'da aç-kapa test et.",
                "Karıştır", () -> Ui.task(this, () -> Protect.obfuscate(dex, getCacheDir()), r -> {
                    if (r == null) return;
                    found = null; pool = null; fill();
                    Ui.message(this, "İsim karıştırma",
                            r[0] + " sınıf yeniden adlandırıldı (" + r[1] + " aday içinden güvenli olanlar).\n\nKaydet (kutu) → aynı anahtarla imzala. Açılışı test et.");
                }));
    }

    private void antiDecompile() {
        Ui.ask(this, "Kaç junk sınıf eklensin?", "40", s -> {
            if (s == null) return;
            int n;
            try { n = Math.max(1, Math.min(500, Integer.parseInt(s.trim()))); }
            catch (Exception e) { Ui.toast(this, "Sayı gir"); return; }
            int cnt = n;
            Ui.confirm(this, "Anti-decompile",
                    cnt + " adet çalışmayan (dead) junk sınıf eklenir. Karışık akışlı kodla decompiler çıktısını kirletir/yavaşlatır. Çalışma zamanına etkisi yoktur (hiç çağrılmaz).\n\nNot: Bu garantili çökertme değil; string şifreleme + isim karıştırma ile birlikte en etkilidir.",
                    "Ekle", () -> Ui.task(this, () -> Protect.antiDecompile(dex, getCacheDir(), cnt), r -> {
                        if (r == null) return;
                        found = null; pool = null; fill();
                        Ui.message(this, "Anti-decompile", r + " junk sınıf eklendi.\n\nKaydet (kutu) → imzala.");
                    }));
        });
    }

    private void htmlEncrypt() {
        Ui.confirm(this, "Assets HTML şifrele",
                "assets içindeki .html/.htm dosyaları AES ile şifrelenir (decompile edince okunmaz). WebView'in loadUrl çağrısından önce çözücü istemci enjekte edilir; sayfa açılınca şifre çözülüp gösterilir — yani çalışmaya devam eder.\n\nTek-WebView'li kabuk uygulamalarda sağlam çalışır. Uygulamanın kendi WebViewClient'i varsa (onPageFinished vb.) bizimki onu geçersiz kılabilir. Önce yedek al ve bir APK'da test et.",
                "Şifrele", () -> Ui.task(this, () -> Protect.encryptAssetsHtml(dex, getCacheDir()), r -> {
                    if (r == null) return;
                    found = null;
                    fill();
                    String msg = r[0] + " html şifrelendi, " + r[1] + " WebView yüklemesine çözücü eklendi.";
                    if (r[1] == 0) msg += "\n\n⚠️ Hiç WebView.loadUrl bulunamadı — sayfa şifreli kalır ama çözücü tetiklenmeyebilir. Uygulama assets HTML'ini farklı yüklüyorsa haber ver.";
                    msg += "\n\nKaydet (kutu) → aynı şekilde imzala.";
                    Ui.message(this, "HTML koruma", msg);
                }));
    }

    private void signatureLock() {
        Ui.ask(this, "Beklenen imza SHA-256 (cert)", Protect.GEC, hex -> {
            if (hex == null) return;
            String h = hex.trim().replaceAll("\\s", "");
            if (h.length() != 64) { Ui.toast(this, "64 hex karakter olmalı"); return; }
            Ui.confirm(this, "İmza kilidi",
                    "Uygulama açılışta kendi imza SHA-256'sını kontrol eder; farklı bir anahtarla yeniden imzalanırsa kendini kapatır.\n\nÖNEMLİ: Kaydettikten sonra APK'yı bu SHA-256'ya ait anahtarla imzalamalısın. DM Manager geçici anahtarı zaten bu değerdir (varsayılan). Başka anahtarla imzalarsan uygulama açılmaz.\n\nGiriş sınıfının (Application/başlatıcı Activity) açık dex'te olması gerekir. Önce yedek al.",
                    "Uygula", () -> Ui.task(this, () -> Protect.signatureLock(dex, getCacheDir(), h), cls -> {
                        if (cls == null) return;
                        found = null;
                        fill();
                        Ui.message(this, "İmza kilidi eklendi",
                                "Kontrol \"" + cls + "\" → onCreate içine eklendi, Gk sınıfı enjekte edildi.\n\nKaydet (kutu) → aynı anahtarla imzala. Bir APK'da test etmeden dağıtma.");
                    }));
        });
    }

    /** Regex kütüphanesinden bir ifadeyi tüm sınıflara ya da mevcut arama sonuçlarına uygular. */
    private void library() {
        if (dex == null) return;
        RegexLib.pick(this, "Uygula", items -> {
            if (items == null || items.isEmpty()) return;
            List<String> scopes = new ArrayList<>();
            scopes.add("Kaç yerde eşleştiğini say (değiştirmeden)");
            scopes.add("Tüm sınıflarda değiştir");
            if (found != null && !found.isEmpty()) scopes.add("Yalnız mevcut arama sonuçlarında değiştir (" + found.size() + " sınıf)");
            String title = items.size() == 1 ? items.get(0).name : items.size() + " regex";
            Ui.list(this, title, scopes, k -> {
                List<String> types;
                if (k == 2) { types = new ArrayList<>(); for (Hit h : found) if (!types.contains(h.type)) types.add(h.type); }
                else types = dex.classes();
                boolean dry = k == 0;
                Ui.task(this, () -> {
                    int tClasses = 0, tHits = 0;
                    List<String> errs = new ArrayList<>(), per = new ArrayList<>();
                    for (RegexLib.Item it : items) {
                        try {
                            java.util.regex.Pattern p = java.util.regex.Pattern.compile(it.find);
                            Object[] r = dex.replaceRegex(types, p, it.repl, dry, getCacheDir(), null);
                            int c = (int) r[0], h = (int) r[1];
                            @SuppressWarnings("unchecked") List<String> e = (List<String>) r[2];
                            tClasses += c; tHits += h; errs.addAll(e);
                            per.add("• " + it.name + ": " + h + " eşleşme" + (dry ? "" : ", " + c + " sınıf"));
                        } catch (Exception ex) { per.add("• " + it.name + ": HATA (" + Ui.error(ex) + ")"); }
                    }
                    return new Object[]{tClasses, tHits, errs, per};
                }, r -> {
                    if (r == null) return;
                    int classes = (int) r[0], hits = (int) r[1];
                    @SuppressWarnings("unchecked") List<String> errs = (List<String>) r[2];
                    @SuppressWarnings("unchecked") List<String> per = (List<String>) r[3];
                    if (!dry) { found = null; fill(); }
                    StringBuilder msg = new StringBuilder();
                    msg.append(dry ? "Toplam " + hits + " eşleşme, " + classes + " sınıfta."
                            : "Toplam " + classes + " sınıf değiştirildi (" + hits + " eşleşme).");
                    if (items.size() > 1) msg.append("\n\n").append(String.join("\n", per));
                    else if (dry && hits == 0) msg.append("\n\nBu uygulamada bu ifadeye uyan kod yok.");
                    if (!dry && classes > 0) msg.append("\n\nAPK için kutu düğmesine (Kaydet) bas; değişiklik raporu da güncellenir.");
                    if (!errs.isEmpty()) msg.append("\n\nDerlenemediği için atlanan ").append(errs.size()).append(" sınıf.");
                    Ui.message(this, items.size() == 1 ? items.get(0).name : "Toplu uygula", msg.toString());
                });
            });
        });
    }

    private void replaceFound() {
        if (mark == null || foundKind > 1) { Ui.toast(this, "Değiştirme yalnız Smali ve Metin aramasında yapılır"); return; }
        boolean regex = !mark.pattern().startsWith("\\Q");
        EditText b = Ui.field(this, "", "Yeni metin");
        new AlertDialog.Builder(this).setTitle("Değiştir: " + query).setView(Ui.boxed(this, b))
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    List<String> types = new ArrayList<>();
                    for (Hit h : found) types.add(h.type);
                    Ui.task(this, () -> dex.replaceIn(types, mark, b.getText().toString(), foundKind == 1, !regex, getCacheDir()), n -> {
                        if (n == null) return;
                        found = null;
                        fill();
                        Ui.message(this, "Değiştir", n + " sınıf değiştirildi. APK için kutu düğmesine bas.");
                    });
                }).show();
    }

    // ---- kaydetme ve menüler ----

    /** Değişiklik raporu: kaydedilen sınıfların yeni hâli (yeniden çözülmüş smali) yamaya yazılır. */
    private void recordPatch(DexEdit s, List<String[]> patch, File source) {
        if (patch.isEmpty() || !Yama.enabled(this)) return;
        new Thread(() -> {
            File f = null;
            int n = 0;
            for (String[] p : patch) {
                try {
                    if (!s.where.containsKey(p[1])) continue;
                    File r = Yama.record(this, source, "smali", p[0], p[1], p[2], s.smali(p[1]));
                    if (r != null) { f = r; n++; }
                } catch (Exception ignored) { }
            }
            File done = f;
            int count = n;
            if (done != null) runOnUiThread(() -> Ui.toast(this, "Değişiklik raporu güncellendi: " + count + " sınıf → " + done.getName()));
        }).start();
    }

    private void save() {
        if (dex == null || dex.changes() == 0) { Ui.toast(this, "Değişiklik yok"); return; }
        List<String[]> patch = dex.changeSet();
        File patchSource = dex.source;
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
                recordPatch(s, patch, patchSource);
            });
        });
    }

    private void drawer() {
        if (dex == null) return;
        List<String> classes = new ArrayList<>(dex.opened);
        File source = dex.source;
        String before = Project.title;
        Project.show(this, () -> select(0), source.getName().endsWith(".apk")
                        ? () -> startActivity(new Intent(this, ArscActivity.class).putExtra("apk", source.getPath())) : null,
                classes, null, type -> openClass(type, 0), this::close)
                .setOnDismissListener(d -> {
                    if (before.contentEquals(subtitle.getText())) subtitle.setText(Project.title);
                });
    }

    private void more() {
        LinearLayout l = Ui.column(this);
        item(l, R.drawable.e_box, "Oluştur", this::save);
        item(l, R.drawable.i_search, "Ara", () -> search(false));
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
        if (batch) batch(false);
        else if (tab != 0) select(0);
        else close();
    }
}
