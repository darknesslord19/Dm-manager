package com.darkneslord.dmmanager;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import com.reandroid.arsc.chunk.PackageBlock;
import com.reandroid.arsc.item.StringItem;
import com.reandroid.arsc.model.ResourceEntry;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** resources.arsc düzenleyici: "plus" (sekmeli ağaç), "simple" (liste), "translate" (çeviri), "query". */
public class ArscActivity extends BaseActivity {
    static final String[] MODES = {"Arsc Editör plus", "Arsc Editör", "Çeviri modu", "Kaynak sorgulayıcı"};
    static final String[] KEYS = {"plus", "simple", "translate", "query"};
    private static final String[] TABS = {"GEZGİN", "GEÇMİŞ", "ARA", "DİZE"};
    private static final int LIMIT = 2000;

    /** Listede tek satır. */
    private static final class Row {
        int depth, icon;
        boolean section, folder, opened, two;
        String text, small, right;
        Runnable run, hold;
    }

    private Arsc arsc;
    private String mode;
    private int tab;
    private final List<Row> rows = new ArrayList<>();
    private final Set<String> open = new HashSet<>();
    private final LinkedHashMap<Integer, ResourceEntry> history = new LinkedHashMap<>();
    private final TextView[] tabs = new TextView[4];
    private final View[] lines = new View[4];
    /** Basit kipte iç içe sayfalar. */
    private final ArrayDeque<Page> pages = new ArrayDeque<>();
    private String filter = "", query = "";
    /** Çeviri modunda seçilen dil; null ise dil listesi gösterilir. */
    private String lang;
    /** Henüz kaydedilmemiş çeviriler: kaynak kimliği -> metin. */
    private final Map<Integer, String> edits = new LinkedHashMap<>();
    private View bottomBar;
    private ImageView clearButton;
    private int queryKind;
    private List<ResourceEntry> hits;
    private final Set<Integer> picked = new HashSet<>();
    private TextView title, subtitle;
    private ListView list;
    private BaseAdapter adapter;

    private static final class Page {
        final String title;
        final Runnable fill;
        Page(String title, Runnable fill) {
            this.title = title;
            this.fill = fill;
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        File apk = new File(getIntent().getStringExtra("apk"));
        mode = getIntent().getStringExtra("mode");
        if (mode == null) mode = "plus";
        LinearLayout root = Ui.column(this);
        LinearLayout h = Ui.row(this);
        h.setBackgroundColor(Ui.bar(this));
        h.setElevation(Ui.dp(this, 3));
        h.addView(Ui.button(this, R.drawable.i_left, Ui.onBar(this), "Geri", this::onBackPressed), Ui.dp(this, 54), Ui.dp(this, 56));
        LinearLayout names = Ui.column(this);
        title = Ui.text(this, MODES[Math.max(0, Arrays.asList(KEYS).indexOf(mode))], 20, Ui.onBar(this));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        subtitle = Ui.text(this, "resources.arsc", 12, Ui.onBar(this));
        names.addView(title);
        names.addView(subtitle);
        h.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        if (mode.equals("plus")) action(h, R.drawable.e_box, "Oluştur", this::save);
        action(h, R.drawable.i_more, "Seçenekler", this::more);
        root.addView(h);
        if (mode.equals("plus")) {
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
        }
        list = new ThumbList(this);
        list.setDivider(mode.equals("plus") ? null : new android.graphics.drawable.ColorDrawable(Ui.line(this)));
        if (!mode.equals("plus")) list.setDividerHeight(1);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return rows.size(); }
            @Override public Object getItem(int i) { return rows.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup parent) { return view(rows.get(i)); }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> { if (rows.get(i).run != null) rows.get(i).run.run(); });
        list.setOnItemLongClickListener((p, v, i, id) -> {
            if (rows.get(i).hold == null) return false;
            rows.get(i).hold.run();
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        if (mode.equals("translate")) {
            bottomBar = bottom();
            bottomBar.setVisibility(View.GONE);
            root.addView(bottomBar);
        }
        setContentView(root);
        Ui.task(this, () -> new Arsc(apk), a -> {
            if (a == null) { finish(); return; }
            arsc = a;
            start();
        });
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (arsc != null) arsc.close();
    }

    private void start() {
        if (mode.equals("plus")) {
            for (PackageBlock p : arsc.packages()) open.add("p" + p.getId());
            select(0);
        } else if (mode.equals("simple")) push("Arsc Editör", this::simpleHome);
        else if (mode.equals("translate")) { fill(); list.post(this::offerDict); }
        else {
            fill();
            resourceQuery();
        }
    }

    // ---- satırlar ----

    private Row row(String text) {
        Row r = new Row();
        r.text = text;
        rows.add(r);
        return r;
    }

    private Row row(String text, Runnable run) {
        Row r = row(text);
        r.run = run;
        return r;
    }

    private void section(String text) { row(text).section = true; }

    private View view(Row r) {
        LinearLayout l = Ui.row(this);
        l.setMinimumHeight(Ui.dp(this, r.section ? 32 : 47));
        if (r.section) l.setBackgroundColor(Ui.sel(this) & 0x11ffffff | 0x11000000);
        Ui.pad(l, 10 + r.depth * 24, 4, 10, 4);
        if (r.folder) {
            ImageView arrow = new ImageView(this);
            arrow.setImageDrawable(Ui.icon(this, R.drawable.i_chev, Ui.tx(this)));
            arrow.setRotation(r.opened ? 180 : 90);
            l.addView(arrow, Ui.dp(this, 14), Ui.dp(this, 14));
        }
        if (r.icon != 0) {
            ImageView tile = new ImageView(this);
            tile.setImageDrawable(Ui.icon(this, r.icon, r.folder ? 0xffffffff : Ui.tx(this)));
            if (r.folder) {
                tile.setBackground(Ui.round(Ui.tileColor(this), Ui.dp(this, 5)));
                Ui.pad(tile, 5, 5, 5, 5);
            }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(this, r.folder ? 26 : 22), Ui.dp(this, r.folder ? 26 : 22));
            p.leftMargin = Ui.dp(this, 8);
            l.addView(tile, p);
        }
        if (r.two) {
            boolean on = r.right != null;
            TextView a = Ui.text(this, r.text, 14, Ui.tx(this)), b = Ui.text(this, on ? r.right : "", 14, Ui.tx(this));
            a.setMaxLines(3);
            b.setMaxLines(3);
            Ui.pad(b, 8, 0, 0, 0);
            b.setBackgroundColor(r.opened ? 0 : Ui.sel(this) & 0x00ffffff | 0x0c000000);
            b.setGravity(Gravity.CENTER_VERTICAL);
            Ui.pad(l, 10, 0, 0, 0);
            l.addView(a, new LinearLayout.LayoutParams(0, -2, 1));
            l.addView(b, new LinearLayout.LayoutParams(0, Ui.dp(this, 47), 1));
            if (r.opened) l.setBackgroundColor(Ui.dark(this) ? 0xff1f6f86 : 0xff6ec6d9);
            return l;
        }
        LinearLayout col = Ui.column(this);
        Ui.pad(col, r.folder || r.icon != 0 ? 10 : 2, 0, 0, 0);
        TextView t = Ui.text(this, r.text, r.section ? 14 : 15, r.section ? Ui.mu(this) : Ui.tx(this));
        t.setMaxLines(3);
        t.setEllipsize(TextUtils.TruncateAt.END);
        if (r.small != null && r.folder) t.setText(r.text + "  [" + r.small + "]");
        col.addView(t);
        if (r.small != null && !r.folder) col.addView(Ui.text(this, r.small, 11, Ui.mu(this)));
        l.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        return l;
    }

    private void fill() {
        if (arsc == null) return;
        int at = list.getFirstVisiblePosition();
        View top = list.getChildAt(0);
        int y = top == null ? 0 : top.getTop();
        rows.clear();
        if (mode.equals("plus")) {
            if (tab == 0) tree();
            else if (tab == 1) historyRows();
            else if (tab == 2) searchRows();
            else poolRows();
        } else if (mode.equals("simple")) {
            if (!pages.isEmpty()) pages.peek().fill.run();
        } else if (mode.equals("translate")) translateRows();
        else queryRows();
        adapter.notifyDataSetChanged();
        list.setSelectionFromTop(at, y);
    }

    private void select(int k) {
        tab = k;
        for (int i = 0; i < TABS.length; i++) {
            tabs[i].setTextColor(i == k ? Ui.tx(this) : Ui.mu(this));
            lines[i].setBackgroundColor(i == k ? Ui.accent(this) : 0);
        }
        fill();
        list.setSelection(0);
    }

    private void toggle(String key) {
        if (!open.remove(key)) open.add(key);
        fill();
    }

    private Row folder(int depth, String text, String small, String key) {
        Row r = row(text, () -> toggle(key));
        r.depth = depth;
        r.folder = true;
        r.opened = open.contains(key);
        r.small = small;
        r.icon = R.drawable.i_folder;
        return r;
    }

    private void tree() {
        for (PackageBlock p : arsc.packages()) {
            String pk = "p" + p.getId();
            if (!folder(0, p.getName(), String.format(Locale.US, "%02X", p.getId()), pk).opened) continue;
            for (Map.Entry<String, List<ResourceEntry>> type : arsc.types(p).entrySet()) {
                String tk = pk + "/" + type.getKey();
                int id = (type.getValue().get(0).getResourceId() >> 16) & 0xff;
                if (!folder(1, type.getKey(), String.format(Locale.US, "%02X", id), tk).opened) continue;
                for (ResourceEntry re : type.getValue()) resourceRow(re, 2);
            }
            Row info = row("package-info", () -> Ui.message(this, "package-info", "Ad: " + p.getName()
                    + "\nKimlik: 0x" + Integer.toHexString(p.getId()) + "\nTür sayısı: " + arsc.types(p).size()));
            info.depth = 1;
            info.icon = R.drawable.i_code;
        }
    }

    private void resourceRow(ResourceEntry re, int depth) {
        Row r = row(re.getName(), () -> openResource(re));
        r.depth = depth;
        r.small = Arsc.hex(re.getResourceId());
    }

    private void openResource(ResourceEntry re) {
        history.remove(re.getResourceId());
        history.put(re.getResourceId(), re);
        List<Arsc.Value> values = Arsc.values(re);
        List<String> labels = new ArrayList<>();
        for (Arsc.Value v : values) labels.add((v.qualifiers.isEmpty() ? "(varsayılan)" : v.qualifiers.substring(1)) + "\n" + v.text);
        String name = re.getType() + "/" + re.getName() + "  " + Arsc.hex(re.getResourceId());
        if (values.size() == 1) edit(name, values.get(0));
        else if (values.isEmpty()) Ui.message(this, name, "Değer yok");
        else Ui.list(this, name, labels, i -> edit(name, values.get(i)));
    }

    private void edit(String name, Arsc.Value v) {
        if (!v.editable) { Ui.message(this, name, "Bu karmaşık bir kaynak (style, array ya da plurals); henüz düzenlenemiyor."); return; }
        if (ColorPick.isColor(v.text)) {   // renk değeri → görsel seçici
            ColorPick.show(this, ColorPick.parse(v.text), c -> {
                try { arsc.set(v, ColorPick.hex(c)); fill(); }
                catch (Exception e) { Ui.toast(this, Ui.error(e)); }
            });
            return;
        }
        editor(name, v.text, now -> {
            try {
                arsc.set(v, now);
                fill();
            } catch (Exception e) {
                Ui.toast(this, Ui.error(e));
            }
        });
    }

    private void editor(String name, String old, java.util.function.Consumer<String> done) {
        EditText e = Ui.field(this, old, null);
        e.setSingleLine(false);
        e.setMaxLines(8);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        new AlertDialog.Builder(this).setTitle(name).setView(Ui.boxed(this, e))
                .setNeutralButton("Kopyala", (d, w) -> Dialogs.copy(this, name, e.getText()))
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    String now = e.getText().toString();
                    if (!now.equals(old)) done.accept(now);
                }).show();
    }

    private void historyRows() {
        section("İşlev");
        row("Geçmişi temizle", () -> { history.clear(); fill(); }).icon = R.drawable.e_delete;
        section("Açılan kaynaklar");
        List<ResourceEntry> l = new ArrayList<>(history.values());
        Collections.reverse(l);
        for (ResourceEntry re : l) resourceRow(re, 0);
    }

    private void searchRows() {
        section("İşlev");
        row("Yeni bir arama başlat", this::valueSearch).icon = R.drawable.i_search;
        if (hits == null) return;
        section("Sonuçlar: " + hits.size() + "  (" + query + ")");
        for (ResourceEntry re : hits) {
            if (rows.size() > LIMIT) break;
            resourceRow(re, 0);
        }
    }

    private void poolRows() {
        section("İşlev");
        row("Tekrar yükle", () -> { filter = ""; fill(); }).icon = R.drawable.m_refresh;
        row(filter.isEmpty() ? "Filtre" : "Filtre: " + filter, this::askFilter).icon = R.drawable.i_filter;
        row("Değiştir", this::replaceAll).icon = R.drawable.e_replace;
        section("Dize Havuzu");
        poolItems();
    }

    private void poolItems() {
        String q = filter.toLowerCase(Locale.ROOT);
        for (StringItem item : arsc.pool()) {
            String s = item.get();
            if (s == null || !s.toLowerCase(Locale.ROOT).contains(q)) continue;
            if (rows.size() > LIMIT) { section("İlk " + LIMIT + " satır gösteriliyor; filtre kullan"); break; }
            row(s, () -> editor("Dize", s, now -> { arsc.set(item, now); fill(); }));
        }
    }

    private void askFilter() { Ui.ask(this, "Filtre", filter, q -> { filter = q; fill(); }); }

    private void replaceAll() {
        EditText a = Ui.field(this, filter, "Bul"), b = Ui.field(this, "", "Yeni metin");
        new AlertDialog.Builder(this).setTitle("Değiştir").setView(Ui.boxed(this, a, b))
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    String from = a.getText().toString(), to = b.getText().toString();
                    if (from.isEmpty()) return;
                    int n = 0;
                    for (StringItem item : arsc.pool()) {
                        String s = item.get();
                        // Dosya yolları kaynakların kendisini gösterir; bozulmasın.
                        if (s == null || !s.contains(from) || s.startsWith("res/")) continue;
                        arsc.set(item, s.replace(from, to));
                        n++;
                    }
                    fill();
                    Ui.toast(this, n + " dize değişti");
                }).show();
    }

    private void valueSearch() {
        EditText e = Ui.field(this, query, "İçerik");
        RadioGroup kinds = new RadioGroup(this);
        kinds.setOrientation(LinearLayout.HORIZONTAL);
        String[] names = {"Dize", "Tamsayı", "Hex"};
        for (int i = 0; i < 3; i++) {
            RadioButton r = new RadioButton(this);
            r.setText(names[i]);
            r.setId(100 + i);
            kinds.addView(r, new RadioGroup.LayoutParams(0, -2, 1));
        }
        kinds.check(100 + queryKind);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Resource değerini ara")
                .setView(Ui.boxed(this, Ui.text(this, "İçerik", 14, Ui.tx(this)), e, Ui.text(this, "Arama Tipi", 14, Ui.tx(this)), kinds))
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    query = e.getText().toString();
                    queryKind = kinds.getCheckedRadioButtonId() - 100;
                    if (!query.isEmpty()) search();
                }).create();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dialog.show();
        e.requestFocus();
        e.selectAll();
    }

    private void search() {
        String want = query.trim().toLowerCase(Locale.ROOT);
        int kind = queryKind;
        Ui.task(this, () -> {
            String text = want;
            if (kind == 1) text = String.valueOf(Integer.parseInt(want));
            if (kind == 2) text = String.format(Locale.US, "%08x", (int) Long.parseLong(want.replaceFirst("^0x", ""), 16));
            List<ResourceEntry> r = new ArrayList<>();
            for (ResourceEntry re : arsc.all())
                for (Arsc.Value v : Arsc.values(re)) {
                    String s = v.text.toLowerCase(Locale.ROOT);
                    com.reandroid.arsc.value.ResValue raw = v.entry.getResValue();
                    boolean hit = kind == 0 ? s.contains(text)
                            : raw != null && (kind == 1 ? String.valueOf(raw.getData()).equals(text)
                            : String.format(Locale.US, "%08x", raw.getData()).equals(text));
                    if (hit) { r.add(re); break; }
                }
            return r;
        }, r -> {
            if (r == null) return;
            hits = r;
            if (mode.equals("simple")) push("Sonuçlar (" + r.size() + ")", () -> { for (ResourceEntry re : hits) resourceRow(re, 0); });
            else fill();
        });
    }

    private void idSearch() {
        Ui.ask(this, "Kimliğe göre ara", "", s -> {
            try {
                ResourceEntry re = arsc.byId((int) Long.parseLong(s.replaceFirst("^@?0[xX]", ""), 16));
                if (re == null) Ui.toast(this, "Bulunamadı");
                else openResource(re);
            } catch (NumberFormatException e) {
                Ui.toast(this, "Onaltılık kimlik yaz (ör. 7F110001)");
            }
        });
    }

    // ---- basit kip ----

    private void push(String name, Runnable fill) {
        pages.push(new Page(name, fill));
        title.setText(name);
        this.fill();
        list.setSelection(0);
    }

    private void simpleHome() {
        row("Dize Havuzu", () -> push("Dize Havuzu", this::poolItems));
        row("Resource değerini ara", this::valueSearch);
        row("Kimliğe göre ara", this::idSearch);
        for (PackageBlock p : arsc.packages())
            row(p.getName(), () -> push(p.getName(), () -> {
                for (Map.Entry<String, List<ResourceEntry>> type : arsc.types(p).entrySet()) {
                    int id = type.getValue().get(0).getResourceId() >>> 16;
                    row(String.format(Locale.US, "%04X  %s", id, type.getKey()),
                            () -> push(type.getKey(), () -> { for (ResourceEntry re : type.getValue()) resourceRow(re, 0); }));
                }
            }));
    }

    // ---- kaynak sorgulayıcı ----

    private void queryRows() {
        row("Ada ya da kimliğe göre sorgula", this::resourceQuery).icon = R.drawable.i_search;
        if (hits == null) return;
        section("Sonuçlar: " + hits.size());
        for (ResourceEntry re : hits) {
            if (rows.size() > LIMIT) break;
            Row r = row("@" + re.getType() + "/" + re.getName(), () -> openResource(re));
            List<Arsc.Value> v = Arsc.values(re);
            r.small = "0x" + Arsc.hex(re.getResourceId()).toLowerCase(Locale.ROOT) + (v.isEmpty() ? "" : "  =  " + v.get(0).text);
            r.hold = () -> Dialogs.copy(this, "Kimlik", "0x" + Arsc.hex(re.getResourceId()).toLowerCase(Locale.ROOT));
        }
    }

    private void resourceQuery() {
        Ui.ask(this, "Kaynak sorgulayıcı (ad ya da 0x kimlik)", query, q -> {
            query = q;
            String want = q.toLowerCase(Locale.ROOT).replaceFirst("^@?0x", "");
            List<ResourceEntry> r = new ArrayList<>();
            for (ResourceEntry re : arsc.all())
                if (re.getName().toLowerCase(Locale.ROOT).contains(want) || Arsc.hex(re.getResourceId()).toLowerCase(Locale.ROOT).equals(want)) r.add(re);
            hits = r;
            if (mode.equals("plus")) { tab = 2; select(2); }
            else if (mode.equals("simple")) push("Sonuçlar (" + r.size() + ")", () -> { for (ResourceEntry re : hits) resourceRow(re, 0); });
            else fill();
        });
    }

    // ---- çeviri modu ----

    private List<ResourceEntry> source;

    private void translateRows() {
        if (lang == null) {
            languageRows();
            return;
        }
        if (source == null) source = strings(lang);
        String q = filter.toLowerCase(Locale.ROOT);
        for (ResourceEntry re : source) {
            String from = Arsc.string(re, lang), to = edits.get(re.getResourceId());
            if (!q.isEmpty() && !from.toLowerCase(Locale.ROOT).contains(q) && (to == null || !to.toLowerCase(Locale.ROOT).contains(q))) continue;
            Row r = row(from);
            r.two = true;
            r.right = to;
            r.opened = picked.contains(re.getResourceId());
            r.run = () -> {
                if (!picked.isEmpty()) pick(re);
                else translation(re);
            };
            r.hold = () -> pick(re);
        }
        subtitle.setText(edits.size() + "/" + source.size());
        clearButton.setImageDrawable(Ui.icon(this, picked.isEmpty() ? R.drawable.i_plus : R.drawable.e_close, Ui.tx(this)));
    }

    private void languageRows() {
        if (PackageDict.load(pkg()) != null) {
            Row d = row("★ Kayıtlı çeviriyi uygula", this::offerDict);
            d.small = "Bu uygulama için daha önce yaptığın çeviri (" + pkg() + ")";
        }
        for (String s : arsc.languages()) {
            Row r = row(s.isEmpty() ? "[DEFAULT]" : s.substring(1), () -> openLanguage(s));
            r.small = null;
        }
        subtitle.setText("Çevrilecek dili seç");
    }

    private void openLanguage(String qualifiers) {
        lang = qualifiers;
        source = null;
        picked.clear();
        edits.clear();
        bottomBar.setVisibility(View.VISIBLE);
        fill();
        list.setSelection(0);
        list.setTranslationX(list.getWidth());
        list.animate().translationX(0).setDuration(220).start();
    }

    /** Verilen dilde metni olan kaynaklar, metne göre sıralı. */
    private List<ResourceEntry> strings(String qualifiers) {
        List<ResourceEntry> r = new ArrayList<>();
        for (ResourceEntry re : arsc.all()) if (re.getType().equals("string") && Arsc.string(re, qualifiers) != null) r.add(re);
        if (!mode.equals("translate") || Ui.prefs(this).getBoolean("trSort", true))
            r.sort(Comparator.comparing((ResourceEntry re) -> Arsc.string(re, qualifiers)));
        return r;
    }

    private void translation(ResourceEntry re) {
        String from = Arsc.string(re, lang), now = edits.get(re.getResourceId());
        EditText original = Ui.field(this, from, null);
        original.setSingleLine(false);
        original.setMaxLines(5);
        original.setKeyListener(null);
        original.setTextIsSelectable(true);
        EditText to = Ui.field(this, now == null ? from : now, null);
        to.setSingleLine(false);
        to.setMaxLines(5);
        to.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        AlertDialog d = new AlertDialog.Builder(this).setTitle(re.getName())
                .setView(Ui.boxed(this, original, Ui.text(this, "Çevir", 14, Ui.tx(this)), to))
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (x, w) -> {
                    String v = to.getText().toString();
                    // Özgün metinle aynı olsa da çevrilmiş sayılır; boş bırakmak çeviriyi siler.
                    if (v.isEmpty()) edits.remove(re.getResourceId());
                    else edits.put(re.getResourceId(), v);
                    fill();
                }).create();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
        to.requestFocus();
        to.selectAll();
    }

    private void pick(ResourceEntry re) {
        if (!picked.remove(re.getResourceId())) picked.add(re.getResourceId());
        fill();
    }

    private View bottom() {
        LinearLayout b = Ui.row(this);
        b.setBackgroundColor(Ui.card(this));
        b.setElevation(Ui.dp(this, 4));
        int[] icons = {R.drawable.i_selall, R.drawable.i_invert, R.drawable.i_plus, R.drawable.i_globe, R.drawable.i_range};
        String[] names = {"Hepsini seç", "Seçimi ters çevir", "Ekle veya seçimi bırak", "Otomatik çeviri", "Aralığı seç"};
        Runnable[] runs = {() -> { if (source == null) return; for (ResourceEntry re : source) picked.add(re.getResourceId()); fill(); },
                () -> {
                    if (source == null) return;
                    for (ResourceEntry re : source) if (!picked.remove(re.getResourceId())) picked.add(re.getResourceId());
                    fill();
                },
                () -> {
                    if (picked.isEmpty()) Ui.toast(this, "Satıra uzun basarak seç; yeni dil kaydederken eklenir");
                    else { picked.clear(); fill(); }
                },
                this::autoTranslate, this::pickRange};
        for (int i = 0; i < icons.length; i++) {
            ImageView v = Ui.button(this, icons[i], Ui.tx(this), names[i], runs[i]);
            Ui.pad(v, 0, 14, 0, 14);
            b.addView(v, new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1));
            if (i == 2) clearButton = v;
        }
        return b;
    }

    /** İlk ve son seçili satır arasındaki her şeyi seçer. */
    private void pickRange() {
        if (source == null) return;
        int first = -1, last = -1;
        for (int i = 0; i < source.size(); i++)
            if (picked.contains(source.get(i).getResourceId())) {
                if (first < 0) first = i;
                last = i;
            }
        if (first < 0) { Ui.toast(this, "Önce iki satır seç"); return; }
        for (int i = first; i <= last; i++) picked.add(source.get(i).getResourceId());
        fill();
    }

    private void autoTranslate() {
        if (arsc == null || source == null) return;
        if (Translators.all(this).isEmpty()) { Translators.missing(this); return; }
        LinearLayout box = Ui.boxed(this);
        Translators.Picker picker = new Translators.Picker(this, box);
        CheckBox skip = new CheckBox(this);
        skip.setText("Çevrilen ögeleri atla");
        skip.setChecked(true);
        box.addView(skip);
        box.addView(Ui.text(this, "Çeviri eklentileri metinleri kendi sunucularına gönderir.", 12, Ui.mu(this)));
        new AlertDialog.Builder(this).setTitle("Otomatik çeviri").setView(box)
                .setNeutralButton("Eklenti", (d, w) -> startActivity(new android.content.Intent(this, PluginActivity.class)))
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    if (!picker.ready()) return;
                    picker.remember();
                    List<ResourceEntry> todo = new ArrayList<>();
                    for (ResourceEntry re : source)
                        if ((picked.isEmpty() || picked.contains(re.getResourceId())) && (!skip.isChecked() || !edits.containsKey(re.getResourceId()))) todo.add(re);
                    translate(todo, picker.translator(), picker.source(), picker.target());
                }).show();
    }

    private void translate(List<ResourceEntry> todo, Translators.Translator translator, String sl, String tl) {
        List<String> from = new ArrayList<>();
        for (ResourceEntry re : todo) from.add(Arsc.string(re, lang));
        String[] result = new String[from.size()];
        String[] failed = {null};
        int before = edits.size(), total = source.size();
        Ui.task(this, () -> {
            try {
                translator.start();
                for (int i = 0; i < from.size() && !isDestroyed(); i++) {
                    result[i] = translator.translate(from.get(i), sl, tl);
                    int n = i + 1;
                    runOnUiThread(() -> subtitle.setText("Çevriliyor " + n + "/" + from.size()));
                }
                translator.finish();
            } catch (Exception | LinkageError e) {
                // O ana kadar çevrilenler korunur.
                failed[0] = Translators.error(e);
            }
            return true;
        }, ok -> {
            int broken = 0;
            for (int i = 0; i < todo.size(); i++) {
                if (result[i] != null) edits.put(todo.get(i).getResourceId(), result[i]);
                else if (failed[0] == null) broken++;
            }
            fill();
            if (failed[0] != null) Ui.message(this, "Otomatik çeviri", (edits.size() - before) + "/" + total + " metin çevrildi\nDurdu: " + failed[0]);
            else Ui.toast(this, "Çeviri tamamlandı" + (broken > 0 ? " (" + broken + " metin, %s gibi yer tutucuları bozulduğu için atlandı)" : ""));
        });
    }

    // ---- menü, dışa/içe aktarma, kaydetme ----

    private PopupWindow popup;

    /** Çeviri modunun simgeli menüsü, sağ üstte. */
    private void translateMenu() {
        LinearLayout l = Ui.column(this);
        menuItem(l, R.drawable.i_save, "Kaydet", null, this::save);
        menuItem(l, R.drawable.i_save, "Sözlüğe kaydet", null, this::toGlossary);
        menuItem(l, R.drawable.i_text, "Sözlük yöneticisi", null, this::glossary);
        menuItem(l, R.drawable.i_save, "Uygulama sözlüğü", null, () -> {
            if (PackageDict.load(pkg()) == null) Ui.message(this, "Uygulama sözlüğü", "Bu uygulama (" + pkg() + ") için kayıtlı çeviri yok.\n\nÇeviriyi kaydettiğinde otomatik oluşur (DMManager/Ceviriler). Sonraki sürümde Çeviri modunu açınca kayıtlı çeviri, yeni dizeler ve yeni diller gösterilir.");
            else if (lang != null) Ui.toast(this, "Dil listesine dönünce ★ Kayıtlı çeviriyi uygula");
            else offerDict();
        });
        CheckBox sorted = new CheckBox(this);
        sorted.setChecked(Ui.prefs(this).getBoolean("trSort", true));
        sorted.setClickable(false);
        menuItem(l, R.drawable.i_az, "Tür", sorted, () -> {
            Ui.prefs(this).edit().putBoolean("trSort", !sorted.isChecked()).apply();
            source = null;
            fill();
        });
        menuItem(l, R.drawable.i_filter, "Filtre", null, this::askFilter);
        menuItem(l, R.drawable.e_replace, "Değiştir", null, this::replaceTranslations);
        menuItem(l, R.drawable.i_check, "Kontrol", null, this::check);
        menuItem(l, R.drawable.i_eye, "Diller", null, this::toLanguages);
        menuItem(l, R.drawable.m_exit, "Çıkış", null, this::close);
        ScrollView sv = new ScrollView(this);
        sv.addView(l);
        popup = new PopupWindow(sv, Ui.dp(this, 210), -2, true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Ui.card(this)));
        popup.setElevation(Ui.dp(this, 16));
        popup.showAtLocation(list, Gravity.TOP | Gravity.END, 0, Ui.dp(this, 39));
    }

    private void menuItem(LinearLayout l, int icon, String label, View end, Runnable run) {
        LinearLayout r = Ui.row(this);
        Ui.pad(r, 12, 0, 8, 0);
        Ui.ripple(r);
        ImageView v = new ImageView(this);
        v.setImageDrawable(Ui.icon(this, icon, Ui.tx(this)));
        r.addView(v, Ui.dp(this, 22), Ui.dp(this, 22));
        TextView t = Ui.text(this, label, 16, Ui.tx(this));
        Ui.pad(t, 12, 0, 0, 0);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (end != null) r.addView(end);
        r.setOnClickListener(x -> { popup.dismiss(); run.run(); });
        l.addView(r, -1, Ui.dp(this, 48));
    }

    private boolean languageOpen() {
        if (lang != null && source != null) return true;
        Ui.toast(this, "Önce bir dil seç");
        return false;
    }

    private void toGlossary() {
        if (!languageOpen()) return;
        java.util.Map<String, String> all = Glossary.load(this);
        int n = 0;
        for (ResourceEntry re : source) {
            String to = edits.get(re.getResourceId());
            if (to == null) continue;
            all.put(Arsc.string(re, lang), to);
            n++;
        }
        Glossary.save(this, all);
        Ui.toast(this, n == 0 ? "Kaydedilecek çeviri yok" : n + " çeviri sözlüğe kaydedildi");
    }

    /** Sözlüğü listeler; dokunulan kayıt silinir, "Uygula" boş satırları sözlükten doldurur. */
    private void glossary() {
        java.util.Map<String, String> all = Glossary.load(this);
        List<String> keys = new ArrayList<>(all.keySet()), labels = new ArrayList<>();
        for (String k : keys) labels.add(k + "  →  " + all.get(k));
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("Sözlük (" + keys.size() + ")")
                .setPositiveButton("Kapat", null);
        if (keys.isEmpty()) b.setMessage("Sözlük boş. \"Sözlüğe kaydet\" ile yaptığın çeviriler buraya eklenir.");
        else b.setItems(labels.toArray(new String[0]), (d, i) -> Ui.confirm(this, "Kayıt silinsin mi?", labels.get(i), "Sil", () -> {
            all.remove(keys.get(i));
            Glossary.save(this, all);
        })).setNeutralButton("Uygula", (d, w) -> {
            if (!languageOpen()) return;
            int n = 0;
            for (ResourceEntry re : source) {
                String to = all.get(Arsc.string(re, lang));
                if (to == null || edits.containsKey(re.getResourceId())) continue;
                edits.put(re.getResourceId(), to);
                n++;
            }
            fill();
            Ui.toast(this, n + " satır sözlükten dolduruldu");
        });
        b.show();
    }

    /** Yapılan çevirilerin içinde bul ve değiştir. */
    private void replaceTranslations() {
        if (!languageOpen()) return;
        EditText a = Ui.field(this, "", "Bul"), b = Ui.field(this, "", "Yeni metin");
        new AlertDialog.Builder(this).setTitle("Değiştir").setView(Ui.boxed(this, a, b))
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    String from = a.getText().toString(), to = b.getText().toString();
                    if (from.isEmpty()) return;
                    int n = 0;
                    for (java.util.Map.Entry<Integer, String> e : edits.entrySet()) {
                        if (!e.getValue().contains(from)) continue;
                        e.setValue(e.getValue().replace(from, to));
                        n++;
                    }
                    fill();
                    Ui.toast(this, n + " çeviri değişti");
                }).show();
    }

    private static List<String> placeholders(String s) {
        List<String> r = new ArrayList<>();
        java.util.regex.Matcher m = Translators.PLACEHOLDER.matcher(s);
        while (m.find()) r.add(m.group().equals("\n") ? "\\n" : m.group());
        Collections.sort(r);
        return r;
    }

    /** %s gibi yer tutucuları özgün metinle uyuşmayan çevirileri bulur. */
    private void check() {
        if (!languageOpen()) return;
        List<ResourceEntry> wrong = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (ResourceEntry re : source) {
            String to = edits.get(re.getResourceId()), from = Arsc.string(re, lang);
            if (to == null || placeholders(from).equals(placeholders(to))) continue;
            wrong.add(re);
            labels.add(from + "  →  " + to);
        }
        if (wrong.isEmpty()) Ui.message(this, "Kontrol", "Sorun bulunamadı.");
        else Ui.list(this, "Yer tutucusu uyuşmayan: " + wrong.size(), labels, i -> translation(wrong.get(i)));
    }

    private void more() {
        if (arsc == null) return;
        if (mode.equals("translate")) { translateMenu(); return; }
        List<String> l = new ArrayList<>(Arrays.asList("Kaydet", "Kaynak sorgulayıcı", "Toplu dışa aktarma", "Toplu içe aktarma", "Yedekle"));
        if (mode.equals("simple")) l.addAll(Arrays.asList("Filtre", "Değiştir"));
        l.addAll(Arrays.asList("Tercihler", "Çıkış"));
        Ui.list(this, null, l, i -> {
            String s = l.get(i);
            if (s.equals("Kaydet")) save();
            else if (s.equals("Kaynak sorgulayıcı")) resourceQuery();
            else if (s.equals("Toplu dışa aktarma")) exportStrings();
            else if (s.equals("Toplu içe aktarma")) importStrings();
            else if (s.equals("Yedekle")) backup();
            else if (s.equals("Filtre")) askFilter();
            else if (s.equals("Değiştir")) replaceAll();
            else if (s.equals("Diller")) toLanguages();
            else if (s.equals("Tercihler")) startActivity(new android.content.Intent(this, PrefsActivity.class));
            else close();
        });
    }

    private void exportStrings() {
        boolean translating = mode.equals("translate");
        if (translating && lang == null) { Ui.toast(this, "Önce bir dil seç"); return; }
        String q = translating ? lang : "";
        Ui.task(this, () -> {
            JSONObject o = new JSONObject();
            for (ResourceEntry re : strings(q)) {
                String edited = edits.get(re.getResourceId());
                o.put(re.getName(), edited != null ? edited : Arsc.string(re, q));
            }
            File out = Engine.unique(arsc.apk.getParentFile(), "strings" + q + ".json");
            Engine.write(out, o.toString(2), false);
            return out;
        }, out -> { if (out != null) Ui.message(this, "Dışa aktarıldı", out.getPath()); });
    }

    private void importStrings() {
        boolean translating = mode.equals("translate");
        if (translating && lang == null) { Ui.toast(this, "Önce bir dil seç"); return; }
        String q = translating ? lang : "";
        Chooser.pick(this, arsc.apk.getParentFile(), "JSON seç", f -> f.getName().endsWith(".json"), f -> Ui.task(this, () -> {
            try (InputStream in = new FileInputStream(f)) {
                return new JSONObject(new String(Engine.readUpTo(in, 8 << 20), StandardCharsets.UTF_8));
            }
        }, o -> {
            if (o == null) return;
            int n = 0;
            for (ResourceEntry re : strings(q)) {
                String s = o.optString(re.getName(), null);
                if (s == null || s.equals(Arsc.string(re, q))) continue;
                if (translating) edits.put(re.getResourceId(), s);
                else arsc.translate(re, q, s);
                n++;
            }
            fill();
            Ui.toast(this, n + " metin içe aktarıldı");
        }));
    }

    private void backup() {
        Ui.task(this, () -> {
            File out = Engine.unique(arsc.apk.getParentFile(), arsc.apk.getName() + ".bak");
            Engine.copy(arsc.apk, out);
            return out;
        }, out -> { if (out != null) Ui.message(this, "Yedeklendi", out.getPath()); });
    }

    private void save() { save(null); }

    /** after: kayıt bitince, imzalama sorusundan önce çalışır; çıkış seçeneğinde kullanılır. */
    private void save(java.util.function.Consumer<File> after) {
        if (arsc != null && !edits.isEmpty()) {
            String chosen = lang.isEmpty() ? "[DEFAULT]" : lang.substring(1);
            List<String> where = new ArrayList<>(Arrays.asList(chosen + " üzerine yaz", "Yeni dil olarak ekle…"));
            if (dictTarget != null && !dictTarget.equals(lang)) where.add(0, "Kayıtlı hedef dile yaz (" + PackageDict.label(dictTarget) + ")");
            int shift = where.size() - 2;
            Ui.list(this, "Çeviriler nereye yazılsın?", where, k -> {
                if (shift == 1 && k == 0) { apply(dictTarget, after); return; }
                int i = k - shift;
                if (i == 0) apply(lang, after);
                else Ui.ask(this, "Dil kodu (ör. tr, ar, pt-BR)", Ui.prefs(this).getString("hedef", "tr"), v -> {
                    if (!v.matches("[a-z]{2}(-[A-Z]{2})?")) Ui.toast(this, "Geçersiz dil kodu");
                    else apply("-" + v.replace("-", "-r"), after);
                });
            });
            return;
        }
        write(after);
    }

    private void apply(String qualifiers, java.util.function.Consumer<File> after) {
        Map<String, String[]> keep = new LinkedHashMap<>();
        for (ResourceEntry re : source) {
            String v = edits.get(re.getResourceId());
            if (v == null) continue;
            arsc.translate(re, qualifiers, v);
            keep.put(re.getName(), new String[]{Arsc.string(re, lang), v});
        }
        // uygulama sözlüğü: sonraki sürümde aynı çeviri tek dokunuşla gelir
        int total = PackageDict.record(pkg(), lang, qualifiers, arsc.languages(), keep);
        if (total > 0) Ui.toast(this, "Uygulama sözlüğü güncellendi: " + total + " dize (" + pkg() + ")");
        write(after);
    }

    // ---- uygulama sözlüğü (paket adına göre) ----

    private String dictTarget;

    private String pkg() {
        try { for (PackageBlock p : arsc.packages()) if (p.getName() != null && !p.getName().isEmpty()) return p.getName(); } catch (Exception ignored) { }
        return null;
    }

    /** Kayıtlı çeviri varsa bu sürümle karşılaştırır: aynı kalan, değişen, yeni dizeler ve yeni diller. */
    private void offerDict() {
        if (arsc == null || lang != null) return;
        JSONObject o = PackageDict.load(pkg());
        if (o == null) return;
        List<String> langs = arsc.languages(), old = PackageDict.languages(o);
        String target = o.optString("hedefDil", "");
        List<String> fresh = new ArrayList<>();
        for (String l : langs) if (!old.contains(l) && !l.equals(target)) fresh.add(PackageDict.label(l));
        String src = o.optString("kaynakDil", "");
        if (!langs.contains(src)) src = "";
        JSONObject d = o.optJSONObject("dizeler");
        int same = 0, changed = 0, added = 0;
        for (ResourceEntry re : strings(src)) {
            JSONObject e = d == null ? null : d.optJSONObject(re.getName());
            if (e == null) added++;
            else if (e.optString("s").equals(Arsc.string(re, src))) same++;
            else changed++;
        }
        StringBuilder m = new StringBuilder();
        m.append("Bu uygulama için kayıtlı çeviri var: ").append(d == null ? 0 : d.length()).append(" dize → ").append(PackageDict.label(target))
                .append("\nSon kayıt: ").append(o.optString("guncelleme")).append("\n\nBu sürümde (").append(PackageDict.label(src)).append(" dilinden):\n")
                .append("✓ ").append(same).append(" dize aynı — otomatik uygulanır\n");
        if (changed > 0) m.append("✎ ").append(changed).append(" dizenin özgün metni değişmiş — yeniden çevrilmeli\n");
        if (added > 0) m.append("✚ ").append(added).append(" yeni dize var — çevireyim mi?\n");
        if (!fresh.isEmpty()) m.append("\n🌐 Bu sürümde yeni diller: ").append(String.join(", ", fresh)).append('\n');
        String from = src;
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("Kayıtlı çeviri").setMessage(m)
                .setNegativeButton("Şimdi değil", null)
                .setPositiveButton("Uygula", (x, w) -> applyDict(o, from, false));
        if (changed + added > 0) b.setNeutralButton("Uygula + yenileri çevir", (x, w) -> applyDict(o, from, true));
        b.show();
    }

    private void applyDict(JSONObject o, String src, boolean translateNew) {
        dictTarget = o.optString("hedefDil", null);
        openLanguage(src);
        if (source == null) source = strings(src);
        JSONObject d = o.optJSONObject("dizeler");
        int same = 0, todo = 0;
        for (ResourceEntry re : source) {
            JSONObject e = d == null ? null : d.optJSONObject(re.getName());
            if (e != null && e.optString("s").equals(Arsc.string(re, src))) { edits.put(re.getResourceId(), e.optString("t")); same++; }
            else { picked.add(re.getResourceId()); todo++; }
        }
        fill();
        Ui.toast(this, same + " çeviri uygulandı" + (todo > 0 ? ", " + todo + " yeni/değişen dize seçildi" : ""));
        if (translateNew && todo > 0) autoTranslate();
    }

    private void write(java.util.function.Consumer<File> after) {
        if (arsc == null || !arsc.changed) { Ui.toast(this, "Değişiklik yok"); return; }
        File apk = arsc.apk;
        Ui.task(this, () -> {
            arsc.save();
            // Kayıttan sonra yeni dosya baştan okunur; eski kayıt nesneleri bırakılır.
            Arsc fresh = new Arsc(apk);
            arsc.close();
            return fresh;
        }, fresh -> {
            if (fresh == null) return;
            arsc = fresh;
            edits.clear();
            picked.clear();
            history.clear();
            pages.clear();
            open.clear();
            source = null;
            hits = null;
            if (after != null) after.accept(apk);
            else {
                start();
                SignDialog.offer(this, apk);
            }
        });
    }

    /** Dil listesine döner. */
    private void toLanguages() {
        Runnable back = () -> {
            lang = null;
            source = null;
            edits.clear();
            picked.clear();
            bottomBar.setVisibility(View.GONE);
            fill();
            list.setSelection(0);
        };
        if (edits.isEmpty()) back.run();
        else askSave(back, apk -> {
            back.run();
            SignDialog.offer(this, apk);
        });
    }

    private void askSave(Runnable discard, java.util.function.Consumer<File> saved) {
        new AlertDialog.Builder(this).setTitle("Uyarı").setMessage("Değişiklikleri kaydetmek istiyor musun?")
                .setNegativeButton("Doğrudan çık", (d, w) -> discard.run())
                .setPositiveButton("Kaydet ve çık", (d, w) -> save(saved)).show();
    }

    private void close() {
        if (arsc != null && (arsc.changed || !edits.isEmpty()))
            askSave(this::finish, apk -> SignDialog.offer(this, apk, this::finish));
        else finish();
    }

    @Override public void onBackPressed() {
        if (!picked.isEmpty()) { picked.clear(); fill(); }
        else if (mode.equals("translate") && lang != null) toLanguages();
        else if (pages.size() > 1) {
            pages.pop();
            title.setText(pages.peek().title);
            fill();
        } else if (mode.equals("plus") && tab != 0) select(0);
        else close();
    }
}
