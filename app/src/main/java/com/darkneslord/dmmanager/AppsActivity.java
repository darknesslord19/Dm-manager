package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;

/** Yüklü uygulamalar ve APK çıkarıcı. */
public class AppsActivity extends BaseActivity {
    private List<Engine.App> all = new ArrayList<>(), shown = new ArrayList<>();
    private final Set<String> checked = new LinkedHashSet<>();
    private boolean system;
    private String query = "";
    private int sort;
    private TextView title;
    private final TextView[] tabs = new TextView[2];
    private final View[] lines = new View[2];
    private BaseAdapter adapter;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.column(this);
        LinearLayout h = header("Yüklü Uygulamalar");
        h.setElevation(0);
        title = h.findViewById(android.R.id.title);
        action(h, R.drawable.i_search, "Ara", () -> Ui.ask(this, "Uygulama ara", query, v -> { query = v; filter(); }));
        action(h, R.drawable.i_more, "Seçenekler", () -> more(h));
        root.addView(h);
        LinearLayout t = new LinearLayout(this);
        t.setBackgroundColor(Ui.bar(this));
        t.setElevation(Ui.dp(this, 3));
        // Gri temalarda gösterge mavi, renkli temalarda görünsün diye yazı rengindedir.
        int mark = Ui.accent(this) == Ui.bar(this) ? Ui.onBar(this) : Ui.accent(this);
        for (int i = 0; i < 2; i++) {
            int k = i;
            LinearLayout tab = Ui.column(this);
            tabs[i] = Ui.text(this, i == 0 ? "KULLANICI UYGULAMASI" : "SİSTEM UYGULAMASI", 14, Ui.onBar(this));
            tabs[i].setGravity(Gravity.CENTER);
            tab.addView(tabs[i], new LinearLayout.LayoutParams(-1, Ui.dp(this, 44)));
            lines[i] = new View(this);
            lines[i].setBackgroundColor(mark);
            tab.addView(lines[i], new LinearLayout.LayoutParams(-1, Ui.dp(this, 2)));
            tab.setOnClickListener(v -> { system = k == 1; filter(); });
            t.addView(tab, new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(t);
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setSelector(new ColorDrawable(0));
        list.setFastScrollEnabled(true);
        list.setClipToPadding(false);
        list.setPadding(0, Ui.dp(this, 3), 0, Ui.dp(this, 3));
        adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup parent) { return row(shown.get(i), v); }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> {
            if (checked.isEmpty()) details(shown.get(i));
            else toggle(shown.get(i));
        });
        list.setOnItemLongClickListener((p, v, i, id) -> { toggle(shown.get(i)); return true; });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        load();
    }

    private void load() {
        Ui.task(this, () -> Engine.apps(getApplicationContext()), l -> {
            if (l == null) return;
            all = l;
            filter();
        });
    }

    @Override public void onBackPressed() {
        if (checked.isEmpty()) super.onBackPressed();
        else { checked.clear(); filter(); }
    }

    private void toggle(Engine.App a) {
        if (!checked.remove(a.pkg)) checked.add(a.pkg);
        filter();
    }

    private void filter() {
        Locale tr = new Locale("tr");
        String q = query.toLowerCase(tr);
        List<Engine.App> r = new ArrayList<>();
        for (Engine.App a : all) if (a.system == system && (a.name + " " + a.pkg).toLowerCase(tr).contains(q)) r.add(a);
        java.text.Collator c = java.text.Collator.getInstance(tr);
        r.sort((a, b) -> sort == 1 ? Long.compare(b.size, a.size) : sort == 2 ? Long.compare(b.time, a.time) : c.compare(a.name, b.name));
        shown = r;
        title.setText(checked.isEmpty() ? "Yüklü Uygulamalar" : checked.size() + " seçili");
        for (int i = 0; i < 2; i++) {
            boolean on = (i == 1) == system;
            tabs[i].setAlpha(on ? 1f : 0.7f);
            lines[i].setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        }
        adapter.notifyDataSetChanged();
    }

    private void more(View anchor) {
        LinearLayout l = Ui.column(this);
        l.setBackgroundColor(Ui.card(this));
        PopupWindow popup = new PopupWindow(l, Ui.dp(this, 200), -2, true);
        popup.setElevation(Ui.dp(this, 8));
        popup.setBackgroundDrawable(new ColorDrawable(Ui.card(this)));
        if (!checked.isEmpty()) menuRow(l, popup, R.drawable.i_down, "APK çıkart", () -> extract(new ArrayList<>(checked)));
        menuRow(l, popup, R.drawable.i_sort, "Sırala", () -> Ui.list(this, "Sırala",
                Arrays.asList("Ada göre", "Boyuta göre", "Güncellemeye göre"), i -> { sort = i; filter(); }));
        menuRow(l, popup, R.drawable.i_selall, "Hepsini seç", () -> { for (Engine.App a : shown) checked.add(a.pkg); filter(); });
        menuRow(l, popup, R.drawable.i_gear, "Tercihler", () -> startActivity(new Intent(this, PrefsActivity.class)));
        popup.showAtLocation(anchor, Gravity.TOP | Gravity.END, Ui.dp(this, 4), Ui.dp(this, 28));
    }

    private void menuRow(LinearLayout box, PopupWindow popup, int icon, String label, Runnable run) {
        LinearLayout r = Ui.row(this);
        Ui.pad(r, 14, 13, 14, 13);
        Ui.ripple(r);
        ImageView v = new ImageView(this);
        v.setImageDrawable(Ui.icon(this, icon, Ui.tx(this)));
        r.addView(v, Ui.dp(this, 20), Ui.dp(this, 20));
        TextView t = Ui.text(this, label, 15, Ui.tx(this));
        Ui.pad(t, 14, 0, 0, 0);
        r.addView(t);
        r.setOnClickListener(x -> { popup.dismiss(); run.run(); });
        box.addView(r, -1, -2);
    }

    /** Liste satırı: ayrı bir kart. */
    private View row(Engine.App a, View v) {
        if (v == null) {
            FrameLayout outer = new FrameLayout(this);
            Ui.pad(outer, 7, 5, 7, 6);
            outer.setClipToPadding(false);
            LinearLayout r = Ui.row(this);
            Ui.pad(r, 10, 8, 10, 8);
            r.setElevation(Ui.dp(this, 2));
            r.addView(new ImageView(this), Ui.dp(this, 50), Ui.dp(this, 50));
            LinearLayout col = Ui.column(this);
            Ui.pad(col, 10, 0, 0, 0);
            col.addView(Ui.text(this, "", 18, Ui.tx(this)));
            col.addView(Ui.text(this, "", 14, Ui.mu(this)));
            col.addView(Ui.text(this, "", 13, Ui.mu(this)));
            r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            outer.addView(r, -1, -2);
            v = outer;
        }
        ViewGroup r = (ViewGroup) ((ViewGroup) v).getChildAt(0), col = (ViewGroup) r.getChildAt(1);
        r.setBackground(Ui.round(checked.contains(a.pkg) ? (Ui.dark(this) ? 0xff55555a : 0xffdcdcdc) : Ui.card(this), Ui.dp(this, 4)));
        ((TextView) col.getChildAt(0)).setText(a.name);
        ((TextView) col.getChildAt(1)).setText(a.ver + "   " + Ui.mt(a.size - a.splitSize)
                + (a.split ? "   SPLIT+" + Ui.mt(a.splitSize) : ""));
        ((TextView) col.getChildAt(2)).setText(a.pkg);
        PackageManager pm = getApplicationContext().getPackageManager();
        Ui.image((ImageView) r.getChildAt(0), "app:" + a.pkg + ":" + a.time, () -> Ui.bitmap(pm.getApplicationIcon(a.pkg), 128));
        return v;
    }

    private void details(Engine.App a) {
        PackageManager pm = getApplicationContext().getPackageManager();
        Ui.task(this, () -> {
            PackageInfo p = pm.getPackageInfo(a.pkg, 0);
            File apk = new File(p.applicationInfo.sourceDir);
            return new Object[]{p, ApkInfo.schemes(apk), ApkInfo.protection(apk), pm.getApplicationIcon(a.pkg)};
        }, r -> { if (r != null) show(a, (PackageInfo) r[0], (String) r[1], (String) r[2], (Drawable) r[3]); });
    }

    private void show(Engine.App a, PackageInfo p, String schemes, String protection, Drawable drawable) {
        ApplicationInfo info = p.applicationInfo;
        LinearLayout box = Ui.column(this);
        Ui.pad(box, 16, 14, 16, 4);
        LinearLayout head = Ui.row(this);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(drawable);
        head.addView(icon, Ui.dp(this, 50), Ui.dp(this, 50));
        LinearLayout names = Ui.column(this);
        Ui.pad(names, 10, 0, 0, 0);
        names.addView(Ui.text(this, a.name, 20, Ui.tx(this)));
        names.addView(Ui.text(this, a.ver, 13, Ui.mu(this)));
        head.addView(names);
        Ui.pad(head, 0, 0, 0, 10);
        box.addView(head);
        SimpleDateFormat time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
        String[] kv = {
                "Paket ismi", a.pkg,
                "Sürüm kodu", String.valueOf(p.getLongVersionCode()),
                "Dosya boyutu", Ui.mt(a.size - a.splitSize) + (a.split ? "  SPLIT+" + Ui.mt(a.splitSize) : ""),
                "İmzalandı", schemes,
                "Koruma", protection,
                "Hedef SDK", ApkInfo.android(info.targetSdkVersion),
                "Minimum SDK", ApkInfo.android(info.minSdkVersion),
                "Veri dizini 1", info.dataDir,
                "Veri dizini 2", "/storage/emulated/0/Android/data/" + a.pkg,
                "APK yolu", info.sourceDir,
                "İlk kurulum", time.format(new Date(p.firstInstallTime)),
                "Son güncelleme", time.format(new Date(p.lastUpdateTime)),
                "UID", String.valueOf(info.uid)};
        for (int i = 0; i < kv.length; i += 2) {
            String value = String.valueOf(kv[i + 1]), label = kv[i];
            LinearLayout r = Ui.row(this);
            Ui.pad(r, 0, 2, 0, 1);
            r.addView(Ui.text(this, label, 15, Ui.tx(this)), new LinearLayout.LayoutParams(Ui.dp(this, 128), -2));
            TextView v = Ui.text(this, value, 15, Ui.mu(this));
            v.setSingleLine(true);
            v.setEllipsize(TextUtils.TruncateAt.END);
            r.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
            r.setOnClickListener(x -> copy(label, value));
            box.addView(r);
        }
        ScrollView s = new ScrollView(this);
        s.addView(box);
        new AlertDialog.Builder(this).setView(s)
                .setNeutralButton("Daha fazla", (d, w) -> actions(a))
                .setPositiveButton("APK çıkart", (d, w) -> extract(Collections.singletonList(a.pkg))).show();
    }

    private void copy(String label, String value) {
        ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText(label, value));
        Ui.toast(this, label + " kopyalandı");
    }

    private void actions(Engine.App a) {
        Ui.list(this, a.name, Arrays.asList("Uygulamayı aç", "Uygulama ayarları", "Kaldır", "İzinler", "Paket adını kopyala"), i -> {
            Uri uri = Uri.parse("package:" + a.pkg);
            if (i == 0) {
                Intent in = getPackageManager().getLaunchIntentForPackage(a.pkg);
                if (in != null) startActivity(in);
                else Ui.toast(this, "Bu uygulama açılamıyor");
            } else if (i == 1) startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri));
            else if (i == 2) startActivity(new Intent(Intent.ACTION_DELETE, uri));
            else if (i == 3) permissions(a);
            else copy("Paket adı", a.pkg);
        });
    }

    private void permissions(Engine.App a) {
        try {
            String[] p = getPackageManager().getPackageInfo(a.pkg, PackageManager.GET_PERMISSIONS).requestedPermissions;
            Ui.message(this, "İzinler", p == null ? "İzin istemiyor." : String.join("\n", p).replace("android.permission.", ""));
        } catch (PackageManager.NameNotFoundException e) {
            Ui.toast(this, "Uygulama bulunamadı");
        }
    }

    @Override protected void onRestart() {
        super.onRestart();
        load();
    }

    private void extract(List<String> packages) {
        String to = getIntent().getStringExtra("to");
        Ui.task(this, () -> {
            List<String> done = new ArrayList<>();
            for (String pkg : packages) done.add(Engine.extract(getApplicationContext(), pkg, new File(to)));
            return String.join("\n", done);
        }, n -> {
            if (n == null) return;
            checked.clear();
            filter();
            Ui.message(this, "APK çıkarıldı", to + "\n\n" + n);
        });
    }
}
