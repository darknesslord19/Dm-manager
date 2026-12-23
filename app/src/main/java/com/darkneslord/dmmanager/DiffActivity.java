package com.darkneslord.dmmanager;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

/** Fark görünümü: satır numaralı, renkli birleşik görünüm; değişiklikler arası gezinme, yalnız farklar modu. */
public class DiffActivity extends BaseActivity {
    /** Büyük metinler Intent'e sığmaz; açmadan önce doldurulur. */
    static String pendingTitle, pendingOld, pendingNew;
    static List<Diff.Line> pendingLines;

    private List<Diff.Line> all = new ArrayList<>(), shown = new ArrayList<>();
    private ListView list;
    private boolean onlyChanges;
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
        if (pendingLines != null) all = pendingLines;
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
        b.append("− ").append(String.valueOf(pendingOld)).append("   + ").append(String.valueOf(pendingNew)).append("\n");
        int st = b.length();
        b.append(Diff.hunks(all) + " değişiklik  ");
        int g = b.length(); b.append("+" + add); b.setSpan(new android.text.style.ForegroundColorSpan(0xff43a047), g, b.length(), 0);
        b.append("  ");
        int r = b.length(); b.append("−" + del); b.setSpan(new android.text.style.ForegroundColorSpan(0xffe53935), r, b.length(), 0);
        if (add == 0 && del == 0) b.append("   (dosyalar aynı)");
        sum.setText(b);
        Ui.pad(sum, 12, 6, 12, 6);
        root.addView(sum);

        list = new ListView(this);
        list.setDivider(null);
        list.setFastScrollEnabled(true);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup parent) {
                TextView t = v instanceof TextView ? (TextView) v : make();
                Diff.Line l = shown.get(i);
                if (l == null) { t.setText("   ⋯"); t.setBackgroundColor(0); t.setTextColor(Ui.mu(DiffActivity.this)); return t; }
                String no = String.format("%5s %5s %s ", l.oldNo == 0 ? "" : l.oldNo, l.newNo == 0 ? "" : l.newNo, l.kind == Diff.ADD ? "+" : l.kind == Diff.DEL ? "−" : " ");
                t.setText(no + l.text);
                boolean dark = Ui.dark(DiffActivity.this);
                t.setBackgroundColor(l.kind == Diff.ADD ? (dark ? 0xff1f3d24 : 0xffe6ffec) : l.kind == Diff.DEL ? (dark ? 0xff4a2124 : 0xffffebe9) : 0);
                t.setTextColor(Ui.tx(DiffActivity.this));
                return t;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemLongClickListener((p, v, i, id) -> {
            Diff.Line l = shown.get(i);
            if (l != null) Dialogs.copy(this, "Satır", l.text);
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        rebuild();
        if (add + del > 0) list.post(() -> jump(1));
    }

    private TextView make() {
        TextView t = new TextView(this);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextSize(12);
        t.setSingleLine(false);
        Ui.pad(t, 4, 1, 8, 1);
        return t;
    }

    /** Yalnız farklar modunda her değişikliğin çevresinde 3 satır bağlam bırakılır. */
    private void rebuild() {
        shown = new ArrayList<>();
        if (!onlyChanges) shown.addAll(all);
        else {
            boolean[] keep = new boolean[all.size()];
            for (int i = 0; i < all.size(); i++)
                if (all.get(i).kind != Diff.SAME) for (int j = Math.max(0, i - 3); j <= Math.min(all.size() - 1, i + 3); j++) keep[j] = true;
            boolean gap = false;
            for (int i = 0; i < all.size(); i++) {
                if (keep[i]) { shown.add(all.get(i)); gap = false; }
                else if (!gap) { shown.add(null); gap = true; }
            }
        }
        cursor = -1;
        adapter.notifyDataSetChanged();
    }

    /** Sonraki / önceki değişiklik bloğunun başına. */
    private void jump(int dir) {
        int from = cursor < 0 ? (dir > 0 ? -1 : shown.size()) : cursor;
        for (int i = from + dir; i >= 0 && i < shown.size(); i += dir) {
            Diff.Line l = shown.get(i);
            Diff.Line prev = i > 0 ? shown.get(i - 1) : null;
            boolean start = l != null && l.kind != Diff.SAME && (prev == null || prev.kind == Diff.SAME);
            if (start) {
                cursor = i;
                list.setSelectionFromTop(i, Ui.dp(this, 60));
                return;
            }
        }
        Ui.toast(this, dir > 0 ? "Son değişiklik" : "İlk değişiklik");
    }

    private void more() {
        Ui.list(this, null, java.util.Arrays.asList(onlyChanges ? "Tüm satırları göster" : "Yalnız farkları göster", "Farkı kopyala (unified)"), w -> {
            if (w == 0) { onlyChanges = !onlyChanges; rebuild(); }
            else {
                StringBuilder s = new StringBuilder("--- " + pendingOld + "\n+++ " + pendingNew + "\n");
                for (Diff.Line l : all) if (l.kind != Diff.SAME) s.append(l.kind == Diff.ADD ? "+" : "-").append(l.text).append('\n');
                Dialogs.copy(this, "Fark", s);
            }
        });
    }
}
