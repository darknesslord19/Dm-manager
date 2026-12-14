package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Dosya seçme penceresi: başlıkta klasör adı, simgeli liste, altta "/..." ve "İptal". */
final class Chooser {
    private static final String HOME = "/storage/emulated/0";

    private final Activity a;
    private final Predicate<File> wanted;
    private final List<Engine.Item> items = new ArrayList<>();
    private final SimpleDateFormat date = new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US);
    private File dir;
    private ThumbList list;
    private AlertDialog dialog;
    private BaseAdapter adapter;

    private Chooser(Activity a, Predicate<File> wanted) {
        this.a = a;
        this.wanted = wanted;
    }

    static void pick(Activity a, File start, String purpose, Predicate<File> wanted, Consumer<File> chosen) {
        new Chooser(a, wanted).open(start, purpose, chosen);
    }

    private void open(File start, String purpose, Consumer<File> chosen) {
        list = new ThumbList(a);
        list.setDivider(null);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return items.size() + (parent() == null ? 0 : 1); }
            @Override public Object getItem(int i) { return i; }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup p) { return row(i, v); }
        };
        list.setAdapter(adapter);
        FrameLayout box = new FrameLayout(a);
        box.addView(list, new FrameLayout.LayoutParams(-1, (int) (a.getResources().getDisplayMetrics().heightPixels * 0.66f)));
        dialog = new AlertDialog.Builder(a).setTitle(purpose).setView(box)
                .setNeutralButton("/...", null)
                .setNegativeButton("İptal", null)
                .create();
        list.setOnItemClickListener((p, v, i, id) -> {
            int up = parent() == null ? 0 : 1;
            if (i < up) { go(parent()); return; }
            Engine.Item item = items.get(i - up);
            if (item.dir) go(new File(item.path));
            else {
                dialog.dismiss();
                chosen.accept(new File(item.path));
            }
        });
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> Ui.ask(a, "Yol", dir.getPath(), path -> {
            if (!go(new File(path.trim()))) Ui.toast(a, "Klasör açılamadı");
        }));
        if (!go(start)) go(new File(HOME));
    }

    /** Depolama kökünün üstü listelenemediği için orada ".." yoktur. */
    private File parent() { return dir == null || dir.getPath().equals(HOME) ? null : dir.getParentFile(); }

    private boolean go(File to) {
        List<Engine.Item> all = to.getPath().startsWith("/") && (to.isDirectory() || Restricted.use(to)) ? Engine.list(a, to.getPath()) : null;
        if (all == null) return false;
        dir = to;
        items.clear();
        for (Engine.Item i : all) if (i.dir || wanted.test(new File(i.path))) items.add(i);
        Collections.sort(items, (x, y) -> x.dir != y.dir ? (x.dir ? -1 : 1) : x.name.compareToIgnoreCase(y.name));
        dialog.setTitle(dir.getPath().equals(HOME) ? "Dahili depolama" : dir.getName().isEmpty() ? "/" : dir.getName());
        adapter.notifyDataSetChanged();
        list.setSelection(0);
        return true;
    }

    private View row(int i, View v) {
        if (v == null) {
            LinearLayout r = Ui.row(a);
            Ui.pad(r, 8, 5, 8, 5);
            r.addView(new Tile(a, 40), Ui.dp(a, 40), Ui.dp(a, 40));
            LinearLayout col = Ui.column(a);
            col.setGravity(Gravity.CENTER_VERTICAL);
            Ui.pad(col, 10, 0, 6, 0);
            for (int k = 0; k < 2; k++) {
                TextView t = Ui.text(a, "", k == 0 ? 16 : 12, k == 0 ? Ui.tx(a) : Ui.mu(a));
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                col.addView(t);
            }
            r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            v = r;
        }
        ViewGroup r = (ViewGroup) v, col = (ViewGroup) r.getChildAt(1);
        Tile tile = (Tile) r.getChildAt(0);
        TextView name = (TextView) col.getChildAt(0), info = (TextView) col.getChildAt(1);
        int up = parent() == null ? 0 : 1;
        if (i < up) {
            tile.folder();
            name.setText("..");
            info.setText(parent().getPath());
        } else {
            Engine.Item item = items.get(i - up);
            tile.show(item);
            name.setText(item.name);
            info.setText(date.format(new Date(item.time)) + (item.dir ? "" : "  " + Ui.mt(item.size)));
        }
        return v;
    }
}
