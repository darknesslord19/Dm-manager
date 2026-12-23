package com.darkneslord.dmmanager;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.*;

/** APK / DEX karşılaştırma sonucu: Değişti / Eklendi / Silindi süzgeci, arama; öğeye dokununca ayrıntılı fark. */
public class CompareListActivity extends BaseActivity {
    interface Open { void open(Activity a, String[] item); }

    static String pendingTitle, pendingSub;
    static List<String[]> pendingItems;
    static Open pendingOpen;
    /** İsteğe bağlı "Yamaya kaydet" işlemi. */
    static Open pendingSave;

    static void show(Activity a, String title, String sub, List<String[]> items, Open open) { show(a, title, sub, items, open, null); }

    static void show(Activity a, String title, String sub, List<String[]> items, Open open, Open save) {
        pendingSave = save;
        pendingTitle = title;
        pendingSub = sub;
        pendingItems = items;
        pendingOpen = open;
        a.startActivity(new android.content.Intent(a, CompareListActivity.class));
    }

    private final List<String[]> shown = new ArrayList<>();
    private String group = null, query = "";
    private BaseAdapter adapter;
    private LinearLayout chips;
    private List<String[]> items;
    private Open open;

    @Override protected void onCreate(Bundle s) {
        super.onCreate(s);
        items = pendingItems == null ? new ArrayList<>() : pendingItems;
        open = pendingOpen;
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.bg(this));
        LinearLayout head = header(pendingTitle == null ? "Karşılaştır" : pendingTitle);
        Open save = pendingSave;
        if (save != null) action(head, R.drawable.i_save, "Farkları yamaya kaydet", () -> save.open(this, null));
        root.addView(head);
        TextView sub = Ui.text(this, pendingSub == null ? "" : pendingSub, 12, Ui.mu(this));
        Ui.pad(sub, 16, 6, 16, 2);
        root.addView(sub);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        chips = Ui.row(this);
        Ui.pad(chips, 10, 6, 10, 6);
        hs.addView(chips);
        root.addView(hs);
        EditText q = Ui.field(this, "", "Ara");
        LinearLayout qb = Ui.boxed(this, q);
        Ui.pad(qb, 16, 0, 16, 4);
        root.addView(qb);
        q.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence x, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence x, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { query = e.toString().trim().toLowerCase(Locale.ROOT); refresh(); }
        });
        ListView list = new ListView(this);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup p) {
                LinearLayout row = v instanceof LinearLayout ? (LinearLayout) v : make();
                String[] it = shown.get(i);
                TextView tag = (TextView) row.getChildAt(0);
                LinearLayout texts = (LinearLayout) row.getChildAt(1);
                tag.setText(it[0].substring(0, 1));
                tag.setBackground(Ui.round(color(it[0]), Ui.dp(CompareListActivity.this, 6)));
                ((TextView) texts.getChildAt(0)).setText(it[1].startsWith("L") && it[1].endsWith(";") ? Compare.simple(it[1]) : it[1]);
                ((TextView) texts.getChildAt(1)).setText(it[0] + (it.length > 2 && it[2] != null ? "  ·  " + it[2] : ""));
                return row;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> { if (open != null) open.open(this, shown.get(i)); });
        list.setOnItemLongClickListener((p, v, i, id) -> { Dialogs.copy(this, "Ad", shown.get(i)[1]); return true; });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        chips();
        refresh();
    }

    private static int color(String g) {
        return g.startsWith("D") ? 0xfff59e0b : g.startsWith("E") ? 0xff43a047 : 0xffe53935;
    }

    private LinearLayout make() {
        LinearLayout row = Ui.row(this);
        Ui.pad(row, 16, 10, 16, 10);
        TextView tag = Ui.text(this, "", 13, 0xffffffff);
        tag.setGravity(Gravity.CENTER);
        row.addView(tag, Ui.dp(this, 26), Ui.dp(this, 26));
        LinearLayout texts = Ui.column(this);
        Ui.pad(texts, 12, 0, 0, 0);
        TextView name = Ui.text(this, "", 15, Ui.tx(this));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        texts.addView(name);
        texts.addView(Ui.text(this, "", 12, Ui.mu(this)));
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        return row;
    }

    private void chips() {
        chips.removeAllViews();
        Map<String, Integer> n = new LinkedHashMap<>();
        for (String[] it : items) n.merge(it[0], 1, Integer::sum);
        addChip("Tümü (" + items.size() + ")", null);
        for (String g : new String[]{"Değişti", "Eklendi", "Silindi"}) if (n.containsKey(g)) addChip(g + " (" + n.get(g) + ")", g);
    }

    private void addChip(String label, String g) {
        TextView t = Ui.text(this, label, 13, Objects.equals(g, group) ? 0xffffffff : Ui.tx(this));
        Ui.pad(t, 14, 6, 14, 6);
        t.setBackground(Ui.round(Objects.equals(g, group) ? Ui.accent(this) : (Ui.dark(this) ? 0xff333333 : 0xffeeeeee), Ui.dp(this, 16)));
        t.setOnClickListener(v -> { group = g; chips(); refresh(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.dp(this, 8);
        chips.addView(t, lp);
    }

    private void refresh() {
        shown.clear();
        for (String[] it : items)
            if ((group == null || it[0].equals(group)) && (query.isEmpty() || it[1].toLowerCase(Locale.ROOT).contains(query))) shown.add(it);
        adapter.notifyDataSetChanged();
        if (items.isEmpty()) Ui.toast(this, "Fark yok: dosyalar aynı");
    }
}
