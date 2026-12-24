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
import android.Manifest;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.Signature;
import android.net.Uri;
import android.provider.Settings;
import android.webkit.MimeTypeMap;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.function.Consumer;

public class MainActivity extends BaseActivity {
    static final String STORAGE = "/storage/emulated/0", TRASH = STORAGE + "/.DMTrash";
    /** Resim görüntüleyicideki "Seç" kutusu aktif panelin seçimini değiştirir. */
    static Set<String> viewerSelection;

    private final Pane[] panes = new Pane[2];
    private int active;
    private TextView title, stats;
    private LinearLayout selBar, footerBar;
    private ImageView backButton, forwardButton;
    private ImageView swapButton;
    private FrameLayout root;
    private ScrollView drawer;
    private View dim;
    private PopupWindow popup;
    private final Set<String> closed = new HashSet<>();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        rikka.shizuku.Shizuku.addRequestPermissionResultListener(granted);
        SharedPreferences s = Ui.prefs(this);
        String home = s.getString("home", STORAGE);
        panes[0] = new Pane(this, state != null ? state.getString("p0", home) : start(s, 0, home));
        panes[1] = new Pane(this, state != null ? state.getString("p1", home) : start(s, 1, home));
        build();
        if (state != null && state.getBoolean("drawer")) drawer(true);
        if (!allowed()) askPermission();
        // Her açılışta lisansı GitHub'daki listeyle yeniden doğrula; durum değişirse çekmeceyi tazele.
        Premium.recheck(this, this::fillDrawer);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("p0", panes[0].path);
        out.putString("p1", panes[1].path);
        out.putBoolean("drawer", drawer.getVisibility() == View.VISIBLE);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
    }

    /** Başka bir ekrandan "bu klasörü göster" isteği (ör. Geçerli etkinlik → APK konumu). */
    static String pendingGoto;

    @Override protected void onResume() {
        super.onResume();
        LauncherIcon.follow(this);
        if (panes[0] != null) refresh();
        String extra = getIntent() == null ? null : getIntent().getStringExtra("goto");
        if (extra != null) { pendingGoto = extra; getIntent().removeExtra("goto"); }
        if (pendingGoto != null && panes[0] != null) { String g = pendingGoto; pendingGoto = null; pane().go(g); }
    }

    /** Tercihlerdeki başlangıç yolu: ev, son konum ya da sabit bir klasör. */
    private static String start(SharedPreferences s, int side, String home) {
        String set = s.getString("start" + side, "");
        if (set.equals("last")) set = s.getString("last" + side, "");
        return !set.isEmpty() && new File(set).isDirectory() ? set : home;
    }

    @Override protected void onPause() {
        super.onPause();
        if (panes[0] != null) Ui.prefs(this).edit().putString("last0", panes[0].path).putString("last1", panes[1].path).apply();
    }

    void refresh() {
        Engine.keepTime = Ui.prefs(this).getBoolean("keepTime", true);
        for (Pane p : panes) p.flashReload(null);
        status();
    }

    private boolean allowed() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void askPermission() {
        Ui.confirm(this, "İzin gerekli", "Dosyaları görebilmek için \"Tüm dosyalara erişim\" iznini ver.", "İzin ver", () -> {
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                }
            } else {
                requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
            }
        });
    }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { refresh(); }

    // ---- ana ekran ----

    private void build() {
        int on = Ui.onBar(this);
        root = new FrameLayout(this);
        LinearLayout main = Ui.column(this);

        LinearLayout header = Ui.row(this);
        header.setBackgroundColor(Ui.bar(this));
        header.setElevation(Ui.dp(this, 4));
        header.addView(Ui.button(this, R.drawable.i_menu, on, "Menü", () -> drawer(true)), Ui.dp(this, 56), Ui.dp(this, 56));
        LinearLayout mid = Ui.column(this);
        Ui.pad(mid, 4, 0, 0, 0);
        title = Ui.bold(Ui.text(this, "", 18, on));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.START);
        stats = Ui.text(this, "", 11, (on & 0x00ffffff) | 0xbb000000);
        stats.setSingleLine(true);
        mid.addView(title);
        mid.addView(stats);
        header.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(Ui.button(this, R.drawable.i_more, on, "Seçenekler", this::more), Ui.dp(this, 48), Ui.dp(this, 54));
        main.addView(header);

        LinearLayout middle = new LinearLayout(this);
        middle.addView(panes[0].frame, new LinearLayout.LayoutParams(0, -1, 1));
        View divider = new View(this);
        divider.setBackgroundColor(Ui.line(this));
        middle.addView(divider, Math.max(1, Ui.dp(this, 1)), -1);
        middle.addView(panes[1].frame, new LinearLayout.LayoutParams(0, -1, 1));
        main.addView(middle, new LinearLayout.LayoutParams(-1, 0, 1));

        selBar = Ui.row(this);
        ImageView[] picks = {
                Ui.button(this, R.drawable.i_selall, Ui.mu(this), "Tümünü seç", this::selectAll),
                Ui.button(this, R.drawable.i_invert, Ui.mu(this), "Ters seç", this::invert),
                Ui.button(this, R.drawable.g_close, Ui.mu(this), "Seçimi kaldır", () -> { pane().sel.clear(); pane().notifyDataSetChanged(); status(); }),
                Ui.button(this, R.drawable.i_range, Ui.mu(this), "Aralığı seç", this::range),
                Ui.button(this, R.drawable.i_same, Ui.mu(this), "Aynı türü seç", this::sameType)};
        for (ImageView b : picks) {
            Ui.pad(b, 0, 17, 0, 17);
            selBar.addView(b, new LinearLayout.LayoutParams(0, -1, 1));
        }
        selBar.setVisibility(View.GONE);

        View topLine = new View(this);
        topLine.setBackgroundColor(Ui.line(this));
        main.addView(topLine, -1, Math.max(1, Ui.dp(this, 1)));
        // Alt çubuktan yukarı kaydırınca yer imleri açılır.
        LinearLayout footer = new LinearLayout(this) {
            private float startY, lastY, speed;
            private long lastTime;
            private Sheet.Panel pulled;

            @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    startY = lastY = e.getRawY();
                    lastTime = e.getEventTime();
                    speed = 0;
                    pulled = null;
                } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && startY - e.getRawY() > Ui.dp(getContext(), 14)) {
                    pulled = bookmarks();
                    return true;
                }
                return false;
            }

            @Override public boolean onTouchEvent(MotionEvent e) {
                int what = e.getActionMasked();
                if (what == MotionEvent.ACTION_DOWN) onInterceptTouchEvent(e);
                else if (what == MotionEvent.ACTION_MOVE) {
                    long ms = e.getEventTime() - lastTime;
                    if (ms > 0) speed = (lastY - e.getRawY()) * 1000 / ms;
                    lastY = e.getRawY();
                    lastTime = e.getEventTime();
                    if (pulled == null) onInterceptTouchEvent(e);
                    if (pulled != null) pulled.drag(startY - e.getRawY());
                } else if (pulled != null && (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL)) {
                    pulled.release(speed);
                    pulled = null;
                }
                return true;
            }
        };
        int fc = Ui.mu(this);
        backButton = Ui.button(this, R.drawable.i_left, fc, "Geri", () -> pane().history(true));
        forwardButton = Ui.button(this, R.drawable.i_right, fc, "İleri", () -> pane().history(false));
        ImageView sync = swapButton = Ui.button(this, R.drawable.i_swap_r, fc, "Diğer paneli eşitle", () -> panes[1 - active].go(pane().path));
        sync.setOnLongClickListener(v -> { filter(); return true; });
        ImageView up = Ui.button(this, R.drawable.i_up, fc, "Üst klasör", () -> pane().up());
        up.setOnLongClickListener(v -> { jump(); return true; });
        ImageView[] buttons = {backButton, forwardButton, Ui.button(this, R.drawable.i_plus, fc, "Yeni", this::create), sync, up};
        // İkon boyları orijinaldeki gibi: her simge için ayrı iç boşluk.
        int[] inset = {18, 18, 18, 16, 17};
        for (int i = 0; i < buttons.length; i++) {
            ImageView b = buttons[i];
            Ui.pad(b, 0, inset[i], 0, inset[i]);
            footer.addView(b, new LinearLayout.LayoutParams(0, -1, 1));
        }
        int gap = Ui.prefs(this).getInt("barGap", 0);
        footer.setPadding(0, 0, 0, Ui.dp(this, gap));
        main.addView(footer, -1, Ui.dp(this, 56 + gap));
        selBar.setPadding(0, 0, 0, Ui.dp(this, gap));
        main.addView(selBar, -1, Ui.dp(this, 56 + gap));
        footerBar = footer;
        root.addView(main);

        dim = new View(this);
        dim.setBackgroundColor(0x88000000);
        dim.setVisibility(View.GONE);
        dim.setOnClickListener(v -> drawer(false));
        dim.setElevation(Ui.dp(this, 8));
        root.addView(dim);
        drawer = new ScrollView(this);
        drawer.setBackgroundColor(Ui.card(this));
        drawer.setElevation(Ui.dp(this, 12));
        drawer.setClickable(true);
        drawer.setVisibility(View.GONE);
        int width = Math.min(Ui.dp(this, 320), Math.round(getResources().getDisplayMetrics().widthPixels * 0.84f));
        root.addView(drawer, width, -1);
        setContentView(root);
        activate(panes[active]);
    }

    Pane pane() { return panes[active]; }

    void activate(Pane p) {
        active = p == panes[0] ? 0 : 1;
        panes[active].frame.setForeground(new Shadow(Ui.dp(this, 6), Ui.dark(this)));
        panes[1 - active].frame.setForeground(null);
        for (Pane x : panes) x.frame.setBackgroundColor(Ui.bg(this));
        swapButton.setImageDrawable(Ui.icon(this, active == 0 ? R.drawable.i_swap_r : R.drawable.i_swap_l, Ui.mu(this)));
        status();
    }

    void status() {
        if (title == null) return;
        Pane p = pane();
        // Arşiv içinde yalnız dosyanın adı ve içindeki yol yazılır.
        File archive = p.archive ? Engine.archiveOf(p.path) : null;
        String shown = archive == null ? p.path : archive.getName() + p.path.substring(archive.getPath().length());
        title.setText(p.isBin() ? Bin.TITLE + "/" : shown.endsWith("/") ? shown : shown + "/");
        int dirs = 0;
        for (Engine.Item i : p.items) if (i.dir) dirs++;
        String disk = "";
        try {
            File f = new File(p.path);
            while (f != null && !f.exists()) f = f.getParentFile();
            StatFs s = new StatFs(f == null ? "/" : f.getPath());
            disk = "  Disk: " + Ui.mt(s.getTotalBytes() - s.getAvailableBytes()) + "/" + Ui.mt(s.getTotalBytes());
        } catch (Exception ignored) { }
        if (p.isBin()) disk = p.bin == null ? "" : "  Boyut: " + Ui.mt(p.bin.size);
        stats.setText("Klasörler: " + dirs + "  Dosyalar: " + (p.items.size() - dirs) + (p.sel.isEmpty() ? "" : "  Seçili: " + p.sel.size()) + (archive == null ? disk : ""));
        backButton.setAlpha(p.back.isEmpty() ? 0.3f : 1f);
        forwardButton.setAlpha(p.forward.isEmpty() ? 0.3f : 1f);
        selBar.setVisibility(p.sel.isEmpty() ? View.GONE : View.VISIBLE);
        footerBar.setVisibility(p.sel.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override public void onBackPressed() {
        if (sheet != null && sheet.isOpen()) sheet.close();
        else if (drawer.getVisibility() == View.VISIBLE) drawer(false);
        else if (!pane().sel.isEmpty()) { pane().sel.clear(); pane().notifyDataSetChanged(); status(); }
        else if (!pane().back.isEmpty()) pane().history(true);
        else super.onBackPressed();
    }

    // ---- seçim ----

    private void selectAll() {
        for (Engine.Item i : pane().items) pane().sel.add(i.name);
        pane().notifyDataSetChanged();
        status();
    }

    private void invert() {
        for (Engine.Item i : pane().items) if (!pane().sel.remove(i.name)) pane().sel.add(i.name);
        pane().notifyDataSetChanged();
        status();
    }

    private void filter() {
        Pane p = pane();
        Ui.ask(this, "Filtre: metin, !metin, /regex", p.query, v -> { p.query = v; p.sel.clear(); p.arrange(); status(); });
    }

    private void jump() {
        Pane p = pane();
        Ui.ask(this, "Yola git", p.path, v -> {
            File f = new File(v);
            if (!v.startsWith("/") || !(f.exists() || Engine.archiveOf(v) != null)) Ui.toast(this, "Yol bulunamadı");
            else p.go(f.isFile() && !Engine.isArchiveName(f.getName()) ? f.getParent() : f.getPath());
        });
    }

    private Sheet.Panel sheet;

    private Sheet.Panel bookmarks() {
        sheet = Sheet.show(this, new Sheet.Source() {
            @Override public List<String> list(boolean history) { return history ? Pane.visited(MainActivity.this) : marks(); }
            @Override public void open(String path) { pane().go(path); }
            @Override public void remove(boolean history, String path) {
                List<String> x = list(history);
                x.remove(path);
                if (history) Pane.saveVisited(MainActivity.this, x); else saveMarks(x);
            }
            @Override public void clear(boolean history) {
                if (history) Pane.saveVisited(MainActivity.this, new ArrayList<>()); else saveMarks(new ArrayList<>());
            }
            @Override public void addCurrent() { mark(pane().path); }
            @Override public void save(boolean history, List<String> paths) {
                if (history) Pane.saveVisited(MainActivity.this, paths); else saveMarks(paths);
            }
        });
        return sheet;
    }

    /** Seçili dosyalarla aynı uzantıdaki tüm dosyaları seçer. */
    private void sameType() {
        Pane p = pane();
        Set<String> types = new HashSet<>();
        for (Engine.Item i : p.items) if (!i.dir && p.sel.contains(i.name)) types.add(Pane.ext(i.name));
        if (types.isEmpty()) { Ui.toast(this, "Önce bir dosya seç"); return; }
        for (Engine.Item i : p.items) if (!i.dir && types.contains(Pane.ext(i.name))) p.sel.add(i.name);
        p.notifyDataSetChanged();
        status();
    }

    private void range() {
        List<Engine.Item> l = pane().items;
        int first = -1, last = -1;
        for (int i = 0; i < l.size(); i++)
            if (pane().sel.contains(l.get(i).name)) {
                if (first < 0) first = i;
                last = i;
            }
        for (int i = first; i >= 0 && i <= last; i++) pane().sel.add(l.get(i).name);
        pane().notifyDataSetChanged();
        status();
    }

    // ---- açma ----

    void open(Pane p, Engine.Item i) {
        String e = Pane.ext(i.name);
        if (i.dir) p.go(i.path);
        else if (!p.archive && e.equals("apk")) apkDialog(p, i);
        else if (insideApk(p, i)) { }
        else if (!p.archive && e.equals("dex")) openWith(new File(i.path), null);
        else if (!p.archive && e.equals("bak")) backupFile(p, i);
        else if (!p.archive && e.equals("mtp")) Premium.run(this, "Eklenti yükleme", () -> PluginActivity.install(this, new File(i.path), this::refresh));
        else if (!p.archive && isSplitBundle(i.name)) splitSheet(i);
        else if (!p.archive && Engine.isArchiveName(i.name)) p.go(i.path);
        else if (!p.archive && !i.dir && Engine.looksZip(new File(i.path))) p.go(i.path); // uzantısı farklı ama zip içerikli (.dl/.gk vb.)
        else if (!p.archive && !i.dir && Engine.looksRar(new File(i.path))) Ui.toast(this, "RAR arşivi — henüz desteklenmiyor");
        else if (!p.archive && Tile.isImage(i.name)) view(p, i);
        else if (!p.archive && Tile.isAudio(i.name)) music(p, i);
        else if (!p.archive && e.matches("mp4|mkv|webm|3gp|pdf|docx?|xlsx?|pptx?")) external(i.path, false);
        else if (p.archive && (Tile.isImage(i.name) || Tile.isAudio(i.name) || Tile.isVideo(i.name))) previewArchived(i);
        else if (!p.archive && e.matches("html?|xhtml")) htmlChoice(p, i);
        else text(p, i);
    }

    /** HTML dosyası: Önizle / Düzenle / Tarayıcıda aç. "Hep bunu yap" seçilirse bir daha sorulmaz (Tercihler'den değişir). */
    private void htmlChoice(Pane p, Engine.Item i) {
        int remembered = Ui.prefs(this).getInt("htmlOpen", 0);
        Runnable preview = () -> startActivity(new Intent(this, PreviewActivity.class).putExtra("page", i.path).putExtra("base", i.path));
        Runnable edit = () -> text(p, i);
        Runnable browser = () -> external(i.path, false);
        if (remembered == 1) { preview.run(); return; }
        if (remembered == 2) { edit.run(); return; }
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(this);
        Ui.pad(box, 20, 18, 20, 8);
        LinearLayout head = Ui.row(this);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(Ui.icon(this, R.drawable.g_html, Ui.tx(this)));
        icon.setBackground(Ui.round(Ui.dark(this) ? 0xff3a3a3a : 0xfff1f3f4, Ui.dp(this, 14)));
        Ui.pad(icon, 12, 12, 12, 12);
        head.addView(icon, Ui.dp(this, 48), Ui.dp(this, 48));
        LinearLayout names = Ui.column(this);
        Ui.pad(names, 14, 0, 8, 0);
        TextView n = Ui.text(this, i.name, 17, Ui.tx(this));
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        names.addView(n);
        names.addView(Ui.text(this, "HTML dosyası · " + Ui.mt(i.size), 13, Ui.mu(this)));
        head.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(Ui.button(this, R.drawable.g_info_line, Ui.mu(this), "Dosya bilgisi", () -> { d.dismiss(); properties(i); }), Ui.dp(this, 40), Ui.dp(this, 40));
        box.addView(head);
        CheckBox always = new CheckBox(this);
        always.setText("Hep bunu yap");
        always.setTextColor(Ui.tx(this));
        always.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.accent(this)));
        box.addView(htmlCard(R.drawable.g_eye, "Önizle", "Uygulama içi tarayıcıda çalıştır", true, () -> {
            if (always.isChecked()) Ui.prefs(this).edit().putInt("htmlOpen", 1).apply();
            d.dismiss(); preview.run();
        }));
        box.addView(htmlCard(R.drawable.g_pen, "Düzenle", "Kod editörü · renklendirme, bul/değiştir", false, () -> {
            if (always.isChecked()) Ui.prefs(this).edit().putInt("htmlOpen", 2).apply();
            d.dismiss(); edit.run();
        }));
        box.addView(htmlCard(R.drawable.g_open_ext, "Başka uygulamada aç", "Telefondaki tarayıcı ya da başka bir uygulama", false, () -> { d.dismiss(); browser.run(); }));
        LinearLayout bottom = Ui.row(this);
        bottom.addView(always, new LinearLayout.LayoutParams(0, -2, 1));
        TextView cancel = Ui.text(this, "İPTAL", 14, Ui.accent(this));
        cancel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        Ui.pad(cancel, 16, 12, 8, 12);
        cancel.setOnClickListener(v -> d.dismiss());
        bottom.addView(cancel);
        box.addView(bottom);
        d.setContentView(box);
        d.getWindow().setBackgroundDrawableResource(Ui.dark(this) ? R.drawable.dialog_bg_rounded_dark : R.drawable.dialog_bg_rounded);
        d.show();
        d.getWindow().setLayout(Math.min(Ui.dp(this, 380), getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 24)), -2);
    }

    /** Tek renk vektör ikonlu seçenek kartı; yalnız birincil kartta ince vurgu çerçevesi. */
    private View htmlCard(int icon, String title, String sub, boolean primary, Runnable run) {
        int accent = Ui.accent(this);
        boolean dk = Ui.dark(this);
        LinearLayout c = Ui.row(this);
        c.setGravity(android.view.Gravity.CENTER_VERTICAL);
        Ui.pad(c, 16, 14, 16, 14);
        android.graphics.drawable.GradientDrawable bg = Ui.round(primary ? (accent & 0x00ffffff | (dk ? 0x26000000 : 0x14000000)) : (dk ? 0xff2e2e2e : 0xffffffff), Ui.dp(this, 14));
        if (primary) bg.setStroke(Ui.dp(this, 1.5f), accent);
        else bg.setStroke(Ui.dp(this, 1), dk ? 0xff444444 : 0xffe3e5e8);
        c.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Ui.sel(this)), bg, null));
        ImageView v = new ImageView(this);
        v.setImageDrawable(Ui.icon(this, icon, primary ? accent : Ui.tx(this)));
        c.addView(v, Ui.dp(this, 24), Ui.dp(this, 24));
        LinearLayout t = Ui.column(this);
        Ui.pad(t, 16, 0, 0, 0);
        TextView h = Ui.text(this, title, 16, Ui.tx(this));
        h.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        t.addView(h);
        t.addView(Ui.text(this, sub, 13, Ui.mu(this)));
        c.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        c.setOnClickListener(x -> run.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 10);
        c.setLayoutParams(lp);
        return c;
    }

    /**
     * Arşiv (zip/jar/apks) içindeyken resim/ses/video dosyasına dokunulduğunda, elle "Çıkart"
     * yapmaya gerek kalmadan önizleme: dosya sessizce önbelleğe (cache) tek seferlik gerçek bir
     * dosya olarak çıkarılır, sonra normal görüntüleyici/müzik/harici oynatıcı o gerçek dosyayla
     * açılır (ViewerActivity/MusicActivity/harici oynatıcılar sanal arşiv yollarını okuyamaz).
     */
    private void previewArchived(Engine.Item i) {
        if (!Premium.gate(this, "Arşiv içinden önizleme")) return;
        File archive = Engine.archiveOf(i.path);
        String rel = archive == null ? i.name : i.path.substring(archive.getPath().length());
        File dest = new File(new File(getCacheDir(), "arsiv_onizleme"),
                ((archive == null ? "" : archive.getName() + "_") + rel).replaceAll("[\\\\/]+", "_"));
        if (dest.exists() && dest.length() == i.size) { openExtractedPreview(i, dest); return; }
        Ui.task(this, () -> {
            dest.getParentFile().mkdirs();
            try (java.io.InputStream in = Engine.open(new File(i.path)); java.io.OutputStream out = new java.io.FileOutputStream(dest)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            }
            return dest;
        }, (File result) -> { if (result != null) openExtractedPreview(i, result); });
    }

    private void openExtractedPreview(Engine.Item i, File temp) {
        ArrayList<String> paths = new ArrayList<>();
        paths.add(temp.getPath());
        if (Tile.isImage(i.name))
            startActivity(new Intent(this, ViewerActivity.class).putStringArrayListExtra("paths", paths).putExtra("index", 0));
        else if (Tile.isAudio(i.name))
            startActivity(new Intent(this, MusicActivity.class).putStringArrayListExtra("paths", paths).putExtra("index", 0));
        else external(temp.getPath(), false);
    }

    /** Metin editöründe açılacak uzantılar (m3u, playlist, altyazı, kod, yapılandırma…). */
    private static final java.util.Set<String> TEXT_EXT = new java.util.HashSet<>(Arrays.asList(
            "txt", "text", "log", "ini", "conf", "cfg", "properties", "env", "csv", "tsv",
            "json", "xml", "html", "htm", "xhtml", "css", "js", "ts", "jsx", "tsx", "vue",
            "md", "markdown", "rst", "smali", "java", "kt", "kts", "c", "cc", "cpp", "h", "hpp",
            "py", "rb", "go", "rs", "lua", "php", "sh", "bash", "bat", "ps1", "pl", "sql",
            "yml", "yaml", "toml", "gradle", "pro", "cmake", "mk", "gitignore",
            "m3u", "m3u8", "pls", "srt", "vtt", "ass", "ssa", "sub", "nfo", "cue",
            "svg", "plist", "strings", "po", "lrc", "vtt", "webvtt", "dict", "list"));

    private void text(Pane p, Engine.Item i) {
        String ext = Pane.ext(i.name);
        boolean known = TEXT_EXT.contains(ext);
        // 1 MB üstü metin → düzenlenebilir sanal görüntüleyici (EditText büyük metinde boş kalıyor); altı → tam editör.
        if (known && i.size > 0) {
            if (i.size > 2 * EditorActivity.LIMIT) bigView(i.path); else edit(i.path);
            return;
        }
        Ui.task(this, () -> {
            try (java.io.InputStream in = Engine.open(new File(i.path))) {
                byte[] d = Engine.readUpTo(in, 16 * EditorActivity.LIMIT + 1);
                boolean big = d.length > 16 * EditorActivity.LIMIT;
                boolean text = known;
                if (!text) {
                    text = true;
                    for (byte b : d) if (b == 0) { text = false; break; }
                    if (text && !big) text = Arrays.equals(new String(d, StandardCharsets.UTF_8).getBytes(StandardCharsets.UTF_8), d);
                }
                if (!text) return 0;
                long size = i.size > 0 ? i.size : d.length;
                return size > 2 * EditorActivity.LIMIT ? 2 : 1; // >1MB → düzenlenebilir sanal görüntüleyici
            }
        }, code -> {
            if (code == null) return;
            if (code == 2) bigView(i.path);
            else if (code == 1) edit(i.path);
            else openWith(p, i); // bilinmeyen/ikili dosya → Hex yerine "İle aç" ekranı (MT gibi)
        });
    }

    private void bigView(String path) { startActivity(new Intent(this, BigTextActivity.class).putExtra("path", path)); }

    private void edit(String path) { startActivity(new Intent(this, EditorActivity.class).putExtra("path", path)); }

    private void mono(String title, String text) {
        MonoActivity.pending = text;
        startActivity(new Intent(this, MonoActivity.class).putExtra("title", title));
    }

    private void hex(Engine.Item i) {
        if (!Premium.gate(this, "Hex editör")) return;
        startActivity(new Intent(this, HexActivity.class).putExtra("path", i.path));
    }

    private void view(Pane p, Engine.Item i) {
        ArrayList<String> paths = new ArrayList<>();
        for (Engine.Item x : p.items) if (!x.dir && Tile.isImage(x.name)) paths.add(x.path);
        viewerSelection = p.sel;
        startActivity(new Intent(this, ViewerActivity.class).putStringArrayListExtra("paths", paths).putExtra("index", paths.indexOf(i.path)));
    }

    private void music(Pane p, Engine.Item i) {
        ArrayList<String> paths = new ArrayList<>();
        for (Engine.Item x : p.items) if (!x.dir && Tile.isAudio(x.name)) paths.add(x.path);
        startActivity(new Intent(this, MusicActivity.class).putStringArrayListExtra("paths", paths).putExtra("index", paths.indexOf(i.path)));
    }

    private void external(String path, boolean share) {
        try {
            String ext = Pane.ext(path);
            String type = ext.equals("apk") ? "application/vnd.android.package-archive" : MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (type == null) type = "*/*";
            Uri uri = FileShare.share(new File(path));
            Intent i = share ? new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
                    : new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(share ? Intent.createChooser(i, "Paylaş") : i);
        } catch (Exception e) {
            Ui.toast(this, "Açacak uygulama bulunamadı");
        }
    }

    private static int parseInt(String s) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return 0; }
    }

    private void apkDialog(Pane p, Engine.Item item) {
        PackageManager pm = getPackageManager();
        Ui.task(this, () -> {
            File file = new File(item.path);
            // İmza doğrulamalı okuma: geçerli imza yoksa null döner.
            PackageInfo signed = pm.getPackageArchiveInfo(item.path, PackageManager.GET_SIGNING_CERTIFICATES);
            // Doğrulama başarısızsa bile ikon/etiket/sürüm için imzasız (doğrulamasız) okuma.
            PackageInfo info = signed != null ? signed : pm.getPackageArchiveInfo(item.path, PackageManager.GET_META_DATA);
            boolean sigFailed = signed == null;
            String label, pkg, verName, verCode, tsdk, msdk, sha = "", schemes;
            Drawable ic;
            if (info != null && info.applicationInfo != null) {
                info.applicationInfo.sourceDir = item.path;
                info.applicationInfo.publicSourceDir = item.path;
                label = String.valueOf(info.applicationInfo.loadLabel(pm));   // gerçek uygulama adı
                ic = info.applicationInfo.loadIcon(pm);                        // gerçek uygulama ikonu (imzasızda da çalışır)
                pkg = info.packageName;
                verName = String.valueOf(info.versionName);
                verCode = String.valueOf(info.getLongVersionCode());
                tsdk = ApkInfo.android(info.applicationInfo.targetSdkVersion);
                msdk = ApkInfo.android(info.applicationInfo.minSdkVersion);
                if (!sigFailed && info.signingInfo != null) {
                    Signature[] sigs = info.signingInfo.getApkContentsSigners();
                    if (sigs != null && sigs.length > 0)
                        sha = Engine.hex(MessageDigest.getInstance("SHA-256").digest(sigs[0].toByteArray()));
                }
            } else {
                // Çözümlenemeyen APK: manifest'ten oku (ARSCLib), yine de göster.
                String[] b = ApkInfo.basic(file);
                if (b == null) throw new java.io.IOException("APK okunamadı");
                pkg = b[0]; verName = b[1]; verCode = b[2];
                msdk = ApkInfo.android(parseInt(b[3])); tsdk = ApkInfo.android(parseInt(b[4])); label = b[5];
                ic = pm.getDefaultActivityIcon();
                sigFailed = true;
            }
            if (sigFailed) {
                // İmza blokları var ama doğrulanmıyor → "Doğrulama başarısız"; hiç blok yoksa → "İmzasız".
                String sc = ApkInfo.schemes(file);
                schemes = (sc != null && !sc.equals("İmzasız") && !sc.equals("Okunamadı")) ? "Doğrulama başarısız" : "İmzasız";
            } else {
                schemes = ApkInfo.schemes(file);
            }
            Object[] r = {label, verName, pkg, verCode, tsdk, msdk, schemes, ApkInfo.protection(file), ic, sha, sigFailed};
            return r;
        }, r -> {
            if (r == null) return;
            String label = (String) r[0], verName = (String) r[1], pkg = (String) r[2], verCode = (String) r[3];
            String tsdk = (String) r[4], msdk = (String) r[5], schemes = (String) r[6], protection = (String) r[7];
            Drawable ic = (Drawable) r[8]; String sha = (String) r[9]; boolean sigFailed = (Boolean) r[10];
            LinearLayout box = Ui.column(this);
            LinearLayout head = Ui.row(this);
            Ui.pad(head, 12, 15, 15, 9);
            ImageView icon = new ImageView(this);
            icon.setImageDrawable(ic);
            Ui.ripple(icon);
            icon.setOnClickListener(v -> iconExtract(new File(item.path), label, ic));   // simgeye dokun → çıkar
            head.addView(icon, Ui.dp(this, 48), Ui.dp(this, 48));
            LinearLayout names = Ui.column(this);
            Ui.pad(names, 10, 0, 0, 0);
            TextView title = Ui.text(this, label, 20, Ui.tx(this));
            title.setOnClickListener(v -> copy("Uygulama adı", label));
            names.addView(title);
            TextView version = Ui.text(this, verName, 13, Ui.mu(this));
            version.setOnClickListener(v -> copy("Sürüm", verName));
            names.addView(version);
            head.addView(names);
            box.addView(head);
            String[] rows = {"Paket ismi", pkg, "Sürüm kodu", verCode,
                    "Dosya boyutu", Ui.mt(item.size), "İmzalandı", schemes, "Koruma", protection,
                    "Hedef SDK", tsdk, "Minimum SDK", msdk};
            for (int i = 0; i < rows.length; i += 2) {
                String key = rows[i], value = rows[i + 1];
                LinearLayout line = Ui.row(this);
                Ui.pad(line, 15, 1, 15, 1);
                Ui.ripple(line);
                line.addView(Ui.text(this, key, 16, Ui.tx(this)), Ui.dp(this, 117), -2);
                boolean red = key.equals("İmzalandı") && sigFailed;
                TextView v = Ui.text(this, value, 16, red ? 0xFFE53935 : Ui.mu(this));
                v.setSingleLine(true);
                v.setEllipsize(android.text.TextUtils.TruncateAt.END);
                line.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
                if (key.equals("İmzalandı")) {
                    // İmzaya dokununca ayrıntılar (SHA-256 dahil) açılır, uzun basınca SHA-256 kopyalanır.
                    line.setOnClickListener(x -> SignInfo.open(this, new File(item.path)));
                    line.setOnLongClickListener(x -> { copy("İmza (SHA-256)", sha); return true; });
                } else line.setOnClickListener(x -> copy(key, value));
                box.addView(line);
            }
            ScrollView scroll = new ScrollView(this);
            scroll.addView(box);
            new AlertDialog.Builder(this).setView(scroll)
                    .setNeutralButton("İşlev", (d, w) -> apkActions(p, item))
                    .setNegativeButton("Göster", (d, w) -> p.go(item.path))
                    .setPositiveButton("Kur", (d, w) -> external(item.path, false)).show();
        });
    }

    private void copy(String what, String value) {
        getSystemService(android.content.ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText(what, value));
        Ui.toast(this, what + " kopyalandı");
    }

    /** APK bilgi penceresinde simgeye dokununca: üstte simge + ZIP/PNG/WEBP çıkarma seçenekleri (MT gibi). */
    private void iconExtract(File apk, String label, Drawable icon) {
        LinearLayout box = Ui.column(this);
        LinearLayout head = Ui.row(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(head, 22, 18, 20, 6);
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(icon);
        head.addView(iv, Ui.dp(this, 44), Ui.dp(this, 44));
        TextView t = Ui.text(this, "APK Simgesini Çıkar", 19, Ui.tx(this));
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        Ui.pad(t, 12, 0, 0, 0);
        head.addView(t);
        box.addView(head);
        String[] opts = {"PNG olarak çıkar", "WEBP olarak çıkar", "ZIP olarak çıkar (tüm yoğunluklar)"};
        int[] drw = {R.drawable.i_image, R.drawable.i_image, R.drawable.g_download};
        AlertDialog[] dh = new AlertDialog[1];
        for (int i = 0; i < opts.length; i++) {
            final int k = i;
            LinearLayout row = Ui.row(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            Ui.pad(row, 22, 15, 22, 15);
            Ui.ripple(row);
            ImageView ri = new ImageView(this);
            ri.setImageDrawable(Ui.icon(this, drw[k], Ui.themeTint(this)));
            LinearLayout.LayoutParams rip = new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22));
            rip.rightMargin = Ui.dp(this, 16);
            row.addView(ri, rip);
            row.addView(Ui.text(this, opts[k], 16, Ui.tx(this)));
            row.setOnClickListener(v -> { if (dh[0] != null) dh[0].dismiss(); iconExtractDo(apk, label, icon, k); });
            box.addView(row);
        }
        dh[0] = new AlertDialog.Builder(this).setView(box).setNegativeButton("İptal", null).show();
    }

    private void iconExtractDo(File apk, String label, Drawable icon, int kind) {
        Ui.task(this, () -> {
            File dir = new File(android.os.Environment.getExternalStorageDirectory(), "DMManager/Icons");
            dir.mkdirs();
            String base = (label == null || label.trim().isEmpty() ? apk.getName().replaceAll("(?i)\\.apk$", "") : label.trim()).replaceAll("[^\\w .\\-]", "_");
            if (kind == 2) {
                File out = Engine.unique(dir, base + "_simgeler.zip");
                zipIcons(apk, out, icon, base);
                return out;
            }
            android.graphics.Bitmap bm = drawToBitmap(icon, 512);
            File out = Engine.unique(dir, base + (kind == 0 ? ".png" : ".webp"));
            try (java.io.FileOutputStream os = new java.io.FileOutputStream(out)) {
                bm.compress(kind == 0 ? android.graphics.Bitmap.CompressFormat.PNG : android.graphics.Bitmap.CompressFormat.WEBP, 100, os);
            }
            return out;
        }, out -> {
            if (out == null) return;
            Ui.toast(this, out.getName() + " · DMManager/Icons");
            try {
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND)
                        .setType(out.getName().endsWith(".zip") ? "application/zip" : "image/*")
                        .putExtra(Intent.EXTRA_STREAM, FileShare.share(out))
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Paylaş"));
            } catch (Exception ignored) { }
        });
    }

    private static android.graphics.Bitmap drawToBitmap(Drawable d, int size) {
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(b);
        d.setBounds(0, 0, size, size);
        d.draw(c);
        return b;
    }

    /** APK içindeki launcher simge dosyalarını (tüm yoğunluklar) bir zip'e çıkarır; bulunamazsa PNG koyar. */
    private static int zipIcons(File apk, File out, Drawable icon, String base) throws Exception {
        int n = 0;
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(apk);
             java.util.zip.ZipOutputStream zo = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(out))) {
            java.util.Enumeration<? extends java.util.zip.ZipEntry> e = z.entries();
            byte[] buf = new byte[1 << 15];
            while (e.hasMoreElements()) {
                java.util.zip.ZipEntry en = e.nextElement();
                String nm = en.getName().toLowerCase(java.util.Locale.ROOT);
                if (en.isDirectory() || !nm.startsWith("res/")) continue;
                boolean isIcon = nm.contains("launcher") || nm.contains("appicon") || nm.contains("app_icon") || nm.contains("ic_icon");
                if (!isIcon || !(nm.endsWith(".png") || nm.endsWith(".webp") || nm.endsWith(".xml"))) continue;
                zo.putNextEntry(new java.util.zip.ZipEntry(en.getName()));
                try (java.io.InputStream in = z.getInputStream(en)) { int r; while ((r = in.read(buf)) > 0) zo.write(buf, 0, r); }
                zo.closeEntry();
                n++;
            }
            if (n == 0) {
                zo.putNextEntry(new java.util.zip.ZipEntry(base + ".png"));
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                drawToBitmap(icon, 512).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bo);
                zo.write(bo.toByteArray());
                zo.closeEntry();
                n = 1;
            }
        }
        return n;
    }

    /** İki APK aynı anahtarla mı imzalı — güncelleme uyumunu gösterir. */
    private void signatureCompare(File a, File b) {
        Ui.task(this, () -> new String[]{signerSha(a), signerSha(b)}, r -> {
            if (r == null) return;
            String sa = r[0], sb = r[1];
            boolean same = sa != null && sa.equals(sb);
            String msg = (same
                    ? "✓ AYNI imza — biri diğerinin üstüne güncelleme olarak kurulabilir (veri silinmez)."
                    : "✗ FARKLI imza — üstüne kurulmaz; önce kaldırmak gerekir (veri silinir).")
                    + "\n\n" + a.getName() + ":\n" + (sa == null ? "imzasız / okunamadı" : sa)
                    + "\n\n" + b.getName() + ":\n" + (sb == null ? "imzasız / okunamadı" : sb);
            Ui.message(this, "İmza karşılaştır", msg);
        });
    }

    private String signerSha(File apk) {
        try {
            PackageManager pm = getPackageManager();
            Signature sig = null;
            PackageInfo info = pm.getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNING_CERTIFICATES);
            if (info != null && info.signingInfo != null) {
                Signature[] s = info.signingInfo.getApkContentsSigners();
                if (s != null && s.length > 0) sig = s[0];
            }
            if (sig == null) {
                PackageInfo i2 = pm.getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNATURES);
                if (i2 != null && i2.signatures != null && i2.signatures.length > 0) sig = i2.signatures[0];
            }
            if (sig != null) return Engine.hex(MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()));
        } catch (Exception ignored) { }
        return null;
    }

    private boolean allApks(Pane p, List<String> names) {
        if (names.isEmpty()) return false;
        for (String n : names) if (!Pane.ext(n).equals("apk")) return false;
        return true;
    }

    /** Seçili APK'ları aynı anahtarla toplu imzalar (her biri yanına -imzali.apk). */
    private void batchSign(List<File> apks) {
        if (!Premium.gate(this, "Toplu imzala")) return;
        File[] fs = Keys.dir().listFiles();
        List<File> ks = new ArrayList<>();
        if (fs != null) for (File f : fs) {
            String n = f.getName().toLowerCase(java.util.Locale.ROOT);
            if (f.isFile() && (n.endsWith(".jks") || n.endsWith(".bks") || n.endsWith(".keystore") || n.endsWith(".p12") || n.endsWith(".pfx"))) ks.add(f);
        }
        if (ks.isEmpty()) { Ui.message(this, "Toplu imzala", "Önce menü → İmza Anahtarı'ndan bir anahtar üret ya da içe aktar."); return; }
        List<String> labels = new ArrayList<>();
        for (File k : ks) labels.add(k.getName());
        Ui.list(this, apks.size() + " APK imzala — anahtar seç", labels, i -> {
            File key = ks.get(i);
            EditText e = Ui.field(this, "", "Keystore parolası");
            e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            new AlertDialog.Builder(this).setTitle("Keystore parolası").setView(Ui.boxed(this, e))
                    .setNegativeButton("İptal", null)
                    .setPositiveButton("İmzala", (d, w) -> {
                        String pass = e.getText().toString();
                        Ui.task(this, () -> {
                            Signer.Key sk;
                            try { sk = Signer.keystore(key, pass.toCharArray()); }
                            catch (Exception ex) { return new Object[]{-1, Ui.error(ex), null}; }
                            int ok = 0;
                            List<String> fail = new ArrayList<>();
                            for (File apk : apks) {
                                try {
                                    File out = Engine.unique(apk.getParentFile(), apk.getName().replaceAll("(?i)\\.apk$", "") + "-imzali.apk");
                                    Signer.sign(apk, out, sk, true, true, true);
                                    ok++;
                                } catch (Exception ex) { fail.add(apk.getName()); }
                            }
                            return new Object[]{ok, null, fail};
                        }, r -> {
                            if (r == null) return;
                            int first = (int) r[0];
                            if (first == -1) { Ui.message(this, "Toplu imzala", "Keystore açılamadı: " + r[1]); return; }
                            refresh();
                            @SuppressWarnings("unchecked") List<String> fail = (List<String>) r[2];
                            Ui.message(this, "Toplu imzala", first + " / " + apks.size() + " APK imzalandı (-imzali.apk)."
                                    + (fail.isEmpty() ? "" : "\n\nBaşarısız:\n" + String.join("\n", fail)));
                        });
                    }).show();
        });
    }

    private static boolean isSplitBundle(String name) {
        String e = Pane.ext(name);
        return e.equals("xapk") || e.equals("apks") || e.equals("apkm");
    }

    private static String splitKind(String name) {
        String n = name.toLowerCase(java.util.Locale.ROOT);
        if (n.equals("base.apk")) return "base";
        int c = n.indexOf("config.");
        if (c >= 0) {
            String suf = n.substring(c + 7).replace(".apk", "");
            if (suf.matches("arm64_v8a|armeabi.*|x86.*|mips.*")) return "abi";
            if (suf.matches(".*(ldpi|mdpi|hdpi|xhdpi|xxhdpi|xxxhdpi|tvdpi|nodpi).*")) return "dpi";
            if (suf.matches("[a-z]{2,3}")) return "dil";
            return "config";
        }
        return "parça";
    }

    /** Split APK paketini (.xapk/.apks/.apkm) açar: parçaları çıkarır, seçtir, kur ya da birleştir. */
    private void splitSheet(Engine.Item item) {
        if (!Premium.gate(this, "Split APK")) return;
        Ui.task(this, () -> {
            File dir = new File(getCacheDir(), "split_" + System.currentTimeMillis());
            dir.mkdirs();
            List<File> apks = new ArrayList<>();
            try (java.util.zip.ZipInputStream zin = new java.util.zip.ZipInputStream(
                    new java.io.BufferedInputStream(new java.io.FileInputStream(item.path)))) {
                java.util.zip.ZipEntry e;
                byte[] buf = new byte[1 << 16];
                while ((e = zin.getNextEntry()) != null) {
                    if (e.isDirectory()) continue;
                    String nm = e.getName();
                    if (!nm.toLowerCase(java.util.Locale.ROOT).endsWith(".apk")) continue;
                    File o = new File(dir, nm.substring(nm.lastIndexOf('/') + 1));
                    try (java.io.OutputStream os = new java.io.FileOutputStream(o)) {
                        int n;
                        while ((n = zin.read(buf)) > 0) os.write(buf, 0, n);
                    }
                    apks.add(o);
                }
            }
            return apks;
        }, apks -> {
            if (apks == null) return;
            if (apks.isEmpty()) { Ui.toast(this, "İçinde .apk parçası bulunamadı"); return; }
            showSplitPicker(item, apks);
        });
    }

    private void showSplitPicker(Engine.Item item, List<File> apks) {
        boolean dk = Ui.dark(this);
        LinearLayout box = Ui.column(this);
        Ui.pad(box, 18, 8, 18, 4);
        final List<android.widget.CheckBox> boxes = new ArrayList<>();
        for (File f : apks) {
            LinearLayout r = Ui.row(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            Ui.pad(r, 2, 6, 2, 6);
            android.widget.CheckBox cb = new android.widget.CheckBox(this);
            cb.setChecked(true);
            boxes.add(cb);
            r.addView(cb);
            LinearLayout col = Ui.column(this);
            Ui.pad(col, 8, 0, 8, 0);
            TextView nm = Ui.text(this, f.getName(), 14, Ui.tx(this));
            nm.setTypeface(Typeface.MONOSPACE);
            nm.setSingleLine(true);
            nm.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            col.addView(nm);
            col.addView(Ui.text(this, splitKind(f.getName()) + " · " + Ui.mt(f.length()), 12, Ui.mu(this)));
            r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            r.setOnClickListener(x -> cb.setChecked(!cb.isChecked()));
            box.addView(r);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        AlertDialog d = new AlertDialog.Builder(this).setTitle("Split APK (" + apks.size() + " parça)").setView(sv)
                .setNeutralButton("Tek APK'ya birleştir", null)
                .setNegativeButton("İptal", null)
                .setPositiveButton("Kur", null).create();
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> {
            List<File> sel = selectedApks(apks, boxes);
            if (sel.isEmpty()) { Ui.toast(this, "En az bir parça seç"); return; }
            d.dismiss();
            Installer.install(this, sel);
        });
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(x -> {
            List<File> sel = selectedApks(apks, boxes);
            if (sel.size() < 2) { Ui.toast(this, "Birleştirmek için en az 2 parça seç"); return; }
            d.dismiss();
            Ui.task(this, () -> {
                File out = Engine.unique(new File(item.path).getParentFile(),
                        item.name.replaceAll("(?i)\\.(xapk|apks|apkm)$", "") + "_merged.apk");
                ApkEdit.mergeSplits(sel, out);
                return out;
            }, out -> {
                if (out == null) return;
                refresh();
                Ui.message(this, "Birleştirildi", out.getName() + "\n\nKurulabilmesi için imzalanmalı. Dil/yerel ayar parçaları tam birleşmeyebilir.");
                SignDialog.offer(this, out);
            });
        });
    }

    private static List<File> selectedApks(List<File> apks, List<android.widget.CheckBox> boxes) {
        List<File> sel = new ArrayList<>();
        for (int i = 0; i < apks.size(); i++) if (boxes.get(i).isChecked()) sel.add(apks.get(i));
        return sel;
    }

    /** Ham açılmış APK klasöründen (smali klasörleri + binary kaynaklar) APK derler. */
    private void buildProjectDialog(File dir) {
        if (!Premium.gate(this, "Projeden APK derle")) return;
        int kind = ApkEdit.projectKind(dir);
        if (kind == 1) {
            Ui.message(this, "Projeden APK derle",
                    "Bu klasörde AndroidManifest.xml yok.\n\nHam açılmış bir APK klasörü seç: binary AndroidManifest.xml + resources.arsc + smali*/ klasörleri içermeli.");
            return;
        }
        if (kind == 2) {
            Ui.message(this, "Projeden APK derle",
                    "Bu bir apktool (kaynak res) projesi gibi görünüyor.\n\nCihazda kaynak res → resources.arsc derleme (aapt) desteklenmiyor. Ham açılmış APK klasörü (binary manifest + resources.arsc) + düzenlediğin smali*/ klasörleri gerekir.");
            return;
        }
        Ui.confirm(this, "Projeden APK derle",
                "smali*/ klasörleri dex'e derlenip mevcut binary kaynaklarla (manifest, resources.arsc, res, assets, lib) paketlenecek, sonra imzalanacak.", "Derle", () ->
                Ui.task(this, () -> {
                    File out = Engine.unique(dir.getParentFile(), dir.getName() + ".apk");
                    ApkEdit.buildProject(dir, 34, out);
                    return out;
                }, out -> {
                    if (out == null) return;
                    refresh();
                    Ui.message(this, "Derlendi", out.getName() + "\n\nKurulabilmesi için imzalanmalı.");
                    SignDialog.offer(this, out);
                }));
    }

    private void apkActions(Pane p, Engine.Item item) {
        // Ücretsiz: İmzayı doğrula, Arşiv olarak aç. Diğer tüm APK araçları Premium.
        String[] names = {"Klonla / Düzenle", "APK imzala", "İmzayı doğrula", "Arşiv olarak aç",
                "Manifest düzenle", "Metinleri düzenle (ARSC)", "DEX düzenle (smali)",
                "Dex Anti-Karıştırma (ad çözme)", "Xml Toplu Değiştirme", "Doküman sağlayıcı yerleştir",
                "HTML şifrele (AES)", "APK bilgisi"};
        String[] subs = {"paket adını değiştir", "yeniden imzala", "sertifika bilgisi", "zip gibi gez",
                "AndroidManifest", "resources.arsc", "smali düzenle", "ad çözümleme",
                "xml ara-değiştir", "FileProvider ekle", "assets html", "paket & sürüm"};
        int[] icons = {R.drawable.g_copy, R.drawable.i_key, R.drawable.g_done, R.drawable.i_zip,
                R.drawable.g_info_line, R.drawable.g_str, R.drawable.g_code, R.drawable.v_shuffle,
                R.drawable.e_replace, R.drawable.g_inject, R.drawable.g_html, R.drawable.i_info};
        int[] colors = {0xFF7C6FE0, 0xFF1FA98C, 0xFF4CAF6E, 0xFFE0952A, 0xFF3B8ADD, 0xFFE2693C,
                0xFF3B8ADD, 0xFF7C6FE0, 0xFFE0952A, 0xFF1FA98C, 0xFFE2693C, 0xFF3B8ADD};
        File apk = new File(item.path);
        Ui.cardList(this, "İşlev", names, subs, icons, colors, null, k -> {
            if (k == 2) { Ui.task(this, () -> Signer.verify(apk), r -> { if (r != null) Ui.message(this, "İmza", r); }); return; }
            if (k == 3) { p.go(item.path); return; }
            if (k == 11) { apkDialog(p, item); return; }
            if (!Premium.gate(this, names[k])) return;
            if (k == 0) QuickEdit.start(this, apk, this::refresh);
            else if (k == 1) sign(item.path);
            else if (k == 4) editManifest(apk);
            else if (k == 5) strings(apk);
            else if (k == 6) openWith(apk, "classes.dex");
            else if (k == 7) deobfuscate(apk);
            else if (k == 8) xmlBatchReplace(apk);
            else if (k == 9) addProvider(apk);
            else if (k == 10) htmlEncrypt(apk);
        });
    }

    /** APK içinde gezerken manifest, ikili XML ve ARSC dosyaları okunur hâlde açılır. */
    private boolean insideApk(Pane p, Engine.Item i) {
        File archive = p.archive ? Engine.archiveOf(i.path) : null;
        if (archive == null) return false;
        String entry = i.path.substring(archive.getPath().length() + 1);
        // Dex her arşivde (apk/apks/cs3/zip/dl …) doğrudan Dex editöründe açılır.
        if (Pane.ext(entry).equals("dex")) { openWith(archive, entry); return true; }
        // Aşağıdakiler yalnızca APK için anlamlı.
        if (!Pane.ext(archive.getName()).equals("apk")) return false;
        if (entry.equals("resources.arsc")) strings(archive);
        else if (entry.equals("AndroidManifest.xml")) editManifest(archive);
        else if (Pane.ext(entry).equals("xml") && entry.startsWith("res/"))
            xmlOpen(archive, entry, i.name);
        else return false;
        return true;
    }

    /** APK içi res/*.xml için "İle aç" menüsü: metin / resim / Xml2Svg / Xml2Png. */
    private void xmlOpen(File archive, String entry, String name) {
        Ui.list(this, "İle aç", Arrays.asList("Geri derleme (düzenle)", "Resmi görüntüle", "Xml2Svg", "Xml2Png", "İkonu değiştir"), k -> {
            if (k == 0) editXml(archive, entry);
            else if (k == 1) xmlImage(archive, entry, name);
            else if (k == 2) xmlExport(archive, entry, name, 0);
            else if (k == 3) Ui.ask(this, "Boyut (px)", "192", sz -> {
                int size;
                try { size = Integer.parseInt(sz.trim()); } catch (Exception e) { size = 192; }
                xmlExport(archive, entry, name, size < 1 ? 192 : size);
            });
            else replaceIcon(archive, entry);
        });
    }

    /** APK içi bir PNG/WEBP ikonunu MDI kütüphanesinden seçilen ikonla (aynı boyutta PNG) değiştirir. */
    private void replacePng(File apk, String entry) {
        IconLibActivity.picker = mdi -> {
            String d = IconLib.pathData(mdi);
            if (d == null) { Ui.toast(this, "İkon bulunamadı"); return; }
            Ui.task(this, () -> {
                int size = 192;
                try (java.io.InputStream in = Engine.open(new File(apk.getPath() + "/" + entry))) {
                    byte[] ob = Engine.readUpTo(in, 8 * 1024 * 1024);
                    android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    android.graphics.BitmapFactory.decodeByteArray(ob, 0, ob.length, o);
                    if (o.outWidth > 0) size = Math.max(o.outWidth, o.outHeight);
                } catch (Exception ignored) { }
                android.graphics.Bitmap bmp = IconLib.render(d, size, 0xff000000);
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bos);
                return ApkEdit.replaceInPlace(apk, entry, bos.toByteArray());
            }, out -> {
                if (out == null) { Ui.toast(this, "Değiştirilemedi"); return; }
                Ui.toast(this, "İkon değiştirildi: " + new File(entry).getName());
                refresh();
                SignDialog.offer(this, out);
            });
        };
        startActivity(new Intent(this, IconLibActivity.class));
    }

    /** APK içi vektör XML'ini MDI kütüphanesinden seçilen ikonla değiştirir (yeni APK üretir, imza önerir). */
    private void replaceIcon(File apk, String entry) {
        IconLibActivity.picker = mdi -> {
            String d = IconLib.pathData(mdi);
            if (d == null) { Ui.toast(this, "İkon bulunamadı"); return; }
            Ui.task(this, () -> {
                // Orijinal vektörün <vector ...> başlığını koru (ARSCLib'in beklediği ad alanı),
                // gövdeyi tek path ile değiştir, viewport'u 24'e sabitle.
                String orig = ApkEdit.xml(apk, entry);
                int gt = orig.indexOf('>');
                if (gt < 0 || !orig.contains("<vector")) return null;
                String head = orig.substring(0, gt + 1)
                        .replaceAll("viewportWidth=\"[^\"]*\"", "viewportWidth=\"24\"")
                        .replaceAll("viewportHeight=\"[^\"]*\"", "viewportHeight=\"24\"");
                String newXml = head + "\n  <path android:fillColor=\"#FF000000\" android:pathData=\""
                        + d + "\"/>\n</vector>";
                return ApkEdit.inPlace(apk, tmp -> ApkEdit.saveXml(apk, entry, newXml, tmp));
            }, out -> {
                if (out == null) { Ui.toast(this, "Değiştirilemedi (vektör değil)"); return; }
                Ui.toast(this, "İkon değiştirildi: " + new File(entry).getName());
                refresh();
                SignDialog.offer(this, out);
            });
        };
        startActivity(new Intent(this, IconLibActivity.class));
    }

    /** APK içi res XML'ini gerçek editörde (düzenlenebilir, kaydeder) açar. */
    private void editXml(File apk, String entry) {
        Ui.task(this, () -> {
            File dir = new File(getCacheDir(), "resxml");
            dir.mkdirs();
            File out = new File(dir, new File(entry).getName());
            Engine.write(out, ApkEdit.xml(apk, entry), false);
            return out;
        }, out -> {
            if (out != null) startActivity(new Intent(this, EditorActivity.class)
                    .putExtra("path", out.getPath()).putExtra("apk", apk.getPath()).putExtra("entry", entry));
        });
    }

    /** Vektörü düz kırık-beyaz zemine oturtur (beyaz ikon da görünür, dama yok). */
    private android.graphics.Bitmap onBoard(android.graphics.Bitmap v, int pad) {
        int w = v.getWidth() + pad * 2, h = v.getHeight() + pad * 2;
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(b);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xffe9e4d8);                 // kırık beyaz
        float r = Ui.dp(this, 16);
        cv.drawRoundRect(0, 0, w, h, r, r, p);
        cv.drawBitmap(v, pad, pad, null);
        return b;
    }

    private void xmlImage(File archive, String entry, String name) {
        Ui.task(this, () -> {
            String xml = ApkEdit.xml(archive, entry);
            if (!Vec.parse(xml).ok()) return null;
            return onBoard(Vec.renderXml(xml, Ui.dp(this, 180), 0), Ui.dp(this, 18));
        }, bmp -> {
            if (bmp == null) { Ui.toast(this, "Vektör değil"); return; }
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(bmp);
            iv.setAdjustViewBounds(true);
            int pad = Ui.dp(this, 24);
            iv.setPadding(pad, pad, pad, pad);
            new AlertDialog.Builder(this).setTitle(name).setView(iv).setPositiveButton("Kapat", null).show();
        });
    }

    /** size==0 ise SVG, değilse PNG olarak DMManager/Icons altına yazar. */
    private void xmlExport(File archive, String entry, String name, int size) {
        Ui.task(this, () -> {
            String xml = ApkEdit.xml(archive, entry);
            Vec.Vector v = Vec.parse(xml);
            if (!v.ok()) return null;
            File dir = new File(android.os.Environment.getExternalStorageDirectory(), "DMManager/Icons");
            dir.mkdirs();
            if (size == 0) {
                File f = Engine.unique(dir, base(name) + ".svg");
                Engine.write(f, Vec.toSvg(v), false);
                return f;
            }
            android.graphics.Bitmap b = Vec.renderXml(xml, size, 0);
            File f = Engine.unique(dir, base(name) + ".png");
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) {
                b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o);
            }
            return f;
        }, f -> { if (f == null) Ui.toast(this, "Vektör değil"); else Ui.message(this, "Kaydedildi", f.getAbsolutePath()); });
    }

    private static String base(String n) {
        int d = n.lastIndexOf('.');
        return (d > 0 ? n.substring(0, d) : n).replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private void editManifest(File apk) {
        Ui.task(this, () -> {
            File dir = new File(getCacheDir(), "manifest");
            dir.mkdirs();
            File out = new File(dir, "AndroidManifest.xml");
            Engine.write(out, ApkEdit.manifest(apk), false);
            return out;
        }, out -> {
            if (out != null) startActivity(new Intent(this, EditorActivity.class)
                    .putExtra("path", out.getPath()).putExtra("apk", apk.getPath()));
        });
    }

    /** "İle aç…" penceresi: dex dosyasıyla yapılabilecek işler. */
    private void openWith(File source, String entry) {
        String[] tools = {"Dex Editör plus", "Dex Editör", "Dex dosyasını onarın", "Dex mülkiyeti", "Dex2Jar", "Dex2Smali",
                "Dex dizelerinin şifresini çöz", "Çeviri modu"};
        new AlertDialog.Builder(this).setTitle("İle aç…").setSingleChoiceItems(tools, -1, (d, k) -> {
            d.dismiss();
            if (k <= 1) multiDex(source, entry, tools[k]);
            else if (k == 2) Ui.task(this, () -> DexTools.repair(source, entry), out -> {
                if (out == null) return;
                refresh();
                Ui.message(this, "Dex onarıldı", out.getPath());
            });
            else if (k == 3) Ui.task(this, () -> DexTools.info(source, entry), s -> { if (s != null) Ui.message(this, "Dex mülkiyeti", s); });
            else if (k == 5) Ui.task(this, () -> DexTools.toSmali(source, entry), s -> {
                if (s == null) return;
                refresh();
                Ui.message(this, "Dex2Smali", s);
            });
            else Ui.toast(this, "Bu henüz yok");
        }).show();
    }

    private void multiDex(File source, String entry, String title) {
        if (entry == null) { dex(source, null, title); return; }
        Ui.task(this, () -> DexEdit.names(source), names -> {
            if (names == null) return;
            if (names.size() < 2) { dex(source, null, title); return; }
            String[] labels = names.toArray(new String[0]);
            boolean[] on = new boolean[labels.length];
            on[Math.max(0, names.indexOf(entry))] = true;
            AlertDialog d = new AlertDialog.Builder(this).setTitle("MultiDex")
                    .setMultiChoiceItems(labels, on, (x, i, c) -> on[i] = c)
                    .setNeutralButton("Hepsini seç", null)
                    .setNegativeButton("İptal", null)
                    .setPositiveButton("Tamam", (x, w) -> {
                        ArrayList<String> pick = new ArrayList<>();
                        for (int i = 0; i < labels.length; i++) if (on[i]) pick.add(labels[i]);
                        if (!pick.isEmpty()) dex(source, pick, title);
                    }).show();
            // Bu düğme pencereyi kapatmaz.
            d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                for (int i = 0; i < on.length; i++) {
                    on[i] = true;
                    d.getListView().setItemChecked(i, true);
                }
            });
        });
    }

    private void dex(File source, ArrayList<String> pick, String title) {
        if (!Premium.gate(this, "DEX düzenle (smali)")) return;
        startActivity(new Intent(this, DexActivity.class).putExtra("source", source.getPath()).putStringArrayListExtra("dexes", pick).putExtra("title", title));
    }

    private void strings(File apk) {
        if (!Premium.gate(this, "Metinleri düzenle (ARSC)")) return;
        new AlertDialog.Builder(this).setTitle("İle aç…").setSingleChoiceItems(ArscActivity.MODES, -1, (d, k) -> {
            d.dismiss();
            startActivity(new Intent(this, ArscActivity.class).putExtra("apk", apk.getPath()).putExtra("mode", ArscActivity.KEYS[k]));
        }).show();
    }

    private void sign(String path) {
        if (!Premium.gate(this, "APK imzala")) return;
        SignDialog.open(this, new File(path), this::refresh);
    }

    // ---- APK araçları ----

    private void deobfuscate(File apk) {
        Ui.confirm(this, "Dex Anti-Karıştırma",
                "Kısa, anlamsız paket ve sınıf adları (a.b.C gibi) okunur adlarla değiştirilir ve eşleme bir metin dosyasına yazılır. "
                        + "APK'nın kendisi değişir (önceki hali .bak olarak kalır), yeniden imzalanmalı.", "Başlat", () ->
                Ui.task(this, () -> {
                    DexEdit dex = DexEdit.open(apk, null);
                    Map<String, String> map = dex.suggestRename();
                    if (map.isEmpty()) return null;
                    dex.rename(map, getCacheDir());
                    File out = dex.save(getCacheDir());
                    StringBuilder report = new StringBuilder();
                    for (Map.Entry<String, String> e : map.entrySet())
                        report.append(readable(e.getKey())).append("  ->  ").append(readable(e.getValue())).append('\n');
                    File log = Engine.unique(apk.getParentFile(), apk.getName().replaceAll("(?i)\\.apk$", "") + "_eslesme.txt");
                    Engine.write(log, report.toString(), false);
                    return new Object[]{out, map.size(), log.getName()};
                }, r -> {
                    if (r == null) { Ui.toast(this, "Değiştirilecek bir ad bulunamadı"); return; }
                    Object[] a = (Object[]) r;
                    refresh();
                    Ui.message(this, "Tamamlandı", a[1] + " ad değiştirildi.\nEşleme: " + a[2]);
                    SignDialog.offer(this, (File) a[0]);
                }));
    }

    private static String readable(String type) { return type.substring(1, type.length() - 1).replace('/', '.'); }

    private void xmlBatchReplace(File apk) {
        EditText find = Ui.field(this, "", "Aranacak metin");
        EditText to = Ui.field(this, "", "Yeni metin");
        new AlertDialog.Builder(this).setTitle("Xml Toplu Değiştirme")
                .setView(Ui.boxed(this, Ui.text(this, "Manifest ve res/*.xml (ikili) dosyalarında arar.", 13, Ui.mu(this)), find, to))
                .setNegativeButton("İptal", null)
                .setPositiveButton("Değiştir", (d, w) -> {
                    String f = find.getText().toString(), t = to.getText().toString();
                    if (f.isEmpty()) { Ui.toast(this, "Aranacak metin boş olamaz"); return; }
                    int[] count = {0};
                    Ui.task(this, () -> ApkEdit.inPlace(apk, tmp -> {
                        count[0] = ApkEdit.batchReplaceXml(apk, f, t, tmp);
                        if (count[0] == 0) throw new java.io.IOException("Eşleşme bulunamadı");
                    }), out -> {
                        if (out == null) return;
                        refresh();
                        Ui.toast(this, count[0] + " dosyada değiştirildi");
                        SignDialog.offer(this, out);
                    });
                }).show();
    }

    private void addProvider(File apk) {
        Ui.confirm(this, "Doküman sağlayıcı yerleştir",
                "Manifest'e bir FileProvider <provider> bloğu ve res/dm_paths.xml eklenir (yetki: paket_adı.dmpaths). "
                        + "Hedef APK androidx.core.content.FileProvider sınıfını içermiyorsa çalışma anında etkisizdir.", "Ekle", () ->
                Ui.task(this, () -> ApkEdit.inPlace(apk, tmp -> ApkEdit.addProvider(apk, tmp)), out -> {
                    if (out == null) return;
                    refresh();
                    Ui.message(this, "Eklendi", "Yetki (authorities): paket_adı.dmpaths");
                    SignDialog.offer(this, out);
                }));
    }

    private void htmlEncrypt(File apk) {
        Ui.task(this, () -> ApkEdit.htmlAssets(apk), names -> {
            if (names == null) return;
            if (names.isEmpty()) { Ui.toast(this, "assets/ içinde .html dosyası yok"); return; }
            Ui.list(this, "Şifrelenecek HTML", names, i -> {
                String entry = names.get(i);
                java.security.SecureRandom rnd = new java.security.SecureRandom();
                byte[] key = new byte[32], iv = new byte[16];
                rnd.nextBytes(key);
                rnd.nextBytes(iv);
                Ui.confirm(this, "HTML şifrele (AES)",
                        entry + " AES-256/CBC ile şifrelenip aynı adın üzerine yazılır. Anahtar APK'nın kendi dex'ine gömülmez; "
                                + "aşağıda anahtar ve çözme kodu verilecek, WebView'in yüklediği yeri kendi projende bu kodla değiştirmen gerekir.",
                        "Şifrele", () -> Ui.task(this, () -> ApkEdit.inPlace(apk, tmp -> ApkEdit.encryptAsset(apk, entry, key, iv, tmp)), out -> {
                            if (out == null) return;
                            refresh();
                            String hex = "0123456789abcdef";
                            StringBuilder kh = new StringBuilder(), ih = new StringBuilder();
                            for (byte b : key) kh.append(hex.charAt((b >> 4) & 0xf)).append(hex.charAt(b & 0xf));
                            for (byte b : iv) ih.append(hex.charAt((b >> 4) & 0xf)).append(hex.charAt(b & 0xf));
                            String code = "// " + entry + " artık şifreli. WebView'e yüklerken önce bunu kullanarak çöz:\n\n"
                                    + "public static String decryptHtml(android.content.Context c) throws Exception {\n"
                                    + "    byte[] key = hex(\"" + kh + "\");\n"
                                    + "    java.io.InputStream in = c.getAssets().open(\"" + entry.substring(7) + "\");\n"
                                    + "    java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();\n"
                                    + "    byte[] tmp = new byte[4096]; int n;\n"
                                    + "    while ((n = in.read(tmp)) > 0) buf.write(tmp, 0, n);\n"
                                    + "    in.close();\n"
                                    + "    byte[] all = buf.toByteArray();\n"
                                    + "    byte[] iv = java.util.Arrays.copyOfRange(all, 0, 16);\n"
                                    + "    byte[] enc = java.util.Arrays.copyOfRange(all, 16, all.length);\n"
                                    + "    javax.crypto.Cipher ci = javax.crypto.Cipher.getInstance(\"AES/CBC/PKCS5Padding\");\n"
                                    + "    ci.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, \"AES\"),\n"
                                    + "            new javax.crypto.spec.IvParameterSpec(iv));\n"
                                    + "    return new String(ci.doFinal(enc), \"UTF-8\");\n"
                                    + "}\n"
                                    + "private static byte[] hex(String s) {\n"
                                    + "    byte[] b = new byte[s.length() / 2];\n"
                                    + "    for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);\n"
                                    + "    return b;\n"
                                    + "}\n\n"
                                    + "// kullanım: webview.loadDataWithBaseURL(\"file:///android_asset/\", decryptHtml(context), \"text/html\", \"utf-8\", null);\n"
                                    + "// Anahtar (hex, 32 bayt): " + kh + "\n"
                                    + "// IV (hex, 16 bayt): " + ih;
                            mono(entry + " — AES anahtarı ve çözme kodu", code);
                        }));
            });
        });
    }

    private final rikka.shizuku.Shizuku.OnRequestPermissionResultListener granted = (code, result) -> refresh();

    @Override protected void onDestroy() {
        rikka.shizuku.Shizuku.removeRequestPermissionResultListener(granted);
        super.onDestroy();
    }

    private void soon(String name) { Ui.message(this, name, "Bu özellik sonraki aşamada eklenecek."); }

    // ---- dosya işlemleri ----

    private boolean readOnly(Pane p) {
        if (!p.archive && !p.isBin()) return false;
        Ui.toast(this, p.isBin() ? "Geri dönüşüm kutusunda bu işlem yapılamaz" : "Arşiv içi salt okunur. Önce çıkart.");
        return true;
    }

    /** İşi yapar, sonra seçimi temizleyip iki paneli tazeler. */
    private void act(Ui.Job<String> job) {
        Pane p = pane();
        Ui.task(this, job, message -> {
            if (message != null) Ui.toast(this, message);
            p.sel.clear();
            refresh();
        });
    }

    private static List<File> files(Pane p, List<String> names) {
        List<File> r = new ArrayList<>();
        for (String n : names)
            r.add(p.isBin() && p.bin != null && p.bin.entries.containsKey(n) ? p.bin.entries.get(n).data : new File(p.child(n)));
        return r;
    }

    private static final String[] LEVELS = {"Mağaza", "En hızlı", "Hızlı", "Normal", "Maximum", "Ultra", "APK modu"};
    private static final int[] LEVEL_VALUES = {0, 1, 3, 5, 7, 9, -1};
    private static final String[] MODES = {"Hepsini Değiştir", "Güncelle ve değiştir", "Tümünü Atla"};

    private android.widget.Spinner choice(LinearLayout box, String label, String[] values, int selected) {
        LinearLayout row = Ui.row(this);
        Ui.pad(row, 0, 8, 0, 0);
        row.addView(Ui.text(this, label, 15, Ui.tx(this)), new LinearLayout.LayoutParams(0, -2, 1));
        android.widget.Spinner s = new android.widget.Spinner(this);
        s.setAdapter(new android.widget.ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, values));
        s.setSelection(selected);
        s.setContentDescription(label);
        row.addView(s, new LinearLayout.LayoutParams(0, -2, 1.3f));
        box.addView(row);
        return s;
    }

    /** Arşive kopyalamadan önce açılan "Ekle" penceresi. */
    private void addDialog(Pane from, Pane to, File archive, String inner, List<File> sources) {
        boolean apk = Pane.ext(archive.getName()).equals("apk"), single = sources.size() == 1;
        LinearLayout box = Ui.column(this);
        Ui.pad(box, 20, 8, 20, 0);
        TextView where = Ui.text(this, to.path, 14, Ui.mu(this));
        where.setSingleLine(true);
        where.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        box.addView(where);
        android.widget.EditText name = Ui.field(this, single ? sources.get(0).getName() : sources.size() + " öğe", "Ad");
        name.setEnabled(single);
        box.addView(name);
        android.widget.Spinner level = choice(box, "Seviye", LEVELS, apk ? 6 : 3);
        android.widget.Spinner mode = choice(box, "Güncelleme modu", MODES, 0);
        android.widget.Switch drop = new android.widget.Switch(this);
        drop.setText("Ekledikten sonra kaynak dosyayı sil");
        drop.setTextColor(Ui.tx(this));
        Ui.pad(drop, 0, 12, 0, 4);
        box.addView(drop);
        android.widget.CheckBox sign = new android.widget.CheckBox(this);
        sign.setText("Oto imzalama");
        sign.setTextColor(Ui.tx(this));
        sign.setChecked(Ui.prefs(this).getBoolean("autoSign", true));
        if (apk) box.addView(sign);
        android.app.AlertDialog d = new android.app.AlertDialog.Builder(this).setTitle("Ekle").setView(box)
                .setNegativeButton("İptal", null).setPositiveButton("Tamam", null).show();
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            Engine.AddOptions o = new Engine.AddOptions();
            o.level = LEVEL_VALUES[level.getSelectedItemPosition()];
            o.mode = mode.getSelectedItemPosition();
            if (single) {
                o.name = name.getText().toString().trim();
                if (o.name.isEmpty() || o.name.contains("/") || o.name.equals(".") || o.name.equals("..")) { Ui.toast(this, "Geçersiz ad"); return; }
            }
            if (apk) Ui.prefs(this).edit().putBoolean("autoSign", sign.isChecked()).apply();
            d.dismiss();
            addToArchive(from, to, archive, inner, sources, o, drop.isChecked(), apk && sign.isChecked());
        });
    }

    private void addToArchive(Pane from, Pane to, File archive, String inner, List<File> sources,
                              Engine.AddOptions options, boolean drop, boolean autoSign) {
        Ui.task(this, () -> {
            int skipped = Engine.writeIntoArchive(archive, inner, sources, options);
            // Atlanan dosya varsa kaynaklar silinmez: arşive girmeden kaybolurlardı.
            if (drop && skipped == 0) for (File f : sources) Engine.delete(f);
            return skipped;
        }, skipped -> {
            if (skipped != null) {
                Ui.toast(this, skipped == 0 ? "Arşive eklendi" : skipped + " dosya atlandı" + (drop ? ", kaynaklar silinmedi" : ""));
                for (File f : sources) to.fresh.add(options.name != null ? options.name : f.getName());
            }
            from.sel.clear();
            refresh();
            if (skipped == null || !Pane.ext(archive.getName()).equals("apk")) return;
            if (autoSign) SignDialog.auto(this, archive, this::refresh);
            else SignDialog.offer(this, archive);
        });
    }

    private void transfer(List<String> names, boolean move, boolean quick) {
        Pane from = pane(), to = panes[1 - active];
        if (names.isEmpty()) return;
        if (to.isBin()) { Ui.toast(this, "Geri dönüşüm kutusuna kopyalanamaz; silerek taşı"); return; }
        if (move && readOnly(from)) return;
        List<File> sources = files(from, names);
        File toArchive = to.archive ? Engine.archiveOf(to.path) : null;
        if (to.archive && toArchive == null) { Ui.toast(this, "Arşivin içine yazılamaz"); return; }
        File target = to.archive ? null : new File(to.path);
        String destInner = toArchive == null ? null : to.path.substring(toArchive.getPath().length()).replaceAll("^/+", "");
        if (toArchive != null) {
            if (quick) addToArchive(from, to, toArchive, destInner, sources, new Engine.AddOptions(), false, false);
            else addDialog(from, to, toArchive, destInner, sources);
            return;
        }
        Runnable run = () -> {
            act(() -> {
                if (!target.isDirectory()) throw new java.io.IOException("Hedef bir klasör değil");
                for (File f : sources) Engine.transfer(f, target, move);
                return names.size() + " öğe " + (move ? "taşındı" : "kopyalandı");
            });
        };
        if (quick) run.run();
        else Ui.confirm(this, move ? "Taşı" : "Kopyala", TextUtils.join(", ", names) + "\n\nHedef: " + to.path, "Onayla", run);
    }

    private void remove(List<String> names) {
        Pane p = pane();
        if (readOnly(p)) return;
        List<File> sources = files(p, names);
        boolean inTrash = p.child("").startsWith(TRASH);
        CheckBox soft = new CheckBox(this);
        soft.setText("Geri dönüşüm kutusuna taşı");
        soft.setChecked(Ui.prefs(this).getBoolean("binDefault", true));
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(names.size() + " öğe silinsin mi?");
        if (inTrash) b.setMessage("Kalıcı olarak silinecek.");
        else if (Ui.prefs(this).getBoolean("binOn", true)) b.setView(Ui.boxed(this, soft));
        else soft.setChecked(false);
        TextView danger = Ui.text(this, "Kalıcı olarak silinecek, geri alınamaz!", 14, 0xffe53935);
        Ui.pad(danger, 24, 8, 24, 0);
        if (Ui.prefs(this).getBoolean("warnDelete", true) && !inTrash && !Ui.prefs(this).getBoolean("binOn", true)) b.setView(danger);
        b.setNegativeButton("İptal", null).setPositiveButton("Sil", (d, w) -> {
            boolean trash = !inTrash && soft.isChecked();
            act(() -> {
                int k = 0;
                for (File f : sources) {
                    if (!trash) { Engine.delete(f); continue; }
                    File box = new File(TRASH, System.currentTimeMillis() + "_" + k++), data = new File(box, "data");
                    if (!data.mkdirs()) throw new java.io.IOException("Geri dönüşüm kutusu oluşturulamadı");
                    Engine.write(new File(box, "from.txt"), f.getParent(), false);
                    Engine.transfer(f, data, true);
                }
                return trash ? "Kutuya taşındı" : "Silindi";
            });
        }).show();
    }

    void binChoices(Pane p, Engine.Item i) {
        List<String> names = p.sel.contains(i.name) ? new ArrayList<>(p.sel) : Collections.singletonList(i.name);
        Bin.Content content = p.bin;
        if (content == null) return;
        String what = names.size() == 1 ? names.get(0) + "\n" + content.entries.get(names.get(0)).from : names.size() + " öğe";
        Ui.list(this, what, Arrays.asList("Geri yükle", "Kalıcı olarak sil"), k -> {
            Runnable run = () -> act(() -> {
                for (String n : names) {
                    Bin.Entry e = content.entries.get(n);
                    if (e == null) continue;
                    if (k == 0) Bin.restore(e);
                    else Bin.erase(e);
                }
                return k == 0 ? "Geri yüklendi" : "Silindi";
            });
            if (k == 0) run.run();
            else Ui.confirm(this, "Kalıcı olarak silinsin mi?", names.size() + " öğe", "Sil", run);
        });
    }

    /** ".bak" dosyasına dokununca: adlandır ya da geri yükle. */
    private void backupFile(Pane p, Engine.Item i) {
        EditText name = Ui.field(this, i.name, null);
        File from = new File(i.path);
        AlertDialog d = new AlertDialog.Builder(this).setTitle("Adlandır").setView(Ui.boxed(this, name))
                .setNeutralButton("Geri yükle", (x, w) -> {
                    File to = new File(from.getParentFile(), i.name.substring(0, i.name.length() - 4));
                    Runnable run = () -> act(() -> {
                        if (to.isDirectory()) throw new java.io.IOException("Aynı adda klasör var");
                        java.nio.file.Files.move(from.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        return to.getName() + " geri yüklendi";
                    });
                    if (to.exists()) Ui.confirm(this, "Üzerine yazılsın mı?", to.getName() + " yedekteki haliyle değiştirilecek.", "Geri yükle", run);
                    else run.run();
                })
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (x, w) -> {
                    String v = name.getText().toString().trim();
                    if (v.equals(i.name)) return;
                    if (!valid(v)) { Ui.toast(this, "Geçersiz ad"); return; }
                    act(() -> {
                        Engine.rename(from, new File(from.getParentFile(), v));
                        return null;
                    });
                }).create();
        d.show();
        name.requestFocus();
        name.setSelection(0, Math.max(0, i.name.length() - 4));
    }

    private static boolean valid(String n) { return !n.isEmpty() && !n.contains("/") && !n.equals(".") && !n.equals(".."); }

    /** İstenen sırada uzantı çipleri: önce .txt .html .json .py .xml, sonra gerisi. */
    private static final String[] CREATE_EXT = {".txt", ".html", ".json", ".py", ".xml",
            ".java", ".kt", ".smali", ".sh", ".md", ".log", ".zip", ".jks", ".bks"};

    private void create() {
        Pane p = pane();
        if (readOnly(p)) return;
        EditText name = Ui.field(this, "", "Ad");
        name.setSingleLine(true);
        Consumer<Boolean> make = dir -> {
            String n = name.getText().toString().trim();
            if (!valid(n)) { Ui.toast(this, "Geçersiz ad"); return; }
            act(() -> {
                File f = new File(p.child(n));
                Engine.create(f, dir);
                return null;
            });
        };
        LinearLayout box = Ui.column(this);
        Ui.pad(box, 20, 8, 20, 0);
        box.addView(name);
        box.addView(chipRow(name));
        new AlertDialog.Builder(this).setTitle("Oluştur").setView(box)
                .setNeutralButton("İptal", null)
                .setNegativeButton("Dosya", (d, w) -> make.accept(false))
                .setPositiveButton("Klasör", (d, w) -> make.accept(true)).show();
    }

    /** Yatay kaydırılabilir uzantı çipleri; dokununca addaki uzantıyı ayarlar/değiştirir. */
    private View chipRow(EditText name) {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = Ui.row(this);
        Ui.pad(row, 0, 10, 0, 2);
        // Çip zemini: tema renginin koyu tonu — tema değişince çip de değişir.
        int accent = Ui.accent(this);
        float f = Ui.dark(this) ? 0.42f : 0.34f;
        int chipBg = 0xff000000
                | (Math.round(((accent >> 16) & 0xff) * f) << 16)
                | (Math.round(((accent >> 8) & 0xff) * f) << 8)
                | Math.round((accent & 0xff) * f);
        for (int i = 0; i < CREATE_EXT.length; i++) {
            String ext = CREATE_EXT[i];
            TextView chip = Ui.text(this, ext, 13, 0xffe8eaed);
            chip.setTypeface(android.graphics.Typeface.MONOSPACE);
            chip.setBackground(Ui.round(chipBg, Ui.dp(this, 9)));
            Ui.pad(chip, 13, 7, 13, 7);
            Ui.rippleOver(chip, chip.getBackground());
            chip.setOnClickListener(v -> {
                String t = name.getText().toString().trim();
                int slash = t.lastIndexOf('/');
                int dot = t.lastIndexOf('.');
                String base = dot > slash + 1 ? t.substring(0, dot) : t; // mevcut uzantıyı at
                if (base.isEmpty() || base.endsWith("/")) base += "yeni";
                name.setText(base + ext);
                name.setSelection(name.getText().length());
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.dp(this, 8);
            row.addView(chip, lp);
        }
        scroll.addView(row);
        return scroll;
    }

    private void rename(String name) {
        Pane p = pane();
        if (p.archive) { renameInArchive(p, name); return; }
        if (readOnly(p)) return;
        Ui.ask(this, "Yeniden adlandır", name, v -> {
            if (v.equals(name)) return;
            if (!valid(v)) { Ui.toast(this, "Geçersiz ad"); return; }
            act(() -> {
                File to = new File(p.child(v));
                Engine.rename(new File(p.child(name)), to);
                return null;
            });
        });
    }

    /** Arşiv/APK içindeki bir girdiyi yeniden adlandırır (zipfs ile yerinde). */
    private void renameInArchive(Pane p, String name) {
        File arch = Engine.archiveOf(p.child(name));
        if (arch == null || !Pane.ext(arch.getName()).matches("apk|zip|jar|apks|xapk")) {
            Ui.toast(this, "Bu arşivde yeniden adlandırma desteklenmiyor");
            return;
        }
        String oldEntry = p.child(name).substring(arch.getPath().length() + 1);
        Ui.ask(this, "Yeniden adlandır", name, v -> {
            if (v.equals(name) || v.trim().isEmpty() || v.contains("/")) { if (v.contains("/")) Ui.toast(this, "Geçersiz ad"); return; }
            String parent = oldEntry.contains("/") ? oldEntry.substring(0, oldEntry.lastIndexOf('/') + 1) : "";
            String newEntry = parent + v;
            Ui.task(this, () -> {
                ApkEdit.inPlace(arch, tmp -> ApkEdit.renameEntry(arch, oldEntry, newEntry, tmp));
                return arch;
            }, out -> {
                if (out == null) { Ui.toast(this, "Adlandırılamadı"); return; }
                Ui.toast(this, "Adlandırıldı: " + v);
                pane().sel.clear();
                refresh();
                if (Pane.ext(arch.getName()).matches("apk|apks|xapk")) SignDialog.offer(this, arch);
            });
        });
    }

    private void batch(List<String> names) {
        Pane p = pane();
        if (readOnly(p)) return;
        if (!Premium.gate(this, "Toplu yeniden adlandırma")) return;
        Ui.ask(this, "Toplu adlandır  {n} {name} {ext}", "dosya_{n}{ext}", pattern -> {
            List<String> news = new ArrayList<>();
            for (int i = 0; i < names.size(); i++) {
                String k = names.get(i), e = Pane.ext(k);
                String base = e.isEmpty() ? k : k.substring(0, k.length() - e.length() - 1);
                String v = pattern.replace("{n}", String.valueOf(i + 1)).replace("{name}", base)
                        .replace("{ext}", e.isEmpty() ? "" : k.substring(base.length()));
                if (!valid(v) || news.contains(v) || (new File(p.child(v)).exists() && !names.contains(v))) {
                    Ui.toast(this, "Adlar çakışıyor veya geçersiz");
                    return;
                }
                news.add(v);
            }
            act(() -> {
                String tmp = ".dm" + System.currentTimeMillis() + "_";
                for (int i = 0; i < names.size(); i++)
                    Engine.rename(new File(p.child(names.get(i))), new File(p.child(tmp + i)));
                for (int i = 0; i < names.size(); i++)
                    Engine.rename(new File(p.child(tmp + i)), new File(p.child(news.get(i))));
                return "Adlandırıldı";
            });
        });
    }

    private void compress(List<String> names) {
        Pane from = pane(), to = panes[1 - active];
        if (readOnly(from) || readOnly(to)) return;
        List<File> sources = files(from, names);
        Ui.ask(this, "Arşiv adı (diğer panele)", (names.size() == 1 ? names.get(0) : "arsiv") + ".zip", v -> {
            if (!valid(v)) { Ui.toast(this, "Geçersiz ad"); return; }
            act(() -> "Oluşturuldu: " + Engine.zipFiles(sources, new File(to.path), v));
        });
    }

    private void extract(Engine.Item i) {
        Pane to = panes[1 - active];
        if (readOnly(to)) return;
        act(() -> {
            File dir = Engine.unique(new File(to.path), i.name.replaceAll("(?i)\\.(zip|apk|jar|apks)$", ""));
            Engine.unzip(new File(i.path), dir);
            return "Diğer panele çıkarıldı";
        });
    }

    private void properties(Engine.Item i) {
        Dialogs.properties(this, i, pane().path, this::refresh);
    }

    private void tools(List<String> names) {
        Pane p = pane();
        Engine.Item one = names.size() == 1 ? p.find(names.get(0)) : null;
        if (one != null && one.dir) one = null;
        Engine.Item file = one;
        List<String> labels = new ArrayList<>();
        List<Runnable> runs = new ArrayList<>();
        if (file != null && !p.archive && (Pane.ext(file.name).equals("apk") || Pane.ext(file.name).equals("dex"))) {
            String prefix = Yama.file(Yama.key(this, new File(file.path))).getName().replace(".dmyama.json", "");
            boolean has = Yama.all().stream().anyMatch(f -> f.getName().startsWith(prefix));
            labels.add(has ? "Yama uygula ★ (bu uygulama için kayıtlı)" : "Yama uygula");
            runs.add(() -> Premium.run(this, "Yama uygula", () -> YamaActivity.applyFlow(this, new File(file.path), this::refresh)));
        }
        if (file != null && file.size > 1) {
            labels.add("Dosyayı böl");
            runs.add(() -> { if (!readOnly(p)) Ui.ask(this, "Kaç parça? (2-20)", "2", v -> {
                int n;
                try { n = Integer.parseInt(v); } catch (NumberFormatException e) { n = 2; }
                int count = Math.max(2, Math.min(20, n));
                act(() -> { Engine.split(new File(file.path), count); return "Bölündü"; });
            }); });
        }
        if (names.size() > 1 && names.stream().allMatch(n -> n.matches(".*\\.\\d{3}"))) {
            labels.add("Dosyaları birleştir");
            runs.add(() -> { if (!readOnly(p)) act(() -> "Birleştirildi: " + Engine.merge(files(p, names))); });
        }
        if (file != null) {
            boolean enc = file.name.endsWith(".enc");
            labels.add(enc ? "Dosyanın şifresini çöz" : "Dosyayı şifrele");
            runs.add(() -> {
                if (readOnly(p)) return;
                EditText pw = Ui.field(this, "", "Parola");
                pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                new AlertDialog.Builder(this).setTitle(enc ? "Şifreyi çöz" : "Dosyayı şifrele").setView(Ui.boxed(this, pw))
                        .setNegativeButton("İptal", null).setPositiveButton("Tamam", (d, w) -> {
                            char[] password = pw.getText().toString().toCharArray();
                            if (password.length == 0) { Ui.toast(this, "Parola gerekli"); return; }
                            act(() -> "Oluşturuldu: " + (enc ? Engine.decrypt(new File(file.path), password) : Engine.encrypt(new File(file.path), password)));
                        }).show();
            });
        }
        if (names.size() > 1) {
            labels.add("Dosya adlarını değiştir");
            runs.add(() -> batch(names));
        }
        if (names.size() == 2) {
            List<File> two = files(p, names);
            labels.add("Metinleri karşılaştır");
            runs.add(() -> Compare.pick(this, "Metni karşılaştır", two.get(0), two.get(1), false, (o, n, x) -> Compare.text(this, o, n)));
            labels.add("Hex karşılaştır");
            runs.add(() -> Compare.pick(this, "Hex karşılaştır", two.get(0), two.get(1), false, (o, n, x) -> Compare.hex(this, o, n)));
        }
        if (names.size() == 2 && names.stream().allMatch(Engine::isArchiveName)) {
            List<File> two = files(p, names);
            labels.add("Apk/Arşiv karşılaştır");
            runs.add(() -> Premium.run(this, "Apk karşılaştırma", () -> Compare.pick(this, "Apk karşılaştırma", two.get(0), two.get(1), false, (o, n, x) -> Compare.apk(this, o, n))));
        }
        if (file != null && Pane.ext(file.name).equals("dex")) {
            labels.add("Dex onar");
            runs.add(() -> repairDex(p, Collections.singletonList(new File(file.path))));
        }
        if (file != null && !p.archive) {
            labels.add("Geçici bağlantı oluştur");
            runs.add(() -> TempLink.start(this, new File(file.path)));
        }
        if (names.size() == 1 && !p.archive) {
            labels.add("Kısayol oluştur");
            runs.add(() -> shortcut(new File(p.child(names.get(0)))));
        }
        if (file != null && p.archive) {
            File arch = Engine.archiveOf(file.path);
            if (arch != null && Pane.ext(arch.getName()).equals("apk")) {
                String entry = file.path.substring(arch.getPath().length() + 1);
                String fx = Pane.ext(file.name);
                if (fx.matches("png|webp|jpe?g")) {
                    labels.add("İkonu değiştir (MDI)");
                    runs.add(() -> replacePng(arch, entry));
                } else if (fx.equals("xml") && entry.startsWith("res/")) {
                    labels.add("İkonu değiştir (MDI)");
                    runs.add(() -> replaceIcon(arch, entry));
                }
            }
        }
        labels.add("Dosya listesini dışa aktar");
        runs.add(() -> { if (!readOnly(p)) act(() -> {
            File out = Engine.unique(new File(p.path), "dosya_listesi.txt");
            Engine.write(out, TextUtils.join("\n", names), false);
            return out.getName() + " oluşturuldu";
        }); });
        Ui.list(this, "Araçlar", labels, i -> runs.get(i).run());
    }

    /** İki dosya seçiliyken: Metin/Apk/Dex karşılaştır, Hex karşılaştır; iki DEX için Dex birleştir ve Dex onar. */
    private void compareItems(GridLayout g, Dialog d, Pane p, List<String> names) {
        if (names.size() != 2 || p.archive) return;
        List<File> f = files(p, names);
        if (f.get(0).isDirectory() || f.get(1).isDirectory()) return;
        String e0 = Pane.ext(names.get(0)), e1 = Pane.ext(names.get(1));
        boolean apks = e0.equals("apk") && e1.equals("apk"), dexes = e0.equals("dex") && e1.equals("dex");
        if (apks) {
            item(g, d, R.drawable.g_compare, "Apk karşılaştır", () -> Premium.run(this, "Apk karşılaştırma",
                    () -> Compare.pick(this, "Apk karşılaştırma", f.get(0), f.get(1), false, (o, n, x) -> Compare.apk(this, o, n))), null);
            item(g, d, R.drawable.i_key, "İmza karşılaştır", () -> signatureCompare(f.get(0), f.get(1)), null);
        }
        else if (dexes) item(g, d, R.drawable.g_compare, "Dex karşılaştır", () -> Premium.run(this, "Dex karşılaştırma",
                () -> Compare.pick(this, "Dex karşılaştırma", f.get(0), f.get(1), true, (o, n, flags) -> Compare.dex(this, o, n, flags))), null);
        else item(g, d, R.drawable.g_compare, "Metni karşılaştır",
                () -> Compare.pick(this, "Metni karşılaştır", f.get(0), f.get(1), false, (o, n, x) -> Compare.text(this, o, n)), null);
        item(g, d, R.drawable.g_compare, "Hex karşılaştır…",
                () -> Compare.pick(this, "Hex karşılaştır", f.get(0), f.get(1), false, (o, n, x) -> Compare.hex(this, o, n)), null);
        if (dexes) {
            item(g, d, R.drawable.g_merge, "Dex birleştir", () -> { if (!readOnly(p)) Premium.run(this, "Dex birleştir", () -> Ui.task(this,
                    () -> Compare.mergeDex(f.get(0), f.get(1), new File(p.path)),
                    out -> { if (out != null) { refresh(); Ui.message(this, "Dex birleştir", out.getName() + " oluşturuldu" + (Compare.lastNote == null ? "" : "\n" + Compare.lastNote)); } })); }, null);
            item(g, d, R.drawable.g_build, "Dex onar", () -> repairDex(p, f), null);
        }
    }

    private void repairDex(Pane p, List<File> f) {
        if (readOnly(p)) return;
        Premium.run(this, "Dex onar", () -> Ui.task(this, () -> {
            StringBuilder r = new StringBuilder();
            for (File x : f) r.append(Compare.repairDex(x, new File(p.path)).getName()).append(": ").append(Compare.lastNote).append("\n\n");
            return r.toString().trim();
        }, r -> { if (r != null) { refresh(); Ui.message(this, "Dex onar", r); } }));
    }

    /** Ana ekrana kısayol: klasörse DM'de açılır, dosyaysa DM'de bulunduğu klasör açılır. */
    private void shortcut(File f) {
        android.content.pm.ShortcutManager sm = getSystemService(android.content.pm.ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) { Ui.toast(this, "Başlatıcı kısayolu desteklemiyor"); return; }
        Intent open = new Intent(this, MainActivity.class).setAction(Intent.ACTION_VIEW).putExtra("goto", f.isDirectory() ? f.getPath() : f.getParent())
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        android.content.pm.ShortcutInfo info = new android.content.pm.ShortcutInfo.Builder(this, "dm_" + f.getPath().hashCode())
                .setShortLabel(f.getName().isEmpty() ? f.getPath() : f.getName()).setLongLabel(f.getPath())
                .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.drawable.icon)).setIntent(open).build();
        sm.requestPinShortcut(info, null);
    }

    private void archiveCompare(Pane p, List<String> names) {
        List<File> f = files(p, names);
        Ui.task(this, () -> Engine.compareArchives(f.get(0), f.get(1)), s -> { if (s != null) mono(names.get(0) + " ↔ " + names.get(1), s); });
    }

    private void diff(Pane p, List<String> names) {
        Ui.task(this, () -> {
            String[][] t = new String[2][];
            for (int i = 0; i < 2; i++) try (java.io.InputStream in = Engine.open(new File(p.child(names.get(i))))) {
                t[i] = new String(Engine.readUpTo(in, 512 * 1024), StandardCharsets.UTF_8).split("\n", -1);
            }
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < Math.max(t[0].length, t[1].length); i++) {
                String a = i < t[0].length ? t[0][i] : null, b = i < t[1].length ? t[1][i] : null;
                if (a != null && a.equals(b)) s.append("  ").append(a).append('\n');
                else {
                    if (a != null) s.append("- ").append(a).append('\n');
                    if (b != null) s.append("+ ").append(b).append('\n');
                }
            }
            return s.toString();
        }, s -> { if (s != null) mono(names.get(0) + " ↔ " + names.get(1), s); });
    }

    // ---- uzun basma menüsü ----

    void menu(Pane p, Engine.Item i) {
        if (p.isBin()) { binChoices(p, i); return; }
        List<String> names = p.sel.contains(i.name) ? new ArrayList<>(p.sel) : new ArrayList<>(Collections.singletonList(i.name));
        boolean many = names.size() > 1, left = active == 0;
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        GridLayout g = new GridLayout(this);
        g.setColumnCount(2);
        Ui.pad(g, 6, 8, 6, 8);
        boolean adding = panes[1 - active].archive;
        String verb = adding ? "Ekle" : "Kopyala";
        item(g, d, R.drawable.g_copy, left ? verb + " ->" : "<- " + verb, () -> transfer(names, false, false), () -> transfer(names, false, true));
        item(g, d, R.drawable.g_cut, left ? "Taşı ->" : "<- Taşı", adding ? null : () -> transfer(names, true, false), adding ? null : () -> transfer(names, true, true));
        item(g, d, R.drawable.g_delete, "Sil", () -> remove(names), null);
        item(g, d, R.drawable.g_edit, "Adlandır", () -> { if (many) batch(names); else rename(i.name); }, null);
        item(g, d, R.drawable.g_build, "Araçlar", () -> tools(names), null);
        item(g, d, R.drawable.g_download, "Sıkıştır", () -> compress(names), null);
        item(g, d, R.drawable.g_info, "Özellik", many ? null : () -> properties(i), null);
        item(g, d, R.drawable.g_share, "Paylaş", many || i.dir || p.archive ? null : () -> external(i.path, true), () -> copy("Yol", i.path));
        item(g, d, R.drawable.g_upload, "Çıkart...", !many && !i.dir && !p.archive && Engine.isArchiveName(i.name) ? () -> extract(i) : null, null);
        item(g, d, R.drawable.i_key, "İmza dosyası", !many && !p.archive && Pane.ext(i.name).equals("apk") ? () -> sign(i.path) : null, null);
        item(g, d, R.drawable.i_key, "Toplu imzala", many && !p.archive && allApks(p, names) ? () -> batchSign(files(p, names)) : null, null);
        item(g, d, R.drawable.g_build, "Projeden APK derle", !many && i.dir && !p.archive ? () -> buildProjectDialog(new File(i.path)) : null, null);
        item(g, d, R.drawable.g_done, "İle aç...", many || i.dir ? null : () -> openWith(p, i), null);
        item(g, d, R.drawable.g_bookmarks, "Yer imi ekle", () -> mark(!many && i.dir ? i.path : p.path), null);
        compareItems(g, d, p, names);
        if (!many && i.dir && !p.archive) {
            boolean locked = PinLock.isLocked(this, i.path);
            // Kilit kaldırma ve kilitli klasöre girme premium bitse de HER ZAMAN çalışır (kullanıcı kendi dosyasına
            // kilitli kalmasın); yalnızca YENİ kilit oluşturmak Premium.
            item(g, d, R.drawable.i_key, locked ? "Kilidi Kaldır" : "Gizli Klasör Yap", () -> {
                if (locked) PinLock.ensureUnlocked(this, i.path, () -> {
                    PinLock.setLocked(this, i.path, false);
                    Ui.toast(this, "Kilit kaldırıldı");
                });
                else if (Premium.gate(this, "Gizli klasör (PIN kilidi)")) PinLock.ensurePinThenLock(this, i.path, () -> { });
            }, null);
        }
        LinearLayout box = Ui.column(this);
        LinearLayout top = Ui.row(this);
        Ui.pad(top, 14, 10, 6, 8);
        android.text.SpannableString hint = new android.text.SpannableString("Ek özellikleri etkinleştirmek için • ile işaretlenen menülere uzun basın");
        int dot = hint.toString().indexOf('•');
        hint.setSpan(new android.text.style.ForegroundColorSpan(0xff42a5f5), dot, dot + 1, 0);
        top.addView(Ui.text(this, hint, 13, Ui.mu(this)), new LinearLayout.LayoutParams(0, -2, 1));
        TextView close = Ui.text(this, "✕", 15, Ui.mu(this));
        Ui.pad(close, 12, 6, 12, 6);
        close.setOnClickListener(x -> { Ui.prefs(this).edit().putBoolean("menuHint", false).apply(); top.setVisibility(View.GONE); });
        top.addView(close);
        if (Ui.prefs(this).getBoolean("menuHint", true)) box.addView(top);
        box.addView(g);
        d.setContentView(box);
        d.getWindow().setBackgroundDrawableResource(Ui.dark(this) ? R.drawable.dialog_bg_rounded_dark : R.drawable.dialog_bg_rounded);
        d.show();
        d.getWindow().setLayout(Math.min(Ui.dp(this, 340), getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 24)), -2);
    }

    private void item(GridLayout g, Dialog d, int icon, String label, Runnable run, Runnable quick) {
        LinearLayout r = Ui.row(this);
        Ui.pad(r, 10, 12, 4, 12);
        Ui.ripple(r);
        ImageView v = new ImageView(this);
        v.setImageDrawable(Ui.icon(this, icon, Ui.tx(this)));
        r.addView(v, Ui.dp(this, 22), Ui.dp(this, 22));
        android.text.SpannableString name = new android.text.SpannableString(quick == null ? label : label + " •");
        if (quick != null) name.setSpan(new android.text.style.ForegroundColorSpan(0xff42a5f5), name.length() - 1, name.length(), 0);
        TextView t = Ui.text(this, name, 15, Ui.tx(this));
        Ui.pad(t, 10, 0, 0, 0);
        r.addView(t);
        if (run == null) r.setAlpha(0.3f);
        else r.setOnClickListener(x -> { d.dismiss(); run.run(); });
        if (quick != null) r.setOnLongClickListener(x -> { d.dismiss(); quick.run(); return true; });
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
        lp.width = 0;
        g.addView(r, lp);
    }

    private static final String[] OPEN_TABS = {"Yerleşik", "Metin", "Resim", "Video", "Ses"};
    private static final String[] OPEN_MIME = {"", "text/*", "image/*", "video/*", "audio/*"};

    private String openFilter = "";

    private void openWith(Pane p, Engine.Item i) {
        openFilter = "";
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(this);
        TextView[] tv = new TextView[OPEN_TABS.length];
        FrameLayout content = new FrameLayout(this);
        LinearLayout titleRow = Ui.row(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(titleRow, 18, 12, 10, 4);
        titleRow.addView(Ui.text(this, "İle aç...", 19, Ui.tx(this)), new LinearLayout.LayoutParams(0, -2, 1));
        titleRow.addView(Ui.button(this, R.drawable.g_search, Ui.mu(this), "Ara",
                () -> Ui.ask(this, "Ara", openFilter, q -> { openFilter = q == null ? "" : q.trim().toLowerCase(); openTab(d, p, i, content, tv, 0); })),
                Ui.dp(this, 44), Ui.dp(this, 44));
        titleRow.addView(Ui.button(this, R.drawable.g_info, Ui.mu(this), "Yardım",
                () -> Ui.message(this, "İle aç", "Yerleşik: DM Manager'ın dahili araçları.\nMetin / Resim / Video / Ses: bu türü açabilen telefondaki uygulamalar.\n\nAramak için büyüteç simgesine dokun.")),
                Ui.dp(this, 44), Ui.dp(this, 44));
        box.addView(titleRow);
        LinearLayout tabRow = Ui.row(this);
        Ui.pad(tabRow, 8, 4, 8, 6);
        ScrollView sv = new ScrollView(this);
        sv.addView(content);
        for (int k = 0; k < OPEN_TABS.length; k++) {
            final int idx = k;
            TextView t = Ui.text(this, OPEN_TABS[k], 14, Ui.mu(this));
            Ui.pad(t, 10, 8, 10, 8);
            Ui.ripple(t);
            t.setOnClickListener(x -> openTab(d, p, i, content, tv, idx));
            tv[k] = t;
            tabRow.addView(t);
        }
        HorizontalScrollView tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.addView(tabRow);
        box.addView(tabScroll);
        View sep = new View(this);
        sep.setBackgroundColor(Ui.line(this));
        box.addView(sep, -1, 1);
        box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView close = Ui.text(this, "KAPAT", 15, Ui.accent(this));
        close.setGravity(Gravity.END);
        Ui.pad(close, 16, 12, 20, 14);
        Ui.ripple(close);
        close.setOnClickListener(x -> d.dismiss());
        box.addView(close);
        d.setContentView(box);
        d.getWindow().setBackgroundDrawableResource(Ui.dark(this) ? R.drawable.dialog_bg_rounded_dark : R.drawable.dialog_bg_rounded);
        d.show();
        d.getWindow().setLayout(getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 24),
                getResources().getDisplayMetrics().heightPixels - Ui.dp(this, 110));
        openTab(d, p, i, content, tv, 0);
    }

    private void openTab(Dialog d, Pane p, Engine.Item i, FrameLayout content, TextView[] tv, int idx) {
        for (int k = 0; k < tv.length; k++) {
            boolean on = k == idx;
            tv[k].setTextColor(on ? Ui.accent(this) : Ui.mu(this));
            tv[k].setTypeface(null, on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
        content.removeAllViews();
        GridLayout g = new GridLayout(this);
        g.setColumnCount(3);
        Ui.pad(g, 4, 8, 4, 10);
        if (idx == 0) builtinTools(g, d, p, i);
        else externalApps(g, d, i, OPEN_MIME[idx]);
        content.addView(g);
    }

    /** MT'deki "Yerleşik" sekmesi: tüm dahili araçlar. */
    private void builtinTools(GridLayout g, Dialog d, Pane p, Engine.Item i) {
        boolean arc = p.archive;
        File f = new File(i.path);
        Runnable img = () -> { if (arc) previewArchived(i); else startActivity(new Intent(this, ViewerActivity.class)
                .putStringArrayListExtra("paths", new ArrayList<>(Collections.singletonList(i.path))).putExtra("index", 0)); };
        Runnable snd = () -> { if (arc) previewArchived(i); else startActivity(new Intent(this, MusicActivity.class)
                .putStringArrayListExtra("paths", new ArrayList<>(Collections.singletonList(i.path))).putExtra("index", 0)); };
        Runnable web = () -> startActivity(new Intent(this, PreviewActivity.class).putExtra("page", i.path).putExtra("base", i.path));
        Runnable soon = () -> Ui.toast(this, "Bu araç yakında eklenecek");
        tile(g, d, R.drawable.i_text, 0xff3b6fd4, "Metin editör", () -> edit(i.path));
        tile(g, d, R.drawable.g_folder_open, 0xff8a6a44, "Arşiv görüntüleyici", arc ? null : () -> p.go(i.path));
        tile(g, d, R.drawable.i_image, 0xff2bb3a3, "Resim görüntüleyici", img);
        tile(g, d, R.drawable.e_box, 0xff5a8ea0, "Hex editör", () -> hex(i));
        tile(g, d, R.drawable.i_music, 0xffd04f4f, "Müzik çalar", snd);
        tile(g, d, R.drawable.g_open_ext, 0xffe0892a, "Video oynatıcı", arc ? null : () -> external(i.path, false));
        tile(g, d, R.drawable.g_html, 0xff3b6fd4, "Xml işlevleri", () -> edit(i.path));
        File dexArch = arc ? Engine.archiveOf(i.path) : null;
        Runnable dexRun = dexArch != null && Pane.ext(i.name).equals("dex")
                ? () -> openWith(dexArch, i.path.substring(dexArch.getPath().length() + 1))
                : (arc ? null : () -> openWith(f, null));
        tile(g, d, R.drawable.e_box, 0xff2bb3a3, "Dex işlevleri", dexRun);
        tile(g, d, R.drawable.g_build, 0xffd0a53a, "Arsc işlevleri", arc ? null : () -> strings(f));
        tile(g, d, R.drawable.i_apk, 0xff5aa24a, "Apk görüntüleyici", arc ? null : () -> apkDialog(p, i));
        tile(g, d, R.drawable.i_apk, 0xff8a6a44, "Apks işlevleri", arc ? null : () -> p.go(i.path));
        tile(g, d, R.drawable.g_build, 0xff3b6fd4, "Komut dosyası yürütücü", arc ? null : () -> runScript(i.path));
        tile(g, d, R.drawable.i_text, 0xff5a4ad0, "Font görüntüleyici", arc ? null : () -> fontPreview(i.path));
        tile(g, d, R.drawable.i_key, 0xff6a7a86, "İmza içe aktarıcı", soon);
        tile(g, d, R.drawable.i_plugin, 0xff2bb3a3, "MT-Eklenti görüntüleyici", arc ? null
                : () -> Premium.run(this, "Eklenti yükleme", () -> PluginActivity.install(this, f, this::refresh)));
        tile(g, d, R.drawable.i_image, 0xff2bb3a3, "Svg işlevleri", arc ? null : web);
        tile(g, d, R.drawable.g_build, 0xff2bb3a3, "9-patch düzenleyici", arc ? null : () -> startActivity(new Intent(this, NinePatchActivity.class).putExtra("path", i.path)));
        tile(g, d, R.drawable.i_zip, 0xff8a6a44, "Jar fonksiyonları", arc ? null : () -> p.go(i.path));
        tile(g, d, R.drawable.e_box, 0xff6a7a86, "Class fonksiyonları", soon);
        tile(g, d, R.drawable.g_compare, 0xff8aa53a, "Karşılaştırma sonucu", soon);
        tile(g, d, R.drawable.e_box, 0xff5a8ea0, "SO düzenleyicisi", () -> hex(i));
        tile(g, d, R.drawable.i_globe, 0xff3b9ad4, "Web işlevleri", arc ? null : web);
        tile(g, d, R.drawable.g_build, 0xff9a5ad0, "SQLite düzenleyicisi", arc ? null : () -> startActivity(new Intent(this, SqliteActivity.class).putExtra("path", i.path)));
        tile(g, d, R.drawable.g_open_ext, 0xff6a7a86, "Başka uygulamada aç", arc ? null : () -> external(i.path, false));
    }

    /** Metin/Resim/Video/Ses sekmeleri: bu MIME türünü açabilen telefondaki uygulamalar. */
    private void externalApps(GridLayout g, Dialog d, Engine.Item i, String mime) {
        if (new File(i.path).getParent() == null || !new File(i.path).exists()) {
            addNote(g, "Önce arşivden çıkart");
            return;
        }
        try {
            PackageManager pm = getPackageManager();
            Uri uri = FileShare.share(new File(i.path));
            Intent probe = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime);
            List<ResolveInfo> apps = pm.queryIntentActivities(probe, 0);
            if (apps.isEmpty()) { addNote(g, "Bu türü açabilen uygulama yok"); return; }
            for (ResolveInfo ri : apps) {
                String pkg = ri.activityInfo.packageName, name = ri.activityInfo.name;
                tileIcon(g, d, ri.loadIcon(pm), ri.loadLabel(pm).toString(), () -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).setClassName(pkg, name));
                    } catch (Exception e) { Ui.toast(this, "Açılamadı"); }
                });
            }
        } catch (Exception e) { addNote(g, "Uygulamalar listelenemedi"); }
    }

    private void addNote(GridLayout g, String text) {
        TextView t = Ui.text(this, text, 14, Ui.mu(this));
        Ui.pad(t, 16, 24, 16, 24);
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.columnSpec = GridLayout.spec(0, 3);
        g.addView(t, lp);
    }

    private void tile(GridLayout g, Dialog d, int icon, int tint, String label, Runnable run) {
        if (!openFilter.isEmpty() && !label.toLowerCase().contains(openFilter)) return;
        LinearLayout col = Ui.column(this);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        Ui.pad(col, 4, 10, 4, 10);
        Ui.ripple(col);
        ImageView v = new ImageView(this);
        v.setImageDrawable(Ui.icon(this, icon, 0xffffffff));
        v.setBackground(Ui.round(tint, Ui.dp(this, 14)));
        Ui.pad(v, 12, 12, 12, 12);
        col.addView(v, Ui.dp(this, 48), Ui.dp(this, 48));
        TextView t = Ui.text(this, label, 11.5f, Ui.tx(this));
        t.setGravity(Gravity.CENTER);
        Ui.pad(t, 2, 8, 2, 0);
        col.addView(t);
        if (run == null) col.setAlpha(0.3f);
        else col.setOnClickListener(x -> { d.dismiss(); run.run(); });
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
        lp.width = 0;
        g.addView(col, lp);
    }

    private void tileIcon(GridLayout g, Dialog d, android.graphics.drawable.Drawable icon, String label, Runnable run) {
        LinearLayout col = Ui.column(this);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        Ui.pad(col, 4, 12, 4, 12);
        Ui.ripple(col);
        ImageView v = new ImageView(this);
        v.setImageDrawable(icon);
        col.addView(v, Ui.dp(this, 52), Ui.dp(this, 52));
        TextView t = Ui.text(this, label, 12f, Ui.tx(this));
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(2);
        Ui.pad(t, 2, 8, 2, 0);
        col.addView(t);
        col.setOnClickListener(x -> { d.dismiss(); run.run(); });
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
        lp.width = 0;
        g.addView(col, lp);
    }

    /** Komut dosyası yürütücü: dosyayı sh ile çalıştırır, çıktıyı gösterir. */
    private void runScript(String path) {
        File f = new File(path);
        Ui.task(this, () -> Engine.shell(getApplicationContext(), "sh '" + path.replace("'", "'\\''") + "'", f.getParentFile()),
                out -> { if (out != null) mono(f.getName() + " — çıktı", out); });
    }

    /** Font görüntüleyici: ttf/otf fontunu örnek metinle gösterir. */
    private void fontPreview(String path) {
        try {
            android.graphics.Typeface tf = android.graphics.Typeface.createFromFile(new File(path));
            LinearLayout box = Ui.column(this);
            Ui.pad(box, 22, 20, 22, 20);
            String sample = "AaBbCcÇçĞğ İıŞş\n0123456789\nPijamalı hasta yağız şoföre\nçabucak güvendi.";
            for (float sz : new float[]{16, 22, 30, 40}) {
                TextView t = Ui.text(this, sample, sz, Ui.tx(this));
                t.setTypeface(tf);
                Ui.pad(t, 0, 0, 0, 14);
                box.addView(t);
            }
            ScrollView sv = new ScrollView(this);
            sv.addView(box);
            new AlertDialog.Builder(this).setTitle(new File(path).getName()).setView(sv).setPositiveButton("Kapat", null).show();
        } catch (Exception e) { Ui.toast(this, "Font okunamadı"); }
    }

    // ---- yer imleri ----

    private List<String> marks() {
        String s = Ui.prefs(this).getString("marks", STORAGE + "/Download\n" + STORAGE + "/DCIM/Camera");
        List<String> r = new ArrayList<>();
        for (String x : s.split("\n")) if (!x.isEmpty()) r.add(x);
        return r;
    }

    private void saveMarks(List<String> m) { Ui.prefs(this).edit().putString("marks", TextUtils.join("\n", m)).apply(); }

    private static final int REQ_LOCAL_STORAGE = 7301;

    /** MT Manager'daki gibi: sistemin klasör seçicisini açar; seçilen klasör çekmecede "Yerel" altına eklenir. */
    private void pickFolder() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), REQ_LOCAL_STORAGE);
        } catch (Exception e) {
            Ui.toast(this, "Klasör seçici açılamadı");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_LOCAL_STORAGE || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception ignored) { }
        String path = treePath(uri);
        if (path == null || !new File(path).isDirectory()) {
            Ui.toast(this, "Bu konum bir dosya yolu olarak eklenemiyor (yalnızca telefon belleği, SD kart ve USB klasörleri)");
            return;
        }
        if (marks().contains(path)) { Ui.toast(this, "Bu klasör zaten ekli"); return; }
        mark(path, "Yerel depolama eklendi: " + new File(path).getName());
        fillDrawer();
        drawer(true);
    }

    /** "primary:Download/X" -> /storage/emulated/0/Download/X ; "0DD2-1674:apks" -> /storage/0DD2-1674/apks */
    private static String treePath(Uri uri) {
        if (!"com.android.externalstorage.documents".equals(uri.getAuthority())) return null;
        String id;
        try { id = android.provider.DocumentsContract.getTreeDocumentId(uri); } catch (Exception e) { return null; }
        int c = id.indexOf(':');
        if (c < 0) return null;
        String vol = id.substring(0, c), rel = id.substring(c + 1);
        String base = vol.equalsIgnoreCase("primary") ? "/storage/emulated/0" : "/storage/" + vol;
        return rel.isEmpty() ? base : base + "/" + rel;
    }

    private void mark(String path) { mark(path, "Yer imi eklendi"); }

    private void mark(String path, String message) {
        List<String> m = marks();
        // Sona eklenen yer imi son grubun içine düşmesin.
        int end = 0;
        while (end < m.size() && !m.get(end).startsWith(Sheet.GROUP)) end++;
        if (!m.contains(path)) m.add(Ui.prefs(this).getBoolean("marksTop", false) ? 0 : end, path);
        saveMarks(m);
        Ui.toast(this, message);
    }

    // ---- üç nokta menüsü ----

    private void more() {
        Pane p = pane();
        SharedPreferences s = Ui.prefs(this);
        LinearLayout l = Ui.column(this);
        if (p.isBin()) {
            popItem(l, R.drawable.m_refresh, "Yenile", this::refresh);
            popItem(l, R.drawable.m_selall, "Hepsini seç", this::selectAll);
            popItem(l, R.drawable.i_filter, "Filtre", this::filter);
            popItem(l, R.drawable.m_sort, "Sırala", () -> Dialogs.sort(this, active, p.path, () -> { for (Pane x : panes) x.arrange(); }));
            popItem(l, R.drawable.g_delete, "Temizle", () -> Bin.clean(this));
            popItem(l, R.drawable.g_close, "Kapat", p::up);
            popItem(l, R.drawable.i_swap, "Pencereleri değiştir", this::swapPanes);
            popItem(l, R.drawable.m_gear, "Tercihler", () -> startActivity(new Intent(this, PrefsActivity.class)));
            popItem(l, R.drawable.m_exit, "Çıkış", this::finish);
            showPopup(l, 204);
            return;
        }
        popItem(l, R.drawable.m_refresh, "Yenile", this::refresh);
        popItem(l, R.drawable.m_search, "Ara", this::search);
        File archive = p.archive ? Engine.archiveOf(p.path) : null;
        boolean apk = archive != null && Pane.ext(archive.getName()).equals("apk");
        if (apk) popItem(l, R.drawable.m_search, Premium.label(this, "XML ara"), () -> searchXml(archive));
        popItem(l, R.drawable.m_selall, "Hepsini seç", this::selectAll);
        popItem(l, R.drawable.i_filter, "Filtre", this::filter);
        if (archive != null) popItem(l, R.drawable.g_bolt, "Test et", () ->
                Ui.task(this, () -> Engine.test(archive), r -> { if (r != null) Ui.message(this, "Test et", r); }));
        popItem(l, R.drawable.m_sort, "Sırala", () -> Dialogs.sort(this, active, p.path, () -> { for (Pane x : panes) x.arrange(); }));
        if (archive != null) {
            popItem(l, R.drawable.g_code, "Karakter seti", () -> charset(p, archive));
            popItem(l, R.drawable.g_close, "Dosyayı kapat", () -> p.go(archive.getParent()));
        } else {
            popItem(l, R.drawable.i_term, Premium.label(this, "Terminal aç"), this::terminal);
            popItem(l, R.drawable.m_eye, "Gizli dosyalar  ▸", this::hiddenMenu);
            popItem(l, R.drawable.m_bmark, "Yer imi ekle", () -> mark(p.path));
            popItem(l, R.drawable.m_home, "Anasayfa yap", () -> { s.edit().putString("home", p.path).apply(); Ui.toast(this, "Anasayfa: " + p.path); });
        }
        popItem(l, R.drawable.i_swap, "Pencereleri değiştir", this::swapPanes);
        popItem(l, R.drawable.m_gear, "Tercihler", () -> startActivity(new Intent(this, PrefsActivity.class)));
        popItem(l, R.drawable.m_exit, "Çıkış", this::finish);
        showPopup(l, 204);
    }

    private void swapPanes() {
        String a = panes[0].path, b = panes[1].path;
        panes[0].go(b);
        panes[1].go(a);
    }

    int side(Pane p) { return p == panes[1] ? 1 : 0; }

    private void charset(Pane p, File archive) {
        String[] names = {"UTF-8", "windows-1254", "ISO-8859-9", "GBK", "Big5", "Shift_JIS", "EUC-KR", "IBM437"};
        List<String> found = new ArrayList<>();
        for (String n : names) if (java.nio.charset.Charset.isSupported(n)) found.add(n);
        Ui.list(this, "Karakter seti", found, i -> {
            Engine.CHARSETS.put(archive.getPath(), java.nio.charset.Charset.forName(found.get(i)));
            p.reload(null);
        });
    }

    /** APK içindeki ikili XML'lerde metin arar. */
    private void searchXml(File apk) {
        if (!Premium.gate(this, "XML ara")) return;
        Ui.ask(this, "XML ara", "", q -> {
            if (q.isEmpty()) return;
            Ui.task(this, () -> ApkEdit.searchXml(apk, q), hits -> {
                if (hits == null) return;
                if (hits.isEmpty()) { Ui.toast(this, "Sonuç yok"); return; }
                Ui.list(this, hits.size() + " XML dosyası", hits, i -> Ui.task(this, () -> ApkEdit.xml(apk, hits.get(i)), x -> {
                    if (x != null) mono(hits.get(i), x);
                }));
            });
        });
    }

    private void hiddenMenu() {
        SharedPreferences s = Ui.prefs(this);
        Pane p = pane();
        LinearLayout l = Ui.column(this);
        TextView head = Ui.text(this, "Gizli dosyalar", 14, Ui.mu(this));
        Ui.pad(head, 16, 14, 16, 8);
        l.addView(head);
        Runnable apply = () -> { for (Pane x : panes) { x.sel.clear(); x.arrange(); } status(); };
        String[][] toggles = {{"hidden", "Sistem gizlilerini göster"}, {"showManual", "Manuel gizlileri göster"}};
        for (String[] t : toggles) {
            boolean on = s.getBoolean(t[0], true);
            CheckBox box = new CheckBox(this);
            box.setChecked(on);
            box.setClickable(false);
            drawerItem(l, R.drawable.m_eye, t[1], box, () -> { s.edit().putBoolean(t[0], !on).apply(); apply.run(); });
        }
        boolean any = !p.sel.isEmpty();
        popItem(l, R.drawable.g_block, "Seçilen dosyaları gizle", () -> {
            if (!any) { Ui.toast(this, "Önce dosya seç"); return; }
            Set<String> hidden = Dialogs.manualHidden(this);
            for (String n : p.sel) hidden.add(p.child(n));
            s.edit().putStringSet("manualHidden", hidden).putBoolean("showManual", false).apply();
            apply.run();
        });
        if (!any) l.getChildAt(l.getChildCount() - 1).setAlpha(0.4f);
        popItem(l, R.drawable.g_edit, "Gizli dosyaları düzenle", () -> Dialogs.editHidden(this, apply));
        showPopup(l, 264);
    }

    private void popItem(LinearLayout l, int icon, String label, Runnable run) {
        LinearLayout r = Ui.row(this);
        Ui.pad(r, 10, 0, 8, 0);
        Ui.ripple(r);
        ImageView v = new ImageView(this);
        v.setImageDrawable(Ui.icon(this, icon, Ui.tx(this)));
        r.addView(v, Ui.dp(this, 20), Ui.dp(this, 20));
        TextView t = Ui.text(this, label, 17, Ui.tx(this));
        Ui.pad(t, 10, 0, 0, 0);
        r.addView(t);
        r.setOnClickListener(x -> { popup.dismiss(); run.run(); });
        l.addView(r, -1, Ui.dp(this, 48));
    }

    private void showPopup(LinearLayout l, int width) {
        ScrollView sv = new ScrollView(this);
        sv.addView(l);
        popup = new PopupWindow(sv, Ui.dp(this, width), -2, true);
        popup.setBackgroundDrawable(new ColorDrawable(Ui.card(this)));
        popup.setElevation(Ui.dp(this, 16));
        popup.showAtLocation(root, Gravity.TOP | Gravity.END, 0, Ui.dp(this, 39));
    }

    private void search() {
        String base = pane().path;
        Locale tr = new Locale("tr");
        EditText q = Ui.field(this, "", "Dosya adı");
        CheckBox content = new CheckBox(this);
        content.setText("İçerikte de ara");
        EditText extField = Ui.field(this, "", "Uzantı (ör: docx,pdf)");
        EditText sizeField = Ui.field(this, "", "Min boyut (MB)");
        sizeField.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText daysField = Ui.field(this, "", "Son kaç gün");
        daysField.setInputType(InputType.TYPE_CLASS_NUMBER);
        TextView saveLink = Ui.text(this, "FİLTREYİ KAYDET", 11, Ui.accent(this));
        Ui.pad(saveLink, 0, 10, 0, 4);
        LinearLayout savedRow = Ui.row(this);
        renderSavedFilters(savedRow, extField, sizeField, daysField);
        saveLink.setOnClickListener(v -> { if (Premium.gate(this, "Kayıtlı arama filtreleri")) Ui.ask(this, "Filtre adı", "", name -> {
            if (name.isEmpty()) return;
            saveFilter(name, extField.getText().toString().trim(), sizeField.getText().toString().trim(), daysField.getText().toString().trim());
            savedRow.removeAllViews();
            renderSavedFilters(savedRow, extField, sizeField, daysField);
        }); });
        new AlertDialog.Builder(this).setTitle("Ara: " + base)
                .setView(Ui.boxed(this, q, content, extField, sizeField, daysField, saveLink, savedRow))
                .setNegativeButton("İptal", null).setPositiveButton("Ara", (d, w) -> {
                    String text = q.getText().toString().trim().toLowerCase(tr);
                    Set<String> exts = new HashSet<>();
                    for (String e : extField.getText().toString().trim().toLowerCase(tr).split(","))
                        if (!e.trim().isEmpty()) exts.add(e.trim().startsWith(".") ? e.trim().substring(1) : e.trim());
                    long minBytes = 0;
                    try { minBytes = (long) (Double.parseDouble(sizeField.getText().toString().trim()) * 1024 * 1024); } catch (Exception ignored) { }
                    long since = 0;
                    try { since = System.currentTimeMillis() - Long.parseLong(daysField.getText().toString().trim()) * 24L * 60 * 60 * 1000; } catch (Exception ignored) { }
                    if (text.isEmpty() && exts.isEmpty() && minBytes <= 0 && since <= 0) return;
                    boolean deep = content.isChecked();
                    // Ada göre basit arama ücretsiz; içerikte arama ve uzantı/boyut/tarih filtreleri Premium.
                    if ((deep || !exts.isEmpty() || minBytes > 0 || since > 0) && !Premium.gate(this, "Gelişmiş arama (içerik ve filtreler)")) return;
                    long fMin = minBytes, fSince = since;
                    Ui.task(this, () -> {
                        List<File> hits = new ArrayList<>();
                        Engine.search(new File(base), text, deep, hits);
                        List<File> out = new ArrayList<>();
                        for (File f : hits) {
                            if (f.isDirectory()) continue; // filtreler (uzantı/boyut/tarih) yalnızca dosyalar için anlamlı
                            if (!exts.isEmpty()) {
                                String n = f.getName().toLowerCase(tr);
                                int dot = n.lastIndexOf('.');
                                if (!exts.contains(dot < 0 ? "" : n.substring(dot + 1))) continue;
                            }
                            if (fMin > 0 && f.length() < fMin) continue;
                            if (fSince > 0 && f.lastModified() < fSince) continue;
                            out.add(f);
                        }
                        return out;
                    }, hits -> {
                        if (hits == null) return;
                        if (hits.isEmpty()) { Ui.toast(this, "Sonuç yok"); return; }
                        List<String> labels = new ArrayList<>();
                        for (File f : hits) labels.add(f.getName() + "\n" + f.getParent());
                        Ui.list(this, hits.size() + " sonuç", labels, i -> {
                            Pane p = pane();
                            p.go(hits.get(i).getParent());
                            p.reload(() -> {
                                p.sel.add(hits.get(i).getName());
                                for (int k = 0; k < p.items.size(); k++)
                                    if (p.items.get(k).name.equals(hits.get(i).getName())) p.view.setSelection(k + 1);
                                p.notifyDataSetChanged();
                            });
                        });
                    });
                }).show();
    }

    private static final String FILTERS_KEY = "searchFilters";

    /** Kayıtlı arama filtrelerini (uzantı/boyut/gün) {ad, ext, mb, gun} olarak JSON dizisi halinde tutar. */
    private List<org.json.JSONObject> loadFilters() {
        List<org.json.JSONObject> r = new ArrayList<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(Ui.prefs(this).getString(FILTERS_KEY, "[]"));
            for (int i = 0; i < a.length(); i++) r.add(a.getJSONObject(i));
        } catch (Exception ignored) { }
        return r;
    }

    private void saveFilter(String name, String ext, String mb, String gun) {
        List<org.json.JSONObject> all = loadFilters();
        all.removeIf(o -> o.optString("ad").equalsIgnoreCase(name));
        try {
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("ad", name).put("ext", ext).put("mb", mb).put("gun", gun);
            all.add(o);
        } catch (Exception ignored) { }
        org.json.JSONArray a = new org.json.JSONArray();
        for (org.json.JSONObject o : all) a.put(o);
        Ui.prefs(this).edit().putString(FILTERS_KEY, a.toString()).apply();
    }

    private void removeFilter(String name) {
        List<org.json.JSONObject> all = loadFilters();
        all.removeIf(o -> o.optString("ad").equalsIgnoreCase(name));
        org.json.JSONArray a = new org.json.JSONArray();
        for (org.json.JSONObject o : all) a.put(o);
        Ui.prefs(this).edit().putString(FILTERS_KEY, a.toString()).apply();
    }

    /** Kayıtlı filtre varsa küçük etiketler (chip) halinde gösterir; dokununca alanları doldurur,
     *  uzun basınca siler. Hiç kayıtlı filtre yoksa satır boş kalır. */
    private void renderSavedFilters(LinearLayout row, EditText extField, EditText sizeField, EditText daysField) {
        List<org.json.JSONObject> all = loadFilters();
        for (org.json.JSONObject o : all) {
            String name = o.optString("ad");
            TextView chip = Ui.text(this, name, 12, Ui.tx(this));
            Ui.pad(chip, 10, 4, 10, 4);
            chip.setBackground(Ui.round(Ui.line(this), Ui.dp(this, 10)));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.setMargins(0, Ui.dp(this, 6), Ui.dp(this, 8), 0);
            chip.setOnClickListener(v -> {
                extField.setText(o.optString("ext"));
                sizeField.setText(o.optString("mb"));
                daysField.setText(o.optString("gun"));
            });
            chip.setOnLongClickListener(v -> {
                Ui.confirm(this, name + " silinsin mi?", "Kayıtlı filtre kaldırılır.", "Sil", () -> {
                    removeFilter(name);
                    row.removeAllViews();
                    renderSavedFilters(row, extField, sizeField, daysField);
                });
                return true;
            });
            row.addView(chip, p);
        }
    }

    private void analyze() {
        String base = pane().path;
        Ui.task(this, () -> {
            File[] c = new File(base).listFiles();
            List<Object[]> l = new ArrayList<>();
            long total = 0;
            if (c != null) for (File f : c) {
                long n = Engine.size(f);
                total += n;
                l.add(new Object[]{f.getName(), n});
            }
            l.sort((a, b) -> Long.compare((Long) b[1], (Long) a[1]));
            StringBuilder s = new StringBuilder(base + " · " + Ui.mt(total) + "\n\n");
            for (Object[] o : l) {
                double part = total == 0 ? 0 : (Long) o[1] * 100.0 / total;
                s.append(o[0]).append(" — ").append(Ui.mt((Long) o[1])).append(String.format(" (%%%.1f)\n", part));
                for (int i = 0; i < Math.round(part / 4); i++) s.append('▮');
                s.append("\n");
            }
            return s.toString();
        }, s -> { if (s != null) mono("Depolama analizi", s); });
    }

    private void terminal() {
        if (!Premium.gate(this, "Terminal")) return;
        startActivity(new Intent(this, MonoActivity.class).putExtra("title", "Terminal").putExtra("cwd", pane().path));
    }

    private void newText() {
        Pane p = pane();
        if (readOnly(p)) return;
        Ui.ask(this, "Yeni metin dosyası", "adsiz.txt", v -> {
            if (!valid(v)) { Ui.toast(this, "Geçersiz ad"); return; }
            try {
                File f = Engine.unique(new File(p.path), v);
                if (!f.createNewFile()) throw new java.io.IOException("Oluşturulamadı");
                edit(f.getPath());
            } catch (Exception e) {
                Ui.toast(this, Ui.error(e));
            }
        });
    }

    // ---- yan menü ----

    private void drawer(boolean open) {
        if (open) {
            fillDrawer();
            drawer.setVisibility(View.VISIBLE);
            drawer.setTranslationX(-drawer.getLayoutParams().width);
            drawer.animate().translationX(0).setDuration(160).withEndAction(null).start();
            dim.setVisibility(View.VISIBLE);
        } else {
            dim.setVisibility(View.GONE);
            drawer.animate().translationX(-drawer.getLayoutParams().width).setDuration(140)
                    .withEndAction(() -> drawer.setVisibility(View.GONE)).start();
        }
    }

    private void fillDrawer() {
        int y = drawer.getScrollY(), on = Ui.onBar(this);
        LinearLayout l = Ui.column(this);
        LinearLayout head = Ui.row(this);
        head.setBackgroundColor(Ui.bar(this));
        LinearLayout who = Ui.row(this);
        Ui.pad(who, 14, 8, 8, 8);
        ImageView logo = new ImageView(this);
        logo.setImageDrawable(Ui.icon(this, R.drawable.i_logo, on));
        who.addView(logo, Ui.dp(this, 30), Ui.dp(this, 30));
        LinearLayout names = Ui.column(this);
        Ui.pad(names, 12, 0, 0, 0);
        names.addView(Ui.text(this, "DM Manager", 18, on));
        boolean premiumOn = Premium.effectiveActive(this); // gerçek lisans ya da hâlâ süren deneme
        names.addView(Ui.text(this, premiumOn ? Ui.prefs(this).getString("user0", "kullanici") : "Giriş yapılmadı",
                11, (on & 0x00ffffff) | 0xbb000000));
        who.addView(names);
        Ui.ripple(who);
        who.setOnClickListener(v -> { drawer(false); About.show(this); });
        head.addView(who, new LinearLayout.LayoutParams(0, -2, 1));
        // Karanlıkta güneş (aydınlığa geç), aydınlıkta ay gösterilir.
        boolean night = Ui.dark(this);
        ImageView mode = Ui.button(this, night ? R.drawable.i_sun : R.drawable.i_moon, on, "Tema", () -> {
            Ui.prefs(this).edit().putInt("theme", Ui.dark(this) ? 1 : 2).apply();
            recreate();
        });
        Ui.pad(mode, 10, 10, 10, 10);
        head.addView(mode, Ui.dp(this, 48), Ui.dp(this, 48));
        head.addView(Ui.button(this, R.drawable.i_more, on, "Çekmece seçenekleri", this::drawerMenu), Ui.dp(this, 46), Ui.dp(this, 46));
        l.addView(head, -1, Ui.dp(this, 62));

        LinearLayout local = section(l, "Yerel");
        place(local, R.drawable.i_phone, "Root Dizini", "/", true, () -> pane().go("/"), null);
        place(local, R.drawable.i_card, "Depolama Dizini", STORAGE, true, () -> pane().go(STORAGE), null);
        for (String m : marks()) {
            if (m.startsWith(Sheet.GROUP)) continue;
            String n = new File(m).getName();
            place(local, R.drawable.i_folder, n.isEmpty() ? "/" : n, m, false, () -> pane().go(m),
                    () -> Ui.confirm(this, "Yer imi silinsin mi?", m, "Sil", () -> { List<String> x = marks(); x.remove(m); saveMarks(x); }));
        }
        for (String g : NetStore.allGroups(this)) {
            List<org.json.JSONObject> items = NetStore.inGroup(this, g);
            boolean def = g.equals(NetStore.DEFAULT_GROUP);
            if (def && items.isEmpty()) continue; // boş varsayılan "Ağ" grubu gösterilmez
            LinearLayout net = section(l, g, def ? null : () -> NetStore.groupMenu(this, g, this::fillDrawer));
            for (org.json.JSONObject e : items) {
                String type = NetStore.typeName(e.optString("tur"));
                place(net, R.drawable.g_cloud, NetStore.title(e), NetStore.address(e), false,
                        () -> Premium.run(this, type + " bağlantısı", () -> NetStore.open(this, e, pane().path)),
                        () -> NetStore.menu(this, e, this::fillDrawer));
            }
            if (items.isEmpty()) {
                TextView empty = Ui.text(this, "Boş grup. ⋮ > Ağ depolama alanı ekle ile bağlantı ekleyebilirsin. Grubu düzenlemek için başlığına uzun bas.", 12, Ui.mu(this));
                Ui.pad(empty, 16, 4, 16, 10);
                net.addView(empty);
            }
        }
        LinearLayout tools = section(l, "Araçlar");
        premiumEntry(tools); // premium değilken "Premium'a Geç", aktifken "Premium · <süre>" (hesap/lisans ekranı)
        place(tools, R.drawable.i_trash, "Geri dönüşüm Kutusu", null, false, () -> pane().go(Bin.PATH), null);
        place(tools, R.drawable.i_layers, "Yüklü Uygulamalar", null, false, () -> startActivity(new Intent(this, AppsActivity.class).putExtra("to", pane().path)), null);
        place(tools, R.drawable.i_image, "Simge çıkar", null, false, () -> startActivity(new Intent(this, IconActivity.class)), null);
        place(tools, R.drawable.g_palette, "İkon kütüphanesi", null, false, () -> startActivity(new Intent(this, IconLibActivity.class)), null);
        place(tools, R.drawable.i_code, "Dize dönüştürücü", null, false, () -> startActivity(new Intent(this, ConverterActivity.class)), null);
        place(tools, R.drawable.g_inject, "Dialog / Toast Dene", null, false, () -> startActivity(new Intent(this, DialogTestActivity.class)), null);
        place(tools, R.drawable.g_key, "İmza Anahtarı", null, false, () -> startActivity(new Intent(this, SignActivity.class)), null);
        place(tools, R.drawable.i_text, "Metin Editörü", null, false, this::newText, null);
        pro(tools, R.drawable.i_term, "Terminal Simülatörü", this::terminal);
        place(tools, R.drawable.i_chart2, "Depolama Analizi", null, false, this::analyze, null);
        pro(tools, R.drawable.g_layers, "Klasörleri Karşılaştır",
                () -> startActivity(new Intent(this, CompareActivity.class).putExtra("left", panes[0].path).putExtra("right", panes[1].path)));
        place(tools, R.drawable.i_plugin, "Eklenti Yöneticisi", null, false, () -> startActivity(new Intent(this, PluginActivity.class)), null);
        pro(tools, R.drawable.g_palette, "Renk seçici", this::colorPicker);
        pro(tools, R.drawable.g_layers, "Düzen inceleyici", this::inspector);
        pro(tools, R.drawable.i_info, "Geçerli etkinlik", () -> startActivity(new Intent(this, CurrentActivityActivity.class)));
        pro(tools, R.drawable.g_compare, "Yama yöneticisi", () -> startActivity(new Intent(this, YamaActivity.class)));
        place(tools, R.drawable.g_regex, "Hazır Regexler", null, false, () -> startActivity(new Intent(this, RegexLibActivity.class)), null);
        pro(tools, R.drawable.g_dns, "FTP sunucusu", () -> startActivity(new Intent(this, ServerActivity.class)));
        pro(tools, R.drawable.g_cloud, "FTP istemcisi", () -> startActivity(new Intent(this, FtpClientActivity.class).putExtra("local", pane().path)));
        pro(tools, R.drawable.g_cloud, "SFTP istemcisi", () -> startActivity(new Intent(this, SftpClientActivity.class).putExtra("local", pane().path)));
        pro(tools, R.drawable.g_cloud, "SMB istemcisi", () -> startActivity(new Intent(this, SmbClientActivity.class).putExtra("local", pane().path)));
        place(tools, R.drawable.i_remote, "Uzak Yönetici", null, false, () -> soon("Uzak Yönetici"), null);
        place(tools, R.drawable.i_send, "Hızlı aktarım", null, false, () -> soon("Hızlı aktarım"), null);
        pro(tools, R.drawable.i_link, "MCP Hizmeti", () -> startActivity(new Intent(this, ServerActivity.class).putExtra("mcp", true)));
        drawer.removeAllViews();
        drawer.addView(l);
        drawer.post(() -> drawer.scrollTo(0, y));
    }

    private LinearLayout section(LinearLayout l, String name) { return section(l, name, null); }

    /** onLong: başlığa uzun basınca (ör. ağ grubunu yeniden adlandır / sil). */
    private LinearLayout section(LinearLayout l, String name, Runnable onLong) {
        LinearLayout body = Ui.column(this);
        LinearLayout h = Ui.row(this);
        Ui.pad(h, 16, 12, 16, 6);
        h.addView(Ui.bold(Ui.text(this, name, 13, Ui.mu(this))), new LinearLayout.LayoutParams(0, -2, 1));
        ImageView chev = new ImageView(this);
        chev.setImageDrawable(Ui.icon(this, R.drawable.i_chev, Ui.mu(this)));
        h.addView(chev, Ui.dp(this, 18), Ui.dp(this, 18));
        boolean shut = closed.contains(name);
        body.setVisibility(shut ? View.GONE : View.VISIBLE);
        chev.setRotation(shut ? 180 : 0);
        Ui.ripple(h);
        h.setOnClickListener(v -> {
            boolean now = body.getVisibility() == View.VISIBLE;
            if (now) closed.add(name); else closed.remove(name);
            body.setVisibility(now ? View.GONE : View.VISIBLE);
            chev.setRotation(now ? 180 : 0);
        });
        if (onLong != null) h.setOnLongClickListener(v -> { onLong.run(); return true; });
        l.addView(h);
        l.addView(body);
        return body;
    }

    private LinearLayout place(LinearLayout l, int icon, String name, String path, boolean usage, Runnable run, Runnable remove) {
        if (path == null && Ui.prefs(this).getStringSet("hiddenTools", new HashSet<>()).contains(name)) return null;
        LinearLayout r = Ui.row(this);
        Ui.pad(r, 14, 8, 14, 8);
        Ui.ripple(r);
        ImageView v = new ImageView(this);
        v.setImageDrawable(Ui.icon(this, icon, 0xffffffff));
        v.setBackground(Ui.round(Ui.tileColor(this), Ui.dp(this, 15)));
        Ui.pad(v, 7, 7, 7, 7);
        r.addView(v, Ui.dp(this, 30), Ui.dp(this, 30));
        LinearLayout col = Ui.column(this);
        Ui.pad(col, 12, 0, 0, 0);
        col.addView(Ui.bold(Ui.text(this, name, 14, Ui.tx(this))));
        if (path != null) {
            String info = path;
            if (usage) {
                try {
                    StatFs s = new StatFs(path);
                    long total = s.getTotalBytes(), free = s.getAvailableBytes();
                    ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
                    bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.accent(this)));
                    bar.setProgress(total == 0 ? 0 : (int) ((total - free) * 100 / total));
                    col.addView(bar, -1, Ui.dp(this, 8));
                    info = Ui.mt(total - free) + " kullanıldı, " + Ui.mt(free) + " kullanılabilir";
                } catch (Exception ignored) { }
            }
            col.addView(Ui.text(this, info, 10, Ui.mu(this)));
        }
        r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        r.setOnClickListener(x -> { drawer(false); run.run(); });
        if (remove != null) r.setOnLongClickListener(x -> { drawer(false); remove.run(); return true; });
        l.addView(r);
        return r;
    }

    /** SFTP/SMB gibi premium'a bağlı araçların satırına "PRO" (kilitli) ya da "AÇIK" (premium aktif) etiketi ekler. */
    /** Premium araç satırı: dokununca önce Premium kapısından geçer; kilitliyken sağda altın "PRO" etiketi. */
    private void pro(LinearLayout l, int icon, String name, Runnable run) {
        LinearLayout row = place(l, icon, name, null, false, () -> Premium.run(this, name, run), null);
        if (row == null || Premium.effectiveActive(this)) return;
        TextView t = Ui.bold(Ui.text(this, "PRO", 10, 0xff241900));
        Ui.pad(t, 8, 3, 8, 3);
        t.setBackground(Ui.round(0xfff2c14e, Ui.dp(this, 7)));
        row.addView(t);
    }

    /** Premium aktif değilken Araçlar'ın en üstünde görünen, giriş/lisans ekranını açan özel altın renkli giriş. */
    private void premiumEntry(LinearLayout l) {
        LinearLayout r = Ui.row(this);
        Ui.pad(r, 14, 8, 14, 8);
        Ui.rippleOver(r, new ColorDrawable(0x1af2c14e));
        ImageView v = new ImageView(this);
        v.setImageDrawable(Ui.icon(this, R.drawable.i_star, 0xff241900));
        v.setBackground(Ui.round(0xfff2c14e, Ui.dp(this, 15)));
        Ui.pad(v, 7, 7, 7, 7);
        r.addView(v, Ui.dp(this, 30), Ui.dp(this, 30));
        TextView t = Ui.bold(Ui.text(this, Premium.isActive(this) ? "Premium · " + Premium.status(this) : "Premium'a Geç", 14, Ui.tx(this)));
        Ui.pad(t, 12, 0, 0, 0);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        r.setOnClickListener(x -> { drawer(false); startActivity(new Intent(this, LoginActivity.class)); });
        l.addView(r);
    }

    /** Çekmece açık kalır, menü üstünde durur. */
    private void drawerMenu() {
        LinearLayout l = Ui.column(this);
        boolean follow = Ui.prefs(this).getInt("theme", 1) == 0;
        CheckBox box = new CheckBox(this);
        box.setChecked(follow);
        box.setClickable(false);
        box.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.accent(this)));
        drawerItem(l, R.drawable.i_shirt, "Tema takip sistemi", box, () -> {
            Ui.prefs(this).edit().putInt("theme", follow ? (Ui.dark(this) ? 2 : 1) : 0).apply();
            recreate();
        });
        drawerItem(l, R.drawable.g_add, "Ağ depolama alanı ekle", Ui.text(this, "▸", 14, Ui.mu(this)), () -> NetStore.add(this, this::fillDrawer));
        drawerItem(l, R.drawable.g_add, "Yerel depolama ekle", null, this::pickFolder);
        drawerItem(l, R.drawable.i_folder, "Ağ grubu ekle", null, () -> NetStore.addGroup(this, this::fillDrawer));
        drawerItem(l, R.drawable.g_build, "Araçlar grubunu yönet", null, this::manageTools);
        drawerItem(l, R.drawable.g_settings, "Tercihler", null, () -> startActivity(new Intent(this, PrefsActivity.class)));
        ScrollView sv = new ScrollView(this);
        sv.addView(l);
        popup = new PopupWindow(sv, Ui.dp(this, 264), -2, true);
        popup.setBackgroundDrawable(Ui.round(Ui.card(this), Ui.dp(this, 2)));
        popup.setElevation(Ui.dp(this, 16));
        popup.showAtLocation(root, Gravity.TOP | Gravity.END, 0, Ui.dp(this, 39));
    }

    private void drawerItem(LinearLayout l, int icon, String label, View end, Runnable run) {
        LinearLayout r = Ui.row(this);
        Ui.pad(r, 10, 0, 12, 0);
        Ui.ripple(r);
        ImageView v = new ImageView(this);
        v.setImageDrawable(Ui.icon(this, icon, Ui.tx(this)));
        r.addView(v, Ui.dp(this, 20), Ui.dp(this, 20));
        TextView t = Ui.text(this, label, 16, Ui.tx(this));
        t.setSingleLine(true);
        Ui.pad(t, 10, 0, 0, 0);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (end != null) r.addView(end);
        r.setOnClickListener(x -> { popup.dismiss(); run.run(); });
        l.addView(r, -1, Ui.dp(this, 48));
    }

    private static final String[] TOOLS = {"Geri dönüşüm Kutusu", "Yüklü Uygulamalar", "Simge çıkar", "Dialog / Toast Dene", "İmza Anahtarı", "Metin Editörü", "Terminal Simülatörü",
            "Depolama Analizi", "Klasörleri Karşılaştır", "Renk seçici", "Düzen inceleyici", "Geçerli etkinlik", "Yama yöneticisi", "Hazır Regexler", "FTP sunucusu", "FTP istemcisi", "SFTP istemcisi", "SMB istemcisi",
            "Eklenti Yöneticisi", "Uzak Yönetici", "Hızlı aktarım", "MCP Hizmeti"};

    private void inspector() {
        if (!Premium.gate(this, "Düzen inceleyici")) return;
        Ui.prefs(this).edit().putBoolean("inspOn", true).apply();
        if (InspectorService.running != null) {
            InspectorService.running.show();
            Ui.toast(this, "İncelemek istediğin uygulamaya geçip mavi düğmeye dokun. Kapatmak için düğmeye uzun bas");
            return;
        }
        Ui.confirm(this, "Düzen inceleyici", "Erişilebilirlik ayarlarında \"DM Düzen inceleyici\" hizmetini aç. Ekrandaki görünümleri okumak için gerekiyor.",
                "Ayarları aç", () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
    }

    /** İki renk seçici: klasik (mevcut) ve büyüteçli (ScreenColorPicker). Son seçim hatırlanır. */
    private void colorPicker() {
        String[] names = {"Klasik renk seçici", "Büyüteçli renk seçici"};
        int last = Ui.prefs(this).getInt("pickerMode", 0);
        int[] chosen = {last};
        LinearLayout box = Ui.column(this);
        TextView note = Ui.text(this, "Klasik: sürüklenen hedef ve alt panelde renk.\nBüyüteçli: dairesel büyüteç, piksel ızgarası, büyüteçte sürükleyerek piksel piksel ayar; renk koduna/koordinata dokununca kopyalanır.", 13, Ui.mu(this));
        Ui.pad(note, 24, 4, 24, 0);
        new AlertDialog.Builder(this).setTitle("Renk seçici")
                .setSingleChoiceItems(names, last, (d, w) -> chosen[0] = w)
                .setView(note)
                .setNeutralButton("Büyüteç ayarları", (d, w) -> lensSettings())
                .setNegativeButton("İptal", null)
                .setPositiveButton("Başlat", (d, w) -> {
                    Ui.prefs(this).edit().putInt("pickerMode", chosen[0]).apply();
                    startActivity(new Intent(this, ColorPickerActivity.class).putExtra("lens", chosen[0] == 1));
                }).show();
    }

    private void lensSettings() {
        String[] items = {"Büyüteç boyutu", "Yakalama alanı", "Yakalama hızı", "Izgara çizgileri"};
        Ui.list(this, "Büyüteç ayarları", Arrays.asList(items), k -> {
            SharedPreferences p = Ui.prefs(this);
            if (k == 3) {
                boolean on = !p.getBoolean("lensGrid", true);
                p.edit().putBoolean("lensGrid", on).apply();
                Ui.toast(this, "Izgara " + (on ? "açık" : "kapalı"));
                lensSettings();
                return;
            }
            String key = new String[]{"lensSize", "lensRange", "lensSpeed"}[k];
            String[] opts = k == 2 ? new String[]{"Hızlı", "Normal", "Yavaş"} : new String[]{"Küçük", "Orta", "Büyük"};
            new AlertDialog.Builder(this).setTitle(items[k])
                    .setSingleChoiceItems(opts, p.getInt(key, k == 2 ? 1 : 0), (d, w) -> { p.edit().putInt(key, w).apply(); d.dismiss(); lensSettings(); })
                    .setNegativeButton("Kapat", null).show();
        });
    }

    private void manageTools() {
        Set<String> hidden = new HashSet<>(Ui.prefs(this).getStringSet("hiddenTools", new HashSet<>()));
        boolean[] on = new boolean[TOOLS.length];
        for (int i = 0; i < TOOLS.length; i++) on[i] = !hidden.contains(TOOLS[i]);
        new AlertDialog.Builder(this).setTitle("Araçlar grubunu yönet")
                .setMultiChoiceItems(TOOLS, on, (d, i, checked) -> {
                    if (checked) hidden.remove(TOOLS[i]); else hidden.add(TOOLS[i]);
                })
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    Ui.prefs(this).edit().putStringSet("hiddenTools", hidden).apply();
                    fillDrawer();
                }).show();
    }
}
