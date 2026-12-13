package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;

/** Yüklü uygulamalar ve APK çıkarıcı. */
public class AppsActivity extends BaseActivity {
    private List<Engine.App> all = new ArrayList<>(), shown = new ArrayList<>();
    private boolean system;
    private String query = "";
    private int sort;
    private TextView title;
    private final TextView[] tabs = new TextView[2];
    private BaseAdapter adapter;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.column(this);
        LinearLayout h = header("Yüklü Uygulamalar");
        title = h.findViewById(android.R.id.title);
        action(h, R.drawable.i_search, "Ara", () -> Ui.ask(this, "Uygulama ara", query, v -> { query = v; filter(); }));
        action(h, R.drawable.i_sort, "Sırala", () -> Ui.list(this, "Sırala", Arrays.asList("Ada göre", "Boyuta göre", "Güncellemeye göre"), i -> { sort = i; filter(); }));
        root.addView(h);
        LinearLayout t = new LinearLayout(this);
        t.setBackgroundColor(Ui.bar(this));
        for (int i = 0; i < 2; i++) {
            int k = i;
            tabs[i] = Ui.bold(Ui.text(this, i == 0 ? "Kullanıcı" : "Sistem", 14, Ui.onBar(this)));
            tabs[i].setGravity(Gravity.CENTER);
            Ui.pad(tabs[i], 0, 11, 0, 11);
            tabs[i].setOnClickListener(v -> { system = k == 1; filter(); });
            t.addView(tabs[i], new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(t);
        ListView list = new ListView(this);
        list.setDivider(new ColorDrawable(Ui.line(this)));
        list.setDividerHeight(1);
        list.setFastScrollEnabled(true);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup parent) { return row(shown.get(i), v); }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> pick(shown.get(i)));
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        Ui.task(this, () -> Engine.apps(getApplicationContext()), l -> {
            if (l == null) return;
            all = l;
            filter();
        });
    }

    private void filter() {
        Locale tr = new Locale("tr");
        String q = query.toLowerCase(tr);
        List<Engine.App> r = new ArrayList<>();
        for (Engine.App a : all) if (a.system == system && (a.name + " " + a.pkg).toLowerCase(tr).contains(q)) r.add(a);
        java.text.Collator c = java.text.Collator.getInstance(tr);
        r.sort((a, b) -> sort == 1 ? Long.compare(b.size, a.size) : sort == 2 ? Long.compare(b.time, a.time) : c.compare(a.name, b.name));
        shown = r;
        title.setText("Yüklü Uygulamalar (" + r.size() + ")");
        for (int i = 0; i < 2; i++) tabs[i].setAlpha((i == 1) == system ? 1f : 0.55f);
        adapter.notifyDataSetChanged();
    }

    private View row(Engine.App a, View v) {
        if (v == null) {
            LinearLayout r = Ui.row(this);
            Ui.pad(r, 10, 8, 10, 8);
            r.addView(new ImageView(this), Ui.dp(this, 48), Ui.dp(this, 48));
            LinearLayout col = Ui.column(this);
            Ui.pad(col, 12, 0, 0, 0);
            col.addView(Ui.bold(Ui.text(this, "", 16, Ui.tx(this))));
            col.addView(Ui.text(this, "", 12, Ui.mu(this)));
            col.addView(Ui.text(this, "", 12, Ui.mu(this)));
            r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            v = r;
        }
        ViewGroup r = (ViewGroup) v, col = (ViewGroup) r.getChildAt(1);
        ((TextView) col.getChildAt(0)).setText(a.name);
        ((TextView) col.getChildAt(1)).setText(a.ver + "  " + Ui.mt(a.size) + (a.split ? " · APKS" : ""));
        ((TextView) col.getChildAt(2)).setText(a.pkg);
        PackageManager pm = getApplicationContext().getPackageManager();
        Ui.image((ImageView) r.getChildAt(0), "app:" + a.pkg + ":" + a.time, () -> Ui.bitmap(pm.getApplicationIcon(a.pkg), 128));
        return v;
    }

    private void pick(Engine.App a) {
        String to = getIntent().getStringExtra("to");
        Ui.list(this, a.name, Arrays.asList("APK çıkar", "Uygulamayı aç", "Uygulama ayarları / Kaldır"), i -> {
            if (i == 0) {
                Ui.task(this, () -> Engine.extract(getApplicationContext(), a.pkg, new File(to)), n -> {
                    if (n != null) Ui.message(this, "APK çıkarıldı", to + "/" + n);
                });
            } else if (i == 1) {
                Intent in = getPackageManager().getLaunchIntentForPackage(a.pkg);
                if (in != null) startActivity(in);
                else Ui.toast(this, "Bu uygulama açılamıyor");
            } else {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg)));
            }
        });
    }
}
