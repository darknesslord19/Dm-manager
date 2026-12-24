package com.darkneslord.dmmanager;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Basit SQLite düzenleyici: tabloları listeler, satırları gösterir, hücreyi düzenler, SQL çalıştırır. */
public class SqliteActivity extends BaseActivity {
    private SQLiteDatabase db;
    private boolean writable;
    private LinearLayout body;
    private String table;

    @Override protected void onCreate(Bundle st) {
        super.onCreate(st);
        String path = getIntent().getStringExtra("path");
        if (path == null) { finish(); return; }
        try {
            try { db = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READWRITE); writable = true; }
            catch (Exception e) { db = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READONLY); writable = false; }
        } catch (Exception e) { Ui.toast(this, "Veritabanı açılamadı: " + Ui.error(e)); finish(); return; }

        LinearLayout root = Ui.column(this);
        root.addView(header(new File(path).getName() + (writable ? "" : " (salt okunur)")));

        LinearLayout tabs = Ui.row(this);
        Ui.pad(tabs, 10, 8, 10, 8);
        List<String> names = tableNames();
        for (String t : names) {
            TextView chip = Ui.text(this, t, 13, Ui.tx(this));
            chip.setBackground(Ui.round(Ui.dark(this) ? 0xff2a2f36 : 0xffe9edf2, Ui.dp(this, 14)));
            Ui.pad(chip, 13, 7, 13, 7);
            Ui.ripple(chip);
            chip.setOnClickListener(x -> loadTable(t));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.dp(this, 6);
            tabs.addView(chip, lp);
        }
        HorizontalScrollView tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.addView(tabs);
        root.addView(tabScroll);

        LinearLayout sqlRow = Ui.row(this);
        Ui.pad(sqlRow, 10, 2, 8, 6);
        EditText sql = Ui.field(this, "", "SQL  (SELECT / UPDATE / INSERT …)");
        sql.setTypeface(Typeface.MONOSPACE);
        sql.setSingleLine(true);
        sqlRow.addView(sql, new LinearLayout.LayoutParams(0, -2, 1));
        TextView run = Ui.text(this, "Çalıştır", 14, Ui.accent(this));
        Ui.pad(run, 12, 10, 12, 10);
        Ui.ripple(run);
        run.setOnClickListener(x -> runSql(sql.getText().toString()));
        sqlRow.addView(run);
        root.addView(sqlRow);

        body = Ui.column(this);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.addView(body);
        ScrollView vs = new ScrollView(this);
        vs.addView(hs);
        root.addView(vs, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        if (!names.isEmpty()) loadTable(names.get(0));
        else { TextView e = Ui.text(this, "Tablo yok", 14, Ui.mu(this)); Ui.pad(e, 16, 20, 16, 20); body.addView(e); }
    }

    private List<String> tableNames() {
        List<String> r = new ArrayList<>();
        try (Cursor c = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name", null)) {
            while (c.moveToNext()) r.add(c.getString(0));
        } catch (Exception ignore) { }
        return r;
    }

    private void loadTable(String t) {
        table = t;
        try (Cursor c = db.rawQuery("SELECT rowid,* FROM " + quote(t) + " LIMIT 500", null)) { render(c, true); }
        catch (Exception e) {
            try (Cursor c = db.rawQuery("SELECT * FROM " + quote(t) + " LIMIT 500", null)) { render(c, false); }
            catch (Exception e2) { Ui.toast(this, Ui.error(e2)); }
        }
    }

    private void runSql(String q) {
        q = q.trim();
        if (q.isEmpty()) return;
        String low = q.toLowerCase();
        try {
            if (low.startsWith("select") || low.startsWith("pragma") || low.startsWith("explain") || low.startsWith("with")) {
                try (Cursor c = db.rawQuery(q, null)) { render(c, false); }
            } else {
                if (!writable) { Ui.toast(this, "Salt okunur"); return; }
                db.execSQL(q);
                Ui.toast(this, "Çalıştı");
                if (table != null) loadTable(table);
            }
        } catch (Exception e) { Ui.message(this, "SQL hatası", Ui.error(e)); }
    }

    private void render(Cursor c, boolean hasRowid) {
        body.removeAllViews();
        int cols = c.getColumnCount();
        int off = hasRowid ? 1 : 0;
        String[] names = c.getColumnNames();
        LinearLayout head = Ui.row(this);
        for (int k = off; k < cols; k++) head.addView(cell(names[k], true, null));
        body.addView(head);
        int shown = 0;
        while (c.moveToNext() && shown < 300) {
            LinearLayout row = Ui.row(this);
            long rowid = hasRowid ? c.getLong(0) : -1;
            for (int k = off; k < cols; k++) {
                String val = valueOf(c, k);
                String col = names[k];
                boolean editable = hasRowid && writable;
                row.addView(cell(val, false, editable ? () -> editCell(col, rowid, val) : null));
            }
            body.addView(row);
            shown++;
        }
        if (shown == 0) { TextView e = Ui.text(this, "(boş)", 13, Ui.mu(this)); Ui.pad(e, 12, 16, 12, 16); body.addView(e); }
    }

    private TextView cell(String text, boolean header, Runnable click) {
        TextView t = Ui.text(this, text == null ? "NULL" : text, 12.5f, header ? Ui.tx(this) : Ui.tx(this));
        t.setTypeface(Typeface.MONOSPACE, header ? Typeface.BOLD : Typeface.NORMAL);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(t, 10, 9, 10, 9);
        t.setMinWidth(Ui.dp(this, 90));
        t.setMaxWidth(Ui.dp(this, 240));
        t.setBackgroundColor(header ? (Ui.dark(this) ? 0xff21262c : 0xffeef1f5) : 0);
        if (click != null) { Ui.ripple(t); t.setOnClickListener(x -> click.run()); }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = 1; lp.bottomMargin = 1;
        t.setLayoutParams(lp);
        return t;
    }

    private void editCell(String col, long rowid, String old) {
        Ui.ask(this, col, old == null ? "" : old, v -> {
            try {
                db.execSQL("UPDATE " + quote(table) + " SET " + quote(col) + "=? WHERE rowid=?", new Object[]{v, rowid});
                loadTable(table);
            } catch (Exception e) { Ui.message(this, "Güncellenemedi", Ui.error(e)); }
        });
    }

    private static String valueOf(Cursor c, int k) {
        switch (c.getType(k)) {
            case Cursor.FIELD_TYPE_NULL: return "NULL";
            case Cursor.FIELD_TYPE_BLOB: return "[blob " + c.getBlob(k).length + "b]";
            default: return c.getString(k);
        }
    }

    private static String quote(String id) { return "\"" + id.replace("\"", "\"\"") + "\""; }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (db != null) try { db.close(); } catch (Exception ignore) { }
    }
}
