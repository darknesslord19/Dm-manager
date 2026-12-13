package com.darkneslord.dmmanager;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;

/** DEX sınıf ağacı: paketlerde gez, ara, sınıfı smali olarak aç, değişiklikleri kaydet. */
public class DexActivity extends BaseActivity {
    private static final class Row {
        String name, detail, type, prefix;
    }

    private DexEdit dex;
    private String prefix = "";
    /** Doluysa paket ağacı yerine arama sonucu gösterilir. */
    private List<String> found;
    private final List<Row> rows = new ArrayList<>();
    private TextView title;
    private BaseAdapter adapter;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        File source = new File(getIntent().getStringExtra("source"));
        List<String> pick = getIntent().getStringArrayListExtra("dexes");
        Set<String> wanted = pick == null ? new TreeSet<>() : new TreeSet<>(pick);
        LinearLayout root = Ui.column(this);
        LinearLayout h = header(source.getName());
        title = h.findViewById(android.R.id.title);
        action(h, R.drawable.i_search, "Ara", this::search);
        action(h, R.drawable.i_save, "Kaydet", this::save);
        root.addView(h);
        ListView list = new ListView(this);
        list.setFastScrollEnabled(true);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return rows.size(); }
            @Override public Object getItem(int i) { return rows.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup parent) { return row(rows.get(i), v); }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> {
            Row r = rows.get(i);
            if (r.type == null) { prefix = r.prefix; fill(); }
            else open(r.type);
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        if (DexEdit.current != null && DexEdit.current.source.equals(source) && DexEdit.current.selected.equals(wanted)) { dex = DexEdit.current; fill(); }
        else Ui.task(this, () -> DexEdit.open(source, wanted), s -> {
            if (s == null) { finish(); return; }
            dex = DexEdit.current = s;
            fill();
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private View row(Row r, View v) {
        if (v == null) {
            LinearLayout line = Ui.row(this);
            Ui.pad(line, 10, 6, 10, 6);
            line.addView(new Tile(this, 28), Ui.dp(this, 28), Ui.dp(this, 28));
            LinearLayout col = Ui.column(this);
            Ui.pad(col, 10, 0, 0, 0);
            col.addView(Ui.text(this, "", 14, Ui.tx(this)));
            TextView d = Ui.text(this, "", 10, Ui.mu(this));
            d.setSingleLine(true);
            d.setEllipsize(TextUtils.TruncateAt.START);
            col.addView(d);
            line.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            v = line;
        }
        ViewGroup line = (ViewGroup) v, col = (ViewGroup) line.getChildAt(1);
        Tile tile = (Tile) line.getChildAt(0);
        if (r.type == null) tile.folder();
        else tile.code();
        ((TextView) col.getChildAt(0)).setText(r.name + (r.type != null && dex.isChanged(r.type) ? "  •" : ""));
        ((TextView) col.getChildAt(1)).setText(r.detail);
        return v;
    }

    private void fill() {
        rows.clear();
        if (found != null) {
            for (String type : found) rows.add(classRow(type));
            title.setText("Sonuç (" + found.size() + ")");
        } else {
            Map<String, Integer> folders = new TreeMap<>();
            List<Row> classes = new ArrayList<>();
            for (String type : dex.where.tailMap("L" + prefix).keySet()) {
                if (!type.startsWith("L" + prefix)) break;
                String rest = type.substring(1 + prefix.length(), type.length() - 1);
                int slash = rest.indexOf('/');
                if (slash < 0) classes.add(classRow(type));
                else folders.merge(rest.substring(0, slash), 1, Integer::sum);
            }
            for (Map.Entry<String, Integer> f : folders.entrySet()) {
                Row r = new Row();
                r.name = f.getKey();
                r.detail = f.getValue() + " sınıf";
                r.prefix = prefix + f.getKey() + "/";
                rows.add(r);
            }
            rows.addAll(classes);
            title.setText(prefix.isEmpty() ? dex.source.getName() : prefix.replace('/', '.'));
        }
        adapter.notifyDataSetChanged();
    }

    private Row classRow(String type) {
        Row r = new Row();
        String full = type.substring(1, type.length() - 1);
        r.type = type;
        r.name = full.substring(full.lastIndexOf('/') + 1);
        r.detail = full.replace('/', '.') + "  •  " + dex.where.get(type);
        return r;
    }

    private void search() {
        if (dex == null) return;
        Ui.list(this, "Ara", Arrays.asList("Sınıf adı", "Koddaki metin"), k -> Ui.ask(this, k == 0 ? "Sınıf adı" : "Metin", "", q -> {
            if (q.isEmpty()) { found = null; fill(); return; }
            Ui.task(this, () -> {
                if (k == 1) return dex.searchStrings(q);
                String low = q.toLowerCase(Locale.ROOT).replace('.', '/');
                List<String> r = new ArrayList<>();
                for (String type : dex.where.keySet()) if (type.toLowerCase(Locale.ROOT).contains(low)) r.add(type);
                return r;
            }, r -> {
                if (r == null) return;
                found = r;
                fill();
            });
        }));
    }

    private void open(String type) {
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

    private void save() {
        if (dex == null || dex.changes() == 0) { Ui.toast(this, "Değişiklik yok"); return; }
        Ui.task(this, () -> dex.save(getCacheDir()), out -> {
            if (out == null) return;
            DexEdit.current = null;
            if (out.getName().endsWith(".apk")) SignDialog.offer(this, out);
            else Ui.message(this, "Kaydedildi", out.getPath());
            // Sonraki değişiklikler yeni dosyanın üstüne yapılır.
            getIntent().putExtra("source", out.getPath());
            Ui.task(this, () -> DexEdit.open(out, out.getName().endsWith(".apk") ? dex.selected : null), s -> {
                if (s == null) return;
                dex = DexEdit.current = s;
                fill();
            });
        });
    }

    @Override public void onBackPressed() {
        if (found != null) { found = null; fill(); }
        else if (!prefix.isEmpty()) {
            int cut = prefix.lastIndexOf('/', prefix.length() - 2);
            prefix = cut < 0 ? "" : prefix.substring(0, cut + 1);
            fill();
        } else if (dex != null && dex.changes() > 0)
            Ui.confirm(this, "Kaydedilmemiş değişiklik var", "Çıkılsın mı?", "Çık", () -> { DexEdit.current = null; finish(); });
        else { DexEdit.current = null; super.onBackPressed(); }
    }
}
