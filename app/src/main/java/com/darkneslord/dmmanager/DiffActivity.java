package com.darkneslord.dmmanager;

import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Fark görünümü: MT gibi yan yana (eski | yeni) iki sütun, satır numaralı; değişiklik gezinme, yalnız farklar, birleşik görünüm. */
public class DiffActivity extends BaseActivity {
    /** Büyük metinler Intent'e sığmaz; açmadan önce doldurulur. */
    static String pendingTitle, pendingOld, pendingNew;
    static List<Diff.Line> pendingLines;

    /** Yan yana satır çifti. kind: SAME/DEL/ADD/CHANGED. */
    private static final int CHANGED = 3, GAP = 4;
    private static final class Pair {
        int kind, lNo, rNo;
        String lText, rText;
    }

    private final List<Diff.Line> all = new ArrayList<>();
    private final List<Pair> pairs = new ArrayList<>(), shown = new ArrayList<>();
    private ListView list;
    private boolean onlyChanges, unified;
    private int cursor = -1;
    private BaseAdapter adapter;

    static void show(android.app.Activity a, String title, String oldName, String newName, List<Diff.Line> lines) {
        pendingTitle = title;
        pendingOld = oldName;
        pendingNew = newName;
        pendingLines = lines;
        a.startActivity(new android.content.Intent(a, DiffActivity.class));
    }

    @Override protected void onCreate(Bundle s) {
        super.onCreate(s);
        if (pendingLines != null) all.addAll(pendingLines);
        pendingLines = null;
        buildPairs();

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.dark(this) ? 0xff1e1e1e : 0xffffffff);
        LinearLayout h = header(pendingTitle == null ? "Karşılaştır" : pendingTitle);
        action(h, R.drawable.i_up, "Önceki fark", () -> jump(-1));
        action(h, R.drawable.i_down, "Sonraki fark", () -> jump(1));
        action(h, R.drawable.i_more, "Seçenekler", this::more);
        root.addView(h);

        int add = Diff.count(all, Diff.ADD), del = Diff.count(all, Diff.DEL);
        TextView sum = Ui.text(this, "", 12, Ui.mu(this));
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        b.append("− ").append(String.valueOf(pendingOld)).append("    + ").append(String.valueOf(pendingNew)).append("\n");
        b.append(Diff.hunks(all) + " değişiklik  ");
        int g = b.length(); b.append("+" + add); b.setSpan(new android.text.style.ForegroundColorSpan(0xff43a047), g, b.length(), 0);
        b.append("  ");
        int r = b.length(); b.append("−" + del); b.setSpan(new android.text.style.ForegroundColorSpan(0xffe53935), r, b.length(), 0);
        if (add == 0 && del == 0) b.append("   (dosyalar aynı)");
        sum.setText(b);
        Ui.pad(sum, 12, 6, 12, 6);
        root.addView(sum);

        // sütun başlıkları
        LinearLayout head2 = new LinearLayout(this);
        head2.setBackgroundColor(Ui.dark(this) ? 0xff262626 : 0xfff1f3f4);
        TextView lh = colHead(pendingOld), rh = colHead(pendingNew);
        head2.addView(lh, new LinearLayout.LayoutParams(0, -2, 1));
        View d0 = new View(this); d0.setBackgroundColor(Ui.line(this));
        head2.addView(d0, Ui.dp(this, 1), -1);
        head2.addView(rh, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(head2);

        list = new ListView(this);
        list.setDivider(null);
        list.setFastScrollEnabled(true);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup parent) { return rowView(shown.get(i), v); }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> {
            Pair pr = shown.get(i);
            if (pr != null && pr.kind != GAP) detail(pr);
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        rebuild();
        if (add + del > 0) list.post(() -> jump(1));
    }

    private TextView colHead(String name) {
        TextView t = Ui.text(this, name, 12, Ui.mu(this));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        Ui.pad(t, 48, 6, 8, 6);
        return t;
    }

    // ---- yan yana çiftleri kur ----

    private void buildPairs() {
        pairs.clear();
        int n = all.size(), i = 0;
        while (i < n) {
            Diff.Line l = all.get(i);
            if (l.kind == Diff.SAME) {
                Pair p = new Pair();
                p.kind = Diff.SAME; p.lNo = l.oldNo; p.rNo = l.newNo; p.lText = l.text; p.rText = l.text;
                pairs.add(p); i++;
            } else {
                List<Diff.Line> dels = new ArrayList<>(), adds = new ArrayList<>();
                while (i < n && all.get(i).kind != Diff.SAME) {
                    if (all.get(i).kind == Diff.DEL) dels.add(all.get(i)); else adds.add(all.get(i));
                    i++;
                }
                int m = Math.max(dels.size(), adds.size());
                for (int k = 0; k < m; k++) {
                    Diff.Line d = k < dels.size() ? dels.get(k) : null;
                    Diff.Line a = k < adds.size() ? adds.get(k) : null;
                    Pair p = new Pair();
                    p.kind = d != null && a != null ? CHANGED : d != null ? Diff.DEL : Diff.ADD;
                    p.lNo = d != null ? d.oldNo : 0;
                    p.rNo = a != null ? a.newNo : 0;
                    p.lText = d != null ? d.text : null;
                    p.rText = a != null ? a.text : null;
                    pairs.add(p);
                }
            }
        }
    }

    /** Yalnız farklar modunda her değişikliğin çevresinde 3 satır bağlam. */
    private void rebuild() {
        shown.clear();
        if (!onlyChanges) shown.addAll(pairs);
        else {
            boolean[] keep = new boolean[pairs.size()];
            for (int i = 0; i < pairs.size(); i++)
                if (pairs.get(i).kind != Diff.SAME)
                    for (int j = Math.max(0, i - 3); j <= Math.min(pairs.size() - 1, i + 3); j++) keep[j] = true;
            boolean gap = false;
            for (int i = 0; i < pairs.size(); i++) {
                if (keep[i]) { shown.add(pairs.get(i)); gap = false; }
                else if (!gap) { Pair g = new Pair(); g.kind = GAP; shown.add(g); gap = true; }
            }
        }
        cursor = -1;
        adapter.notifyDataSetChanged();
    }

    // ---- satır çizimi ----

    private View rowView(Pair p, View v) {
        boolean dark = Ui.dark(this);
        if (unified) return unifiedRow(p, v, dark);
        LinearLayout row = v instanceof LinearLayout && v.getTag() instanceof Pair ? (LinearLayout) v : sideRow();
        row.setTag(p);
        TextView lno = (TextView) row.getChildAt(0), lt = (TextView) row.getChildAt(1);
        TextView rno = (TextView) row.getChildAt(3), rt = (TextView) row.getChildAt(4);
        if (p.kind == GAP) {
            lno.setText(""); rno.setText(""); rt.setText("");
            lt.setText("⋯"); lt.setGravity(Gravity.CENTER);
            lt.setBackgroundColor(0); rt.setBackgroundColor(0);
            return row;
        }
        lt.setGravity(Gravity.NO_GRAVITY);
        lno.setText(p.lNo == 0 ? "" : String.valueOf(p.lNo));
        rno.setText(p.rNo == 0 ? "" : String.valueOf(p.rNo));
        lt.setText(p.lText == null ? "" : p.lText);
        rt.setText(p.rText == null ? "" : p.rText);
        int same = 0;
        int addBg = dark ? 0xff14351f : 0xffe6ffec, delBg = dark ? 0xff3d1a1d : 0xffffebe9, blank = dark ? 0xff242424 : 0xfff6f8fa;
        if (p.kind == Diff.SAME) { lt.setBackgroundColor(same); rt.setBackgroundColor(same); }
        else if (p.kind == CHANGED) { lt.setBackgroundColor(delBg); rt.setBackgroundColor(addBg); }
        else if (p.kind == Diff.DEL) { lt.setBackgroundColor(delBg); rt.setBackgroundColor(blank); }
        else { lt.setBackgroundColor(blank); rt.setBackgroundColor(addBg); }
        return row;
    }

    private LinearLayout sideRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int tx = Ui.tx(this), mu = Ui.mu(this);
        row.addView(num(mu));
        row.addView(cell(tx), new LinearLayout.LayoutParams(0, -2, 1));
        View div = new View(this); div.setBackgroundColor(Ui.line(this));
        row.addView(div, Ui.dp(this, 1), -1);
        row.addView(num(mu));
        row.addView(cell(tx), new LinearLayout.LayoutParams(0, -2, 1));
        return row;
    }

    private TextView num(int color) {
        TextView t = new TextView(this);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextSize(10);
        t.setTextColor(color);
        t.setGravity(Gravity.END);
        t.setWidth(Ui.dp(this, 34));
        Ui.pad(t, 2, 2, 4, 2);
        return t;
    }

    private TextView cell(int color) {
        TextView t = new TextView(this);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextSize(12);
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        Ui.pad(t, 6, 2, 6, 2);
        return t;
    }

    // birleşik (tek sütun) görünüm — isteğe bağlı
    private View unifiedRow(Pair p, View v, boolean dark) {
        TextView t = v instanceof TextView ? (TextView) v : null;
        if (t == null) {
            t = new TextView(this);
            t.setTypeface(Typeface.MONOSPACE);
            t.setTextSize(12);
            Ui.pad(t, 6, 1, 8, 1);
        }
        if (p.kind == GAP) { t.setText("   ⋯"); t.setBackgroundColor(0); t.setTextColor(Ui.mu(this)); return t; }
        int addBg = dark ? 0xff14351f : 0xffe6ffec, delBg = dark ? 0xff3d1a1d : 0xffffebe9;
        t.setTextColor(Ui.tx(this));
        if (p.kind == Diff.ADD) { t.setText("+ " + p.rText); t.setBackgroundColor(addBg); }
        else if (p.kind == Diff.DEL) { t.setText("− " + p.lText); t.setBackgroundColor(delBg); }
        else if (p.kind == CHANGED) { t.setText("± " + p.lText); t.setBackgroundColor(delBg); }
        else { t.setText("  " + p.lText); t.setBackgroundColor(0); }
        return t;
    }

    /** Satıra dokununca iki tarafı tam metinle göster + kopyala. */
    private void detail(Pair p) {
        LinearLayout box = Ui.column(this);
        Ui.pad(box, 20, 8, 20, 0);
        if (p.lText != null) { box.addView(Ui.text(this, "Eski (satır " + p.lNo + ")", 12, Ui.mu(this))); box.addView(mono(p.lText)); }
        if (p.rText != null) { box.addView(Ui.text(this, "Yeni (satır " + p.rNo + ")", 12, Ui.mu(this))); box.addView(mono(p.rText)); }
        ScrollView sv = new ScrollView(this); sv.addView(box);
        new android.app.AlertDialog.Builder(this).setView(sv)
                .setPositiveButton("Kapat", null)
                .setNeutralButton("Eski kopyala", p.lText == null ? null : (d, w) -> Dialogs.copy(this, "Satır", p.lText))
                .setNegativeButton("Yeni kopyala", p.rText == null ? null : (d, w) -> Dialogs.copy(this, "Satır", p.rText)).show();
    }

    private TextView mono(String s) {
        TextView t = Ui.text(this, s, 12, Ui.tx(this));
        t.setTypeface(Typeface.MONOSPACE);
        Ui.pad(t, 0, 2, 0, 10);
        return t;
    }

    /** Sonraki / önceki değişikliğin başına. */
    private void jump(int dir) {
        int from = cursor < 0 ? (dir > 0 ? -1 : shown.size()) : cursor;
        for (int i = from + dir; i >= 0 && i < shown.size(); i += dir) {
            Pair p = shown.get(i);
            Pair prev = i > 0 ? shown.get(i - 1) : null;
            boolean ch = p != null && p.kind != Diff.SAME && p.kind != GAP;
            boolean prevCh = prev != null && prev.kind != Diff.SAME && prev.kind != GAP;
            if (ch && !prevCh) { cursor = i; list.setSelectionFromTop(i, Ui.dp(this, 70)); return; }
        }
        Ui.toast(this, dir > 0 ? "Son değişiklik" : "İlk değişiklik");
    }

    private void more() {
        Ui.list(this, null, Arrays.asList(
                unified ? "Yan yana görünüm" : "Birleşik görünüm",
                onlyChanges ? "Tüm satırları göster" : "Yalnız farkları göster",
                "Farkı kopyala (unified)"), w -> {
            if (w == 0) { unified = !unified; adapter.notifyDataSetChanged(); }
            else if (w == 1) { onlyChanges = !onlyChanges; rebuild(); }
            else {
                StringBuilder s = new StringBuilder("--- " + pendingOld + "\n+++ " + pendingNew + "\n");
                for (Diff.Line l : all) if (l.kind != Diff.SAME) s.append(l.kind == Diff.ADD ? "+" : "-").append(l.text).append('\n');
                Dialogs.copy(this, "Fark", s);
            }
        });
    }
}
