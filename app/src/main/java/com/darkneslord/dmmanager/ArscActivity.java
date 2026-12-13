package com.darkneslord.dmmanager;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;

/** resources.arsc içindeki metinler: ara, değiştir, yeni APK olarak kaydet. */
public class ArscActivity extends BaseActivity {
    private File apk;
    private List<ApkEdit.Text> all = new ArrayList<>(), shown = new ArrayList<>();
    private String query = "";
    private TextView title;
    private BaseAdapter adapter;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        apk = new File(getIntent().getStringExtra("apk"));
        LinearLayout root = Ui.column(this);
        LinearLayout h = header("Metinler");
        title = h.findViewById(android.R.id.title);
        action(h, R.drawable.i_search, "Ara", () -> Ui.ask(this, "Ara", query, v -> { query = v; filter(); }));
        action(h, R.drawable.i_save, "Kaydet", this::save);
        root.addView(h);
        ListView list = new ListView(this);
        list.setFastScrollEnabled(true);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup parent) {
                if (v == null) {
                    LinearLayout r = Ui.column(ArscActivity.this);
                    Ui.pad(r, 14, 8, 14, 8);
                    r.addView(Ui.text(ArscActivity.this, "", 12, Ui.mu(ArscActivity.this)));
                    TextView value = Ui.text(ArscActivity.this, "", 16, Ui.tx(ArscActivity.this));
                    value.setMaxLines(3);
                    value.setEllipsize(TextUtils.TruncateAt.END);
                    r.addView(value);
                    v = r;
                }
                ApkEdit.Text t = shown.get(i);
                ViewGroup r = (ViewGroup) v;
                ((TextView) r.getChildAt(0)).setText(t.name + (t.changed == null ? "" : "  •"));
                ((TextView) r.getChildAt(1)).setText(t.changed == null ? t.value : t.changed);
                return v;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> edit(shown.get(i)));
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        Ui.task(this, () -> ApkEdit.strings(apk), l -> {
            if (l == null) { finish(); return; }
            all = l;
            filter();
        });
    }

    private void filter() {
        Locale tr = new Locale("tr");
        String q = query.toLowerCase(tr);
        List<ApkEdit.Text> r = new ArrayList<>();
        for (ApkEdit.Text t : all)
            if (t.name.toLowerCase(tr).contains(q) || (t.changed == null ? t.value : t.changed).toLowerCase(tr).contains(q)) r.add(t);
        shown = r;
        title.setText("Metinler (" + r.size() + ")");
        adapter.notifyDataSetChanged();
    }

    private void edit(ApkEdit.Text t) {
        EditText e = Ui.field(this, t.changed == null ? t.value : t.changed, "Metin");
        e.setSingleLine(false);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(t.name).setView(Ui.boxed(this, e))
                .setNegativeButton("İptal", null).setPositiveButton("Tamam", (d, w) -> {
                    String v = e.getText().toString();
                    t.changed = v.equals(t.value) ? null : v;
                    filter();
                }).create();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dialog.show();
        e.requestFocus();
        e.setSelection(e.length());
    }

    private Map<Integer, String> changes() {
        Map<Integer, String> r = new HashMap<>();
        for (ApkEdit.Text t : all) if (t.changed != null) r.put(t.id, t.changed);
        return r;
    }

    private void save() {
        Map<Integer, String> changes = changes();
        if (changes.isEmpty()) { Ui.toast(this, "Değişiklik yok"); return; }
        Ui.task(this, () -> {
            File out = ApkEdit.target(apk);
            ApkEdit.saveStrings(apk, changes, out);
            return out;
        }, out -> {
            if (out == null) return;
            for (ApkEdit.Text t : all) if (t.changed != null) { t.value = t.changed; t.changed = null; }
            apk = out;
            filter();
            SignDialog.offer(this, out);
        });
    }

    @Override public void onBackPressed() {
        if (changes().isEmpty()) super.onBackPressed();
        else Ui.confirm(this, "Kaydedilmemiş değişiklik var", "Çıkılsın mı?", "Çık", this::finish);
    }
}
